"""토론방의 STT 완료와 평가 리포트 저장 상태를 안전하게 요약한다."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import subprocess
import sys
from typing import Any


def build_query(debate_room_id: int) -> str:
    """원문을 반환하지 않는 읽기 전용 E2E 상태 쿼리를 만든다."""

    return f"""
WITH room AS (
  SELECT debate_room_id
  FROM debate_room
  WHERE debate_room_id = {debate_room_id}
), transcripts AS (
  SELECT
    transcript.transcript_id,
    transcript.transcription_status,
    transcript.transcript_content,
    room_role.user_id
  FROM debate_transcript transcript
  JOIN debate_room_role room_role
    ON room_role.debate_room_role_id = transcript.debate_room_role_id
  WHERE room_role.debate_room_id = {debate_room_id}
), room_reports AS (
  SELECT report.report_id
  FROM ai_report report
  WHERE report.debate_room_id = {debate_room_id}
), team_reports AS (
  SELECT report.report_id, report.side
  FROM team_report report
  JOIN room_reports room_report ON room_report.report_id = report.report_id
), individual_reports AS (
  SELECT report.report_id, report.user_id
  FROM individual_report report
  JOIN room_reports room_report ON room_report.report_id = report.report_id
), feedback_mappings AS (
  SELECT
    feedback.transcript_report_id,
    transcript.transcript_id,
    transcript.user_id AS transcript_user_id,
    individual.user_id AS report_user_id,
    feedback.quoted_text,
    transcript.transcript_content
  FROM transcript_ai_report feedback
  JOIN ai_report_criterion criterion
    ON criterion.report_criterion_id = feedback.report_criterion_id
  JOIN individual_reports individual
    ON individual.report_id = criterion.report_id
  LEFT JOIN transcripts transcript
    ON transcript.transcript_id = feedback.transcript_id
)
SELECT json_build_object(
  'debate_room_id', {debate_room_id},
  'room_exists', (SELECT count(*) FROM room),
  'participant_count', (SELECT count(DISTINCT user_id) FROM transcripts),
  'transcripts', json_build_object(
    'total', (SELECT count(*) FROM transcripts),
    'completed', (SELECT count(*) FROM transcripts
      WHERE transcription_status = 'COMPLETED'),
    'failed', (SELECT count(*) FROM transcripts
      WHERE transcription_status = 'FAILED'),
    'non_terminal', (SELECT count(*) FROM transcripts
      WHERE transcription_status IS NULL
        OR transcription_status NOT IN ('COMPLETED', 'FAILED')),
    'empty_completed', (SELECT count(*) FROM transcripts
      WHERE transcription_status = 'COMPLETED'
        AND btrim(COALESCE(transcript_content, '')) = '')
  ),
  'reports', json_build_object(
    'final', (SELECT count(*) FROM final_report
      WHERE debate_room_id = {debate_room_id}),
    'team', (SELECT count(*) FROM team_reports),
    'team_sides', COALESCE(
      (SELECT json_agg(side ORDER BY side) FROM team_reports), '[]'::json),
    'individual', (SELECT count(*) FROM individual_reports),
    'team_invalid_criteria', (SELECT count(*) FROM team_reports team
      WHERE (SELECT count(*) FROM ai_report_criterion criterion
        WHERE criterion.report_id = team.report_id) <> 4
      OR (SELECT count(DISTINCT criterion_code) FROM ai_report_criterion criterion
        WHERE criterion.report_id = team.report_id
          AND criterion_code IN ('T1', 'T2', 'T3', 'T4')) <> 4),
    'individual_invalid_criteria', (SELECT count(*) FROM individual_reports individual
      WHERE (SELECT count(*) FROM ai_report_criterion criterion
        WHERE criterion.report_id = individual.report_id) <> 4
      OR (SELECT count(DISTINCT criterion_code) FROM ai_report_criterion criterion
        WHERE criterion.report_id = individual.report_id
          AND criterion_code IN ('P1', 'P2', 'P3', 'P4')) <> 4),
    'transcript_feedback', (SELECT count(*) FROM feedback_mappings),
    'invalid_feedback_mapping', (SELECT count(*) FROM feedback_mappings
      WHERE transcript_id IS NULL
        OR transcript_user_id <> report_user_id
        OR btrim(COALESCE(quoted_text, '')) = ''
        OR position(quoted_text IN transcript_content) = 0)
  )
);
"""


def fetch_summary(debate_room_id: int, project_dir: Path) -> dict[str, Any]:
    """Compose PostgreSQL에서 상태 JSON 한 건을 조회한다."""

    command = [
        "docker",
        "compose",
        "exec",
        "-T",
        "postgres",
        "sh",
        "-lc",
        'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" '
        '-d "$POSTGRES_DB" -tA',
    ]
    try:
        completed = subprocess.run(
            command,
            cwd=project_dir,
            input=build_query(debate_room_id),
            capture_output=True,
            check=False,
            encoding="utf-8",
            errors="replace",
        )
    except FileNotFoundError as exception:
        raise RuntimeError("DOCKER_COMMAND_NOT_FOUND") from exception
    if completed.returncode != 0:
        error_line = next(
            (line.strip() for line in completed.stderr.splitlines() if line.strip()),
            "POSTGRES_QUERY_FAILED",
        )
        raise RuntimeError(error_line)
    output = completed.stdout.strip()
    if not output:
        raise RuntimeError("EMPTY_POSTGRES_RESPONSE")
    return json.loads(output)


def assess(summary: dict[str, Any]) -> tuple[str, list[str]]:
    """조회 결과를 PASS, PENDING, FAIL 중 하나로 판정한다."""

    problems: list[str] = []
    if summary["room_exists"] != 1:
        return "FAIL", ["DEBATE_ROOM_NOT_FOUND"]

    transcripts = summary["transcripts"]
    reports = summary["reports"]
    if transcripts["total"] == 0:
        return "FAIL", ["TRANSCRIPT_NOT_FOUND"]
    if (
        transcripts["completed"] != transcripts["total"]
        or transcripts["failed"] > 0
        or transcripts["non_terminal"] > 0
    ):
        return "PENDING", ["TRANSCRIPTION_NOT_COMPLETED"]
    if transcripts["empty_completed"] > 0:
        problems.append("COMPLETED_TRANSCRIPT_EMPTY")
    if reports["final"] == 0:
        return "PENDING", ["EVALUATION_NOT_STORED"]
    if reports["final"] != 1:
        problems.append("FINAL_REPORT_COUNT_INVALID")
    if reports["team"] != 2 or reports["team_sides"] != ["AFF", "NEG"]:
        problems.append("TEAM_REPORT_STRUCTURE_INVALID")
    if reports["individual"] != summary["participant_count"]:
        problems.append("INDIVIDUAL_REPORT_COUNT_INVALID")
    if reports["team_invalid_criteria"] > 0:
        problems.append("TEAM_CRITERIA_INVALID")
    if reports["individual_invalid_criteria"] > 0:
        problems.append("INDIVIDUAL_CRITERIA_INVALID")
    if reports["invalid_feedback_mapping"] > 0:
        problems.append("TRANSCRIPT_FEEDBACK_MAPPING_INVALID")
    return ("FAIL", problems) if problems else ("PASS", [])


def print_summary(summary: dict[str, Any], status: str, problems: list[str]) -> None:
    """민감한 본문 없이 사람이 확인할 요약을 출력한다."""

    transcripts = summary["transcripts"]
    reports = summary["reports"]
    print(f"status={status} debate_room_id={summary['debate_room_id']}")
    print(
        "transcripts "
        f"total={transcripts['total']} completed={transcripts['completed']} "
        f"failed={transcripts['failed']} non_terminal={transcripts['non_terminal']} "
        f"empty_completed={transcripts['empty_completed']}"
    )
    print(
        "reports "
        f"final={reports['final']} team={reports['team']} "
        f"individual={reports['individual']} "
        f"transcript_feedback={reports['transcript_feedback']}"
    )
    print(
        "validation "
        f"team_invalid_criteria={reports['team_invalid_criteria']} "
        f"individual_invalid_criteria={reports['individual_invalid_criteria']} "
        f"invalid_feedback_mapping={reports['invalid_feedback_mapping']}"
    )
    if problems:
        print("problems=" + ",".join(problems))


def parse_args() -> argparse.Namespace:
    """CLI 인자를 해석한다."""

    parser = argparse.ArgumentParser(
        description="STT 완료와 평가 리포트 DB 저장 상태를 점검합니다."
    )
    parser.add_argument("debate_room_id", type=int, help="검증할 토론방 ID")
    parser.add_argument(
        "--json", action="store_true", help="본문 없는 상태 요약을 JSON으로 출력"
    )
    return parser.parse_args()


def main() -> int:
    """상태를 조회하고 판정에 맞는 종료 코드를 반환한다."""

    arguments = parse_args()
    project_dir = Path(__file__).resolve().parents[2]
    try:
        summary = fetch_summary(arguments.debate_room_id, project_dir)
    except (RuntimeError, json.JSONDecodeError) as exception:
        print(f"status=FAIL code={exception}", file=sys.stderr)
        return 1
    status, problems = assess(summary)
    if arguments.json:
        print(
            json.dumps(
                {"status": status, "problems": problems, "summary": summary},
                ensure_ascii=False,
            )
        )
    else:
        print_summary(summary, status, problems)
    return {"PASS": 0, "FAIL": 1, "PENDING": 2}[status]


if __name__ == "__main__":
    raise SystemExit(main())

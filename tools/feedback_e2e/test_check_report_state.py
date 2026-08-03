"""피드백 E2E 상태 판정 테스트."""

from __future__ import annotations

import copy
import unittest

from tools.feedback_e2e.check_report_state import assess


def valid_summary() -> dict[str, object]:
    """정상 저장 완료 상태를 만든다."""

    return {
        "debate_room_id": 263,
        "room_exists": 1,
        "participant_count": 2,
        "transcripts": {
            "total": 4,
            "completed": 4,
            "failed": 0,
            "non_terminal": 0,
            "empty_completed": 0,
        },
        "reports": {
            "final": 1,
            "team": 2,
            "team_sides": ["AFF", "NEG"],
            "individual": 2,
            "team_invalid_criteria": 0,
            "individual_invalid_criteria": 0,
            "transcript_feedback": 2,
            "invalid_feedback_mapping": 0,
        },
    }


class ReportStateAssessmentTests(unittest.TestCase):
    def test_passes_complete_report(self) -> None:
        self.assertEqual(assess(valid_summary()), ("PASS", []))

    def test_waits_for_transcription_and_evaluation(self) -> None:
        summary = copy.deepcopy(valid_summary())
        summary["transcripts"]["completed"] = 3
        summary["transcripts"]["non_terminal"] = 1
        self.assertEqual(
            assess(summary), ("PENDING", ["TRANSCRIPTION_NOT_COMPLETED"])
        )

        summary = valid_summary()
        summary["reports"]["final"] = 0
        self.assertEqual(assess(summary), ("PENDING", ["EVALUATION_NOT_STORED"]))

    def test_rejects_cross_student_feedback_mapping(self) -> None:
        summary = valid_summary()
        summary["reports"]["invalid_feedback_mapping"] = 1
        self.assertEqual(
            assess(summary), ("FAIL", ["TRANSCRIPT_FEEDBACK_MAPPING_INVALID"])
        )


if __name__ == "__main__":
    unittest.main()

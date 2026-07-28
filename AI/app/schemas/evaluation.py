"""LLM evaluation input contract from specification v1.5."""

from typing import Literal

from pydantic import BaseModel, Field, model_validator

from app.schemas.transcription import TeamId


class TeamInput(BaseModel):
    """One affirmative or negative team."""

    team_id: TeamId
    stance: Literal["찬성", "반대"]


class DebateInput(BaseModel):
    """Debate metadata required by the evaluator."""

    debate_id: str = Field(min_length=1, max_length=100)
    topic: str = Field(min_length=1, max_length=500)
    format: str = Field(min_length=1, max_length=100)
    grade: str = Field(min_length=1, max_length=100)
    teams: list[TeamInput] = Field(min_length=2, max_length=2)

    @model_validator(mode="after")
    def validate_teams(self) -> "DebateInput":
        """Require one affirmative and one negative team."""

        team_ids = [team.team_id for team in self.teams]
        if set(team_ids) != {TeamId.AFF, TeamId.NEG}:
            raise ValueError("teams must contain AFF and NEG exactly once")
        stance_by_team = {team.team_id: team.stance for team in self.teams}
        if stance_by_team[TeamId.AFF] != "찬성":
            raise ValueError("AFF stance must be 찬성")
        if stance_by_team[TeamId.NEG] != "반대":
            raise ValueError("NEG stance must be 반대")
        return self


class SpeakerInput(BaseModel):
    """Speaker, team, and assigned debate role."""

    speaker_id: str = Field(min_length=1, max_length=100)
    team_id: TeamId
    role: str = Field(min_length=1, max_length=100)


class TranscriptUtterance(BaseModel):
    """One time-aligned utterance from the final transcript."""

    utterance_id: str = Field(min_length=1, max_length=100)
    speaker_id: str = Field(min_length=1, max_length=100)
    start: float = Field(ge=0)
    end: float = Field(gt=0)
    text: str = Field(min_length=1)
    stt_confidence: float | None = Field(default=None, ge=0, le=1)
    stage: str | None = Field(default=None, max_length=100)
    inferred_stage: bool = False

    @model_validator(mode="after")
    def validate_time_range(self) -> "TranscriptUtterance":
        """Require a positive time range."""

        if self.end <= self.start:
            raise ValueError("end must be greater than start")
        return self


class EvaluationRequest(BaseModel):
    """Request team T1-T4 and individual P1-P4 evaluation."""

    debate: DebateInput
    speakers: list[SpeakerInput] = Field(min_length=2)
    transcript: list[TranscriptUtterance] = Field(min_length=1)

    @model_validator(mode="after")
    def validate_references(self) -> "EvaluationRequest":
        """Ensure every transcript speaker belongs to the supplied debate."""

        speaker_ids = [speaker.speaker_id for speaker in self.speakers]
        if len(speaker_ids) != len(set(speaker_ids)):
            raise ValueError("speaker_id values must be unique")

        team_ids = {team.team_id for team in self.debate.teams}
        if any(speaker.team_id not in team_ids for speaker in self.speakers):
            raise ValueError("every speaker team_id must exist in debate.teams")

        unknown_speakers = {
            utterance.speaker_id for utterance in self.transcript
        } - set(speaker_ids)
        if unknown_speakers:
            raise ValueError(
                "transcript contains unknown speaker_id values: "
                + ", ".join(sorted(unknown_speakers))
            )

        utterance_ids = [utterance.utterance_id for utterance in self.transcript]
        if len(utterance_ids) != len(set(utterance_ids)):
            raise ValueError("utterance_id values must be unique")
        return self

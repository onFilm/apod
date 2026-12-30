"""Pydantic schemas for structured LLM output and FastAPI contracts."""

from __future__ import annotations

from datetime import date
from typing import Any, Dict, List, Literal, Optional

from pydantic import BaseModel, Field, field_validator


class AgentQueryPlan(BaseModel):
    """Structured routing decision returned by the LLM."""

    endpoint: Literal["apod", "apods"] = "apods"
    intent: Literal["search", "recent", "specific_date", "paginated", "clarification_needed"] = "recent"
    params: Dict[str, Any] = Field(default_factory=dict)
    clarification_question: Optional[str] = None
    suggested_title: Optional[str] = None

    @field_validator("params")
    @classmethod
    def validate_iso_date(cls, value: Dict[str, Any]) -> Dict[str, Any]:
        raw_date = value.get("date")
        if raw_date is not None:
            # Raises ValueError unless formatted as ISO YYYY-MM-DD
            date.fromisoformat(str(raw_date))
            value["date"] = str(raw_date)
        return value


class HistoryMessage(BaseModel):
    """Single historical turn supplied by the backend."""

    role: Literal["user", "assistant"]
    content: str


class PlanRequest(BaseModel):
    """Stateless query-planning payload."""

    query: str = Field(..., min_length=1, max_length=500)
    history: List[HistoryMessage] = Field(default_factory=list)


class SummarizeRecord(BaseModel):
    """APOD record passed from backend to agent for commentary and summary."""

    date: str
    title: str = "Unknown"
    explanation: str = ""
    url: str = ""
    hdurl: Optional[str] = None
    media_type: str = "image"
    credit: Optional[str] = None


class SummarizeRequest(BaseModel):
    """Stateless summarization payload."""

    query: str = Field(..., min_length=1, max_length=500)
    history: List[HistoryMessage] = Field(default_factory=list)
    results: List[SummarizeRecord] = Field(default_factory=list)


class ApodItem(BaseModel):
    """Formatted APOD record returned by the agent."""

    type: Literal["single", "multiple"]
    title: str = "Unknown"
    date: str = "Unknown"
    explanation: str = ""
    url: str = ""
    hdurl: str = ""
    media_type: str = "image"


class ChatRequest(BaseModel):
    """Incoming chat message payload for legacy stateful FastAPI endpoint."""

    query: str = Field(..., min_length=1, max_length=500)
    session_id: str = Field(default="default", min_length=1, max_length=100)
    use_memory: bool = True


class ChatResponse(BaseModel):
    """Outgoing response payload for legacy stateful FastAPI endpoint."""

    success: bool
    intent: Optional[str] = None
    count: int = 0
    results: List[ApodItem] = Field(default_factory=list)
    params_used: Optional[Dict[str, Any]] = None
    clarification: bool = False
    question: Optional[str] = None
    error: Optional[str] = None
    suggestion: Optional[str] = None

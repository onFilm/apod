"""FastAPI server exposing stateless planning/SSE and legacy chat endpoints."""

from __future__ import annotations

from typing import Dict

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import StreamingResponse

from .agent import APODAgent
from .config import settings
from .schemas import AgentQueryPlan, ChatRequest, ChatResponse, PlanRequest, SummarizeRequest
from .stateless import plan_query, stream_summary_sse

app = FastAPI(
    title="APOD Agent API",
    version="1.1.0",
    description="Stateless query planner, SSE summarizer, and chat interface for the APOD archive.",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.cors_allowed_origins,
    allow_credentials=True,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["*"],
)

_sessions: Dict[str, APODAgent] = {}


def _get_agent(session_id: str) -> APODAgent:
    if session_id not in _sessions:
        _sessions[session_id] = APODAgent(config=settings)
    return _sessions[session_id]


@app.get("/health")
def health() -> Dict[str, object]:
    """Liveness/readiness health endpoint for Docker and ECS."""
    return {
        "status": "ok",
        "provider": settings.llm_provider,
        "model": settings.active_model,
        "provider_configured": settings.is_provider_configured,
        "api_base": settings.api_base,
    }


@app.post("/plan", response_model=AgentQueryPlan)
def plan(request: PlanRequest) -> AgentQueryPlan:
    """Statelessly translate a user question into a validated backend query plan."""
    try:
        return plan_query(request.query, request.history, settings)
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Planning failed: {exc}") from exc


@app.post("/summarize/stream")
def summarize_stream(request: SummarizeRequest) -> StreamingResponse:
    """Stream per-image commentary + narrative summary over Server-Sent Events."""
    return StreamingResponse(
        stream_summary_sse(request.query, request.history, request.results, settings),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache",
            "X-Accel-Buffering": "no",
        },
    )


@app.post("/chat", response_model=ChatResponse)
def chat(request: ChatRequest) -> ChatResponse:
    """Process a natural-language APOD query (legacy stateful endpoint)."""
    agent = _get_agent(request.session_id)
    result = agent.query(request.query, use_memory=request.use_memory)
    return ChatResponse(**result)


@app.post("/chat/reset")
def reset_chat(session_id: str = "default") -> Dict[str, str]:
    """Clear conversation memory for a given legacy session."""
    agent = _sessions.get(session_id)
    if agent is not None:
        agent.clear_history()
    return {"status": "cleared", "session_id": session_id}

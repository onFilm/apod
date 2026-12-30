"""FastAPI server exposing the APOD AI agent over HTTP."""

from __future__ import annotations

from typing import Dict

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from .agent import APODAgent
from .config import settings
from .schemas import ChatRequest, ChatResponse

app = FastAPI(
    title="APOD Agent API",
    version="1.0.0",
    description="Natural-language query interface for the APOD backend API.",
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


@app.post("/chat", response_model=ChatResponse)
def chat(request: ChatRequest) -> ChatResponse:
    """Process a natural-language APOD query."""
    agent = _get_agent(request.session_id)
    result = agent.query(request.query, use_memory=request.use_memory)
    return ChatResponse(**result)


@app.post("/chat/reset")
def reset_chat(session_id: str = "default") -> Dict[str, str]:
    """Clear conversation memory for a given session."""
    agent = _sessions.get(session_id)
    if agent is not None:
        agent.clear_history()
    return {"status": "cleared", "session_id": session_id}

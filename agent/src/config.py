"""Centralized runtime configuration for the APOD agent."""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from typing import List

from dotenv import load_dotenv

load_dotenv()


def _parse_origins(raw: str) -> List[str]:
    return [origin.strip() for origin in raw.split(",") if origin.strip()]


@dataclass(frozen=True)
class AgentSettings:
    """Environment-backed settings shared across FastAPI, Streamlit, and CLI."""

    api_base: str = field(
        default_factory=lambda: os.getenv("API_BASE", "http://localhost:8080/api/v1").rstrip("/")
    )
    ollama_base_url: str = field(
        default_factory=lambda: os.getenv("OLLAMA_BASE_URL", "http://localhost:11434").rstrip("/")
    )
    ollama_model: str = field(default_factory=lambda: os.getenv("OLLAMA_MODEL", "llama3.1"))
    timeout_seconds: int = field(default_factory=lambda: int(os.getenv("AGENT_TIMEOUT_SECONDS", "10")))
    default_page_size: int = field(default_factory=lambda: int(os.getenv("AGENT_DEFAULT_PAGE_SIZE", "6")))
    cors_allowed_origins: List[str] = field(
        default_factory=lambda: _parse_origins(
            os.getenv("CORS_ALLOWED_ORIGINS", "http://localhost:4200,http://localhost:8501")
        )
    )


settings = AgentSettings()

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
    llm_provider: str = field(
        default_factory=lambda: os.getenv("LLM_PROVIDER", "ollama").strip().lower()
    )
    ollama_base_url: str = field(
        default_factory=lambda: os.getenv("OLLAMA_BASE_URL", "http://localhost:11434").rstrip("/")
    )
    ollama_model: str = field(default_factory=lambda: os.getenv("OLLAMA_MODEL", "llama3.2:1b"))
    gemini_api_key: str = field(default_factory=lambda: os.getenv("GEMINI_API_KEY", "").strip())
    gemini_model: str = field(default_factory=lambda: os.getenv("GEMINI_MODEL", "gemini-3.5-flash-lite"))
    openai_api_key: str = field(default_factory=lambda: os.getenv("OPENAI_API_KEY", "").strip())
    openai_model: str = field(default_factory=lambda: os.getenv("OPENAI_MODEL", "gpt-4o-mini"))
    openai_base_url: str = field(default_factory=lambda: os.getenv("OPENAI_BASE_URL", "").strip())
    timeout_seconds: int = field(default_factory=lambda: int(os.getenv("AGENT_TIMEOUT_SECONDS", "10")))
    default_page_size: int = field(default_factory=lambda: int(os.getenv("AGENT_DEFAULT_PAGE_SIZE", "6")))
    cors_allowed_origins: List[str] = field(
        default_factory=lambda: _parse_origins(
            os.getenv("CORS_ALLOWED_ORIGINS", "http://localhost:4200,http://localhost:8501")
        )
    )

    @property
    def active_model(self) -> str:
        """Return the configured model name for the active LLM provider."""
        if self.llm_provider == "gemini":
            return self.gemini_model
        if self.llm_provider == "openai":
            return self.openai_model
        return self.ollama_model

    @property
    def is_provider_configured(self) -> bool:
        """Return True if required credentials exist for the active provider."""
        if self.llm_provider == "gemini":
            return bool(self.gemini_api_key)
        if self.llm_provider == "openai":
            return bool(self.openai_api_key)
        return self.llm_provider == "ollama"


settings = AgentSettings()

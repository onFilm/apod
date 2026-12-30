"""LLM provider factory supporting Gemini, OpenAI-compatible APIs, and Ollama."""

from __future__ import annotations

from typing import Any

from .config import AgentSettings


def create_chat_model(config: AgentSettings) -> Any:
    """Instantiate a LangChain chat model for ``config.llm_provider``.

    Providers are imported lazily so unused cloud SDKs aren't loaded at runtime.
    """
    provider = (config.llm_provider or "ollama").strip().lower()

    if provider == "gemini":
        if not config.gemini_api_key:
            raise ValueError("GEMINI_API_KEY is required when LLM_PROVIDER=gemini")
        from langchain_google_genai import ChatGoogleGenerativeAI

        return ChatGoogleGenerativeAI(
            model=config.gemini_model,
            google_api_key=config.gemini_api_key,
            temperature=0,
        )

    if provider == "openai":
        if not config.openai_api_key:
            raise ValueError("OPENAI_API_KEY is required when LLM_PROVIDER=openai")
        from langchain_openai import ChatOpenAI

        kwargs: dict[str, Any] = {
            "model": config.openai_model,
            "api_key": config.openai_api_key,
            "temperature": 0,
        }
        if config.openai_base_url:
            kwargs["base_url"] = config.openai_base_url
        return ChatOpenAI(**kwargs)

    if provider == "ollama":
        from langchain_ollama import ChatOllama

        return ChatOllama(
            model=config.ollama_model,
            base_url=config.ollama_base_url,
            temperature=0,
        )

    raise ValueError(
        f"Unsupported LLM_PROVIDER '{provider}'. Expected one of: gemini, openai, ollama."
    )

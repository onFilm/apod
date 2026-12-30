"""Unit tests for the APOD Agent (mocked HTTP and LLM)."""

from unittest.mock import MagicMock

import pytest
from pydantic import ValidationError

from src.agent import APODAgent, format_results
from src.client import ApodApiClient
from src.config import AgentSettings
from src.schemas import AgentQueryPlan


def _settings() -> AgentSettings:
    return AgentSettings(api_base="http://backend:8080/api/v1", default_page_size=6)


def test_query_plan_accepts_iso_date():
    plan = AgentQueryPlan(endpoint="apod", intent="specific_date", params={"date": "2024-03-15"})
    assert plan.params["date"] == "2024-03-15"


def test_query_plan_rejects_non_iso_date():
    with pytest.raises(ValidationError):
        AgentQueryPlan(endpoint="apod", intent="specific_date", params={"date": "15-03-2024"})


def test_agent_query_specific_date():
    chain = MagicMock()
    chain.invoke.return_value = {
        "endpoint": "apod",
        "intent": "specific_date",
        "params": {"date": "2024-03-15"},
    }
    client = MagicMock(spec=ApodApiClient)
    client.get_apod_by_date.return_value = {
        "title": "Andromeda",
        "date": "2024-03-15",
        "explanation": "A spiral galaxy.",
        "url": "https://example.com/a.jpg",
        "media_type": "image",
    }

    agent = APODAgent(config=_settings(), client=client, chain=chain)
    result = agent.query("APOD on 2024-03-15")

    assert result["success"] is True
    assert result["count"] == 1
    assert result["results"][0]["title"] == "Andromeda"
    client.get_apod_by_date.assert_called_once_with("2024-03-15")


def test_agent_get_more_advances_offset():
    chain = MagicMock()
    chain.invoke.return_value = {
        "endpoint": "apods",
        "intent": "recent",
        "params": {"_sort": "date", "_order": "desc"},
    }
    client = MagicMock(spec=ApodApiClient)
    client.list_apods.side_effect = [
        [{"title": f"Item {i}", "date": f"2024-01-0{i}"} for i in range(1, 7)],
        [{"title": f"Item {i}", "date": f"2024-01-1{i}"} for i in range(1, 3)],
    ]

    agent = APODAgent(config=_settings(), client=client, chain=chain)
    first = agent.query("6 recent APODs")
    second = agent.get_more()

    assert first["count"] == 6
    assert second["count"] == 2
    assert second["params_used"]["_offset"] == 6


def test_client_reauthenticates_on_401():
    session = MagicMock()
    auth_resp = MagicMock(status_code=200)
    auth_resp.cookies = {"session-id": "tok-1"}
    auth_resp.raise_for_status.return_value = None

    unauth_resp = MagicMock(status_code=401)
    ok_resp = MagicMock(status_code=200)
    ok_resp.raise_for_status.return_value = None
    ok_resp.json.return_value = [{"title": "Galaxy"}]

    session.headers = {}
    session.get.side_effect = [auth_resp, unauth_resp, auth_resp, ok_resp]

    client = ApodApiClient(config=_settings(), session=session)
    data = client.list_apods({"_size": 6})

    assert data == [{"title": "Galaxy"}]
    assert session.headers["Cookie"] == "session-id=tok-1"


def test_format_results_truncates_long_explanation():
    items = format_results({"title": "Big", "explanation": "x" * 250})
    assert len(items) == 1
    assert items[0].explanation.endswith("...")
    assert len(items[0].explanation) == 203


def test_build_chain_formats_system_prompt_without_key_error():
    from src.agent import build_chain

    chain = build_chain(_settings())
    prompt_step = chain.first
    messages = prompt_step.invoke({"user_query": "show 3 recent APODs", "history": []}).to_messages()
    assert len(messages) == 2
    assert "_size: 6" in messages[0].content
    assert '"endpoint": "apod" or "apods"' in messages[0].content


def test_create_chat_model_validates_keys_and_provider():
    from src.llm import create_chat_model

    with pytest.raises(ValueError, match="GEMINI_API_KEY"):
        create_chat_model(AgentSettings(llm_provider="gemini", gemini_api_key=""))

    with pytest.raises(ValueError, match="OPENAI_API_KEY"):
        create_chat_model(AgentSettings(llm_provider="openai", openai_api_key=""))

    with pytest.raises(ValueError, match="Unsupported LLM_PROVIDER"):
        create_chat_model(AgentSettings(llm_provider="unknown"))


def test_active_model_and_configured_flags():
    gemini = AgentSettings(llm_provider="gemini", gemini_api_key="k", gemini_model="gemini-2.5-flash")
    assert gemini.active_model == "gemini-2.5-flash"
    assert gemini.is_provider_configured is True

    openai_missing = AgentSettings(llm_provider="openai", openai_api_key="")
    assert openai_missing.active_model == "gpt-4o-mini"
    assert openai_missing.is_provider_configured is False

    ollama = AgentSettings(llm_provider="ollama", ollama_model="llama3.2:1b")
    assert ollama.active_model == "llama3.2:1b"
    assert ollama.is_provider_configured is True

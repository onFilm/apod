"""Unit tests for stateless /plan and SSE summarization helpers."""

import json
from types import SimpleNamespace
from unittest.mock import MagicMock

from src.config import AgentSettings
from src.schemas import HistoryMessage, SummarizeRecord
from src.stateless import plan_query, stream_summary_sse


def _settings() -> AgentSettings:
    return AgentSettings(llm_provider="gemini", gemini_api_key="test", default_page_size=6)


def test_plan_query_applies_defaults_and_suggested_title():
    chain = MagicMock()
    chain.invoke.return_value = {
        "endpoint": "apods",
        "intent": "search",
        "params": {"q": "Uranus rings"},
    }

    plan = plan_query("Show me Uranus rings photos", [], _settings(), chain=chain)
    assert plan.endpoint == "apods"
    assert plan.params["_size"] == 6
    assert plan.params["_sort"] == "date"
    assert plan.params["_order"] == "desc"
    assert plan.suggested_title == "Show me Uranus rings photos"


def test_stream_summary_sse_emits_results_deltas_and_done():
    llm = MagicMock()
    # Comment call uses non-streaming invoke; summary uses stream
    llm.stream.return_value = iter([SimpleNamespace(content="Hello "), SimpleNamespace(content="cosmos!")])
    records = [
        SummarizeRecord(
            date="2026-12-29",
            title="The Rings and Moons of Uranus",
            explanation="Taken by JWST showing vertical rings. More details here.",
            url="https://example.com/u.jpg",
            media_type="image",
        )
    ]

    events = list(stream_summary_sse("Uranus rings", [HistoryMessage(role="user", content="hi")], records, _settings(), llm=llm))
    assert events[0].startswith("event: results\n")
    results_payload = json.loads(events[0].split("data: ", 1)[1])
    assert len(results_payload["cards"]) == 1
    assert results_payload["cards"][0]["commentary"]

    delta_events = [e for e in events if e.startswith("event: delta\n")]
    assert len(delta_events) == 2

    assert events[-1].startswith("event: done\n")
    done_payload = json.loads(events[-1].split("data: ", 1)[1])
    assert done_payload["summary"] == "Hello cosmos!"
    assert done_payload["count"] == 1

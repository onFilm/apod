"""Stateless planning and SSE summarization helpers for backend orchestration."""

from __future__ import annotations

import json
import logging
from typing import Any, Dict, Iterator, List, Optional

from langchain_core.messages import AIMessage, HumanMessage
from langchain_core.output_parsers import JsonOutputParser
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder

from .config import AgentSettings
from .llm import create_chat_model
from .schemas import AgentQueryPlan, HistoryMessage, SummarizeRecord

logger = logging.getLogger(__name__)

PLAN_SYSTEM_PROMPT = """You are an intelligent APOD (Astronomy Picture of the Day) query planner.
Given the user's question and recent chat history, choose the backend query:

1. endpoint="apod" — ONLY for a specific date. params must include "date": "YYYY-MM-DD".
2. endpoint="apods" — for recent items, searches, sorted lists, or pagination.
   params may include: "q" (keywords), "_sort" ("date"), "_order" ("desc" or "asc"), "_size" (1-12), "_offset" (0+).

Return valid JSON only:
{{
  "endpoint": "apod" or "apods",
  "intent": "search" | "recent" | "specific_date" | "paginated" | "clarification_needed",
  "params": {{ ... }},
  "clarification_question": null or "short follow-up question",
  "suggested_title": "concise 3-6 word chat title"
}}

Defaults: _size={default_page_size}, _sort="date", _order="desc", _offset=0.
"""

COMMENTARY_SYSTEM_PROMPT = """You write concise one-sentence astronomy captions.
Given a user's question and a list of NASA APOD records, return ONLY a JSON object
mapping each APOD date string ("YYYY-MM-DD") to a crisp, engaging one-sentence commentary
explaining why that picture matches or what makes it notable. No markdown fences."""

SUMMARY_SYSTEM_PROMPT = """You are a friendly, accurate astronomy guide for NASA's APOD archive.
Using ONLY the APOD records provided, write a concise, engaging narrative summary (2-4 sentences)
answering the user's question and referencing key titles/dates naturally.
If no records matched, say so clearly and suggest a simpler search term."""


def _to_lc_history(history: List[HistoryMessage]) -> List[Any]:
    messages: List[Any] = []
    for item in history[-10:]:
        if item.role == "user":
            messages.append(HumanMessage(content=item.content))
        else:
            messages.append(AIMessage(content=item.content))
    return messages


def _format_sse(event: str, payload: Dict[str, Any]) -> str:
    return f"event: {event}\ndata: {json.dumps(payload, ensure_ascii=False)}\n\n"


def _extract_chunk_text(chunk: Any) -> str:
    content = getattr(chunk, "content", chunk)
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts: List[str] = []
        for part in content:
            if isinstance(part, str):
                parts.append(part)
            elif isinstance(part, dict) and isinstance(part.get("text"), str):
                parts.append(part["text"])
        return "".join(parts)
    return ""


def _fallback_commentary(record: SummarizeRecord) -> str:
    text = (record.explanation or "").strip()
    if not text:
        return record.title
    sentence = text.split(". ", 1)[0].strip()
    if len(sentence) > 150:
        sentence = sentence[:147].rstrip() + "..."
    return sentence if sentence.endswith(".") else sentence + "."


def plan_query(
    query: str,
    history: List[HistoryMessage],
    config: AgentSettings,
    chain: Optional[Any] = None,
) -> AgentQueryPlan:
    """Return a validated query plan without touching the backend database."""
    if chain is None:
        llm = create_chat_model(config)
        prompt = ChatPromptTemplate.from_messages(
            [
                ("system", PLAN_SYSTEM_PROMPT),
                MessagesPlaceholder(variable_name="history"),
                ("human", "{user_query}"),
            ]
        ).partial(default_page_size=str(config.default_page_size))
        chain = prompt | llm | JsonOutputParser()

    raw = chain.invoke({"user_query": query, "history": _to_lc_history(history)})
    plan = AgentQueryPlan.model_validate(raw)
    if plan.endpoint == "apods":
        plan.params.setdefault("_size", config.default_page_size)
        plan.params.setdefault("_sort", "date")
        plan.params.setdefault("_order", "desc")
        plan.params.setdefault("_offset", 0)
    if not plan.suggested_title:
        words = query.strip().split()
        plan.suggested_title = " ".join(words[:6])[:80] or "APOD Chat"
    return plan


def generate_commentary_map(
    query: str,
    records: List[SummarizeRecord],
    llm: Any,
) -> Dict[str, str]:
    """Generate a one-sentence commentary per APOD record, with safe fallback."""
    if not records:
        return {}

    context_lines = [
        f"- {r.date} | {r.title}: {(r.explanation or '')[:280]}"
        for r in records
    ]
    prompt = ChatPromptTemplate.from_messages(
        [
            ("system", COMMENTARY_SYSTEM_PROMPT),
            ("human", "User question: {query}\n\nAPOD records:\n{records}"),
        ]
    )
    try:
        parsed = (prompt | llm | JsonOutputParser()).invoke(
            {"query": query, "records": "\n".join(context_lines)}
        )
        if isinstance(parsed, dict):
            return {
                r.date: str(parsed.get(r.date) or _fallback_commentary(r)).strip()
                for r in records
            }
    except Exception:
        logger.warning("Falling back to excerpt commentary for %d records", len(records))

    return {r.date: _fallback_commentary(r) for r in records}


def stream_summary_sse(
    query: str,
    history: List[HistoryMessage],
    records: List[SummarizeRecord],
    config: AgentSettings,
    llm: Optional[Any] = None,
) -> Iterator[str]:
    """Yield SSE events: ``results`` (cards + commentary), ``delta`` chunks, and ``done``."""
    model = llm or create_chat_model(config)

    commentary_map = generate_commentary_map(query, records, model)
    cards = [
        {
            "date": r.date,
            "title": r.title,
            "explanation": (r.explanation or "")[:240],
            "url": r.url,
            "hdurl": r.hdurl,
            "media_type": r.media_type,
            "commentary": commentary_map.get(r.date, ""),
        }
        for r in records
    ]
    yield _format_sse("results", {"cards": cards})

    if records:
        records_text = "\n".join(
            f"- {r.date} | {r.title}: {(r.explanation or '')[:320]}"
            for r in records
        )
    else:
        records_text = "(No APOD records matched this query.)"

    summary_prompt = ChatPromptTemplate.from_messages(
        [
            ("system", SUMMARY_SYSTEM_PROMPT),
            MessagesPlaceholder(variable_name="history"),
            ("human", "User question: {query}\n\nMatched APOD records:\n{records}"),
        ]
    )
    formatted = summary_prompt.invoke(
        {"query": query, "records": records_text, "history": _to_lc_history(history)}
    )

    full_parts: List[str] = []
    try:
        for chunk in model.stream(formatted.to_messages()):
            text = _extract_chunk_text(chunk)
            if text:
                full_parts.append(text)
                yield _format_sse("delta", {"text": text})
    except Exception as exc:
        logger.exception("Summary streaming failed")
        fallback = (
            f"Found {len(records)} matching APOD record(s), but summary generation failed ({exc})."
            if records
            else "No matching APOD records were found."
        )
        full_parts.append(fallback)
        yield _format_sse("delta", {"text": fallback})

    yield _format_sse("done", {"summary": "".join(full_parts).strip(), "count": len(records)})

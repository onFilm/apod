"""Core APOD query-routing agent powered by LangChain and Ollama."""

from __future__ import annotations

import logging
from typing import Any, Dict, List, Optional

import requests
from langchain_core.messages import AIMessage, HumanMessage
from langchain_core.output_parsers import JsonOutputParser
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder
from langchain_ollama import ChatOllama
from pydantic import ValidationError

from .client import ApodApiClient
from .config import AgentSettings, settings as default_settings
from .schemas import AgentQueryPlan, ApodItem

logger = logging.getLogger(__name__)

SYSTEM_PROMPT = """You are an intelligent APOD (Astronomy Picture of the Day) assistant.
You have access to two backend endpoints:

1. GET /apod?date=YYYY-MM-DD
   - Use ONLY when the user asks for a SPECIFIC date (must be ISO format YYYY-MM-DD, e.g., 2024-03-15).

2. GET /apods?_sort=&_order=&_size=&_offset=&q=
   - Use for recent pictures, search queries, paginated lists, or sorted results.

Return valid JSON matching:
{{
  "endpoint": "apod" or "apods",
  "params": {{ ... }},
  "intent": "search" | "recent" | "specific_date" | "paginated" | "clarification_needed",
  "clarification_question": null or "..."
}}

Defaults:
- _size: {default_page_size}
- _sort: "date"
- _order: "desc"
- _offset: 0
"""


def build_chain(config: AgentSettings):
    """Create the default LangChain prompt -> Ollama -> JSON parser chain."""
    llm = ChatOllama(
        model=config.ollama_model,
        base_url=config.ollama_base_url,
        temperature=0,
    )
    prompt = ChatPromptTemplate.from_messages(
        [
            ("system", SYSTEM_PROMPT.format(default_page_size=config.default_page_size)),
            MessagesPlaceholder(variable_name="history"),
            ("human", "{user_query}"),
        ]
    )
    return prompt | llm | JsonOutputParser()


def format_results(data: Any) -> List[ApodItem]:
    """Convert raw backend JSON into normalized ``ApodItem`` entries."""
    if isinstance(data, dict):
        explanation = data.get("explanation") or ""
        if len(explanation) > 200:
            explanation = explanation[:200] + "..."
        return [
            ApodItem(
                type="single",
                title=data.get("title") or "Unknown",
                date=str(data.get("date") or "Unknown"),
                explanation=explanation,
                url=data.get("url") or "",
                hdurl=data.get("hdurl") or "",
                media_type=data.get("media_type") or "image",
            )
        ]

    if isinstance(data, list):
        items: List[ApodItem] = []
        for entry in data:
            explanation = entry.get("explanation") or ""
            if len(explanation) > 150:
                explanation = explanation[:150] + "..."
            items.append(
                ApodItem(
                    type="multiple",
                    title=entry.get("title") or "Unknown",
                    date=str(entry.get("date") or "Unknown"),
                    explanation=explanation,
                    url=entry.get("url") or "",
                    hdurl=entry.get("hdurl") or "",
                    media_type=entry.get("media_type") or "image",
                )
            )
        return items

    return []


class APODAgent:
    """Translates natural language APOD queries into validated backend API calls."""

    def __init__(
        self,
        config: AgentSettings = default_settings,
        client: Optional[ApodApiClient] = None,
        chain: Optional[Any] = None,
    ) -> None:
        self.config = config
        self.client = client or ApodApiClient(config=config)
        self._chain = chain
        self.history: List[Dict[str, str]] = []
        self.last_results: Optional[List[ApodItem]] = None
        self.last_search_params: Optional[Dict[str, Any]] = None

    @property
    def chain(self) -> Any:
        if self._chain is None:
            self._chain = build_chain(self.config)
        return self._chain

    def query(self, user_query: str, use_memory: bool = True) -> Dict[str, Any]:
        """Parse a user query, call the backend API, and return formatted results."""
        messages_history = []
        if use_memory and self.history:
            for msg in self.history[-10:]:
                if msg["role"] == "user":
                    messages_history.append(HumanMessage(content=msg["content"]))
                else:
                    messages_history.append(AIMessage(content=msg["content"]))

        try:
            raw_plan = self.chain.invoke({"user_query": user_query, "history": messages_history})
            plan = AgentQueryPlan.model_validate(raw_plan)
        except ValidationError as exc:
            return {
                "success": False,
                "error": f"Invalid query plan: {exc.errors()}",
                "suggestion": "Use ISO dates like 2024-03-15 or try 'show 6 recent APODs'.",
            }
        except Exception as exc:
            logger.exception("LLM routing failed")
            return {
                "success": False,
                "error": f"LLM parsing failed: {exc}",
                "suggestion": "Please rephrase your query (e.g., 'show 6 recent APODs' or 'search for milky way').",
            }

        if plan.intent == "clarification_needed":
            return {
                "success": False,
                "clarification": True,
                "question": plan.clarification_question or "Could you clarify what you're looking for?",
            }

        params = dict(plan.params)
        try:
            if plan.endpoint == "apod":
                iso_date = params.get("date")
                if not iso_date:
                    return {"success": False, "error": "No date provided for /apod endpoint"}
                data = self.client.get_apod_by_date(str(iso_date))
            else:
                params.setdefault("_size", self.config.default_page_size)
                params.setdefault("_offset", 0)
                data = self.client.list_apods(params)

            formatted = format_results(data)
            self.last_results = formatted
            self.last_search_params = params

            if use_memory:
                self.history.append({"role": "user", "content": user_query})
                self.history.append({"role": "assistant", "content": f"Found {len(formatted)} results"})

            return {
                "success": True,
                "intent": plan.intent,
                "count": len(formatted),
                "results": [item.model_dump() for item in formatted],
                "params_used": params,
            }
        except requests.RequestException as exc:
            return {
                "success": False,
                "error": f"API call failed: {exc}",
                "suggestion": f"Verify the backend is reachable at {self.config.api_base}",
            }

    def get_more(self, offset: Optional[int] = None) -> Dict[str, Any]:
        """Fetch the next page of results from the previous ``/apods`` query."""
        if not self.last_search_params or self.last_results is None:
            return {"success": False, "error": "No previous search to continue from"}

        new_params = dict(self.last_search_params)
        current_offset = int(new_params.get("_offset", 0))
        next_offset = offset if offset is not None else current_offset + len(self.last_results)
        new_params["_offset"] = next_offset

        try:
            data = self.client.list_apods(new_params)
            formatted = format_results(data)
            self.last_results = formatted
            self.last_search_params = new_params
            return {
                "success": True,
                "intent": "paginated",
                "count": len(formatted),
                "results": [item.model_dump() for item in formatted],
                "params_used": new_params,
            }
        except requests.RequestException as exc:
            return {"success": False, "error": str(exc)}

    def clear_history(self) -> None:
        """Clear conversation history and pagination state."""
        self.history = []
        self.last_results = None
        self.last_search_params = None

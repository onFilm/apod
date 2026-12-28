"""HTTP client for the APOD Spring Boot backend with cookie-session re-auth."""

from __future__ import annotations

import logging
from typing import Any, Dict, List, Optional, Union

import requests

from .config import AgentSettings, settings as default_settings

logger = logging.getLogger(__name__)


class ApodApiClient:
    """Thin wrapper around the APOD backend REST API."""

    def __init__(
        self,
        config: AgentSettings = default_settings,
        session: Optional[requests.Session] = None,
    ) -> None:
        self.config = config
        self.session = session or requests.Session()
        self._authenticated = False

    def authenticate(self) -> bool:
        """Fetch a session cookie from ``/authenticate``."""
        url = f"{self.config.api_base}/authenticate"
        try:
            response = self.session.get(url, timeout=self.config.timeout_seconds)
            response.raise_for_status()
            session_id = response.cookies.get("session-id")
            if session_id:
                # Forward explicitly for local HTTP where Secure cookies may not auto-send
                self.session.headers.update({"Cookie": f"session-id={session_id}"})
            self._authenticated = True
            return True
        except requests.RequestException as exc:
            logger.warning("Backend authentication failed for %s: %s", url, exc)
            self._authenticated = False
            return False

    def _get(self, path: str, params: Optional[Dict[str, Any]] = None) -> Any:
        if not self._authenticated:
            self.authenticate()

        url = f"{self.config.api_base}{path}"
        response = self.session.get(url, params=params, timeout=self.config.timeout_seconds)
        if response.status_code == 401 and self.authenticate():
            response = self.session.get(url, params=params, timeout=self.config.timeout_seconds)

        response.raise_for_status()
        return response.json()

    def get_apod_by_date(self, iso_date: str) -> Dict[str, Any]:
        """Retrieve a single APOD record for an ISO ``YYYY-MM-DD`` date."""
        return self._get("/apod", params={"date": iso_date})

    def list_apods(self, params: Optional[Dict[str, Any]] = None) -> List[Dict[str, Any]]:
        """Retrieve a sorted/paginated/filtered list of APOD records."""
        data: Union[List[Dict[str, Any]], Dict[str, Any]] = self._get("/apods", params=params or {})
        if isinstance(data, list):
            return data
        return [data]

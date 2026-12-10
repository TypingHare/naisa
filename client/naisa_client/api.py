"""HTTP wrapper around the documented NAISA REST API.

The client only depends on the public API described in docs/server/endpoints.
It shares no code with the service and never touches the service's database,
so it works with any service that implements the same endpoints.

Authors: Emily Wang, Claude Code, Vincent Lai, Gemini
"""

from __future__ import annotations

from typing import Any

import requests

DEFAULT_TIMEOUT_SECONDS = 10.0


class ApiError(Exception):
    """Raised when the service returns a non-2xx status or cannot be reached."""

    def __init__(self, status: int, error_code: str | None, message: str) -> None:
        code = f" {error_code}" if error_code else ""
        super().__init__(f"HTTP {status}{code}: {message}")
        self.status = status
        self.error_code = error_code
        self.message = message


class NaisaApi:
    """Calls NAISA endpoints and unwraps the Capsule response format."""

    def __init__(
        self,
        base_url: str,
        api_key: str | None = None,
        timeout: float = DEFAULT_TIMEOUT_SECONDS,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self.api_key = api_key
        self.timeout = timeout
        self._session = requests.Session()

    # ----- Public endpoints -----

    def health(self) -> None:
        """GET /v1/health. Returns nothing; raises ApiError if unhealthy."""
        self._request("GET", "/v1/health", auth=False)

    def register(self) -> dict[str, Any]:
        """POST /v1/clients. Returns {"id": ..., "apiKey": ...}."""
        return self._request("POST", "/v1/clients", auth=False)

    # ----- Authenticated endpoints -----

    def _search_params(
        self,
        members: list[tuple[float, float]],
        sport_id: int,
        date: str,
        time: str,
        max_distance_km: float,
        budget: float | None = None,
    ) -> dict[str, Any]:
        """Builds shared query parameters for venue search and alternatives."""
        params: dict[str, Any] = {
            "sportId": sport_id,
            "date": date,
            "time": time,
            "maxDistance": max_distance_km,
        }
        for index, (latitude, longitude) in enumerate(members):
            params[f"coordinates[{index}].latitude"] = latitude
            params[f"coordinates[{index}].longitude"] = longitude
        if budget is not None:
            params["budget"] = budget
        return params

    def search_venues(
        self,
        members: list[tuple[float, float]],
        sport_id: int,
        date: str,
        time: str,
        max_distance_km: float,
        budget: float | None = None,
    ) -> list[dict[str, Any]]:
        """GET /v1/venues. One (latitude, longitude) pair per group member."""
        params = self._search_params(members, sport_id, date, time, max_distance_km, budget)
        return self._request("GET", "/v1/venues", params=params)

    def search_alternatives(
        self,
        members: list[tuple[float, float]],
        sport_id: int,
        date: str,
        time: str,
        max_distance_km: float,
        allowed_changes: list[str],
        budget: float | None = None,
    ) -> list[dict[str, Any]]:
        """GET /v1/venues/alternatives. Suggests relaxed matches when exact search is empty."""
        params = self._search_params(members, sport_id, date, time, max_distance_km, budget)
        params["allowedChanges"] = ",".join(allowed_changes)
        return self._request("GET", "/v1/venues/alternatives", params=params)

    def get_venue(self, venue_id: int) -> dict[str, Any]:
        """GET /v1/venues/{venueId}."""
        return self._request("GET", f"/v1/venues/{venue_id}")

    def compare_venues(
        self, venue_ids: list[int], sport_id: int, latitude: float, longitude: float
    ) -> dict[str, Any]:
        """GET /v1/venues/comparison."""
        params = {
            "venueIds": ",".join(str(venue_id) for venue_id in venue_ids),
            "sportId": sport_id,
            "latitude": latitude,
            "longitude": longitude,
        }
        return self._request("GET", "/v1/venues/comparison", params=params)

    def get_crowd_status(
        self, venue_id: int, sport_id: int | None = None
    ) -> dict[str, Any]:
        """GET /v1/venues/{venueId}/crowd-status."""
        params = {"sportId": sport_id} if sport_id is not None else None
        return self._request(
            "GET", f"/v1/venues/{venue_id}/crowd-status", params=params
        )

    def report_crowd(
        self,
        venue_id: int,
        external_user_id: str,
        crowd_level: str,
        sport_id: int | None = None,
    ) -> dict[str, Any]:
        """POST /v1/venues/{venueId}/crowd-reports. Returns {"id": ...}."""
        body: dict[str, Any] = {
            "externalUserId": external_user_id,
            "crowdLevel": crowd_level,
        }
        if sport_id is not None:
            body["sportId"] = sport_id
        return self._request(
            "POST", f"/v1/venues/{venue_id}/crowd-reports", body=body
        )

    def rate_venue(
        self,
        venue_id: int,
        external_user_id: str,
        rating: int,
        comment: str,
        sport_id: int | None = None,
    ) -> dict[str, Any]:
        """POST /v1/venues/{venueId}/reviews. Returns {"id": ...}.

        Note: this endpoint spells the field "externalUserID" (capital ID).
        """
        body: dict[str, Any] = {
            "externalUserID": external_user_id,
            "rating": rating,
            "comment": comment,
        }
        if sport_id is not None:
            body["sportId"] = sport_id
        return self._request("POST", f"/v1/venues/{venue_id}/reviews", body=body)

    def get_reviews(self, venue_id: int) -> list[dict[str, Any]]:
        """GET /v1/venues/{venueId}/reviews. Lists reviews across all clients."""
        return self._request("GET", f"/v1/venues/{venue_id}/reviews")

    def create_venue(
        self,
        name: str,
        address: str,
        latitude: float,
        longitude: float,
        timezone: str,
        sport_id: int | None = None,
        hourly_price: float | None = None,
        is_indoor: bool | None = None,
        has_lighting: bool | None = None,
    ) -> dict[str, Any]:
        """POST /v1/venues. Returns {"id": ...}."""
        body: dict[str, Any] = {
            "name": name,
            "address": address,
            "latitude": latitude,
            "longitude": longitude,
            "timezone": timezone,
        }
        if sport_id is not None:
            body["sportId"] = sport_id
        if hourly_price is not None:
            body["hourlyPrice"] = hourly_price
        if is_indoor is not None:
            body["isIndoor"] = is_indoor
        if has_lighting is not None:
            body["hasLighting"] = has_lighting
        return self._request("POST", "/v1/venues", body=body)

    # ----- Helpers -----

    def _request(
        self,
        method: str,
        path: str,
        *,
        params: dict[str, Any] | None = None,
        body: dict[str, Any] | None = None,
        auth: bool = True,
    ) -> Any:
        """Sends one request and returns the Capsule's "data" field."""
        headers = {}
        if auth:
            if not self.api_key:
                raise ApiError(0, "client.not_registered", "No API key; register first.")
            headers["Authorization"] = f"Bearer {self.api_key}"

        try:
            response = self._session.request(
                method,
                self.base_url + path,
                params=params,
                json=body,
                headers=headers,
                timeout=self.timeout,
            )
        except requests.RequestException as error:
            raise ApiError(
                0, "client.network_error", f"Cannot reach {self.base_url}: {error}"
            ) from error

        try:
            capsule = response.json() if response.content else {}
        except ValueError:
            capsule = {}

        if not 200 <= response.status_code < 300:
            raise ApiError(
                response.status_code,
                capsule.get("errorCode"),
                capsule.get("message") or response.reason,
            )
        return capsule.get("data")

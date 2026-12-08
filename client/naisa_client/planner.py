"""Ranks venues for a group by combining search results with crowd status.

This module holds the client's own logic. It does not call the service, so it
can be unit tested without a network: the CLI fetches the data and passes it in.

Authors: Emily Wang, Claude Code
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any

CROWD_LEVELS = ["EMPTY", "LIGHT", "MODERATE", "BUSY", "PACKED"]
UNKNOWN_CROWD_SCORE = 2.0  # treat venues without reports as MODERATE

# How much distance, price, and crowd count towards the score. Lower scores are better.
PREFERENCES: dict[str, tuple[float, float, float]] = {
    "balanced": (0.4, 0.3, 0.3),
    "close": (0.7, 0.15, 0.15),
    "cheap": (0.15, 0.7, 0.15),
    "quiet": (0.15, 0.15, 0.7),
}


@dataclass
class Filters:
    """Conditions a venue must meet before it is ranked."""

    indoor_only: bool = False
    lit_only: bool = False
    max_crowd: str | None = None  # e.g. "MODERATE" drops BUSY and PACKED venues


@dataclass
class Pick:
    """A ranked venue with the values used to score it."""

    venue_id: int
    name: str
    farthest_km: float
    hourly_price: float
    is_indoor: bool | None
    has_lighting: bool | None
    crowd_level: str | None
    score: float


def farthest_distance(venue: dict[str, Any]) -> float:
    """Returns the distance for the group member who lives farthest away."""
    return max(venue.get("memberDistancesKm") or [0.0])


def crowd_score(status: dict[str, Any] | None) -> float:
    """Returns the 0-4 crowd score, or the MODERATE score when it is unknown."""
    if not status or status.get("crowdLevelScore") is None:
        return UNKNOWN_CROWD_SCORE
    return float(status["crowdLevelScore"])


def passes_filters(venue: dict[str, Any], status: dict[str, Any] | None, filters: Filters) -> bool:
    """Checks one venue against the user's filters.

    A venue with unknown lighting or an unknown crowd level is kept, because
    the service has no data that rules it out.
    """
    if filters.indoor_only and venue.get("isIndoor") is not True:
        return False
    if filters.lit_only and venue.get("hasLighting") is False:
        return False
    if filters.max_crowd and status and status.get("crowdLevel") in CROWD_LEVELS:
        if CROWD_LEVELS.index(status["crowdLevel"]) > CROWD_LEVELS.index(filters.max_crowd):
            return False
    return True


def rank_venues(
    venues: list[dict[str, Any]],
    statuses: dict[int, dict[str, Any] | None],
    max_km: float,
    filters: Filters,
    preference: str = "balanced",
    top_n: int = 3,
) -> list[Pick]:
    """Filters venues, scores them, and returns the best ``top_n``.

    Each part of the score is scaled to 0-1 before weighting: distance by the
    group's maximum distance, price by the most expensive candidate, and crowd
    by the PACKED score of 4. Ties are broken by venue ID so results are stable.
    """
    distance_weight, price_weight, crowd_weight = PREFERENCES[preference]
    candidates = [
        venue
        for venue in venues
        if passes_filters(venue, statuses.get(venue["venueId"]), filters)
    ]
    if not candidates:
        return []

    highest_price = max(float(venue.get("hourlyPrice") or 0) for venue in candidates)
    picks = []
    for venue in candidates:
        status = statuses.get(venue["venueId"])
        farthest = farthest_distance(venue)
        price = float(venue.get("hourlyPrice") or 0)
        score = (
            distance_weight * (farthest / max_km if max_km > 0 else 0.0)
            + price_weight * (price / highest_price if highest_price > 0 else 0.0)
            + crowd_weight * crowd_score(status) / 4
        )
        picks.append(
            Pick(
                venue_id=venue["venueId"],
                name=venue.get("name", ""),
                farthest_km=farthest,
                hourly_price=price,
                is_indoor=venue.get("isIndoor"),
                has_lighting=venue.get("hasLighting"),
                crowd_level=status.get("crowdLevel") if status else None,
                score=score,
            )
        )

    picks.sort(key=lambda pick: (pick.score, pick.venue_id))
    return picks[:top_n]

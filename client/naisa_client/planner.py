"""Ranks venues for a group by combining search results with crowd status.

This module holds the client's own logic. It does not call the service, so it
can be unit tested without a network: the CLI fetches the data and passes it in.

Authors: Emily Wang, Claude Code, Vincent Lai, Gemini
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


@dataclass
class SquadPick:
    """A squad-oriented venue recommendation with fairness, reviews, and cost split."""

    venue_id: int
    name: str
    farthest_km: float
    average_km: float
    fairness_spread_km: float
    hourly_price: float
    per_player_cost: float
    is_indoor: bool | None
    has_lighting: bool | None
    crowd_level: str | None
    average_rating: float | None
    review_count: int
    score: float
    reason: str
    tradeoff: str | None = None


def average_distance(venue: dict[str, Any]) -> float:
    """Returns mean member travel distance in km."""
    distances = venue.get("memberDistancesKm") or []
    return sum(distances) / len(distances) if distances else 0.0


def fairness_spread(venue: dict[str, Any]) -> float:
    """Returns max-minus-min travel distance spread across group members."""
    distances = venue.get("memberDistancesKm") or []
    return max(distances) - min(distances) if len(distances) > 1 else 0.0


def average_rating(reviews: list[dict[str, Any]] | None) -> float | None:
    """Computes average 1-5 star rating from venue reviews, or None if unreviewed."""
    ratings = [float(item["rating"]) for item in (reviews or []) if item.get("rating") is not None]
    return sum(ratings) / len(ratings) if ratings else None


def cost_per_player(hourly_price: float, player_count: int, duration_hours: float = 1.0) -> float:
    """Splits venue rental cost evenly across players for the session duration."""
    if player_count <= 0 or duration_hours <= 0 or hourly_price <= 0:
        return 0.0
    return round(hourly_price * duration_hours / player_count, 2)


def summarize_alternative(
    alt: dict[str, Any],
    requested_date: str,
    requested_time: str,
    requested_max_km: float,
    requested_budget: float | None,
) -> str:
    """Describes which constraints were relaxed for an alternative venue suggestion."""
    changes: list[str] = []
    if alt.get("date") and alt.get("date") != requested_date:
        changes.append(f"date->{alt['date']}")
    alt_time = str(alt.get("time") or "")[:5]
    if alt_time and alt_time != requested_time[:5]:
        changes.append(f"time->{alt_time}")
    alt_dist = alt.get("maxDistance")
    if alt_dist is not None and float(alt_dist) > requested_max_km:
        changes.append(f"maxKm->{float(alt_dist):g}")
    alt_budget = alt.get("budget")
    if (
        alt_budget is not None
        and requested_budget is not None
        and float(alt_budget) > requested_budget
    ):
        changes.append(f"budget->${float(alt_budget):g}")
    return "Alt: " + ", ".join(changes) if changes else "Alternative match"


def _build_reason(
    farthest_km: float,
    spread_km: float,
    per_player_cost: float,
    crowd_level: str | None,
    avg_rating: float | None,
    review_count: int,
) -> str:
    parts = [f"max {farthest_km:.2f} km", f"spread {spread_km:.2f} km"]
    parts.append("free" if per_player_cost <= 0 else f"${per_player_cost:.2f}/player")
    if crowd_level:
        parts.append(crowd_level)
    if avg_rating is not None:
        parts.append(f"{avg_rating:.1f}★ ({review_count})")
    return ", ".join(parts)


def rank_for_squad(
    venues: list[dict[str, Any]],
    statuses: dict[int, dict[str, Any] | None],
    reviews_by_venue: dict[int, list[dict[str, Any]] | None],
    max_km: float,
    filters: Filters,
    player_count: int,
    duration_hours: float = 1.0,
    preference: str = "balanced",
    top_n: int = 5,
    tradeoffs: dict[int, str] | None = None,
) -> list[SquadPick]:
    """Ranks venues for a squad using fairness spread, crowd, cost split, and reviews.

    Scores stay on a 0-1 scale (lower is better): 88% comes from the user's
    distance/price/crowd preference weights (where distance blends 80% farthest
    member + 20% travel spread) and 12% rewards higher user review ratings
    (defaulting unreviewed venues to a neutral 3.0 rating).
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
    picks: list[SquadPick] = []
    for venue in candidates:
        venue_id = int(venue["venueId"])
        status = statuses.get(venue_id)
        reviews = reviews_by_venue.get(venue_id) or []
        farthest = farthest_distance(venue)
        avg_km = average_distance(venue)
        spread = fairness_spread(venue)
        price = float(venue.get("hourlyPrice") or 0)
        per_player = cost_per_player(price, max(player_count, 1), duration_hours)
        avg_rating = average_rating(reviews)

        effective_max_km = max(max_km, farthest, 0.0)
        dist_norm = (
            (0.8 * farthest + 0.2 * spread) / effective_max_km if effective_max_km > 0 else 0.0
        )
        price_norm = price / highest_price if highest_price > 0 else 0.0
        crowd_norm = crowd_score(status) / 4.0
        rating_penalty = (5.0 - (avg_rating if avg_rating is not None else 3.0)) / 4.0

        base_score = (
            distance_weight * dist_norm + price_weight * price_norm + crowd_weight * crowd_norm
        )
        score = 0.88 * base_score + 0.12 * rating_penalty

        crowd_label = status.get("crowdLevel") if status else None
        picks.append(
            SquadPick(
                venue_id=venue_id,
                name=venue.get("name", ""),
                farthest_km=farthest,
                average_km=avg_km,
                fairness_spread_km=spread,
                hourly_price=price,
                per_player_cost=per_player,
                is_indoor=venue.get("isIndoor"),
                has_lighting=venue.get("hasLighting"),
                crowd_level=crowd_label,
                average_rating=avg_rating,
                review_count=len(reviews),
                score=score,
                reason=_build_reason(
                    farthest, spread, per_player, crowd_label, avg_rating, len(reviews)
                ),
                tradeoff=(tradeoffs or {}).get(venue_id),
            )
        )

    picks.sort(key=lambda pick: (pick.score, pick.venue_id))
    return picks[:top_n]

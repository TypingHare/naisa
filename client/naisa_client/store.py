"""Local client-side storage for saved pickup squads, favorites, and scheduled games.

This module stores client-owned workflow state per profile under
~/.naisa-client/workspace_<profile>.json, completely independent of the NAISA
server or database.

Authors: Vincent Lai, Gemini
"""

from __future__ import annotations

import json
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any

from .config import _PROFILE_NAME, config_dir


@dataclass
class Player:
    """One player's label and default starting coordinates for squad outings."""

    name: str
    latitude: float
    longitude: float


@dataclass
class Squad:
    """A saved recurring group with roster locations and planning preferences."""

    name: str
    sport_id: int = 3
    max_km: float = 3.0
    budget: float = 100.0
    preference: str = "balanced"
    indoor_only: bool = False
    lit_only: bool = False
    max_crowd: str | None = None
    players: list[Player] = field(default_factory=list)


@dataclass
class FavoriteVenue:
    """A locally bookmarked venue with private user notes."""

    venue_id: int
    name: str
    notes: str = ""


@dataclass
class ScheduledGame:
    """A planned pickup outing with per-player cost split and invite text."""

    game_id: str
    squad_name: str
    venue_id: int
    venue_name: str
    sport_id: int
    date: str
    time: str
    duration_hours: float
    players: list[str]
    hourly_price: float
    per_player_cost: float
    notes: str = ""


@dataclass
class Workspace:
    """All client-owned squads, favorites, and scheduled games for one profile."""

    squads: list[Squad] = field(default_factory=list)
    favorites: list[FavoriteVenue] = field(default_factory=list)
    games: list[ScheduledGame] = field(default_factory=list)


def workspace_path(profile_name: str) -> Path:
    """Returns the local workspace file path for a profile name."""
    if not _PROFILE_NAME.match(profile_name):
        raise ValueError("Profile names may only use letters, digits, '-' and '_'.")
    return config_dir() / f"workspace_{profile_name}.json"


def default_workspace() -> Workspace:
    """Builds a starter workspace with a sample NYC basketball squad."""
    starter = Squad(
        name="Columbia Hoops",
        sport_id=3,
        max_km=5.0,
        budget=100.0,
        preference="balanced",
        players=[
            Player("Morningside", 40.8075, -73.9626),
            Player("Bronx", 40.8400, -73.9000),
        ],
    )
    return Workspace(squads=[starter])


def _decode_squad(raw: dict[str, Any]) -> Squad:
    players = [
        Player(
            name=str(item.get("name", "Player")),
            latitude=float(item["latitude"]),
            longitude=float(item["longitude"]),
        )
        for item in raw.get("players", [])
    ]
    return Squad(
        name=str(raw.get("name", "Squad")),
        sport_id=int(raw.get("sport_id", 3)),
        max_km=float(raw.get("max_km", 3.0)),
        budget=float(raw.get("budget", 100.0)),
        preference=str(raw.get("preference", "balanced")),
        indoor_only=bool(raw.get("indoor_only", False)),
        lit_only=bool(raw.get("lit_only", False)),
        max_crowd=raw.get("max_crowd"),
        players=players,
    )


def load_workspace(profile_name: str) -> Workspace:
    """Loads saved client workspace data, or returns a starter workspace."""
    path = workspace_path(profile_name)
    if not path.exists():
        return default_workspace()
    raw = json.loads(path.read_text(encoding="utf-8"))
    squads = [_decode_squad(item) for item in raw.get("squads", [])]
    favorites = [
        FavoriteVenue(
            venue_id=int(item["venue_id"]),
            name=str(item.get("name", "")),
            notes=str(item.get("notes", "")),
        )
        for item in raw.get("favorites", [])
    ]
    games = [
        ScheduledGame(
            game_id=str(item["game_id"]),
            squad_name=str(item.get("squad_name", "")),
            venue_id=int(item["venue_id"]),
            venue_name=str(item.get("venue_name", "")),
            sport_id=int(item.get("sport_id", 3)),
            date=str(item.get("date", "")),
            time=str(item.get("time", "")),
            duration_hours=float(item.get("duration_hours", 1.0)),
            players=[str(p) for p in item.get("players", [])],
            hourly_price=float(item.get("hourly_price", 0.0)),
            per_player_cost=float(item.get("per_player_cost", 0.0)),
            notes=str(item.get("notes", "")),
        )
        for item in raw.get("games", [])
    ]
    return Workspace(squads=squads, favorites=favorites, games=games)


def save_workspace(profile_name: str, workspace: Workspace) -> Path:
    """Persists client workspace state atomically for the current user."""
    path = workspace_path(profile_name)
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "squads": [asdict(squad) for squad in workspace.squads],
        "favorites": [asdict(fav) for fav in workspace.favorites],
        "games": [asdict(game) for game in workspace.games],
    }
    path.write_text(json.dumps(payload, indent=2), encoding="utf-8")
    try:
        path.chmod(0o600)
    except OSError:
        pass
    return path


def squad_centroid(squad: Squad) -> tuple[float, float]:
    """Computes the geographic midpoint (average lat, lon) of a squad's roster."""
    if not squad.players:
        raise ValueError("Squad must contain at least one player.")
    lat = sum(player.latitude for player in squad.players) / len(squad.players)
    lon = sum(player.longitude for player in squad.players) / len(squad.players)
    return (round(lat, 6), round(lon, 6))


def format_invite(game: ScheduledGame) -> str:
    """Formats a shareable pickup game invite with cost-split details."""
    total_cost = round(game.hourly_price * game.duration_hours, 2)
    roster = ", ".join(game.players) if game.players else "TBD"
    lines = [
        f"Pickup Game: {game.squad_name}",
        f"Venue: {game.venue_name} (ID {game.venue_id}, Sport {game.sport_id})",
        f"When: {game.date} at {game.time} ({game.duration_hours:g}h)",
        f"Players ({len(game.players)}): {roster}",
        (
            f"Cost Split: Free"
            if total_cost <= 0
            else f"Cost Split: ${total_cost:.2f} total (${game.per_player_cost:.2f}/player)"
        ),
    ]
    if game.notes.strip():
        lines.append(f"Notes: {game.notes.strip()}")
    return "\n".join(lines)

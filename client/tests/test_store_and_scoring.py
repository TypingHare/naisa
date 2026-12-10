"""Unit tests for client-side squad storage, fairness/review scoring, and new API calls.

Authors: Vincent Lai, Gemini
"""

from __future__ import annotations

import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import MagicMock, patch

from naisa_client.api import NaisaApi
from naisa_client.cli import build_parser
from naisa_client.planner import (
    Filters,
    average_distance,
    average_rating,
    cost_per_player,
    fairness_spread,
    rank_for_squad,
    summarize_alternative,
)
from naisa_client.store import (
    FavoriteVenue,
    Player,
    ScheduledGame,
    Squad,
    Workspace,
    default_workspace,
    format_invite,
    load_workspace,
    save_workspace,
    squad_centroid,
)


class StoreTest(unittest.TestCase):
    def test_workspace_persists_per_profile_independently(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            with patch.dict(os.environ, {"NAISA_CLIENT_HOME": tmp}):
                starter = load_workspace("laptop-a")
                self.assertEqual(starter.squads[0].name, "Columbia Hoops")

                custom = Workspace(
                    squads=[
                        Squad(
                            name="Night Owls",
                            sport_id=3,
                            max_km=4.0,
                            budget=60.0,
                            players=[
                                Player("Alice", 40.80, -73.96),
                                Player("Bob", 40.84, -73.92),
                            ],
                        )
                    ],
                    favorites=[FavoriteVenue(venue_id=18, name="Foster Park", notes="Bring net")],
                    games=[
                        ScheduledGame(
                            game_id="abc123",
                            squad_name="Night Owls",
                            venue_id=18,
                            venue_name="Foster Park",
                            sport_id=3,
                            date="2026-12-10",
                            time="18:00",
                            duration_hours=1.5,
                            players=["Alice", "Bob"],
                            hourly_price=40.0,
                            per_player_cost=30.0,
                            notes="Meet by north gate",
                        )
                    ],
                )
                saved_path = save_workspace("laptop-a", custom)
                self.assertTrue(Path(saved_path).exists())

                loaded_a = load_workspace("laptop-a")
                loaded_b = load_workspace("laptop-b")
                self.assertEqual(loaded_a.squads[0].name, "Night Owls")
                self.assertEqual(loaded_a.favorites[0].notes, "Bring net")
                self.assertEqual(loaded_a.games[0].per_player_cost, 30.0)
                self.assertEqual(loaded_b.squads[0].name, default_workspace().squads[0].name)

    def test_squad_centroid_and_format_invite(self) -> None:
        squad = Squad(
            name="Weekend Run",
            players=[Player("A", 40.80, -73.96), Player("B", 40.84, -73.92)],
        )
        self.assertEqual(squad_centroid(squad), (40.82, -73.94))
        with self.assertRaises(ValueError):
            squad_centroid(Squad(name="Empty", players=[]))

        invite = format_invite(
            ScheduledGame(
                game_id="g1",
                squad_name="Weekend Run",
                venue_id=7,
                venue_name="Claremont Park",
                sport_id=3,
                date="2026-12-10",
                time="18:00",
                duration_hours=2.0,
                players=["A", "B"],
                hourly_price=30.0,
                per_player_cost=30.0,
                notes="Court 2",
            )
        )
        self.assertIn("Claremont Park (ID 7, Sport 3)", invite)
        self.assertIn("$60.00 total ($30.00/player)", invite)
        self.assertIn("Court 2", invite)


class SquadScoringTest(unittest.TestCase):
    def test_metrics_and_alternative_summary(self) -> None:
        venue = {"venueId": 1, "name": "A", "memberDistancesKm": [1.0, 4.0], "hourlyPrice": 30.0}
        self.assertEqual(average_distance(venue), 2.5)
        self.assertEqual(fairness_spread(venue), 3.0)
        self.assertEqual(fairness_spread({"memberDistancesKm": [1.5]}), 0.0)
        self.assertEqual(cost_per_player(30.0, 3, 1.5), 15.0)
        self.assertEqual(cost_per_player(0.0, 3, 1.5), 0.0)
        self.assertIsNone(average_rating([]))
        self.assertEqual(average_rating([{"rating": 5}, {"rating": 3}]), 4.0)

        summary = summarize_alternative(
            {"date": "2026-12-11", "time": "19:30:00", "maxDistance": 5.0, "budget": 40.0},
            requested_date="2026-12-10",
            requested_time="18:00",
            requested_max_km=3.0,
            requested_budget=25.0,
        )
        self.assertEqual(summary, "Alt: date->2026-12-11, time->19:30, maxKm->5, budget->$40")

    def test_rank_for_squad_uses_fairness_spread_and_reviews(self) -> None:
        # Venue 1 and Venue 2 share price, max distance, and crowd, but Venue 1 has
        # smaller travel spread and strong 5-star reviews.
        venues = [
            {
                "venueId": 1,
                "name": "Fair & Reviewed",
                "memberDistancesKm": [2.0, 2.0],
                "hourlyPrice": 20.0,
                "isIndoor": True,
                "hasLighting": True,
            },
            {
                "venueId": 2,
                "name": "Lopsided & Unrated",
                "memberDistancesKm": [0.2, 2.0],
                "hourlyPrice": 20.0,
                "isIndoor": True,
                "hasLighting": True,
            },
        ]
        statuses = {
            1: {"crowdLevel": "LIGHT", "crowdLevelScore": 1.0},
            2: {"crowdLevel": "LIGHT", "crowdLevelScore": 1.0},
        }
        reviews = {1: [{"rating": 5}, {"rating": 5}], 2: []}

        picks = rank_for_squad(
            venues=venues,
            statuses=statuses,
            reviews_by_venue=reviews,
            max_km=2.0,
            filters=Filters(),
            player_count=2,
            duration_hours=1.5,
            preference="balanced",
            tradeoffs={2: "Alt: time->19:00"},
        )
        self.assertEqual([pick.venue_id for pick in picks], [1, 2])
        self.assertEqual(picks[0].per_player_cost, 15.0)
        self.assertEqual(picks[0].fairness_spread_km, 0.0)
        self.assertEqual(picks[0].average_rating, 5.0)
        self.assertEqual(picks[1].tradeoff, "Alt: time->19:00")
        self.assertIn("5.0", picks[0].reason)


class ApiAdditionsTest(unittest.TestCase):
    def test_search_alternatives_and_get_reviews_request_shape(self) -> None:
        api = NaisaApi("https://example.test", api_key="secret-key")
        mock_response = MagicMock()
        mock_response.status_code = 200
        mock_response.content = b'{"message": "ok", "data": []}'
        mock_response.json.return_value = {"message": "ok", "data": []}

        with patch.object(api._session, "request", return_value=mock_response) as req:
            api.search_alternatives(
                [(40.81, -73.96), (40.83, -73.92)],
                sport_id=3,
                date="2026-12-10",
                time="18:00",
                max_distance_km=3.0,
                allowed_changes=["TIME", "MAX_DISTANCE"],
                budget=50.0,
            )
            _, kwargs = req.call_args
            self.assertEqual(kwargs["params"]["allowedChanges"], "TIME,MAX_DISTANCE")
            self.assertEqual(kwargs["params"]["coordinates[1].latitude"], 40.83)

            api.get_reviews(18)
            args, _ = req.call_args
            self.assertEqual(args[0], "GET")
            self.assertEqual(args[1], "https://example.test/v1/venues/18/reviews")

    def test_create_venue_payload_and_cli_flags_for_optional_sport_offering(self) -> None:
        api = NaisaApi("https://example.test", api_key="secret-key")
        mock_response = MagicMock()
        mock_response.status_code = 201
        mock_response.content = b'{"message": "ok", "data": {"id": 42}}'
        mock_response.json.return_value = {"message": "ok", "data": {"id": 42}}

        with patch.object(api._session, "request", return_value=mock_response) as req:
            api.create_venue(
                "Basic Court", "116th St", 40.8075, -73.9626, "America/New_York"
            )
            _, kwargs = req.call_args
            self.assertEqual(
                kwargs["json"],
                {
                    "name": "Basic Court",
                    "address": "116th St",
                    "latitude": 40.8075,
                    "longitude": -73.9626,
                    "timezone": "America/New_York",
                },
            )

            api.create_venue(
                "Hoops Court",
                "116th St",
                40.8075,
                -73.9626,
                "America/New_York",
                sport_id=3,
                hourly_price=25.0,
                is_indoor=False,
                has_lighting=True,
            )
            _, kwargs = req.call_args
            self.assertEqual(
                kwargs["json"],
                {
                    "name": "Hoops Court",
                    "address": "116th St",
                    "latitude": 40.8075,
                    "longitude": -73.9626,
                    "timezone": "America/New_York",
                    "sportId": 3,
                    "hourlyPrice": 25.0,
                    "isIndoor": False,
                    "hasLighting": True,
                },
            )

        parser = build_parser()
        bare = parser.parse_args(
            ["add-venue", "--name", "Basic", "--address", "116th", "--at", "40.8,-73.9"]
        )
        self.assertIsNone(bare.sport)
        self.assertIsNone(bare.price)
        self.assertIsNone(bare.is_indoor)
        self.assertIsNone(bare.has_lighting)

        full = parser.parse_args(
            [
                "add-venue",
                "--name",
                "Hoops",
                "--address",
                "116th",
                "--at",
                "40.8,-73.9",
                "--sport",
                "3",
                "--price",
                "25",
                "--outdoor",
                "--lit",
            ]
        )
        self.assertEqual(full.sport, 3)
        self.assertEqual(full.price, 25.0)
        self.assertFalse(full.is_indoor)
        self.assertTrue(full.has_lighting)


if __name__ == "__main__":  # pragma: no cover
    unittest.main()

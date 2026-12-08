"""End-to-end tests: the Venue Finder client against a running NAISA service.

Run against a disposable test service with key issuance enabled:
    NAISA_BASE_URL=http://127.0.0.1:8080 python -m pytest tests -v

Every run creates its own venue, so the tests do not depend on seed data,
except the optional search/compare test, which needs NAISA_E2E_SPORT_ID,
NAISA_E2E_LAT, and NAISA_E2E_LON for a location with seeded venues.

Authors: Emily Wang, Claude Code
"""

from __future__ import annotations

import datetime
import json
import os
import uuid

import pytest

from naisa_client.api import ApiError, NaisaApi
from naisa_client.cli import main

BASE_URL = os.environ.get("NAISA_BASE_URL")
pytestmark = pytest.mark.skipif(not BASE_URL, reason="set NAISA_BASE_URL to run E2E tests")


@pytest.fixture
def instance_a() -> NaisaApi:
    """First client instance, with its own API key."""
    api = NaisaApi(BASE_URL)
    api.api_key = api.register()["apiKey"]
    return api


@pytest.fixture
def instance_b() -> NaisaApi:
    """Second client instance, with a different API key."""
    api = NaisaApi(BASE_URL)
    api.api_key = api.register()["apiKey"]
    return api


@pytest.fixture
def venue_id(instance_a: NaisaApi) -> int:
    """A fresh venue, so earlier runs' reports and reviews do not interfere."""
    created = instance_a.create_venue(
        name=f"E2E Court {uuid.uuid4().hex[:8]}",
        address="116th St & Broadway, New York, NY",
        latitude=40.8075,
        longitude=-73.9626,
        timezone="America/New_York",
    )
    return created["id"]


def test_service_is_reachable() -> None:
    NaisaApi(BASE_URL).health()


def test_each_instance_gets_its_own_api_key() -> None:
    api = NaisaApi(BASE_URL)
    first, second = api.register(), api.register()
    assert first["id"] != second["id"]
    assert first["apiKey"] != second["apiKey"]


def test_created_venue_can_be_shown(instance_a: NaisaApi, venue_id: int) -> None:
    venue = instance_a.get_venue(venue_id)
    assert venue["venueId"] == venue_id
    assert venue["name"].startswith("E2E Court")
    assert venue["sports"] == []


def test_crowd_reports_from_two_instances_are_kept_apart(
    instance_a: NaisaApi, instance_b: NaisaApi, venue_id: int
) -> None:
    # Same end-user name in both instances: the service must still see two reporters.
    # Levels are chosen so the average is a whole number; reports a minute
    # apart get slightly different weights, which must not flip the rounding.
    instance_a.report_crowd(venue_id, "alice", "LIGHT")
    instance_b.report_crowd(venue_id, "alice", "BUSY")
    status = instance_a.get_crowd_status(venue_id)
    assert status["reportCount"] == 2
    assert status["crowdLevel"] == "MODERATE"  # (1 + 3) / 2 = 2

    # A newer report from the same reporter replaces that reporter's older one.
    instance_a.report_crowd(venue_id, "alice", "BUSY")
    status = instance_b.get_crowd_status(venue_id)
    assert status["reportCount"] == 2
    assert status["crowdLevel"] == "BUSY"  # (3 + 3) / 2 = 3


def test_reviews_are_tracked_per_instance(
    instance_a: NaisaApi, instance_b: NaisaApi, venue_id: int
) -> None:
    first = instance_a.rate_venue(venue_id, "alice", 5, "Great court.")
    updated = instance_a.rate_venue(venue_id, "alice", 4, "Still good.")
    other_instance = instance_b.rate_venue(venue_id, "alice", 3, "Okay.")
    assert updated["id"] == first["id"]
    assert other_instance["id"] != first["id"]


@pytest.mark.parametrize(
    ("call", "status", "error_code"),
    [
        (lambda api, vid: api.get_venue(999_999_999), 404, "venue.not_found"),
        (lambda api, vid: api.report_crowd(vid, "alice", "LOUD"), 400, "request.validation_failed"),
        (lambda api, vid: api.report_crowd(vid, "", "BUSY"), 400, "request.validation_failed"),
        (lambda api, vid: api.rate_venue(vid, "alice", 6, "Too high"), 400, "request.validation_failed"),
        (lambda api, vid: api.rate_venue(vid, "alice", 0, "Too low"), 400, "request.validation_failed"),
    ],
)
def test_invalid_inputs_are_rejected(
    instance_a: NaisaApi, venue_id: int, call, status: int, error_code: str
) -> None:
    with pytest.raises(ApiError) as caught:
        call(instance_a, venue_id)
    assert caught.value.status == status
    assert caught.value.error_code == error_code


def test_unknown_api_key_is_rejected() -> None:
    with pytest.raises(ApiError) as caught:
        NaisaApi(BASE_URL, api_key=str(uuid.uuid4())).get_venue(1)
    assert caught.value.status == 401


@pytest.mark.skipif(
    not all(os.environ.get(name) for name in ("NAISA_E2E_SPORT_ID", "NAISA_E2E_LAT", "NAISA_E2E_LON")),
    reason="set NAISA_E2E_SPORT_ID, NAISA_E2E_LAT and NAISA_E2E_LON for seeded data",
)
def test_search_then_compare(instance_a: NaisaApi) -> None:
    sport_id = int(os.environ["NAISA_E2E_SPORT_ID"])
    point = (float(os.environ["NAISA_E2E_LAT"]), float(os.environ["NAISA_E2E_LON"]))

    # Seeded venues open on different days, so look across the next week.
    found: list[int] = []
    for days_ahead in range(1, 8):
        day = (datetime.date.today() + datetime.timedelta(days=days_ahead)).isoformat()
        for venue in instance_a.search_venues([point], sport_id, day, "12:00", 50, budget=1000):
            if venue["venueId"] not in found:
                found.append(venue["venueId"])
    assert found, "expected seeded venues near this point in the next week"

    if len(found) >= 2:
        ids = found[:2]
        result = instance_a.compare_venues(ids, sport_id, *point)
        assert result["nearestVenueIds"][0] in ids

def test_cli_registers_once_and_reports(
    venue_id: int, tmp_path, monkeypatch, capsys
) -> None:
    monkeypatch.setenv("NAISA_CLIENT_HOME", str(tmp_path))
    common = ["--base-url", BASE_URL, "--profile", "cli-test", "--user", "bob"]

    assert main([*common, "report", str(venue_id), "busy"]) == 0
    saved = json.loads((tmp_path / "cli-test.json").read_text())
    assert saved["api_key"]

    assert main([*common, "crowd", str(venue_id)]) == 0
    output = capsys.readouterr().out
    assert "Registered instance 'cli-test'" in output
    assert f"Venue {venue_id}: BUSY" in output

    # The second command reused the saved key instead of registering again.
    assert json.loads((tmp_path / "cli-test.json").read_text()) == saved

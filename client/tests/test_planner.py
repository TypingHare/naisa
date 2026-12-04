"""Unit tests for the client's ranking logic. No service is needed.

Authors: Emily Wang, Claude Code
"""

from naisa_client.planner import Filters, crowd_score, farthest_distance, rank_venues


def venue(venue_id, distances, price, indoor=True, lights=True):
    return {
        "venueId": venue_id,
        "name": f"Venue {venue_id}",
        "memberDistancesKm": distances,
        "hourlyPrice": price,
        "isIndoor": indoor,
        "hasLighting": lights,
    }


def status(level, score):
    return {"crowdLevel": level, "crowdLevelScore": score}


def test_farthest_distance_uses_the_farthest_member():
    assert farthest_distance(venue(1, [0.5, 2.5, 1.0], 10)) == 2.5


def test_unknown_crowd_counts_as_moderate():
    assert crowd_score(None) == 2.0
    assert crowd_score({"crowdLevel": None, "crowdLevelScore": None}) == 2.0
    assert crowd_score(status("BUSY", 3.0)) == 3.0


def test_ranks_by_combined_score():
    venues = [venue(1, [1.0], 30), venue(2, [3.0], 10), venue(3, [1.0], 10)]
    statuses = {1: status("EMPTY", 0.0), 2: status("EMPTY", 0.0), 3: status("EMPTY", 0.0)}

    picks = rank_venues(venues, statuses, max_km=3, filters=Filters())

    # Venue 3 is as close as venue 1 and as cheap as venue 2.
    assert [pick.venue_id for pick in picks] == [3, 1, 2]


def test_preference_changes_the_order():
    venues = [venue(1, [0.5], 50), venue(2, [2.5], 5)]
    statuses = {1: None, 2: None}

    close = rank_venues(venues, statuses, max_km=3, filters=Filters(), preference="close")
    cheap = rank_venues(venues, statuses, max_km=3, filters=Filters(), preference="cheap")

    assert close[0].venue_id == 1
    assert cheap[0].venue_id == 2


def test_quiet_preference_avoids_crowds():
    venues = [venue(1, [1.0], 10), venue(2, [1.0], 10)]
    statuses = {1: status("PACKED", 4.0), 2: status("LIGHT", 1.0)}

    picks = rank_venues(venues, statuses, max_km=3, filters=Filters(), preference="quiet")

    assert picks[0].venue_id == 2


def test_filters_indoor_lights_and_crowd():
    venues = [
        venue(1, [1.0], 10, indoor=False),
        venue(2, [1.0], 10, lights=False),
        venue(3, [1.0], 10),
        venue(4, [1.0], 10, lights=None),
    ]
    statuses = {1: None, 2: None, 3: status("PACKED", 4.0), 4: status("LIGHT", 1.0)}
    filters = Filters(indoor_only=True, lit_only=True, max_crowd="MODERATE")

    picks = rank_venues(venues, statuses, max_km=3, filters=filters)

    # 1 is outdoor, 2 has no lights, 3 is too crowded; 4 has unknown lights and is kept.
    assert [pick.venue_id for pick in picks] == [4]


def test_returns_empty_when_nothing_passes():
    picks = rank_venues([venue(1, [1.0], 10, indoor=False)], {1: None}, 3, Filters(indoor_only=True))
    assert picks == []


def test_limits_results_and_breaks_ties_by_id():
    venues = [venue(venue_id, [1.0], 10) for venue_id in (5, 2, 9, 1)]
    statuses = {venue_id: None for venue_id in (5, 2, 9, 1)}

    picks = rank_venues(venues, statuses, max_km=3, filters=Filters(), top_n=2)

    assert [pick.venue_id for pick in picks] == [1, 2]


def test_free_venues_and_zero_distance_do_not_divide_by_zero():
    picks = rank_venues([venue(1, [0.0], 0)], {1: None}, max_km=0, filters=Filters())
    assert picks[0].score == 0.3 * 2.0 / 4

"""Command-line interface for Venue Finder, an independent NAISA client.

Workflow: plan (search + crowd + ranking) or search -> show -> compare
-> check the crowd -> report the crowd on arrival -> leave a review.

Authors: Emily Wang, Claude Code, Andrew Hsu, Codex, Vincent Lai, Gemini
"""

from __future__ import annotations

import argparse
import getpass
import os
import sys
from typing import Any

from .api import ApiError, NaisaApi
from .config import Profile, load_profile, save_profile
from .planner import CROWD_LEVELS, PREFERENCES, Filters, rank_venues

# The team's Cloud Run deployment. Override with --base-url or $NAISA_BASE_URL.
DEFAULT_BASE_URL = "https://naisa-api-573131169487.us-east4.run.app"
# The service treats a missing budget as 0 (free venues only), so always send one.
DEFAULT_BUDGET = 1000.0
# Each candidate needs one crowd-status call, so only the nearest ones are checked.
MAX_CROWD_LOOKUPS = 15


# ----- Argument parsing -----


def parse_point(text: str) -> tuple[float, float]:
    """Parses "LAT,LON" into a (latitude, longitude) pair."""
    try:
        latitude, longitude = (float(part) for part in text.split(","))
    except ValueError as error:
        raise argparse.ArgumentTypeError(
            f"expected LAT,LON (for example 40.81,-73.96), got {text!r}"
        ) from error
    return latitude, longitude


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="naisa-client",
        description="Find, compare, and report on sports venues using a NAISA service.",
    )
    parser.add_argument(
        "--base-url",
        default=os.environ.get("NAISA_BASE_URL", DEFAULT_BASE_URL),
        help="service URL (default: $NAISA_BASE_URL or %(default)s)",
    )
    parser.add_argument(
        "--profile",
        default=os.environ.get("NAISA_CLIENT_PROFILE", "default"),
        help="client instance name; each profile has its own API key",
    )
    parser.add_argument(
        "--user",
        default=os.environ.get("NAISA_CLIENT_USER") or getpass.getuser(),
        help="end user inside this client instance (sent as externalUserId)",
    )
    commands = parser.add_subparsers(dest="command", required=True)

    register = commands.add_parser("register", help="get an API key for this instance")
    key_source = register.add_mutually_exclusive_group()
    key_source.add_argument("--force", action="store_true", help="request a new key")
    key_source.add_argument(
        "--existing-key", action="store_true", help="prompt for an existing API key"
    )

    commands.add_parser("whoami", help="show this instance's profile")
    commands.add_parser("health", help="check that the service is reachable")
    commands.add_parser("gui", help="launch the Pickup Squad Organizer desktop GUI")

    search = commands.add_parser("search", help="find venues for a group")
    search.add_argument(
        "--at", type=parse_point, action="append", required=True,
        metavar="LAT,LON", help="a member's location; repeat once per member",
    )
    search.add_argument("--sport", type=int, required=True, help="sport ID")
    search.add_argument("--date", required=True, help="YYYY-MM-DD")
    search.add_argument("--time", required=True, help="HH:mm")
    search.add_argument("--max-km", type=float, required=True, help="max distance per member")
    search.add_argument("--budget", type=float, default=DEFAULT_BUDGET,
                        help="max hourly price in dollars (default: %(default)s)")

    plan = commands.add_parser(
        "plan", help="recommend the best venues for a group (search + crowd + ranking)"
    )
    plan.add_argument(
        "--at", type=parse_point, action="append", required=True,
        metavar="LAT,LON", help="a member's location; repeat once per member",
    )
    plan.add_argument("--sport", type=int, required=True, help="sport ID")
    plan.add_argument("--date", required=True, help="YYYY-MM-DD")
    plan.add_argument("--time", required=True, help="HH:mm")
    plan.add_argument("--max-km", type=float, required=True, help="max distance per member")
    plan.add_argument("--budget", type=float, default=DEFAULT_BUDGET,
                      help="max hourly price in dollars (default: %(default)s)")
    plan.add_argument("--indoor", action="store_true", help="only indoor venues")
    plan.add_argument("--lit", action="store_true", help="skip venues known to have no lights")
    plan.add_argument("--max-crowd", type=str.upper, choices=CROWD_LEVELS,
                      help="skip venues that are more crowded than this")
    plan.add_argument("--prefer", choices=sorted(PREFERENCES), default="balanced",
                      help="what matters most when ranking (default: %(default)s)")
    plan.add_argument("--top", type=int, default=3, help="how many venues to show")

    show = commands.add_parser("show", help="show venue details")
    show.add_argument("venue_id", type=int)

    compare = commands.add_parser("compare", help="compare 2-5 venues")
    compare.add_argument("venue_ids", type=int, nargs="+")
    compare.add_argument("--sport", type=int, required=True, help="sport ID")
    compare.add_argument("--at", type=parse_point, required=True, metavar="LAT,LON")

    crowd = commands.add_parser("crowd", help="show the current crowd level")
    crowd.add_argument("venue_id", type=int)
    crowd.add_argument("--sport", type=int, help="sport ID (omit for whole venue)")

    report = commands.add_parser("report", help="report how crowded a venue is")
    report.add_argument("venue_id", type=int)
    report.add_argument("level", type=str.upper, choices=CROWD_LEVELS)
    report.add_argument("--sport", type=int, help="sport ID (omit for whole venue)")

    review = commands.add_parser("review", help="rate a venue from 1 to 5")
    review.add_argument("venue_id", type=int)
    review.add_argument("rating", type=int)
    review.add_argument("comment")
    review.add_argument("--sport", type=int, help="sport ID (omit for whole venue)")

    add = commands.add_parser("add-venue", help="submit a new venue")
    add.add_argument("--name", required=True)
    add.add_argument("--address", required=True)
    add.add_argument("--at", type=parse_point, required=True, metavar="LAT,LON")
    add.add_argument("--timezone", default="America/New_York")
    add.add_argument("--sport", type=int, help="optional sport ID for an initial offering")
    add.add_argument("--price", type=float, help="hourly price in dollars (required with --sport)")
    indoor_group = add.add_mutually_exclusive_group()
    indoor_group.add_argument(
        "--indoor", dest="is_indoor", action="store_true", default=None,
        help="mark the initial sport offering as indoor (required with --sport unless --outdoor)",
    )
    indoor_group.add_argument(
        "--outdoor", dest="is_indoor", action="store_false",
        help="mark the initial sport offering as outdoor",
    )
    lit_group = add.add_mutually_exclusive_group()
    lit_group.add_argument(
        "--lit", dest="has_lighting", action="store_true", default=None,
        help="mark the initial sport offering as having lighting",
    )
    lit_group.add_argument(
        "--no-lit", dest="has_lighting", action="store_false",
        help="mark the initial sport offering as having no lighting",
    )

    return parser


# ----- Registration -----


def ensure_registered(profile: Profile, api: NaisaApi, force: bool = False) -> bool:
    """Sets the API key and returns whether the service issued a new one."""
    if profile.api_key and not force:
        api.api_key = profile.api_key
        return False
    try:
        client = api.register()
    except ApiError as error:
        if error.status == 404:
            raise ApiError(
                error.status, error.error_code,
                "Key registration is unavailable. Run 'register --existing-key' with your API key.",
            ) from error
        raise
    profile.client_id = client.get("id")
    profile.api_key = client.get("apiKey")
    path = save_profile(profile)
    api.api_key = profile.api_key
    print(f"Registered instance '{profile.name}' as client {profile.client_id} (saved to {path}).")
    return True


# ----- Output -----


def fmt(value: Any) -> str:
    if value is None:
        return "unknown"
    if isinstance(value, bool):
        return "yes" if value else "no"
    if isinstance(value, float):
        return f"{value:.2f}"
    return str(value)


def print_table(rows: list[dict[str, Any]], columns: list[tuple[str, str]]) -> None:
    """Prints rows as a plain-text table. columns = [(key, header), ...]."""
    cells = [[header for _, header in columns]]
    cells += [[fmt(row.get(key)) for key, _ in columns] for row in rows]
    widths = [max(len(line[i]) for line in cells) for i in range(len(columns))]
    for line in cells:
        print("  ".join(cell.ljust(width) for cell, width in zip(line, widths)).rstrip())


def first(values: list[Any] | None) -> str:
    return fmt(values[0]) if values else "unknown"


# ----- Commands -----


def run_plan(args: argparse.Namespace, api: NaisaApi) -> None:
    """Searches, looks up the crowd at the nearest candidates, then ranks them."""
    venues = api.search_venues(
        args.at, args.sport, args.date, args.time, args.max_km, args.budget
    )
    if not venues:
        print("No venues are within reach of every member at that time and budget.")
        return

    # Check the crowd at the nearest candidates only, to keep the number of calls small.
    venues.sort(key=lambda venue: max(venue.get("memberDistancesKm") or [0]))
    venues = venues[:MAX_CROWD_LOOKUPS]
    statuses = {}
    for venue in venues:
        try:
            statuses[venue["venueId"]] = api.get_crowd_status(venue["venueId"], args.sport)
        except ApiError:
            statuses[venue["venueId"]] = None  # rank it with an unknown crowd level

    filters = Filters(indoor_only=args.indoor, lit_only=args.lit, max_crowd=args.max_crowd)
    picks = rank_venues(venues, statuses, args.max_km, filters, args.prefer, args.top)
    if not picks:
        print(f"{len(venues)} venues found, but none match your filters.")
        return

    print(f"Top {len(picks)} of {len(venues)} venues for {len(args.at)} players "
          f"(preferring {args.prefer}):")
    rows = [
        {
            "rank": rank, "id": pick.venue_id, "name": pick.name,
            "farthest": pick.farthest_km, "price": pick.hourly_price,
            "indoor": pick.is_indoor, "lights": pick.has_lighting,
            "crowd": pick.crowd_level, "score": pick.score,
        }
        for rank, pick in enumerate(picks, start=1)
    ]
    print_table(rows, [
        ("rank", "#"), ("id", "ID"), ("name", "NAME"), ("farthest", "FARTHEST KM"),
        ("price", "$/HOUR"), ("indoor", "INDOOR"), ("lights", "LIGHTS"),
        ("crowd", "CROWD"), ("score", "SCORE"),
    ])
    print("\nLower score is better. Unknown crowd levels count as MODERATE.")


def run_command(args: argparse.Namespace, profile: Profile, api: NaisaApi) -> None:
    command = args.command

    if command == "health":
        api.health()
        print(f"Service at {api.base_url} is up.")
        return

    if command == "gui":
        from .gui import launch_gui

        launch_gui(api.base_url, profile.name, args.user)
        return

    if command == "register":
        if args.existing_key:
            key = getpass.getpass("Existing API key: ").strip()
            if not key:
                raise ValueError("Enter an API key.")
            profile.api_key = key
            profile.client_id = None
            path = save_profile(profile)
            print(f"Saved the API key for instance '{profile.name}' to {path}.")
            return
        if not ensure_registered(profile, api, force=args.force):
            if profile.client_id is None:
                print(f"Instance '{profile.name}' already has an API key.")
            else:
                print(f"Instance '{profile.name}' is already client {profile.client_id}.")
        return

    if command == "whoami":
        key = profile.api_key
        masked = f"{key[:8]}..." if key else "not registered"
        print(f"profile:  {profile.name}\nservice:  {profile.base_url}")
        print(f"client:   {fmt(profile.client_id)}\napi key:  {masked}\nuser:     {args.user}")
        return

    ensure_registered(profile, api)

    if command == "search":
        venues = api.search_venues(
            args.at, args.sport, args.date, args.time, args.max_km, args.budget
        )
        if not venues:
            print("No venues match the search parameters.")
            return
        for venue in venues:
            venue["maxDistanceKm"] = max(venue.get("memberDistancesKm") or [0])
        print_table(venues, [
            ("venueId", "ID"), ("name", "NAME"), ("maxDistanceKm", "FARTHEST KM"),
            ("hourlyPrice", "$/HOUR"), ("isIndoor", "INDOOR"), ("hasLighting", "LIGHTS"),
        ])

    elif command == "show":
        venue = api.get_venue(args.venue_id)
        print(f"{venue['name']} (ID {venue['venueId']})")
        print(f"{venue['address']}  [{venue['latitude']}, {venue['longitude']}]  {venue['timezone']}")
        print("\nSports:")
        print_table(venue.get("sports") or [], [
            ("sportId", "ID"), ("name", "SPORT"), ("hourlyPrice", "$/HOUR"),
            ("isIndoor", "INDOOR"), ("hasLighting", "LIGHTS"),
        ])
        print("\nOpening hours:")
        print_table(venue.get("openingIntervals") or [], [
            ("dayOfWeek", "DAY"), ("opensAt", "OPENS"), ("closesAt", "CLOSES"),
        ])

    elif command == "plan":
        run_plan(args, api)

    elif command == "compare":
        latitude, longitude = args.at
        result = api.compare_venues(args.venue_ids, args.sport, latitude, longitude)
        print_table(result.get("venueComparisonResponses") or [], [
            ("venueId", "ID"), ("name", "NAME"), ("distanceKm", "KM"),
            ("hourlyPrice", "$/HOUR"), ("isIndoor", "INDOOR"),
            ("openNow", "OPEN NOW"), ("crowdLevel", "CROWD"),
        ])
        print(f"\nNearest: {first(result.get('nearestVenueIds'))}   "
              f"Cheapest: {first(result.get('cheapestVenueIds'))}   "
              f"Least crowded: {first(result.get('leastCrowdedVenueIds'))}")

    elif command == "crowd":
        status = api.get_crowd_status(args.venue_id, args.sport)
        print(f"Venue {status['venueId']}: {fmt(status.get('crowdLevel'))} "
              f"(score {fmt(status.get('crowdLevelScore'))}, "
              f"{status.get('reportCount', 0)} reports, source {status.get('source')})")

    elif command == "report":
        created = api.report_crowd(args.venue_id, args.user, args.level, args.sport)
        print(f"Crowd report {created['id']} saved: {args.level} at venue {args.venue_id} "
              f"(user {args.user}).")

    elif command == "review":
        saved = api.rate_venue(args.venue_id, args.user, args.rating, args.comment, args.sport)
        print(f"Review {saved['id']} saved for venue {args.venue_id} (user {args.user}).")

    elif command == "add-venue":
        latitude, longitude = args.at
        created = api.create_venue(
            args.name,
            args.address,
            latitude,
            longitude,
            args.timezone,
            sport_id=args.sport,
            hourly_price=args.price,
            is_indoor=args.is_indoor,
            has_lighting=args.has_lighting,
        )
        print(f"Venue {created['id']} created.")


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        profile = load_profile(args.profile, args.base_url)
        api = NaisaApi(profile.base_url)
        run_command(args, profile, api)
    except ValueError as error:
        print(f"Error: {error}", file=sys.stderr)
        return 2
    except ApiError as error:
        print(f"Error: {error}", file=sys.stderr)
        if error.error_code == "client.invalid_api_key":
            print(
                "Use 'register --existing-key' to replace this key, or use 'register --force' "
                "if the service issues keys.",
                file=sys.stderr,
            )
        return 1
    return 0

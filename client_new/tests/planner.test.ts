import { expect, test } from "bun:test"
import type { SearchInput, VenueSearch } from "../lib/api"
import { sportOffering } from "../lib/input"
import { costPerPlayer, rank, tradeoff } from "../lib/planner"
import { formatInvite, readWorkspace } from "../lib/workspace"

test("the web planner uses review ratings and travel spread and keeps unknown crowd and lighting", () => {
  const venue: VenueSearch = { venueId: 1, name: "Court", memberDistancesKm: [1, 4], hourlyPrice: 20 }
  const filters = { preference: "balanced", indoor_only: false, lit_only: true, max_crowd: "LIGHT" } as const
  const picks = rank(
    [
      { venue },
      { venue: { ...venue, venueId: 2, memberDistancesKm: [3, 4] }, reviews: [{ rating: 5 }] },
      { venue: { ...venue, venueId: 3, hasLighting: false } },
      { venue: { ...venue, venueId: 4 }, crowd: { venueId: 4, crowdLevel: "BUSY", crowdLevelScore: 3 } },
    ],
    5,
    filters,
    8,
    { players: 2, duration: 1.5 },
  )

  expect(picks.map(({ venue }) => venue.venueId)).toEqual([2, 1])
  expect(picks[0].score).toBeCloseTo(0.63536)
  expect(picks[0].perPlayer).toBe(15)
  expect(picks[0].spread).toBe(1)
  expect(costPerPlayer(20, 0, 1.5)).toBe(0)
})

test("the CLI planner uses distance, price, and crowd and sorts ties by venue ID", () => {
  const venue: VenueSearch = { venueId: 2, name: "Court", memberDistancesKm: [1, 4], hourlyPrice: 20 }
  const filters = { preference: "balanced", indoor_only: false, lit_only: false, max_crowd: null } as const
  const picks = rank(
    [{ venue }, { venue: { ...venue, venueId: 1 }, reviews: [{ rating: 5 }] }],
    5,
    filters,
    3,
  )

  expect(picks.map(({ venue }) => venue.venueId)).toEqual([1, 2])
  expect(picks[0].score).toBeCloseTo(0.77)
})

test("alternative results identify only the constraints that changed", () => {
  const input: SearchInput = {
    members: [],
    sportId: 3,
    date: "2027-06-01",
    time: "14:00",
    maxDistance: 5,
    budget: 100,
  }
  expect(tradeoff({ date: input.date, time: "15:00:00", maxDistance: 6, budget: 100 }, input)).toBe(
    "Time 15:00 · Distance up to 6 km",
  )
})

test("the browser reads prior workspace records and formats their saved cost split", () => {
  const workspace = readWorkspace(
    JSON.stringify({
      squads: [{ name: "Saturday group", players: [{ name: "A", latitude: 41, longitude: -73 }] }],
      favorites: [{ venue_id: 7 }],
      games: [
        { game_id: "old-game", venue_id: 7, hourly_price: 30, duration_hours: 1.5, per_player_cost: 22.5 },
      ],
    }),
  )
  expect(workspace.squads[0].max_km).toBe(3)
  expect(workspace.favorites[0].notes).toBe("")
  expect(formatInvite(workspace.games[0])).toContain("$45.00 total ($22.50 per player)")
  expect(() => readWorkspace('{"api_key":"unused"}')).toThrow()
})

test("sportOffering validates optional add-venue sport fields", () => {
  expect(sportOffering({})).toEqual({})
  expect(sportOffering({ sportId: 3, hourlyPrice: 20, isIndoor: false })).toEqual({
    sportId: 3,
    hourlyPrice: 20,
    isIndoor: false,
  })
  expect(sportOffering({ sportId: 3, hourlyPrice: 0, isIndoor: true, hasLighting: true })).toEqual({
    sportId: 3,
    hourlyPrice: 0,
    isIndoor: true,
    hasLighting: true,
  })
  expect(() => sportOffering({ sportId: 3, hourlyPrice: 20 })).toThrow()
  expect(() => sportOffering({ sportId: 3, isIndoor: true })).toThrow()
  expect(() => sportOffering({ hourlyPrice: 20 })).toThrow()
  expect(() => sportOffering({ hasLighting: true })).toThrow()
})

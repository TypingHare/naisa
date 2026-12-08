import { z } from "zod"
import { crowdLevels } from "./api"

export const preferences = ["balanced", "close", "cheap", "quiet"] as const
export type Preference = (typeof preferences)[number]

const numeric = z.union([z.number(), z.string().trim().min(1).pipe(z.coerce.number())])
const player = z.object({
  name: z.string().default("Player"),
  latitude: numeric,
  longitude: numeric,
})
const squad = z.object({
  name: z.string().default("Squad"),
  sport_id: numeric.default(3),
  max_km: numeric.default(3),
  budget: numeric.default(100),
  preference: z.enum(preferences).default("balanced"),
  indoor_only: z.boolean().default(false),
  lit_only: z.boolean().default(false),
  max_crowd: z.enum(crowdLevels).nullable().default(null),
  players: z.array(player).default([]),
})
const favorite = z.object({
  venue_id: numeric,
  name: z.string().default(""),
  notes: z.string().default(""),
})
const game = z.object({
  game_id: z.string(),
  squad_name: z.string().default(""),
  venue_id: numeric,
  venue_name: z.string().default(""),
  sport_id: numeric.default(3),
  date: z.string().default(""),
  time: z.string().default(""),
  duration_hours: numeric.default(1),
  players: z.array(z.string()).default([]),
  hourly_price: numeric.default(0),
  per_player_cost: numeric.default(0),
  notes: z.string().default(""),
})
const workspaceSchema = z.object({
  squads: z.array(squad).default([]),
  favorites: z.array(favorite).default([]),
  games: z.array(game).default([]),
})

export type Squad = z.infer<typeof squad>
export type Workspace = z.infer<typeof workspaceSchema>
export type Game = z.infer<typeof game>
export type Favorite = z.infer<typeof favorite>
export type Player = z.infer<typeof player>
export type Identity = { client_id: number | null; api_key: string }

export function newSquad(name: string): Squad {
  return squad.parse({ name })
}

export function starterWorkspace(): Workspace {
  return {
    squads: [
      {
        ...newSquad("Columbia Hoops"),
        max_km: 5,
        players: [
          { name: "Morningside", latitude: 40.8075, longitude: -73.9626 },
          { name: "Bronx", latitude: 40.84, longitude: -73.9 },
        ],
      },
    ],
    games: [],
    favorites: [],
  }
}

export function readWorkspace(raw: string): Workspace {
  const data: unknown = JSON.parse(raw)
  if (!data || typeof data !== "object" || !["squads", "games", "favorites"].some((key) => key in data)) {
    throw new Error("Select a Venue Finder workspace JSON file")
  }
  return workspaceSchema.parse(data)
}

export function midpoint(players: Player[]) {
  if (!players.length) throw new Error("Add a player before you use the squad midpoint")
  const sum = players.reduce(
    (total, player) => ({
      latitude: total.latitude + player.latitude,
      longitude: total.longitude + player.longitude,
    }),
    { latitude: 0, longitude: 0 },
  )
  return {
    latitude: Number((sum.latitude / players.length).toFixed(6)),
    longitude: Number((sum.longitude / players.length).toFixed(6)),
  }
}

export const dollars = (amount: number) => `$${amount.toFixed(2)}`

export function formatInvite(game: Game) {
  const total = game.hourly_price * game.duration_hours
  return [
    `Pickup game: ${game.squad_name}`,
    `Venue: ${game.venue_name} (ID ${game.venue_id}, sport ${game.sport_id})`,
    `When: ${game.date} at ${game.time} (${game.duration_hours} h)`,
    `Players (${game.players.length}): ${game.players.join(", ") || "To be confirmed"}`,
    total <= 0
      ? "Cost split: Free"
      : `Cost split: ${dollars(total)} total (${dollars(game.per_player_cost)} per player)`,
    ...(game.notes.trim() ? [`Notes: ${game.notes.trim()}`] : []),
  ].join("\n")
}

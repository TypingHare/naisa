import {
  type Alternative,
  type AlternativeChange,
  ApiError,
  type CrowdLevel,
  type CrowdStatus,
  crowdLevels,
  MAX_CROWD_LOOKUPS,
  type NaisaApi,
  type Review,
  type SearchInput,
  type VenueSearch,
} from "./api"
import { type Preference } from "./workspace"

export type Ranking = {
  preference: Preference
  indoor_only: boolean
  lit_only: boolean
  max_crowd: CrowdLevel | null
}

const weights: Record<Preference, [number, number, number]> = {
  balanced: [0.4, 0.3, 0.3],
  close: [0.7, 0.15, 0.15],
  cheap: [0.15, 0.7, 0.15],
  quiet: [0.15, 0.15, 0.7],
}

export function farthest(venue: VenueSearch) {
  return Math.max(...(venue.memberDistancesKm?.length ? venue.memberDistancesKm : [0]))
}

export function costPerPlayer(hourly: number, players: number, duration: number) {
  return hourly > 0 && players > 0 && duration > 0 ? Number(((hourly * duration) / players).toFixed(2)) : 0
}

function matches(venue: VenueSearch, status: CrowdStatus | undefined, filters: Ranking) {
  const crowd = crowdLevels.indexOf(status?.crowdLevel as CrowdLevel)
  return (
    (!filters.indoor_only || venue.isIndoor === true) &&
    (!filters.lit_only || venue.hasLighting !== false) &&
    (!filters.max_crowd || crowd <= crowdLevels.indexOf(filters.max_crowd))
  )
}

type Candidate = { venue: VenueSearch; crowd?: CrowdStatus; reviews?: Review[]; alternative?: Alternative }

export function rank(
  candidates: Candidate[],
  maxKm: number,
  filters: Ranking,
  top: number,
  squad?: { players: number; duration: number },
) {
  const [distanceWeight, priceWeight, crowdWeight] = weights[filters.preference]
  const eligible = candidates.filter(({ venue, crowd }) => matches(venue, crowd, filters))
  const highestPrice = Math.max(0, ...eligible.map(({ venue }) => venue.hourlyPrice || 0))

  return eligible
    .map((candidate) => {
      const { venue, crowd, reviews = [] } = candidate
      const distances = venue.memberDistancesKm ?? []
      const max = farthest(venue)
      const average = distances.length
        ? distances.reduce((sum, value) => sum + value, 0) / distances.length
        : 0
      const spread = distances.length > 1 ? max - Math.min(...distances) : 0
      const price = venue.hourlyPrice || 0
      const ratings = reviews.map(({ rating }) => rating).filter((rating) => rating != null)
      const rating = ratings.length ? ratings.reduce((sum, value) => sum + value, 0) / ratings.length : null
      const distance = squad ? 0.8 * max + 0.2 * spread : max
      const distanceLimit = squad ? Math.max(maxKm, max) : maxKm
      const base =
        distanceWeight * (distanceLimit > 0 ? distance / distanceLimit : 0) +
        priceWeight * (highestPrice > 0 ? price / highestPrice : 0) +
        (crowdWeight * (crowd?.crowdLevelScore ?? 2)) / 4
      return {
        ...candidate,
        max,
        average,
        spread,
        price,
        rating,
        reviewCount: reviews.length,
        perPlayer: squad ? costPerPlayer(price, Math.max(squad.players, 1), squad.duration) : 0,
        score: squad ? 0.88 * base + (0.12 * (5 - (rating ?? 3))) / 4 : base,
      }
    })
    .sort((a, b) => a.score - b.score || a.venue.venueId - b.venue.venueId)
    .slice(0, top)
}

export type Pick = ReturnType<typeof rank>[number]

export function tradeoff(alt: Alternative, input: SearchInput) {
  const changes = []
  if (alt.date && alt.date !== input.date) changes.push(`Date ${alt.date}`)
  if (alt.time && alt.time.slice(0, 5) !== input.time.slice(0, 5))
    changes.push(`Time ${alt.time.slice(0, 5)}`)
  if (alt.maxDistance != null && alt.maxDistance > input.maxDistance)
    changes.push(`Distance up to ${alt.maxDistance} km`)
  if (alt.budget != null && alt.budget > input.budget) changes.push(`Budget up to $${alt.budget}/h`)
  return changes.join(" · ") || "Alternative match"
}

export async function planSquad(
  api: NaisaApi,
  input: SearchInput,
  filters: Ranking,
  duration: number,
  top: number,
  changes: readonly AlternativeChange[],
) {
  const venues = await api.search(input)
  const candidates: Candidate[] = venues.map((venue) => ({ venue }))
  if (!candidates.length && changes.length) {
    const seen = new Set<number>()
    for (const alternative of await api.alternatives(input, changes)) {
      const venue = alternative.venueSearchResult
      if (!venue || seen.has(venue.venueId)) continue
      seen.add(venue.venueId)
      candidates.push({ venue, alternative })
    }
  }
  for (const candidate of candidates.slice(0, MAX_CROWD_LOOKUPS)) {
    const id = candidate.venue.venueId
    const [crowd, reviews] = await Promise.all([api.crowd(id, input.sportId), api.reviews(id)])
    candidate.crowd = crowd
    candidate.reviews = reviews
  }
  return rank(candidates, input.maxDistance, filters, top, { players: input.members.length, duration })
}

export async function planCli(api: NaisaApi, input: SearchInput, filters: Ranking, top: number) {
  const venues = (await api.search(input))
    .sort((a, b) => farthest(a) - farthest(b))
    .slice(0, MAX_CROWD_LOOKUPS)
  const candidates = await Promise.all(
    venues.map(async (venue) => {
      try {
        return { venue, crowd: await api.crowd(venue.venueId, input.sportId) }
      } catch (error) {
        if (!(error instanceof ApiError)) throw error
        return { venue }
      }
    }),
  )
  return { count: venues.length, picks: rank(candidates, input.maxDistance, filters, top) }
}

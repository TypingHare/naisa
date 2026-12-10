export const DEFAULT_BASE_URL = "https://naisa-api-573131169487.us-east4.run.app"
export const MAX_CROWD_LOOKUPS = 15
export const crowdLevels = ["EMPTY", "LIGHT", "MODERATE", "BUSY", "PACKED"] as const
export const alternativeChanges = ["TIME", "MAX_DISTANCE", "BUDGET", "DATE"] as const
export type CrowdLevel = (typeof crowdLevels)[number]
export type AlternativeChange = (typeof alternativeChanges)[number]
export type Coordinates = { latitude: number; longitude: number }

export type VenueSearch = {
  venueId: number
  name: string
  memberDistancesKm?: number[]
  hourlyPrice: number
  isIndoor?: boolean | null
  hasLighting?: boolean | null
}

export type SearchInput = {
  members: Coordinates[]
  sportId: number
  date: string
  time: string
  maxDistance: number
  budget: number
}

export type Alternative = {
  venueSearchResult?: VenueSearch
  date?: string
  time?: string
  maxDistance?: number
  budget?: number
}

export type VenueInput = Coordinates & {
  name: string
  address: string
  timezone: string
  sportId?: number
  hourlyPrice?: number
  isIndoor?: boolean
  hasLighting?: boolean
}

export type Venue = VenueInput & {
  venueId: number
  sports?: {
    sportId: number
    name: string
    hourlyPrice: number
    isIndoor?: boolean | null
    hasLighting?: boolean | null
  }[]
  openingIntervals?: { dayOfWeek: string; opensAt: string; closesAt: string }[]
}

export type CrowdStatus = {
  venueId: number
  crowdLevel?: CrowdLevel | "UNKNOWN" | null
  crowdLevelScore?: number | null
  reportCount?: number
  source?: string
  latestReportAt?: string | null
}

export type Review = { id?: number; rating: number; comment?: string | null; sportId?: number | null }
export type Comparison = {
  venueComparisonResponses?: {
    venueId: number
    name: string
    distanceKm: number
    hourlyPrice: number
    isIndoor?: boolean | null
    openNow?: boolean | null
    crowdLevel?: string | null
  }[]
  nearestVenueIds?: number[]
  cheapestVenueIds?: number[]
  leastCrowdedVenueIds?: number[]
}

type Params = Record<string, string | number | undefined>
type RequestTarget = { url: string; service?: string }

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string | undefined,
    message: string,
  ) {
    super(status ? `HTTP ${status}${code ? ` ${code}` : ""}: ${message}` : message)
  }
}

export function normalizeServiceUrl(value: string) {
  let url: URL
  try {
    url = new URL(value.trim())
  } catch {
    throw new Error("Enter an HTTP or HTTPS service URL")
  }
  if (!["http:", "https:"].includes(url.protocol) || url.username || url.password || url.search || url.hash) {
    throw new Error("Enter an HTTP or HTTPS service URL without credentials, a query, or a fragment")
  }
  return url.href.replace(/\/+$/, "")
}

export class NaisaApi {
  constructor(
    readonly baseUrl: string,
    private readonly apiKey?: string | null,
    private readonly target: RequestTarget = { url: baseUrl },
  ) {}

  private async request<T>(
    method: string,
    path: string,
    params?: Params,
    body?: object,
    auth = true,
  ): Promise<T> {
    const query = new URLSearchParams()
    for (const [name, value] of Object.entries(params ?? {})) {
      if (value !== undefined) query.set(name, String(value))
    }
    const headers: Record<string, string> = { Accept: "application/json" }
    if (auth) {
      if (!this.apiKey)
        throw new ApiError(0, "client.not_registered", "Save an API key or register a client first")
      headers.Authorization = `Bearer ${this.apiKey}`
    }
    if (body) headers["Content-Type"] = "application/json"
    if (this.target.service) headers["X-Naisa-Service"] = this.target.service
    let response: Response
    try {
      response = await fetch(`${this.target.url}${path}${query.size ? `?${query}` : ""}`, {
        method,
        headers,
        body: body && JSON.stringify(body),
        cache: "no-store",
        signal: AbortSignal.timeout(10_000),
        redirect: "error",
      })
    } catch {
      throw new ApiError(0, "client.network_error", `Cannot reach ${this.baseUrl}`)
    }
    const capsule = await response.json().catch(() => null)
    if (!response.ok)
      throw new ApiError(response.status, capsule?.errorCode, capsule?.message || response.statusText)
    if (!capsule && path !== "/v1/health")
      throw new ApiError(0, "client.invalid_response", "The service returned an invalid response")
    return capsule?.data
  }

  health() {
    return this.request<unknown>("GET", "/v1/health", undefined, undefined, false)
  }
  register() {
    return this.request<{ id: number; apiKey: string }>("POST", "/v1/clients", undefined, undefined, false)
  }

  private searchParams({ members, sportId, date, time, maxDistance, budget }: SearchInput) {
    const params: Params = { sportId, date, time, maxDistance, budget }
    members.forEach(({ latitude, longitude }, index) => {
      params[`coordinates[${index}].latitude`] = latitude
      params[`coordinates[${index}].longitude`] = longitude
    })
    return params
  }

  search(input: SearchInput) {
    return this.request<VenueSearch[]>("GET", "/v1/venues", this.searchParams(input))
  }

  alternatives(input: SearchInput, changes: readonly AlternativeChange[]) {
    return this.request<Alternative[]>("GET", "/v1/venues/alternatives", {
      ...this.searchParams(input),
      allowedChanges: changes.join(","),
    })
  }

  venue(id: number) {
    return this.request<Venue>("GET", `/v1/venues/${id}`)
  }

  compare(venueIds: number[], sportId: number, origin: Coordinates) {
    return this.request<Comparison>("GET", "/v1/venues/comparison", {
      venueIds: venueIds.join(","),
      sportId,
      ...origin,
    })
  }

  crowd(id: number, sportId?: number) {
    return this.request<CrowdStatus>("GET", `/v1/venues/${id}/crowd-status`, { sportId })
  }

  reviews(id: number) {
    return this.request<Review[]>("GET", `/v1/venues/${id}/reviews`)
  }

  report(id: number, externalUserId: string, crowdLevel: CrowdLevel, sportId?: number) {
    return this.request<{ id: number }>("POST", `/v1/venues/${id}/crowd-reports`, undefined, {
      externalUserId,
      crowdLevel,
      sportId,
    })
  }

  review(id: number, externalUserID: string, rating: number, comment: string, sportId?: number) {
    return this.request<{ id: number }>("POST", `/v1/venues/${id}/reviews`, undefined, {
      externalUserID,
      rating,
      comment,
      sportId,
    })
  }

  createVenue(input: VenueInput) {
    return this.request<{ id: number }>("POST", "/v1/venues", undefined, input)
  }
}

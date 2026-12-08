// Ported from client/tests/test_e2e.py.
// Authors: Emily Wang, Claude Code, Andrew Hsu, Codex
import { describe, expect, test } from "bun:test"
import { mkdtemp, rm } from "node:fs/promises"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { NaisaApi, normalizeServiceUrl, type CrowdLevel, type SearchInput } from "../lib/api"

const serviceUrl = process.env.NAISA_E2E_BASE_URL
  ? normalizeServiceUrl(process.env.NAISA_E2E_BASE_URL)
  : ""
const webUrl = process.env.NAISA_E2E_WEB_URL
const { NAISA_E2E_SPORT_ID: sport, NAISA_E2E_LAT: latitude, NAISA_E2E_LON: longitude } = process.env
const seededSearch = Boolean(sport && latitude && longitude)
const position = { latitude: 40.8075, longitude: -73.9626 }

function api(key?: string) {
  return new NaisaApi(
    serviceUrl,
    key,
    webUrl && serviceUrl
      ? { url: `${normalizeServiceUrl(webUrl)}/api/naisa`, service: serviceUrl }
      : undefined,
  )
}

async function registeredApi() {
  const { apiKey } = await api().register()
  return api(apiKey)
}

async function createVenue(client: NaisaApi) {
  return client.createVenue({
    ...position,
    name: `E2E Court ${crypto.randomUUID()}`,
    address: "116th St & Broadway, New York, NY",
    timezone: "America/New_York",
  })
}

describe.skipIf(!serviceUrl)("NAISA client and service", () => {
  test("health works without an API key", async () => {
    await api().health()
  })

  test("key issuance gives each instance a distinct ID and key", async () => {
    const first = await api().register()
    const second = await api().register()

    expect(first.id).toBeGreaterThan(0)
    expect(second.id).toBeGreaterThan(0)
    expect(first.id).not.toBe(second.id)
    expect(first.apiKey).toBeTruthy()
    expect(second.apiKey).toBeTruthy()
    expect(first.apiKey).not.toBe(second.apiKey)
  })

  test("a created venue can be retrieved", async () => {
    const client = await registeredApi()
    const { id } = await createVenue(client)

    const venue = await client.venue(id)

    expect(venue.venueId).toBe(id)
    expect(venue.name).toStartWith("E2E Court ")
    expect(venue.sports).toEqual([])
  })

  test("crowd status keeps clients separate and uses their latest reports", async () => {
    const first = await registeredApi()
    const second = await registeredApi()
    const { id } = await createVenue(first)

    await first.report(id, "alice", "LIGHT")
    await second.report(id, "alice", "BUSY")
    expect(await first.crowd(id)).toMatchObject({ reportCount: 2, crowdLevel: "MODERATE" })

    await first.report(id, "alice", "BUSY")
    expect(await second.crowd(id)).toMatchObject({ reportCount: 2, crowdLevel: "BUSY" })
  })

  test("updates a review in its own client and lists both clients' reviews", async () => {
    const first = await registeredApi()
    const second = await registeredApi()
    const { id } = await createVenue(first)

    expect(await first.reviews(id)).toEqual([])
    const original = await first.review(id, "alice", 5, "Great court.")
    const updated = await first.review(id, "alice", 4, "Still good.")
    const other = await second.review(id, "alice", 3, "Okay.")

    expect(updated.id).toBe(original.id)
    expect(other.id).not.toBe(original.id)
    expect(await second.reviews(id)).toEqual([
      { id: other.id, rating: 3, comment: "Okay.", sportId: null },
      { id: updated.id, rating: 4, comment: "Still good.", sportId: null },
    ])
  })

  test("rejects an unknown venue", async () => {
    const client = await registeredApi()
    await expect(client.venue(999_999_999)).rejects.toMatchObject({
      status: 404,
      code: "venue.not_found",
    })
  })

  test.each([
    [
      "invalid crowd level",
      (client: NaisaApi, id: number) => client.report(id, "alice", "LOUD" as CrowdLevel),
    ],
    ["empty reporter", (client: NaisaApi, id: number) => client.report(id, "", "BUSY")],
    ["rating above 5", (client: NaisaApi, id: number) => client.review(id, "alice", 6, "Too high")],
    ["rating below 1", (client: NaisaApi, id: number) => client.review(id, "alice", 0, "Too low")],
  ] as const)("validates %s", async (_scenario, send) => {
    const client = await registeredApi()
    const { id } = await createVenue(client)

    await expect(send(client, id)).rejects.toMatchObject({
      status: 400,
      code: "request.validation_failed",
    })
  })

  test("rejects an unknown API key", async () => {
    await expect(api(crypto.randomUUID()).venue(1)).rejects.toMatchObject({
      status: 401,
      code: "client.invalid_api_key",
    })
  })

  test.skipIf(!seededSearch)(
    "searches and compares seeded venues",
    async () => {
      const client = await registeredApi()
      const origin = { latitude: Number(latitude), longitude: Number(longitude) }
      const venues = new Set<number>()

      for (let daysAhead = 1; daysAhead <= 7 && venues.size < 2; daysAhead++) {
        const date = new Date(Date.now() + daysAhead * 86_400_000).toISOString().slice(0, 10)
        const matches = await client.search({
          members: [origin],
          sportId: Number(sport),
          date,
          time: "12:00",
          maxDistance: 50,
          budget: 1000,
        })
        for (const venue of matches) venues.add(venue.venueId)
      }

      expect(venues.size).toBeGreaterThanOrEqual(2)
      const ids = [...venues].slice(0, 2)
      const comparison = await client.compare(ids, Number(sport), origin)
      expect(comparison.venueComparisonResponses?.map(({ venueId }) => venueId).toSorted()).toEqual(
        ids.toSorted(),
      )
    },
    30_000,
  )

  test.skipIf(!seededSearch)(
    "finds alternatives after a search with no exact matches",
    async () => {
      const client = await registeredApi()
      const input: SearchInput = {
        members: [{ latitude: Number(latitude), longitude: Number(longitude) }],
        sportId: Number(sport),
        date: new Date(Date.now() + 86_400_000).toISOString().slice(0, 10),
        time: "14:00",
        maxDistance: 0,
        budget: 1000,
      }

      expect(await client.search(input)).toEqual([])

      const alternatives = await client.alternatives(input, ["MAX_DISTANCE"])
      expect(alternatives.length).toBeGreaterThan(0)
      expect(alternatives[0].maxDistance).toBeGreaterThan(0)
      expect(alternatives[0].maxDistance).toBeLessThanOrEqual(5)
    },
    30_000,
  )

  test("CLI registers on its first report and reuses the saved profile", async () => {
    const client = await registeredApi()
    const { id } = await createVenue(client)
    const home = await mkdtemp(join(tmpdir(), "naisa-cli-e2e-"))
    const entry = join(import.meta.dir, "..", "cli.ts")
    const common = [
      process.execPath,
      entry,
      "--base-url",
      serviceUrl,
      "--profile",
      "cli-test",
      "--user",
      "bob",
    ]
    const env = { ...process.env, NAISA_CLIENT_HOME: home }
    try {
      const report = Bun.spawnSync([...common, "report", String(id), "busy"], { env })
      expect(report.stderr.toString()).toBe("")
      expect(report.exitCode).toBe(0)
      expect(report.stdout.toString()).toContain("Registered profile cli-test as client")
      const profileFile = Bun.file(join(home, "cli-test.json"))
      const saved = await profileFile.text()
      expect(Boolean(JSON.parse(saved).api_key)).toBe(true)

      const crowd = Bun.spawnSync([...common, "crowd", String(id)], { env })
      expect(crowd.stderr.toString()).toBe("")
      expect(crowd.exitCode).toBe(0)
      expect(crowd.stdout.toString()).toContain(`Venue ${id}: BUSY`)
      expect(crowd.stdout.toString()).not.toContain("Registered profile")
      expect((await profileFile.text()) === saved).toBe(true)
    } finally {
      await rm(home, { recursive: true, force: true })
    }
  }, 30_000)
})

import { mkdir, rename, rm, writeFile } from "node:fs/promises"
import { homedir, userInfo } from "node:os"
import { dirname, join } from "node:path"
import { createInterface } from "node:readline/promises"
import { Writable } from "node:stream"
import { parseArgs } from "node:util"
import { ApiError, crowdLevels, DEFAULT_BASE_URL, NaisaApi, normalizeServiceUrl } from "./lib/api"
import { integer, number, parsePoint, profileName, sportOffering, text, venueIds } from "./lib/input"
import { farthest, planCli } from "./lib/planner"
import { preferences, type Identity, type Preference } from "./lib/workspace"

const common = {
  "base-url": { type: "string" },
  profile: { type: "string" },
  user: { type: "string" },
  help: { type: "boolean", short: "h" },
} as const
const options = {
  ...common,
  at: { type: "string", multiple: true },
  sport: { type: "string" },
  date: { type: "string" },
  time: { type: "string" },
  "max-km": { type: "string" },
  budget: { type: "string" },
  indoor: { type: "boolean" },
  outdoor: { type: "boolean" },
  lit: { type: "boolean" },
  "no-lit": { type: "boolean" },
  price: { type: "string" },
  "max-crowd": { type: "string" },
  prefer: { type: "string" },
  top: { type: "string" },
  "existing-key": { type: "boolean" },
  force: { type: "boolean" },
  name: { type: "string" },
  address: { type: "string" },
  timezone: { type: "string" },
} as const
const searchOptions = ["at", "sport", "date", "time", "max-km", "budget"]
const searchUsage =
  "--at LAT,LON [--at LAT,LON ...] --sport ID --date YYYY-MM-DD --time HH:MM --max-km KM [--budget USD]"
const commandInfo = {
  register: { flags: ["existing-key", "force"], usage: "[--existing-key | --force]" },
  whoami: { flags: [], usage: "" },
  health: { flags: [], usage: "" },
  gui: { flags: [], usage: "" },
  search: { flags: searchOptions, usage: searchUsage },
  plan: {
    flags: [...searchOptions, "indoor", "lit", "max-crowd", "prefer", "top"],
    usage: `${searchUsage}\n  [--indoor] [--lit] [--max-crowd LEVEL] [--prefer balanced|close|cheap|quiet] [--top COUNT]`,
  },
  show: { flags: [], usage: "VENUE_ID" },
  compare: { flags: ["sport", "at"], usage: "VENUE_ID VENUE_ID [VENUE_ID ...] --sport ID --at LAT,LON" },
  crowd: { flags: ["sport"], usage: "VENUE_ID [--sport ID]" },
  report: { flags: ["sport"], usage: "VENUE_ID LEVEL [--sport ID]" },
  review: { flags: ["sport"], usage: "VENUE_ID RATING COMMENT [--sport ID]" },
  "add-venue": {
    flags: ["name", "address", "at", "timezone", "sport", "price", "indoor", "outdoor", "lit", "no-lit"],
    usage:
      "--name NAME --address ADDRESS --at LAT,LON [--timezone TIMEZONE] [--sport ID --price USD (--indoor | --outdoor) [--lit | --no-lit]]",
  },
}
type Command = keyof typeof commandInfo

function help(command?: Command) {
  console.log("Usage: bun run cli [--base-url URL] [--profile NAME] [--user NAME] COMMAND")
  if (command) console.log(`  ${command} ${commandInfo[command].usage}`)
  else {
    console.log("Commands:")
    for (const [name, info] of Object.entries(commandInfo)) console.log(`  ${name} ${info.usage}`)
  }
}

type Profile = { base_url: string } & (Identity | { client_id: null; api_key: null })

async function loadProfile(path: string, baseUrl: string): Promise<Profile> {
  const file = Bun.file(path)
  if (await file.exists()) {
    const saved: Profile = await file.json()
    if (normalizeServiceUrl(saved.base_url) === baseUrl) return saved
  }
  return { base_url: baseUrl, client_id: null, api_key: null }
}

async function saveProfile(path: string, value: Profile) {
  await mkdir(dirname(path), { recursive: true, mode: 0o700 })
  const temp = `${path}.${crypto.randomUUID()}.tmp`
  try {
    await writeFile(temp, JSON.stringify(value, null, 2), { mode: 0o600, flag: "wx" })
    await rename(temp, path)
  } finally {
    await rm(temp, { force: true })
  }
}

async function askForKey() {
  if (!process.stdin.isTTY) return text(await Bun.stdin.text(), "an API key")
  const muted = new Writable({
    write(_chunk, _encoding, done) {
      done()
    },
  })
  const line = createInterface({ input: process.stdin, output: muted, terminal: true })
  process.stderr.write("Existing API key: ")
  try {
    return text(await line.question(""), "an API key")
  } finally {
    line.close()
    process.stderr.write("\n")
  }
}

function crowdLevel(value: string) {
  const level = crowdLevels.find((entry) => entry === value.toUpperCase())
  if (!level) throw new Error(`Use one of these crowd levels: ${crowdLevels.join(", ")}`)
  return level
}

function onePoint(values?: string[]) {
  if (values?.length !== 1) throw new Error("Supply one starting point with --at LAT,LON")
  return parsePoint(values[0])
}

function table(rows: object[]) {
  if (rows.length) console.table(rows)
  else console.log("No entries")
}

async function main() {
  // Treat negative coordinates as values when --at uses a separate argument.
  const args = Bun.argv.slice(2)
  for (let index = 0; index + 1 < args.length && args[index] !== "--"; index++) {
    if (args[index] === "--at" && /^-\d/.test(args[index + 1]))
      args.splice(index, 2, `--at=${args[index + 1]}`)
  }
  const { values, positionals, tokens } = parseArgs({ args, options, allowPositionals: true, tokens: true })
  const [commandName, ...argsForCommand] = positionals
  if (!commandName && values.help) return help()
  if (!commandName || !Object.hasOwn(commandInfo, commandName)) {
    help()
    throw new Error(commandName ? `Unknown command: ${commandName}` : "Select a command")
  }
  const command = commandName as Command
  if (values.help) return help(command)
  const flags = new Set([...Object.keys(common), ...commandInfo[command].flags])
  for (const token of tokens) {
    if (token.kind === "option" && !flags.has(token.name))
      throw new Error(`--${token.name} is unavailable for ${command}`)
  }
  const expected = { show: 1, crowd: 1, report: 2, review: 3 }
  if (command !== "compare" && argsForCommand.length !== (expected[command as keyof typeof expected] ?? 0)) {
    throw new Error(`Use: ${command} ${commandInfo[command].usage}`)
  }

  const profile = profileName(values.profile ?? process.env.NAISA_CLIENT_PROFILE ?? "default")
  const base = normalizeServiceUrl(values["base-url"] ?? process.env.NAISA_BASE_URL ?? DEFAULT_BASE_URL)
  const user = values.user ?? process.env.NAISA_CLIENT_USER ?? userInfo().username
  const path = join(process.env.NAISA_CLIENT_HOME || join(homedir(), ".naisa-client"), `${profile}.json`)

  if (command === "gui") {
    const child = Bun.spawn([process.execPath, "--bun", "next", "dev", "--hostname", "127.0.0.1"], {
      cwd: import.meta.dir,
      stdin: "inherit",
      stdout: "inherit",
      stderr: "inherit",
      env: { ...process.env, NAISA_BASE_URL: base, NAISA_CLIENT_PROFILE: profile, NAISA_CLIENT_USER: user },
    })
    process.exitCode = await child.exited
    return
  }
  if (command === "health") {
    await new NaisaApi(base).health()
    console.log(`Service reachable at ${base}`)
    return
  }

  let saved = await loadProfile(path, base)
  if (command === "whoami") {
    console.log(
      `Profile: ${profile}\nService: ${base}\nClient: ${saved.client_id ?? "Unknown"}\nAPI key: ${saved.api_key ? `${saved.api_key.slice(0, 8)}…` : "Not registered"}\nUser: ${user}`,
    )
    return
  }

  if (command === "register" && values["existing-key"]) {
    if (values.force) throw new Error("Choose --existing-key or --force")
    await saveProfile(path, { base_url: base, client_id: null, api_key: await askForKey() })
    console.log(`Saved the API key for ${profile}`)
    return
  }

  if (!saved.api_key || (command === "register" && values.force)) {
    try {
      const registration = await new NaisaApi(base).register()
      if (!registration?.apiKey) throw new Error("The service did not return an API key")
      saved = { base_url: base, client_id: registration.id ?? null, api_key: registration.apiKey }
      await saveProfile(path, saved)
    } catch (error) {
      if (error instanceof ApiError && error.status === 404)
        throw new ApiError(
          error.status,
          error.code,
          "Key registration is unavailable. Run register --existing-key.",
        )
      throw error
    }
    console.log(`Registered profile ${profile} as client ${saved.client_id}`)
  } else if (command === "register") {
    console.log(
      saved.client_id == null
        ? `Profile ${profile} already has an API key`
        : `Profile ${profile} is client ${saved.client_id}`,
    )
  }

  const api = new NaisaApi(base, saved.api_key)
  const venueId = () => integer(argsForCommand[0], "venue ID")
  const sportId = () => (values.sport === undefined ? undefined : integer(values.sport, "sport ID"))

  switch (command) {
    case "search":
    case "plan": {
      if (!values.at?.length) throw new Error("Supply at least one starting point with --at LAT,LON")
      const input = {
        members: values.at.map(parsePoint),
        sportId: integer(values.sport, "sport ID"),
        date: text(values.date, "a date"),
        time: text(values.time, "a time"),
        maxDistance: number(values["max-km"], "travel limit", 0),
        budget: number(values.budget ?? 1000, "hourly budget", 0),
      }
      if (command === "search") {
        const venues = await api.search(input)
        if (!venues.length) console.log("No venues match the search parameters")
        else
          table(
            venues.map(({ memberDistancesKm, ...venue }) => ({
              ...venue,
              farthestKm: farthest({ ...venue, memberDistancesKm }),
            })),
          )
        return
      }
      const preference = (values.prefer ?? "balanced") as Preference
      if (!preferences.includes(preference))
        throw new Error(`Choose a ranking preference: ${preferences.join(", ")}`)
      const { count, picks } = await planCli(
        api,
        input,
        {
          preference,
          indoor_only: Boolean(values.indoor),
          lit_only: Boolean(values.lit),
          max_crowd: values["max-crowd"] ? crowdLevel(values["max-crowd"]) : null,
        },
        integer(values.top ?? 3, "result limit", 0),
      )
      if (picks.length) {
        console.log(`Top ${picks.length} of ${count} venues for ${input.members.length} players`)
        table(
          picks.map(({ venue, max, price, crowd, score }, index) => ({
            rank: index + 1,
            id: venue.venueId,
            name: venue.name,
            farthestKm: max.toFixed(2),
            hourlyPrice: price.toFixed(2),
            indoor: venue.isIndoor,
            lights: venue.hasLighting,
            crowd: crowd?.crowdLevel ?? "Unknown",
            score: score.toFixed(3),
          })),
        )
        console.log("Lower scores are better. Unknown crowd levels count as moderate.")
      } else console.log(count ? "No venues match your filters" : "No venues match the search parameters")
      return
    }
    case "show": {
      const venue = await api.venue(venueId())
      console.log(
        `${venue.name} (ID ${venue.venueId})\n${venue.address} · ${venue.latitude}, ${venue.longitude} · ${venue.timezone}`,
      )
      console.log("Sports")
      table(venue.sports ?? [])
      console.log("Opening hours")
      table(venue.openingIntervals ?? [])
      return
    }
    case "compare": {
      const result = await api.compare(
        venueIds(argsForCommand),
        integer(values.sport, "sport ID"),
        onePoint(values.at),
      )
      table(result.venueComparisonResponses ?? [])
      console.log(
        `Nearest: ${result.nearestVenueIds?.join(", ") || "Unavailable"}\nCheapest: ${result.cheapestVenueIds?.join(", ") || "Unavailable"}\nLeast crowded: ${result.leastCrowdedVenueIds?.join(", ") || "Unavailable"}`,
      )
      return
    }
    case "crowd": {
      const result = await api.crowd(venueId(), sportId())
      console.log(
        `Venue ${result.venueId}: ${result.crowdLevel ?? "Unknown"} (score ${result.crowdLevelScore ?? "Unknown"}, ${result.reportCount ?? 0} reports, source ${result.source ?? "Unknown"})`,
      )
      return
    }
    case "report": {
      const level = crowdLevel(argsForCommand[1])
      const result = await api.report(venueId(), user, level, sportId())
      console.log(`Saved crowd report ${result.id} for venue ${venueId()} as ${user}`)
      return
    }
    case "review": {
      const result = await api.review(
        venueId(),
        user,
        integer(argsForCommand[1], "rating", 1, 5),
        argsForCommand[2],
        sportId(),
      )
      console.log(`Saved review ${result.id} for venue ${venueId()} as ${user}`)
      return
    }
    case "add-venue": {
      if (values.indoor && values.outdoor) throw new Error("Choose --indoor or --outdoor")
      if (values.lit && values["no-lit"]) throw new Error("Choose --lit or --no-lit")
      const offering = sportOffering({
        sportId: sportId(),
        hourlyPrice: values.price === undefined ? undefined : number(values.price, "hourly price", 0),
        isIndoor: values.indoor ? true : values.outdoor ? false : undefined,
        hasLighting: values.lit ? true : values["no-lit"] ? false : undefined,
      })
      const result = await api.createVenue({
        name: text(values.name, "a venue name"),
        address: text(values.address, "an address"),
        timezone: values.timezone ?? "America/New_York",
        ...onePoint(values.at),
        ...offering,
      })
      console.log(`Created venue ${result.id}`)
    }
  }
}

try {
  await main()
} catch (error) {
  console.error(error instanceof Error ? error.message : String(error))
  process.exitCode = error instanceof ApiError ? 1 : 2
}

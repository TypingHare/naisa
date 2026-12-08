"use client"

import { useEffect, useRef, useState } from "react"
import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  LinearProgress,
  ListItemButton,
  Typography,
} from "@mui/material"
import { Activity, CalendarDays, CalendarSearch, MapPin, Settings2, ShieldCheck, Users } from "lucide-react"
import {
  crowdLevels,
  NaisaApi,
  normalizeServiceUrl,
  type CrowdLevel,
  type CrowdStatus,
  type Review,
  type SearchInput,
  type Venue,
} from "../lib/api"
import { integer, profileName, text } from "../lib/input"
import { costPerPlayer, type Pick } from "../lib/planner"
import {
  dollars,
  readWorkspace,
  starterWorkspace,
  type Identity,
  type Squad,
  type Workspace,
} from "../lib/workspace"
import { Games } from "./games"
import { Planner } from "./planner"
import { Squads, type UpdateWorkspace } from "./squads"
import {
  crowdSummary,
  DataTable,
  displayError,
  Empty,
  Field,
  FormDialog,
  Icon,
  InfoDialog,
  SelectField,
  sentenceCase,
  yesNo,
} from "./ui"
import { Venues } from "./venues"

const sections = {
  squads: {
    label: "Squads and roster",
    guide: "Save player locations and set the rules for your next venue search",
    icon: Users,
  },
  planner: {
    label: "Game night planner",
    guide: "Find a venue that fits your squad, travel limits, and budget",
    icon: CalendarSearch,
  },
  games: {
    label: "Games and favorites",
    guide: "Find your scheduled games, share invites, and check your favorite venues",
    icon: CalendarDays,
  },
  venues: {
    label: "Compare and add venues",
    guide: "Compare nearby courts or submit a venue to the service",
    icon: MapPin,
  },
}
type Screen = keyof typeof sections
type Settings = { name: string; baseUrl: string; user: string }
type VenueTarget = { venueId: number; sportId?: number }
type Overlay =
  | { type: "connection" | "key" | "import" }
  | { type: "report" | "review"; target: VenueTarget }
  | { type: "bookmark"; venueId: number; name: string }
  | { type: "schedule"; pick: Pick; squad: Squad; input: SearchInput; duration: number }
  | { type: "details"; venue: Venue; reviews: Review[] }
  | { type: "crowd"; status: CrowdStatus }

export type Actions = {
  api: NaisaApi
  busy: boolean
  run: (work: () => void | Promise<void>, label?: string) => void
  go: (screen: Screen) => void
  update: UpdateWorkspace
  notify: (message: string) => void
  details: (venueId: number) => void
  crowd: (venueId: number, sportId?: number) => void
  report: (venueId: number, sportId?: number) => void
  review: (venueId: number, sportId?: number) => void
  bookmark: (venueId: number, name: string) => void
  schedule: (pick: Pick, squad: Squad, input: SearchInput, duration: number) => void
}

const workspaceKey = (name: string) => `naisa:workspace:${name}`
const identityKey = ({ name, baseUrl }: Settings) => `naisa:identity:${name}:${baseUrl}`
const activeKey = ({ name, baseUrl, user }: Settings) =>
  `naisa:active:${JSON.stringify([name, baseUrl, user])}`

function loadWorkspace(name: string) {
  const saved = localStorage.getItem(workspaceKey(name))
  return saved ? readWorkspace(saved) : starterWorkspace()
}

function loadIdentity(settings: Settings): Identity | null {
  const raw = localStorage.getItem(identityKey(settings))
  return raw ? JSON.parse(raw) : null
}

export function Client({ initial, services }: { initial: Settings; services: string[] }) {
  const [settings, setSettings] = useState(initial)
  const [workspace, setWorkspace] = useState(starterWorkspace)
  const [importCount, setImportCount] = useState(0)
  const [identity, setIdentity] = useState<Identity | null>(null)
  const [selected, setSelected] = useState(0)
  const [screen, setScreen] = useState<Screen>("squads")
  const [overlay, setOverlay] = useState<Overlay | null>(null)
  const [working, setWorking] = useState("")
  const [notice, setNotice] = useState("")
  const [error, setError] = useState("")
  const [ready, setReady] = useState(false)
  const workLock = useRef(false)

  useEffect(() => {
    try {
      const saved = localStorage.getItem(activeKey(initial))
      const next: Settings = saved ? { ...initial, ...JSON.parse(saved) } : initial
      profileName(next.name)
      if (!services.includes(next.baseUrl)) next.baseUrl = initial.baseUrl
      setSettings(next)
      setWorkspace(loadWorkspace(next.name))
      setIdentity(loadIdentity(next))
    } catch {
      setError(
        "Cannot load the saved profile. Open Connection to choose another profile or import a workspace.",
      )
    } finally {
      setReady(true)
    }
  }, [initial, services])

  const api = new NaisaApi(settings.baseUrl, identity?.api_key, {
    url: "/api/naisa",
    service: settings.baseUrl,
  })
  const close = () => setOverlay(null)
  const notify = (message: string) => {
    setError("")
    setNotice(message)
  }

  const update: UpdateWorkspace = (change) => {
    const key = workspaceKey(settings.name)
    const current = localStorage.getItem(key)
    const next = change(current ? readWorkspace(current) : workspace)
    localStorage.setItem(key, JSON.stringify(next))
    setWorkspace(next)
  }

  function saveSettings(form: FormData) {
    const next: Settings = {
      name: profileName(text(form.get("profile"), "a profile name")),
      baseUrl: normalizeServiceUrl(text(form.get("base"), "a service URL")),
      user: text(form.get("user"), "a user name"),
    }
    if (!services.includes(next.baseUrl)) throw new Error("Select a service URL configured for this client")
    const nextWorkspace = loadWorkspace(next.name)
    const nextIdentity = loadIdentity(next)
    localStorage.setItem(activeKey(initial), JSON.stringify(next))
    if (next.name !== settings.name) setSelected(0)
    setSettings(next)
    setWorkspace(nextWorkspace)
    setIdentity(nextIdentity)
    notify(`Loaded profile ${next.name}`)
  }

  function saveIdentity(value: Identity) {
    localStorage.setItem(identityKey(settings), JSON.stringify(value))
    setIdentity(value)
    notify(value.client_id == null ? "Saved API key" : `Registered client ${value.client_id}`)
  }

  async function run(work: () => void | Promise<void>, label = "") {
    if (!ready || workLock.current) return
    workLock.current = true
    setError("")
    setNotice("")
    setWorking(label)
    try {
      await work()
    } catch (cause) {
      setError(displayError(cause))
    } finally {
      workLock.current = false
      setWorking("")
    }
  }

  function go(next: Screen) {
    setScreen(next)
    window.scrollTo(0, 0)
  }

  function showDetails(venueId: number) {
    run(async () => {
      const id = integer(venueId, "venue ID")
      const [venue, reviews] = await Promise.all([api.venue(id), api.reviews(id)])
      setOverlay({ type: "details", venue, reviews: reviews ?? [] })
    }, "Loading venue details")
  }

  const actions: Actions = {
    api,
    busy: !ready || Boolean(working),
    run,
    go,
    update,
    notify,
    details: showDetails,
    crowd: (venueId, sportId) =>
      run(async () => {
        const id = integer(venueId, "venue ID")
        const status = await api.crowd(id, sportId === undefined ? undefined : integer(sportId, "sport ID"))
        setOverlay({ type: "crowd", status })
      }, "Checking crowd status"),
    report: (venueId, sportId) => setOverlay({ type: "report", target: { venueId, sportId } }),
    review: (venueId, sportId) => setOverlay({ type: "review", target: { venueId, sportId } }),
    bookmark: (venueId, name) => setOverlay({ type: "bookmark", venueId, name }),
    schedule: (pick, squad, input, duration) =>
      setOverlay({ type: "schedule", pick, squad, input, duration }),
  }

  const heading = sections[screen]
  const keySummary = identity
    ? identity.client_id == null
      ? "Key saved"
      : `Client ${identity.client_id}`
    : "No API key"

  return (
    <div className="page-shell">
      <aside className="sidebar">
        <div className="brand">
          <span className="court-mark" aria-hidden="true">
            <span />
          </span>
          <div>
            <div className="brand-name">Venue Finder</div>
            <small>NAISA</small>
          </div>
        </div>
        <nav className="nav-list" aria-label="Venue Finder">
          {(Object.keys(sections) as Screen[]).map((key) => (
            <ListItemButton
              key={key}
              selected={screen === key}
              aria-label={sections[key].label}
              aria-current={screen === key ? "page" : undefined}
              onClick={() => go(key)}
            >
              <Icon of={sections[key].icon} />
              {key === "venues" ? "Compare and add" : sections[key].label}
            </ListItemButton>
          ))}
        </nav>
        <div className="sidebar-foot">
          <Icon of={ShieldCheck} />
          <span>Squads, games, and private notes stay in this browser</span>
        </div>
      </aside>
      <div>
        <header className="topbar">
          <div className="topbar-inner">
            <div className="topbar-profile" aria-label="Active profile">
              <span className={identity ? "status-dot connected" : "status-dot"} aria-hidden="true" />
              <strong>{settings.name}</strong>
              <span>·</span>
              <span>{keySummary}</span>
            </div>
            <div className="topbar-actions">
              <Button
                disabled={actions.busy}
                startIcon={<Icon of={Activity} />}
                onClick={() =>
                  run(async () => {
                    await api.health()
                    notify(`Service reachable at ${settings.baseUrl}`)
                  }, "Checking service health")
                }
              >
                Health
              </Button>
              <Button
                disabled={actions.busy}
                startIcon={<Icon of={Settings2} />}
                onClick={() => setOverlay({ type: "connection" })}
              >
                Connection
              </Button>
              <Button
                disabled={actions.busy}
                variant={identity ? "outlined" : "contained"}
                onClick={() => setOverlay({ type: "key" })}
              >
                API key
              </Button>
            </div>
          </div>
        </header>
        <main className="main-inner" aria-busy={!ready || Boolean(working)}>
          <div className="page-heading">
            <div>
              <Typography variant="h1">{heading.label}</Typography>
              <Typography color="text.secondary">{heading.guide}</Typography>
            </div>
          </div>
          {(error || working || notice) && (
            <div className="status-area">
              {error ? (
                <Alert severity="error" onClose={() => setError("")}>
                  {error}
                </Alert>
              ) : (
                <Typography role="status" variant="body2" color="text.secondary">
                  {working || notice}
                </Typography>
              )}
              {working && <LinearProgress aria-label={working} />}
            </div>
          )}
          <div key={`${identityKey(settings)}:${importCount}`}>
            <div hidden={screen !== "squads"}>
              <Squads
                workspace={workspace}
                selected={selected}
                select={setSelected}
                update={update}
                run={run}
                notify={notify}
              />
            </div>
            <div hidden={screen !== "planner"}>
              <Planner actions={actions} squads={workspace.squads} selected={selected} />
            </div>
            <div hidden={screen !== "games"}>
              <Games workspace={workspace} actions={actions} />
            </div>
            <div hidden={screen !== "venues"}>
              <Venues actions={actions} squad={workspace.squads[selected]} />
            </div>
          </div>
        </main>
      </div>

      {overlay?.type === "connection" && (
        <FormDialog title="Connection" submit="Apply settings" onClose={close} onSave={saveSettings}>
          <SelectField
            name="base"
            label="Service URL"
            defaultValue={settings.baseUrl}
            options={services.map((url) => [url, url])}
          />
          <Field name="profile" label="Profile" defaultValue={settings.name} required />
          <Field
            name="user"
            label="User name for reports and reviews"
            defaultValue={settings.user}
            required
            slotProps={{ htmlInput: { maxLength: 128 } }}
          />
          <Button onClick={() => setOverlay({ type: "import" })}>Import a desktop workspace</Button>
        </FormDialog>
      )}

      {overlay?.type === "key" && (
        <KeyDialog identity={identity} settings={settings} api={api} save={saveIdentity} close={close} />
      )}

      {overlay?.type === "import" && (
        <FormDialog
          title="Import desktop workspace"
          submit="Replace workspace"
          onClose={close}
          onSave={async (form) => {
            const file = form.get("workspace")
            if (!(file instanceof File) || !file.size) throw new Error("Choose a workspace JSON file")
            const imported = readWorkspace(await file.text())
            localStorage.setItem(workspaceKey(settings.name), JSON.stringify(imported))
            setWorkspace(imported)
            setSelected(0)
            setImportCount((count) => count + 1)
            notify(`Imported the workspace into profile ${settings.name}`)
          }}
        >
          <Typography color="text.secondary">
            This replaces the squads, games, and favorites for profile {settings.name}.
          </Typography>
          <Field
            label="Workspace JSON file"
            name="workspace"
            type="file"
            required
            slotProps={{ inputLabel: { shrink: true }, htmlInput: { accept: ".json,application/json" } }}
          />
        </FormDialog>
      )}

      {overlay?.type === "bookmark" && (
        <FormDialog
          title={`Bookmark ${overlay.name}`}
          submit="Save favorite"
          onClose={close}
          onSave={(form) => {
            update((current) => {
              if (current.favorites.some((favorite) => favorite.venue_id === overlay.venueId))
                throw new Error("This venue is already in your favorites")
              return {
                ...current,
                favorites: [
                  ...current.favorites,
                  {
                    venue_id: overlay.venueId,
                    name: overlay.name,
                    notes: String(form.get("notes") || "").trim(),
                  },
                ],
              }
            })
            notify(`Bookmarked ${overlay.name}`)
          }}
        >
          <Field name="notes" label="Private note (optional)" autoFocus multiline minRows={2} />
        </FormDialog>
      )}

      {overlay?.type === "schedule" && (
        <FormDialog
          title="Schedule pickup game"
          submit="Schedule game"
          onClose={close}
          onSave={(form) => {
            const { pick, squad, input, duration } = overlay
            const date = text(form.get("date"), "a date")
            const time = text(form.get("time"), "a time")
            update((current) => ({
              ...current,
              games: [
                ...current.games,
                {
                  game_id: crypto.randomUUID().slice(0, 8),
                  squad_name: squad.name,
                  venue_id: pick.venue.venueId,
                  venue_name: pick.venue.name,
                  sport_id: input.sportId,
                  date,
                  time,
                  duration_hours: duration,
                  players: squad.players.map((player) => player.name),
                  hourly_price: pick.price,
                  per_player_cost: costPerPlayer(pick.price, squad.players.length, duration),
                  notes: String(form.get("notes") || "").trim(),
                },
              ],
            }))
            go("games")
            notify(`Scheduled ${squad.name} at ${pick.venue.name}`)
          }}
        >
          <Typography>
            <strong>{overlay.pick.venue.name}</strong> · {overlay.duration} h ·{" "}
            {dollars(overlay.pick.perPlayer)} per player
          </Typography>
          <div className="field-grid">
            <Field
              name="date"
              label="Date"
              type="date"
              required
              defaultValue={overlay.pick.alternative?.date || overlay.input.date}
              slotProps={{ inputLabel: { shrink: true } }}
            />
            <Field
              name="time"
              label="Time"
              type="time"
              required
              defaultValue={(overlay.pick.alternative?.time || overlay.input.time).slice(0, 5)}
              slotProps={{ inputLabel: { shrink: true } }}
            />
          </div>
          <Field name="notes" label="Meetup note (optional)" multiline minRows={2} />
        </FormDialog>
      )}

      {(overlay?.type === "report" || overlay?.type === "review") && (
        <FeedbackDialog
          key={overlay.type}
          mode={overlay.type}
          target={overlay.target}
          api={api}
          user={settings.user}
          notify={notify}
          close={close}
        />
      )}

      {overlay?.type === "details" && (
        <VenueDetails venue={overlay.venue} reviews={overlay.reviews} close={close} />
      )}
      {overlay?.type === "crowd" && (
        <InfoDialog title={`Crowd status for venue ${overlay.status.venueId}`} onClose={close}>
          <Typography>{crowdSummary(overlay.status)}</Typography>
          <Typography color="text.secondary">
            Score: {overlay.status.crowdLevelScore ?? "Unknown"} · Source:{" "}
            {overlay.status.source ?? "Unknown"}
          </Typography>
          {overlay.status.latestReportAt && (
            <Typography color="text.secondary">Last report: {overlay.status.latestReportAt}</Typography>
          )}
        </InfoDialog>
      )}
    </div>
  )
}

function KeyDialog({
  identity,
  settings,
  api,
  save,
  close,
}: {
  identity: Identity | null
  settings: Settings
  api: NaisaApi
  save: (value: Identity) => void
  close: () => void
}) {
  const [key, setKey] = useState("")
  const [pending, setPending] = useState(false)
  const [error, setError] = useState("")

  async function register() {
    setPending(true)
    setError("")
    try {
      const result = await api.register()
      if (!result?.apiKey) throw new Error("The service did not return an API key")
      save({ client_id: result.id ?? null, api_key: result.apiKey })
      close()
    } catch (cause) {
      setError(displayError(cause))
      setPending(false)
    }
  }

  return (
    <Dialog
      open
      maxWidth="sm"
      fullWidth
      onClose={() => {
        if (!pending) close()
      }}
      aria-labelledby="key-title"
    >
      <form
        onSubmit={(event) => {
          event.preventDefault()
          try {
            save({ client_id: null, api_key: text(key, "an API key") })
            close()
          } catch (cause) {
            setError(displayError(cause))
          }
        }}
      >
        <DialogTitle id="key-title">API key</DialogTitle>
        <DialogContent dividers>
          <div className="form-stack">
            <Typography color="text.secondary" className="overflow-text">
              Profile {settings.name} · {settings.baseUrl}
            </Typography>
            {identity && (
              <Typography>
                {identity.client_id == null ? "Saved key" : `Client ${identity.client_id}`} ·{" "}
                {identity.api_key.slice(0, 8)}…
              </Typography>
            )}
            <Typography color="text.secondary">
              Paste an existing API key or register a new client if the service issues keys.
            </Typography>
            <Field
              label="Existing API key"
              type="password"
              value={key}
              onChange={(event) => setKey(event.target.value)}
              autoComplete="off"
              disabled={pending}
              autoFocus
            />
            {error && <Alert severity="error">{error}</Alert>}
          </div>
        </DialogContent>
        <DialogActions sx={{ flexWrap: "wrap" }}>
          <Button onClick={close} disabled={pending}>
            Cancel
          </Button>
          <Button type="button" variant="outlined" loading={pending} onClick={register}>
            Register new key
          </Button>
          <Button type="submit" variant="contained" disabled={pending || !key.trim()}>
            Save existing key
          </Button>
        </DialogActions>
      </form>
    </Dialog>
  )
}

function FeedbackDialog({
  mode,
  target,
  api,
  user,
  notify,
  close,
}: {
  mode: "report" | "review"
  target: VenueTarget
  api: NaisaApi
  user: string
  notify: (message: string) => void
  close: () => void
}) {
  return (
    <FormDialog
      title={
        mode === "report" ? `Report crowd for venue ${target.venueId}` : `Review venue ${target.venueId}`
      }
      submit={mode === "report" ? "Submit report" : "Save review"}
      onClose={close}
      onSave={async (form) => {
        const id = integer(target.venueId, "venue ID")
        const sport = form.get("sport")
        const sportId = sport ? integer(sport, "sport ID") : undefined
        if (mode === "report") {
          const result = await api.report(id, user, form.get("level") as CrowdLevel, sportId)
          notify(`Saved crowd report ${result.id} as ${user}`)
        } else {
          const result = await api.review(
            id,
            user,
            integer(form.get("rating"), "rating", 1, 5),
            text(form.get("comment"), "a comment"),
            sportId,
          )
          notify(`Saved review ${result.id} as ${user}`)
        }
      }}
    >
      {mode === "report" ? (
        <SelectField
          label="Crowd level"
          name="level"
          defaultValue="MODERATE"
          options={crowdLevels.map((value) => [value, sentenceCase(value)])}
        />
      ) : (
        <SelectField
          label="Rating"
          name="rating"
          defaultValue="5"
          options={["1", "2", "3", "4", "5"].map((value) => [value, `${value} of 5`])}
        />
      )}
      <Field
        label="Sport ID (optional)"
        name="sport"
        defaultValue={target.sportId ?? ""}
        type="number"
        slotProps={{ htmlInput: { min: 1 } }}
      />
      {mode === "review" && (
        <Field
          label="Comment"
          name="comment"
          multiline
          minRows={3}
          required
          slotProps={{ htmlInput: { maxLength: 2000 } }}
        />
      )}
      <Typography variant="body2" color="text.secondary">
        Submitting as {user}
      </Typography>
    </FormDialog>
  )
}

function VenueDetails({ venue, reviews, close }: { venue: Venue; reviews: Review[]; close: () => void }) {
  return (
    <InfoDialog title={venue.name} onClose={close}>
      <div>
        <Typography>{venue.address}</Typography>
        <Typography color="text.secondary" variant="body2">
          ID {venue.venueId} · {venue.latitude}, {venue.longitude} · {venue.timezone}
        </Typography>
      </div>
      <Typography variant="h3">Sports</Typography>
      {venue.sports?.length ? (
        <DataTable
          label="Sports"
          headings={["Sport", "ID", "Hourly price", "Indoor", "Lights"]}
          rows={venue.sports.map((sport) => ({
            key: sport.sportId,
            cells: [
              sport.name,
              sport.sportId,
              dollars(sport.hourlyPrice),
              yesNo(sport.isIndoor),
              yesNo(sport.hasLighting),
            ],
          }))}
        />
      ) : (
        <Empty>No sports listed</Empty>
      )}
      <Typography variant="h3">Opening hours</Typography>
      {venue.openingIntervals?.length ? (
        <DataTable
          label="Opening hours"
          headings={["Day", "Opens", "Closes"]}
          rows={venue.openingIntervals.map((interval, index) => ({
            key: index,
            cells: [sentenceCase(interval.dayOfWeek), interval.opensAt, interval.closesAt],
          }))}
        />
      ) : (
        <Empty>No opening hours listed</Empty>
      )}
      <Typography variant="h3">Recent reviews ({reviews.length})</Typography>
      {reviews.length ? (
        <ul className="list-reset">
          {reviews.slice(0, 5).map((review, index) => (
            <li key={review.id ?? index}>
              <strong>{review.rating}/5</strong> {review.comment}
            </li>
          ))}
        </ul>
      ) : (
        <Empty>No reviews yet</Empty>
      )}
    </InfoDialog>
  )
}

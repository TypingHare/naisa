"use client"

import { useState, type FormEvent } from "react"
import { Button, Checkbox, FormControlLabel, Typography } from "@mui/material"
import { ArrowUpRight, Search } from "lucide-react"
import { alternativeChanges, type AlternativeChange, type SearchInput, type VenueSearch } from "../lib/api"
import { integer, number, text } from "../lib/input"
import { farthest, type Pick, planSquad, tradeoff } from "../lib/planner"
import { dollars, type Squad } from "../lib/workspace"
import type { Actions } from "./client"
import { crowdLabel, DataTable, Empty, Field, Icon, Panel, SelectField, yesNo } from "./ui"

const changeLabels: Record<AlternativeChange, string> = {
  TIME: "Time",
  MAX_DISTANCE: "Travel limit",
  BUDGET: "Budget",
  DATE: "Date",
}

type Planned = { kind: "ranked"; input: SearchInput; squad: Squad; duration: number; picks: Pick[] }
type SearchResult = { kind: "search"; venues: VenueSearch[]; input: SearchInput }

function tomorrow() {
  const today = new Intl.DateTimeFormat("sv-SE", { timeZone: "America/New_York" }).format(new Date())
  return new Date(Date.parse(today) + 86_400_000).toISOString().slice(0, 10)
}

export function Planner({
  actions,
  squads,
  selected,
}: {
  actions: Actions
  squads: Squad[]
  selected: number
}) {
  const [fallback, setFallback] = useState(true)
  const [result, setResult] = useState<Planned | SearchResult | null>(null)
  const [selectedId, setSelectedId] = useState<number | null>(null)

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const button = (event.nativeEvent as SubmitEvent).submitter
    actions.run(async () => {
      const squad = squads[integer(form.get("squad"), "squad", 0)]
      if (!squad?.players.length) throw new Error("Select a squad with at least one player")
      const input: SearchInput = {
        members: squad.players.map(({ latitude, longitude }) => ({ latitude, longitude })),
        sportId: squad.sport_id,
        maxDistance: squad.max_km,
        budget: squad.budget,
        date: text(form.get("date"), "a date"),
        time: text(form.get("time"), "a time"),
      }
      if (button?.getAttribute("value") === "search") {
        const venues = await actions.api.search(input)
        setResult({ kind: "search", venues, input })
        return
      }
      const duration = number(form.get("duration"), "session length", Number.MIN_VALUE)
      const top = integer(form.get("top"), "result limit")
      const changes = fallback ? alternativeChanges.filter((change) => form.has(change)) : []
      const picks = await planSquad(actions.api, input, squad, duration, top, changes)
      setSelectedId(picks[0]?.venue.venueId ?? null)
      setResult({ kind: "ranked", picks, input, squad, duration })
    }, "Searching venues")
  }

  const pick =
    result?.kind === "ranked" ? result.picks.find(({ venue }) => venue.venueId === selectedId) : undefined
  const count = result?.kind === "ranked" ? result.picks.length : result?.venues.length
  const venueCount = count ? `${count} ${count === 1 ? "venue" : "venues"}` : undefined

  return (
    <div className="section-stack">
      <Panel title="Game details" hint="The service uses New York time for venue searches">
        {squads.length ? (
          <form className="form-stack" onSubmit={search}>
            <div className="field-grid">
              <SelectField
                key={selected}
                name="squad"
                label="Squad"
                defaultValue={String(selected)}
                options={squads.map((squad, index) => [String(index), squad.name])}
              />
              <Field
                name="date"
                label="Date"
                type="date"
                defaultValue={tomorrow()}
                required
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <Field
                name="time"
                label="Time"
                type="time"
                defaultValue="14:00"
                required
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <Field
                name="duration"
                label="Session length (hours)"
                type="number"
                defaultValue="1.5"
                required
                slotProps={{ htmlInput: { min: 0.01, step: "any" } }}
              />
              <Field
                name="top"
                label="Result limit"
                type="number"
                defaultValue="8"
                required
                slotProps={{ htmlInput: { min: 1 } }}
              />
            </div>
            <div>
              <div className="checks">
                <FormControlLabel
                  control={
                    <Checkbox
                      checked={fallback}
                      onChange={(event) => setFallback(event.target.checked)}
                      size="small"
                    />
                  }
                  label="Find alternatives if no venue matches"
                />
              </div>
              {fallback && (
                <div className="checks" role="group" aria-label="Allowed changes">
                  {alternativeChanges.map((change) => (
                    <FormControlLabel
                      key={change}
                      control={<Checkbox name={change} defaultChecked size="small" />}
                      label={changeLabels[change]}
                    />
                  ))}
                </div>
              )}
            </div>
            <div className="actions">
              <Button
                type="submit"
                value="rank"
                variant="contained"
                startIcon={<Icon of={Search} />}
                loading={actions.busy}
              >
                Find and rank venues
              </Button>
              <Button type="submit" value="search" variant="outlined" formNoValidate disabled={actions.busy}>
                Search only
              </Button>
            </div>
          </form>
        ) : (
          <Empty>
            <Button onClick={() => actions.go("squads")} endIcon={<Icon of={ArrowUpRight} />}>
              Create a squad to plan a game
            </Button>
          </Empty>
        )}
      </Panel>

      <Panel
        title={result?.kind === "search" ? "Search results" : "Venue rankings"}
        hint={
          venueCount && (result?.kind === "ranked" ? `${venueCount} · Lower scores are better` : venueCount)
        }
      >
        {!count && (
          <Empty>
            {result ? "No venues match these settings" : "Search for venues to see how they compare"}
          </Empty>
        )}
        {result?.kind === "search" && result.venues.length > 0 && (
          <DataTable
            label="Search results"
            headings={[
              "Venue",
              "ID",
              { label: "Farthest (km)", numeric: true },
              { label: "Hourly price", numeric: true },
              "Indoor",
              "Lights",
            ]}
            rows={result.venues.map((venue) => ({
              key: venue.venueId,
              cells: [
                <Button onClick={() => actions.details(venue.venueId)} disabled={actions.busy}>
                  {venue.name}
                </Button>,
                venue.venueId,
                farthest(venue).toFixed(2),
                dollars(venue.hourlyPrice),
                yesNo(venue.isIndoor),
                yesNo(venue.hasLighting),
              ],
            }))}
          />
        )}
        {result?.kind === "ranked" && result.picks.length > 0 && (
          <DataTable
            label="Venue rankings"
            headings={[
              "Venue",
              { label: "Score", numeric: true },
              { label: "Per player", numeric: true },
              { label: "Farthest (km)", numeric: true },
              { label: "Spread (km)", numeric: true },
              "Crowd",
              "Rating",
            ]}
            rows={result.picks.map((entry) => ({
              key: entry.venue.venueId,
              selected: entry.venue.venueId === selectedId,
              cells: [
                <div>
                  <Button
                    aria-pressed={entry.venue.venueId === selectedId}
                    onClick={() => setSelectedId(entry.venue.venueId)}
                  >
                    {entry.venue.name}
                  </Button>
                  {entry.alternative && (
                    <Typography display="block" variant="caption" color="text.secondary">
                      {tradeoff(entry.alternative, result.input)}
                    </Typography>
                  )}
                </div>,
                entry.score.toFixed(3),
                dollars(entry.perPlayer),
                entry.max.toFixed(2),
                entry.spread.toFixed(2),
                crowdLabel(entry.crowd?.crowdLevel),
                entry.rating == null ? "No ratings" : `${entry.rating.toFixed(1)}/5 (${entry.reviewCount})`,
              ],
            }))}
          />
        )}
        {pick && result?.kind === "ranked" && (
          <div className="detail-box">
            <div>
              <Typography variant="h3">{pick.venue.name}</Typography>
              <Typography variant="body2" color="text.secondary">
                ID {pick.venue.venueId} · {dollars(pick.price)}/h · {pick.average.toFixed(2)} km average
                travel · Indoor: {yesNo(pick.venue.isIndoor)} · Lights: {yesNo(pick.venue.hasLighting)}
              </Typography>
            </div>
            <div className="actions">
              <Button
                variant="contained"
                onClick={() => actions.schedule(pick, result.squad, result.input, result.duration)}
              >
                Schedule game
              </Button>
              <Button
                variant="outlined"
                onClick={() => actions.bookmark(pick.venue.venueId, pick.venue.name)}
              >
                Bookmark
              </Button>
              <Button onClick={() => actions.details(pick.venue.venueId)} disabled={actions.busy}>
                Details and reviews
              </Button>
              <Button onClick={() => actions.report(pick.venue.venueId, result.input.sportId)}>
                Report crowd
              </Button>
              <Button onClick={() => actions.review(pick.venue.venueId, result.input.sportId)}>
                Leave review
              </Button>
            </div>
          </div>
        )}
      </Panel>
    </div>
  )
}

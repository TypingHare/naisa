"use client"

import { useState, type FormEvent } from "react"
import { Button, Checkbox, FormControlLabel, Typography } from "@mui/material"
import { type Comparison } from "../lib/api"
import { integer, number, parsePoint, point, sportOffering, text, venueIds } from "../lib/input"
import { dollars, midpoint, type Squad } from "../lib/workspace"
import type { Actions } from "./client"
import { crowdLabel, DataTable, Empty, Field, Panel, SelectField, yesNo } from "./ui"

export function Venues({ actions, squad }: { actions: Actions; squad?: Squad }) {
  const [origin, setOrigin] = useState("40.8075,-73.9626")
  const [comparison, setComparison] = useState<Comparison | null>(null)
  const [created, setCreated] = useState<number | null>(null)
  const [venueId, setVenueId] = useState("")
  const [sportId, setSportId] = useState("")

  const compare = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    actions.run(async () => {
      const ids = venueIds(
        text(form.get("ids"), "venue IDs")
          .split(",")
          .map((part) => part.trim())
          .filter(Boolean),
      )
      setComparison(
        await actions.api.compare(ids, integer(form.get("sport"), "sport ID"), parsePoint(origin)),
      )
    }, "Comparing venues")
  }

  const create = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    actions.run(async () => {
      const name = text(form.get("name"), "a venue name")
      const sportRaw = String(form.get("sportId") ?? "").trim()
      const priceRaw = String(form.get("hourlyPrice") ?? "").trim()
      const indoorRaw = String(form.get("isIndoor") ?? "unset")
      const lightingRaw = String(form.get("hasLighting") ?? "unset")
      const offering = sportOffering({
        sportId: sportRaw ? integer(sportRaw, "sport ID") : undefined,
        hourlyPrice: priceRaw ? number(priceRaw, "hourly price", 0) : undefined,
        isIndoor: indoorRaw === "unset" ? undefined : indoorRaw === "true",
        hasLighting: lightingRaw === "unset" ? undefined : lightingRaw === "true",
      })
      const { id } = await actions.api.createVenue({
        name,
        address: text(form.get("address"), "an address"),
        timezone: text(form.get("timezone"), "a time zone"),
        ...point(form.get("latitude"), form.get("longitude")),
        ...offering,
      })
      setCreated(id)
      if (form.has("bookmark"))
        actions.update((current) => ({
          ...current,
          favorites: [...current.favorites, { venue_id: id, name, notes: "" }],
        }))
      actions.notify(`Created ${name} (ID ${id})`)
    }, "Creating venue")
  }

  const rows = comparison?.venueComparisonResponses ?? []
  return (
    <div className="section-stack">
      <Panel title="Compare venues" hint="Compare 2 to 5 venues for one sport">
        <div className="section-stack">
          <form className="form-stack" onSubmit={compare}>
            <div className="field-grid">
              <Field
                name="ids"
                label="Venue IDs"
                defaultValue="2,7,18"
                helperText="Separate IDs with commas"
                required
              />
              <Field
                name="sport"
                label="Sport ID"
                type="number"
                defaultValue="3"
                required
                slotProps={{ htmlInput: { min: 1 } }}
              />
              <Field
                label="Start latitude, longitude"
                value={origin}
                onChange={(event) => setOrigin(event.target.value)}
                required
              />
            </div>
            <div className="actions">
              <Button variant="contained" type="submit" disabled={actions.busy}>
                Compare
              </Button>
              <Button
                variant="outlined"
                disabled={!squad?.players.length}
                onClick={() => {
                  if (!squad) return
                  const { latitude, longitude } = midpoint(squad.players)
                  setOrigin(`${latitude},${longitude}`)
                }}
              >
                Use squad midpoint
              </Button>
            </div>
          </form>
          {comparison && (
            <div className="metric-grid">
              {(
                [
                  ["Nearest first", comparison.nearestVenueIds],
                  ["Cheapest first", comparison.cheapestVenueIds],
                  ["Least crowded first", comparison.leastCrowdedVenueIds],
                ] as const
              ).map(([label, ids]) => (
                <div className="metric" key={label}>
                  <span>{label}</span>
                  <strong>
                    {ids?.length
                      ? ids.map((id) => rows.find((row) => row.venueId === id)?.name || `ID ${id}`).join(", ")
                      : "Unavailable"}
                  </strong>
                </div>
              ))}
            </div>
          )}
          {comparison &&
            (rows.length > 0 ? (
              <DataTable
                label="Venue comparison"
                headings={[
                  "Venue",
                  { label: "Distance (km)", numeric: true },
                  { label: "Hourly price", numeric: true },
                  "Indoor",
                  "Open now",
                  "Crowd",
                ]}
                rows={rows.map((row) => ({
                  key: row.venueId,
                  cells: [
                    <div>
                      <Button onClick={() => actions.details(row.venueId)} disabled={actions.busy}>
                        {row.name}
                      </Button>
                      <Typography display="block" variant="caption" color="text.secondary">
                        ID {row.venueId}
                      </Typography>
                    </div>,
                    row.distanceKm.toFixed(2),
                    dollars(row.hourlyPrice),
                    yesNo(row.isIndoor),
                    yesNo(row.openNow),
                    crowdLabel(row.crowdLevel),
                  ],
                }))}
              />
            ) : (
              <Empty>No venues to compare</Empty>
            ))}
        </div>
      </Panel>

      <Panel title="Add a venue" hint="Submit a venue that is missing from the service">
        <form className="form-stack" onSubmit={create}>
          <div className="field-grid">
            <Field name="name" label="Venue name" required slotProps={{ htmlInput: { maxLength: 255 } }} />
            <Field name="address" label="Address" required slotProps={{ htmlInput: { maxLength: 255 } }} />
            <Field
              name="latitude"
              label="Latitude"
              type="number"
              defaultValue="40.8075"
              required
              slotProps={{ htmlInput: { min: -90, max: 90, step: "any" } }}
            />
            <Field
              name="longitude"
              label="Longitude"
              type="number"
              defaultValue="-73.9626"
              required
              slotProps={{ htmlInput: { min: -180, max: 180, step: "any" } }}
            />
            <Field
              name="timezone"
              label="Time zone"
              defaultValue="America/New_York"
              required
              slotProps={{ htmlInput: { maxLength: 32 } }}
            />
            <Field
              name="sportId"
              label="Sport ID (optional)"
              type="number"
              helperText="Add an initial sport offering"
              slotProps={{ htmlInput: { min: 1 } }}
            />
            <Field
              name="hourlyPrice"
              label="Hourly price ($)"
              type="number"
              helperText="Required with Sport ID"
              slotProps={{ htmlInput: { min: 0, step: "0.01" } }}
            />
            <SelectField
              name="isIndoor"
              label="Indoor / outdoor"
              defaultValue="unset"
              helperText="Required with Sport ID"
              options={[
                ["unset", "Not set"],
                ["true", "Indoor"],
                ["false", "Outdoor"],
              ]}
            />
            <SelectField
              name="hasLighting"
              label="Lighting (optional)"
              defaultValue="unset"
              options={[
                ["unset", "Unknown"],
                ["true", "Yes"],
                ["false", "No"],
              ]}
            />
          </div>
          <div className="form-footer">
            <FormControlLabel
              className="checks"
              control={<Checkbox name="bookmark" defaultChecked size="small" />}
              label="Save to favorites"
            />
            <Button variant="contained" type="submit" disabled={actions.busy}>
              Create venue
            </Button>
          </div>
        </form>
        {created != null && (
          <Button onClick={() => actions.details(created)} disabled={actions.busy}>
            View venue {created}
          </Button>
        )}
      </Panel>

      <Panel title="Look up a venue">
        <form
          className="form-stack"
          onSubmit={(event) => {
            event.preventDefault()
            actions.details(Number(venueId))
          }}
        >
          <div className="field-grid">
            <Field
              label="Venue ID"
              value={venueId}
              onChange={(event) => setVenueId(event.target.value)}
              type="number"
              required
              slotProps={{ htmlInput: { min: 1 } }}
            />
            <Field
              label="Sport ID (optional)"
              value={sportId}
              onChange={(event) => setSportId(event.target.value)}
              type="number"
              slotProps={{ htmlInput: { min: 1 } }}
            />
          </div>
          <div className="actions">
            <Button variant="outlined" type="submit" disabled={actions.busy}>
              Venue details
            </Button>
            <Button
              disabled={actions.busy || !venueId}
              onClick={() => actions.crowd(Number(venueId), sportId ? Number(sportId) : undefined)}
            >
              Crowd status
            </Button>
            <Button
              disabled={actions.busy || !venueId}
              onClick={() => actions.report(Number(venueId), sportId ? Number(sportId) : undefined)}
            >
              Report crowd
            </Button>
            <Button
              disabled={actions.busy || !venueId}
              onClick={() => actions.review(Number(venueId), sportId ? Number(sportId) : undefined)}
            >
              Leave review
            </Button>
          </div>
        </form>
      </Panel>
    </div>
  )
}

"use client"

import { useState, type FormEvent } from "react"
import {
  Button,
  Checkbox,
  FormControlLabel,
  IconButton,
  ListItemButton,
  ListItemText,
  Typography,
} from "@mui/material"
import { Plus, Trash2, Users } from "lucide-react"
import { crowdLevels, type CrowdLevel } from "../lib/api"
import { integer, number, point, text } from "../lib/input"
import { newSquad, preferences, type Player, type Squad, type Workspace } from "../lib/workspace"
import { DataTable, Empty, Field, FormDialog, Icon, Panel, SelectField, sentenceCase } from "./ui"

export type UpdateWorkspace = (update: (workspace: Workspace) => Workspace) => void

export function Squads({
  workspace,
  selected,
  select,
  update,
  run,
  notify,
}: {
  workspace: Workspace
  selected: number
  select: (index: number) => void
  update: UpdateWorkspace
  run: (work: () => void) => void
  notify: (message: string) => void
}) {
  const [dialog, setDialog] = useState<"new" | "delete" | null>(null)
  const squad = workspace.squads[selected]
  const replace = (next: Squad) =>
    update((current) => ({
      ...current,
      squads: current.squads.map((item, index) => (index === selected ? next : item)),
    }))
  const close = () => setDialog(null)

  return (
    <div className="squad-layout">
      <Panel
        title="Saved squads"
        action={
          <Button
            aria-label="New squad"
            variant="outlined"
            startIcon={<Icon of={Plus} />}
            onClick={() => setDialog("new")}
          >
            New
          </Button>
        }
      >
        {workspace.squads.length ? (
          <div className="squad-list" aria-label="Saved squads">
            {workspace.squads.map((item, index) => (
              <ListItemButton
                key={index}
                selected={index === selected}
                aria-pressed={index === selected}
                onClick={() => select(index)}
              >
                <Icon of={Users} />
                <ListItemText
                  primary={item.name}
                  secondary={`${item.players.length} ${item.players.length === 1 ? "player" : "players"}`}
                />
              </ListItemButton>
            ))}
          </div>
        ) : (
          <Empty>Create a squad to save players and plan games</Empty>
        )}
        {squad && (
          <>
            <div className="rule" />
            <Button color="error" startIcon={<Icon of={Trash2} />} onClick={() => setDialog("delete")}>
              Delete squad
            </Button>
          </>
        )}
      </Panel>

      {squad && (
        <div className="section-stack" key={selected}>
          <SquadDefaults
            key={JSON.stringify({ ...squad, players: [] })}
            squad={squad}
            onSave={(next) => {
              replace(next)
              notify(`Saved defaults for ${next.name}`)
            }}
            run={run}
          />
          <Roster players={squad.players} onChange={(players) => replace({ ...squad, players })} run={run} />
        </div>
      )}

      {dialog === "new" && (
        <FormDialog
          title="New squad"
          submit="Create squad"
          onClose={close}
          onSave={(form) => {
            const squad = newSquad(text(form.get("name"), "a squad name"))
            update((current) => ({ ...current, squads: [...current.squads, squad] }))
            select(workspace.squads.length)
          }}
        >
          <Field name="name" label="Squad name" required autoFocus />
        </FormDialog>
      )}
      {dialog === "delete" && squad && (
        <FormDialog
          title={`Delete ${squad.name}?`}
          submit="Delete squad"
          onClose={close}
          onSave={() => {
            update((current) => ({
              ...current,
              squads: current.squads.filter((_, index) => index !== selected),
            }))
            select(Math.max(0, selected - 1))
          }}
        >
          <Typography color="text.secondary">
            This removes the squad and its roster from this profile.
          </Typography>
        </FormDialog>
      )}
    </div>
  )
}

function SquadDefaults({
  squad,
  onSave,
  run,
}: {
  squad: Squad
  onSave: (squad: Squad) => void
  run: (work: () => void) => void
}) {
  const save = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    run(() =>
      onSave({
        ...squad,
        name: text(form.get("name"), "a squad name"),
        sport_id: integer(form.get("sport"), "sport ID"),
        max_km: number(form.get("distance"), "distance limit", 0),
        budget: number(form.get("budget"), "hourly budget", 0),
        preference: form.get("preference") as Squad["preference"],
        max_crowd: (form.get("crowd") === "any" ? null : form.get("crowd")) as CrowdLevel | null,
        indoor_only: form.has("indoor"),
        lit_only: form.has("lighting"),
      }),
    )
  }

  return (
    <Panel title="Squad defaults" hint="The planner uses these settings for each new search">
      <form className="form-stack" onSubmit={save}>
        <div className="field-grid">
          <Field name="name" label="Squad name" required defaultValue={squad.name} />
          <Field
            name="sport"
            label="Sport ID"
            type="number"
            required
            defaultValue={squad.sport_id}
            slotProps={{ htmlInput: { min: 1 } }}
          />
          <Field
            name="distance"
            label="Travel limit (km per player)"
            type="number"
            required
            defaultValue={squad.max_km}
            slotProps={{ htmlInput: { min: 0, step: "any" } }}
          />
          <Field
            name="budget"
            label="Hourly budget ($)"
            type="number"
            required
            defaultValue={squad.budget}
            slotProps={{ htmlInput: { min: 0, step: "any" } }}
          />
          <SelectField
            name="preference"
            label="Rank by"
            defaultValue={squad.preference}
            options={preferences.map((value) => [value, sentenceCase(value)])}
          />
          <SelectField
            name="crowd"
            label="Max crowd"
            defaultValue={squad.max_crowd || "any"}
            options={[
              ["any", "Any level"],
              ...crowdLevels.map((value) => [value, sentenceCase(value)] as const),
            ]}
          />
        </div>
        <div className="form-footer">
          <div className="checks">
            <FormControlLabel
              control={<Checkbox name="indoor" defaultChecked={squad.indoor_only} size="small" />}
              label="Indoor only"
            />
            <FormControlLabel
              control={<Checkbox name="lighting" defaultChecked={squad.lit_only} size="small" />}
              label="Lights only"
            />
          </div>
          <Button variant="contained" type="submit">
            Save squad
          </Button>
        </div>
      </form>
    </Panel>
  )
}

function playerMark(index: number) {
  return index < 26 ? String.fromCharCode(65 + index) : String(index + 1)
}

function Roster({
  players,
  onChange,
  run,
}: {
  players: Player[]
  onChange: (players: Player[]) => void
  run: (work: () => void) => void
}) {
  const add = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const nameInput = event.currentTarget.elements.namedItem("name") as HTMLInputElement
    run(() => {
      const name = text(form.get("name"), "a player name")
      const coordinates = point(form.get("lat"), form.get("lon"))
      onChange([...players, { name, ...coordinates }])
      nameInput.value = ""
      nameInput.focus()
    })
  }
  return (
    <Panel title="Player roster" hint="The service checks travel distance from each starting location">
      {players.length > 0 ? (
        <div className="roster-layout">
          <div className="roster-table">
            <DataTable
              label="Player roster"
              headings={[
                "Player",
                { label: "Latitude", numeric: true },
                { label: "Longitude", numeric: true },
                "Actions",
              ]}
              rows={players.map((player, index) => ({
                key: index,
                cells: [
                  <span className="roster-name">
                    <span className="roster-badge" aria-hidden="true">
                      {playerMark(index)}
                    </span>
                    {player.name}
                  </span>,
                  player.latitude.toFixed(5),
                  player.longitude.toFixed(5),
                  <IconButton
                    size="small"
                    aria-label={`Remove ${player.name}`}
                    onClick={() => run(() => onChange(players.filter((_, position) => index !== position)))}
                  >
                    <Icon of={Trash2} />
                  </IconButton>,
                ],
              }))}
            />
          </div>
          <RosterPlot players={players} />
        </div>
      ) : (
        <Empty>Add at least one player to search for venues</Empty>
      )}
      <div className="rule" />
      <form className="form-stack" onSubmit={add}>
        <div className="field-grid">
          <Field name="name" label="Player name" required />
          <Field
            name="lat"
            label="Latitude"
            type="number"
            required
            defaultValue="40.8075"
            slotProps={{ htmlInput: { step: "any", min: -90, max: 90 } }}
          />
          <Field
            name="lon"
            label="Longitude"
            type="number"
            required
            defaultValue="-73.9626"
            slotProps={{ htmlInput: { step: "any", min: -180, max: 180 } }}
          />
        </div>
        <div className="actions">
          <Button variant="outlined" type="submit" startIcon={<Icon of={Plus} />}>
            Add player
          </Button>
        </div>
      </form>
    </Panel>
  )
}

function RosterPlot({ players }: { players: Player[] }) {
  const lat = players.map((player) => player.latitude)
  const lon = players.map((player) => player.longitude)
  const scale = (value: number, values: number[]) => {
    const low = Math.min(...values)
    const high = Math.max(...values)
    return high === low ? 50 : 12 + (76 * (value - low)) / (high - low)
  }
  return (
    <figure className="plot">
      <div className="plot-stage" aria-hidden="true">
        {players.map((player, index) => (
          <span
            key={index}
            title={player.name}
            className="roster-badge plot-mark"
            style={{
              left: `${scale(player.longitude, lon)}%`,
              top: `${100 - scale(player.latitude, lat)}%`,
            }}
          >
            {playerMark(index)}
          </span>
        ))}
      </div>
      <figcaption>Relative starting positions · North up</figcaption>
    </figure>
  )
}

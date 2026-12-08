"use client"

import { useState } from "react"
import { Button, Typography } from "@mui/material"
import { RefreshCw } from "lucide-react"
import type { CrowdStatus } from "../lib/api"
import { dollars, formatInvite, type Workspace } from "../lib/workspace"
import type { Actions } from "./client"
import { crowdSummary, DataTable, Empty, FormDialog, Icon, InfoDialog, Panel } from "./ui"

export function Games({ workspace, actions }: { workspace: Workspace; actions: Actions }) {
  const [statuses, setStatuses] = useState<Record<number, CrowdStatus>>({})
  const [invite, setInvite] = useState("")
  const [copied, setCopied] = useState(false)
  const [deleteItem, setDeleteItem] = useState<{ game: string } | { favorite: number } | null>(null)

  const refresh = () =>
    actions.run(async () => {
      const results = await Promise.allSettled(
        workspace.favorites.map(async ({ venue_id }) => {
          return [venue_id, await actions.api.crowd(venue_id)] as const
        }),
      )
      const next = Object.fromEntries(
        results.flatMap((result) => (result.status === "fulfilled" ? [result.value] : [])),
      )
      setStatuses(next)
      const failed = results.find((result) => result.status === "rejected")
      if (failed) throw failed.reason
      actions.notify("Updated crowd status")
    }, "Checking crowd status")

  return (
    <div className="section-stack">
      <Panel title="Scheduled games" hint="Copy an invite to share the venue, time, roster, and cost split">
        {workspace.games.length ? (
          <DataTable
            label="Scheduled games"
            headings={["Game", "When", { label: "Per player", numeric: true }, "Actions"]}
            rows={workspace.games.map((game) => ({
              key: game.game_id,
              cells: [
                <div>
                  <Typography variant="body2" fontWeight={600}>
                    {game.squad_name}
                  </Typography>
                  <Typography variant="body2" color="text.secondary">
                    {game.venue_name} · ID {game.venue_id} · Game {game.game_id}
                  </Typography>
                  {game.notes && (
                    <Typography variant="caption" color="text.secondary" className="overflow-text">
                      {game.notes}
                    </Typography>
                  )}
                </div>,
                <div>
                  {game.date} · {game.time}
                  <Typography variant="caption" display="block" color="text.secondary">
                    {game.duration_hours} h
                  </Typography>
                </div>,
                dollars(game.per_player_cost),
                <div className="actions">
                  <Button
                    onClick={async () => {
                      const value = formatInvite(game)
                      setCopied(false)
                      setInvite(value)
                      try {
                        await navigator.clipboard.writeText(value)
                        setCopied(true)
                      } catch {
                        // The invite remains available for manual copy.
                      }
                    }}
                  >
                    Copy invite
                  </Button>
                  <Button onClick={() => actions.report(game.venue_id, game.sport_id)}>Report crowd</Button>
                  <Button onClick={() => actions.review(game.venue_id, game.sport_id)}>Leave review</Button>
                  <Button color="error" onClick={() => setDeleteItem({ game: game.game_id })}>
                    Delete game
                  </Button>
                </div>,
              ],
            }))}
          />
        ) : (
          <Empty>
            No games scheduled. Choose a ranked venue in the{" "}
            <Button onClick={() => actions.go("planner")}>planner</Button>
          </Empty>
        )}
      </Panel>
      <Panel
        title="Favorite venues"
        action={
          <Button
            onClick={refresh}
            variant="outlined"
            startIcon={<Icon of={RefreshCw} />}
            disabled={!workspace.favorites.length || actions.busy}
          >
            Refresh crowd
          </Button>
        }
      >
        {workspace.favorites.length ? (
          <DataTable
            label="Favorite venues"
            headings={["Venue", "Crowd", "Private note", "Actions"]}
            rows={workspace.favorites.map((favorite) => ({
              key: favorite.venue_id,
              cells: [
                <div>
                  <Typography variant="body2" fontWeight={600}>
                    {favorite.name}
                  </Typography>
                  <Typography variant="caption" color="text.secondary">
                    ID {favorite.venue_id}
                  </Typography>
                </div>,
                statuses[favorite.venue_id] ? crowdSummary(statuses[favorite.venue_id]) : "Not checked",
                favorite.notes || "—",
                <div className="actions">
                  <Button onClick={() => actions.details(favorite.venue_id)} disabled={actions.busy}>
                    Details and reviews
                  </Button>
                  <Button color="error" onClick={() => setDeleteItem({ favorite: favorite.venue_id })}>
                    Remove
                  </Button>
                </div>,
              ],
            }))}
          />
        ) : (
          <Empty>Bookmark a venue in the planner to keep it here</Empty>
        )}
      </Panel>
      {invite && (
        <InfoDialog title={copied ? "Invite copied" : "Game invite"} onClose={() => setInvite("")}>
          <pre className="invite">{invite}</pre>
        </InfoDialog>
      )}
      {deleteItem && (
        <FormDialog
          title={"game" in deleteItem ? "Delete this game?" : "Remove this favorite?"}
          submit={"game" in deleteItem ? "Delete game" : "Remove favorite"}
          onClose={() => setDeleteItem(null)}
          onSave={() => {
            actions.update((current) => ({
              ...current,
              games:
                "game" in deleteItem
                  ? current.games.filter((game) => game.game_id !== deleteItem.game)
                  : current.games,
              favorites:
                "favorite" in deleteItem
                  ? current.favorites.filter((favorite) => favorite.venue_id !== deleteItem.favorite)
                  : current.favorites,
            }))
          }}
        />
      )}
    </div>
  )
}

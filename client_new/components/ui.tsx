"use client"

import { useId, useState, type FormEvent, type ReactNode } from "react"
import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  MenuItem,
  Paper,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TextField,
  Typography,
  type TextFieldProps,
} from "@mui/material"
import type { LucideIcon } from "lucide-react"
import type { CrowdStatus } from "../lib/api"

export function Icon({ of: Component }: { of: LucideIcon }) {
  return <Component size={18} strokeWidth={1.5} aria-hidden="true" />
}

export function Field(props: TextFieldProps) {
  const id = useId()
  return <TextField id={id} {...props} />
}

export function SelectField({
  options,
  ...props
}: TextFieldProps & { options: readonly (readonly [string, string])[] }) {
  return (
    <Field select slotProps={{ inputLabel: { shrink: true } }} {...props}>
      {options.map(([value, label]) => (
        <MenuItem key={value} value={value}>
          {label}
        </MenuItem>
      ))}
    </Field>
  )
}

export function Panel({
  title,
  hint,
  action,
  children,
}: {
  title: string
  hint?: string
  action?: ReactNode
  children: ReactNode
}) {
  const id = useId()
  return (
    <Paper component="section" variant="outlined" className="panel" aria-labelledby={id}>
      <div className="panel-heading">
        <div>
          <Typography id={id} variant="h2">
            {title}
          </Typography>
          {hint && (
            <Typography className="panel-hint" variant="body2" color="text.secondary">
              {hint}
            </Typography>
          )}
        </div>
        {action}
      </div>
      {children}
    </Paper>
  )
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="empty">{children}</div>
}

export function DataTable({
  label,
  headings,
  rows,
}: {
  label: string
  headings: (string | { label: string; numeric: true })[]
  rows: { key: string | number; cells: ReactNode[]; selected?: boolean }[]
}) {
  return (
    <TableContainer className="data-table" tabIndex={0} role="region" aria-label={label}>
      <Table size="small" aria-label={label}>
        <TableHead>
          <TableRow>
            {headings.map((heading) => {
              const key = typeof heading === "string" ? heading : heading.label
              return (
                <TableCell key={key} align={typeof heading === "string" ? "left" : "right"}>
                  {key}
                </TableCell>
              )
            })}
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map(({ key, cells, selected }) => (
            <TableRow key={key} selected={selected}>
              {cells.map((cell, index) => (
                <TableCell key={index} align={typeof headings[index] === "string" ? "left" : "right"}>
                  {cell}
                </TableCell>
              ))}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  )
}

export function displayError(error: unknown) {
  return error instanceof Error ? error.message : "The action failed. Try again."
}

export function FormDialog({
  title,
  onClose,
  onSave,
  submit,
  children,
}: {
  title: string
  onClose: () => void
  onSave: (form: FormData) => void | Promise<void>
  submit: string
  children?: ReactNode
}) {
  const id = useId()
  const [error, setError] = useState("")
  const [pending, setPending] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending) return
    const data = new FormData(event.currentTarget)
    setError("")
    setPending(true)
    try {
      await onSave(data)
      onClose()
    } catch (cause) {
      setError(displayError(cause))
      setPending(false)
    }
  }

  return (
    <Dialog
      open
      fullWidth
      maxWidth="sm"
      onClose={() => {
        if (!pending) onClose()
      }}
      aria-labelledby={id}
    >
      <form onSubmit={handleSubmit} aria-busy={pending}>
        <DialogTitle id={id}>{title}</DialogTitle>
        <DialogContent dividers>
          <div className="form-stack">
            {children}
            {error && <Alert severity="error">{error}</Alert>}
          </div>
        </DialogContent>
        <DialogActions>
          <Button onClick={onClose} disabled={pending}>
            Cancel
          </Button>
          <Button variant="contained" type="submit" loading={pending}>
            {submit}
          </Button>
        </DialogActions>
      </form>
    </Dialog>
  )
}

export function InfoDialog({
  title,
  onClose,
  children,
}: {
  title: string
  onClose: () => void
  children: ReactNode
}) {
  const id = useId()
  return (
    <Dialog open fullWidth maxWidth="sm" onClose={onClose} aria-labelledby={id}>
      <DialogTitle id={id}>{title}</DialogTitle>
      <DialogContent dividers>
        <div className="form-stack">{children}</div>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  )
}

export const sentenceCase = (value: string) => value.charAt(0).toUpperCase() + value.slice(1).toLowerCase()
export const yesNo = (value?: boolean | null) => (value == null ? "Unknown" : value ? "Yes" : "No")
export const crowdLabel = (value?: string | null) => sentenceCase(value || "Unknown")
export function crowdSummary(status: CrowdStatus) {
  const count = status.reportCount ?? 0
  return `${crowdLabel(status.crowdLevel)} · ${count} ${count === 1 ? "report" : "reports"}`
}

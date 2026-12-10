import type { Coordinates } from "./api"

export function text(value: unknown, label: string) {
  if (typeof value !== "string" || !value.trim()) throw new Error(`Enter ${label}`)
  return value.trim()
}

export function number(value: unknown, label: string, min = -Infinity, max = Infinity) {
  const result =
    typeof value === "number" || (typeof value === "string" && value.trim()) ? Number(value) : NaN
  if (!Number.isFinite(result) || result < min || result > max) throw new Error(`Enter a valid ${label}`)
  return result
}

export function integer(value: unknown, label: string, min = 1, max = Number.MAX_SAFE_INTEGER) {
  const result = number(value, label, min, max)
  if (!Number.isSafeInteger(result)) throw new Error(`Enter a whole number for ${label}`)
  return result
}

export function point(latitude: unknown, longitude: unknown): Coordinates {
  return {
    latitude: number(latitude, "latitude", -90, 90),
    longitude: number(longitude, "longitude", -180, 180),
  }
}

export function parsePoint(value: string) {
  const pair = value.split(",")
  if (pair.length !== 2) throw new Error("Enter latitude and longitude separated by a comma")
  return point(...(pair as [string, string]))
}

export function venueIds(values: string[]) {
  if (values.length < 2 || values.length > 5) throw new Error("Enter 2 to 5 venue IDs")
  return values.map((value) => integer(value, "venue ID"))
}

export const profileName = (value: string) => {
  if (!/^[A-Za-z0-9_-]{1,64}$/.test(value))
    throw new Error("Use 1 to 64 letters, digits, hyphens, or underscores for the profile name")
  return value
}

export type SportOfferingInput = {
  sportId?: number
  hourlyPrice?: number
  isIndoor?: boolean
  hasLighting?: boolean
}

export function sportOffering(input: SportOfferingInput): SportOfferingInput {
  const { sportId, hourlyPrice, isIndoor, hasLighting } = input
  if (sportId === undefined) {
    if (hourlyPrice !== undefined || isIndoor !== undefined || hasLighting !== undefined)
      throw new Error("Enter a sport ID when setting hourly price, indoor/outdoor, or lighting")
    return {}
  }
  if (hourlyPrice === undefined || isIndoor === undefined)
    throw new Error("Enter both hourly price and indoor/outdoor when setting a sport ID")
  return hasLighting === undefined
    ? { sportId, hourlyPrice, isIndoor }
    : { sportId, hourlyPrice, isIndoor, hasLighting }
}

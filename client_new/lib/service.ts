import { DEFAULT_BASE_URL, normalizeServiceUrl } from "./api"

export function defaultService() {
  return normalizeServiceUrl(process.env.NAISA_BASE_URL || DEFAULT_BASE_URL)
}

export function allowedServices() {
  return new Set([defaultService(), DEFAULT_BASE_URL])
}

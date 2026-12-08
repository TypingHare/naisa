import { allowedServices } from "../../../../lib/service"

const routes = {
  GET: /^v1\/(health|venues(?:\/(?:alternatives|comparison|[1-9]\d*(?:\/(?:crowd-status|reviews))?))?)$/,
  POST: /^v1\/(clients|venues(?:\/[1-9]\d*\/(?:crowd-reports|reviews))?)$/,
}

function response(message: string, status: number) {
  return Response.json({ message }, { status })
}

async function proxy(request: Request, context: RouteContext<"/api/naisa/[...path]">) {
  const path = (await context.params).path.join("/")
  const method = request.method as keyof typeof routes
  if (!routes[method].test(path)) return response("Unknown NAISA endpoint", 404)
  const destination = request.headers.get("X-Naisa-Service")
  if (!destination || !allowedServices().has(destination))
    return response("This service URL is unavailable", 400)

  const headers = new Headers({ Accept: "application/json" })
  const authorization = request.headers.get("Authorization")
  const contentType = request.headers.get("Content-Type")
  if (authorization) headers.set("Authorization", authorization)
  if (contentType) headers.set("Content-Type", contentType)
  const url = `${destination}/${path}${new URL(request.url).search}`
  try {
    const upstream = await fetch(url, {
      method,
      headers,
      body: method === "POST" ? (await request.text()) || undefined : undefined,
      redirect: "error",
      cache: "no-store",
      signal: AbortSignal.timeout(9_000),
    })
    return new Response(upstream.body, {
      status: upstream.status,
      statusText: upstream.statusText,
      headers: {
        "Content-Type": "application/json",
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
      },
    })
  } catch {
    return response("Cannot reach the NAISA service", 502)
  }
}

export { proxy as GET, proxy as POST }

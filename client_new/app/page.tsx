import { Client } from "../components/client"
import { allowedServices, defaultService } from "../lib/service"

export const dynamic = "force-dynamic"

export default function Page() {
  return (
    <Client
      initial={{
        baseUrl: defaultService(),
        name: process.env.NAISA_CLIENT_PROFILE || "default",
        user: process.env.NAISA_CLIENT_USER || "player",
      }}
      services={[...allowedServices()]}
    />
  )
}

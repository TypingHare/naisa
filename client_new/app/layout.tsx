import type { Metadata } from "next"
import { AppRouterCacheProvider } from "@mui/material-nextjs/v16-appRouter"
import "@fontsource-variable/dm-sans"
import { Theme } from "../components/theme"
import "./styles.css"

export const metadata: Metadata = {
  title: "Venue Finder · NAISA",
  description: "Plan pickup games, organize squads, and find sports venues.",
}

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body>
        <AppRouterCacheProvider>
          <Theme>{children}</Theme>
        </AppRouterCacheProvider>
      </body>
    </html>
  )
}

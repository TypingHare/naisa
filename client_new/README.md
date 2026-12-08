# NAISA Venue Finder

Venue Finder is a Next.js and Material UI client with a TypeScript command-line
interface. Both use Bun and the [NAISA HTTP API](../docs/server/README.md).

## Start the web client

Install [Bun](https://bun.com/docs/installation). From the repository root, run:

```sh
cd client_new
bun install --frozen-lockfile
bun run dev
```

Open <http://127.0.0.1:3000>. Use **API key** to save an existing key or to
register if the service issues keys. **Health** works without a key. Use
**Connection** to switch profiles and set the user name for reports and reviews.

The default service is the team's Cloud Run deployment. To use another service,
set `NAISA_BASE_URL` before you start Next.js. The web client can send API
requests to the default service and the URL set on the server.

```sh
NAISA_BASE_URL=http://127.0.0.1:8080 bun run dev
```

For a production build, run `bun run build`, then `bun run start`. Both web
commands bind to loopback by default.

## Use existing desktop data

The web client stores profiles, keys, and workspaces in the current browser.
Keys are specific to the selected profile and service. To move a desktop
workspace, select its destination profile, then open **Connection** and choose
**Import a desktop workspace**. Select
`~/.naisa-client/workspace_<profile>.json` or the file under
`NAISA_CLIENT_HOME`. The import replaces that browser profile's workspace. Paste
its API key separately in **API key**.

The planner uses the date and time returned for an alternative when it fills the
schedule form. You can change these values before you save the game.

## Use the CLI

```sh
bun run cli --help
bun run cli --profile cloud register --existing-key
bun run cli --profile cloud show 18
bun run cli --profile cloud plan --help
```

The CLI supports `register`, `whoami`, `health`, `gui`, `search`, `plan`,
`show`, `compare`, `crowd`, `report`, `review`, and `add-venue`. It uses the
Python client's existing profile JSON files under `~/.naisa-client` or
`NAISA_CLIENT_HOME`. Both clients honor `NAISA_BASE_URL`,
`NAISA_CLIENT_PROFILE`, and `NAISA_CLIENT_USER`. Use `gui` to start the local
web client with the selected profile, service URL, and user name.

## Check the client

```sh
bun run typecheck
bun test
bun run build
```

The design follows [unslop by Damir Sokolovsky](https://heydamir.design/unslop),
licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

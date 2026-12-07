## Server

All documents in this directory discuss the `server` workspace, so all file
paths are relative to `server`. When developing the backend (server-side), we
open `server` as the project root directory in the IDE so that the IDE can find
`pom.xml` and recognize it as a Java project.

In [architecture.md](./architecture.md), we discuss the architecture of the
backend, which is a typical Spring Boot project. An application's architecture
refers to the major design decisions regarding dependencies (e.g., third-party
libraries and CLI tools), components (e.g., layers and utilities), communication
(e.g., protocols between endpoints), and so on.

## Endpoint documentation

- `GET /v1/health` returns `204 No Content` if the service responds. It takes no
  parameters or key and performs no database query.
- [Issue API key](./endpoints/issue-key.md)
- [Search venues](./endpoints/search-venues.md)
- [Search alternative venues](./endpoints/search-alternatives.md)
- [Get venue details](./endpoints/get-venue.md)
- [Compare venues](./endpoints/compare-venues.md)
- [Report crowd level](./endpoints/report-crowd.md)
- [Get crowd status](./endpoints/get-crowd-status.md)
- [Create a venue (Operation 8)](./endpoints/create-venue.md)
- [Venue reviews (Operation 9)](./endpoints/rate-venue.md)

## Testing documentation

- [Compare venues equivalence partitions](./testing/compare-venues.md)
- [Crowd report equivalence partitions](./testing/report-crowd.md)
- [Crowd status equivalence partitions](./testing/get-crowd-status.md)
- [Create venue equivalence partitions](./testing/create-venue.md)
- [Venue reviews equivalence partitions](./testing/rate-venue.md)
- [Database constraints and seeders](./testing/database-and-seeders.md)

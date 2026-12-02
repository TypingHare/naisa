### Run the API with NYC venue data on your laptop

Start Docker Desktop and install JDK 21 or later. From the repository root, run
these commands in a Bash-compatible terminal. The database uses port `55432` on
your laptop.

```bash
docker run --rm -d --name naisa-seed-local \
  -p 127.0.0.1:55432:5432 \
  -e POSTGRES_DB=naisa -e POSTGRES_USER=naisa \
  -e POSTGRES_PASSWORD=naisa-local-test postgres:18

docker exec naisa-seed-local pg_isready -h 127.0.0.1 -U naisa -d naisa
```

If PostgreSQL reports `no response`, repeat the last command. When it reports
`accepting connections`, build and start the API in the same terminal. Flyway
creates the tables on startup.

```bash
cd server
./mvnw -DskipTests package && \
  SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:55432/naisa \
  SPRING_DATASOURCE_USERNAME=naisa \
  SPRING_DATASOURCE_PASSWORD=naisa-local-test \
  PORT=8080 java -jar target/demo-2026.1.jar
```

Open a second terminal at the repository root. Check for `204 No Content`, then
load the demo data and create a local API key.

```bash
curl -i http://localhost:8080/v1/health

docker exec -i naisa-seed-local psql -X -U naisa -d naisa \
  -v ON_ERROR_STOP=1 < deploy/seed-nyc-venues.sql

curl -fsS -X POST http://localhost:8080/v1/clients
```

`docker stop naisa-seed-local` to stop the database and delete its local data.

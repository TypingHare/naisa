### Database

This document discusses how to set up and manage the database used in this
project.

#### Setup

We use [PostgreSQL][postgres] 18 as the only database in this project. Follow
the steps below to set it up:

1. Install PostgreSQL 18 and start the service. Verify the installation by
   running `psql --version`.
2. Create a database named `naisa` by running `createdb naisa`.
3. Copy `server/src/main/resources/database.example.properties` to
   `database.properties` and `database-test.properties` in the same directory.
   Set `spring.datasource.url` in `database-test.properties` to
   `jdbc:postgresql://localhost:5432/naisa_test` before running tests.
4. Set `spring.datasource.username` in both newly created properties files to
   your username, which you can obtain by running
   `psql -d naisa -Atc 'SELECT current_user;'`.

In the `server` workspace, run `make start` (which uses the configuration in
`database.properties`) or `make run-test` (which uses the configuration in
`database-test.properties`). The `test` profile requires a loopback host and
drops and recreates the database named in its configuration. Use a separate test
database. Check the startup logs if the service fails to start.

#### Drop a Database

To drop a `naisa_test` database, run the following command:

```bash
psql -d postgres -c "DROP DATABASE naisa_test;"
```

[postgres]: https://www.postgresql.org/about/

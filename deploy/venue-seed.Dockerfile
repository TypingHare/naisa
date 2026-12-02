FROM postgres:18

COPY seed-nyc-venues.sql /seed.sql

USER postgres
ENTRYPOINT ["psql", "-X", "-v", "ON_ERROR_STOP=1", "-f", "/seed.sql"]

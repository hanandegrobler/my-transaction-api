#!/bin/sh
# Runs once, when the database is created: connections from outside the container must use TLS ("hostssl").
# psql inside the container (docker compose exec postgres psql ...) uses a local socket, which this doesn't affect.
sed -i 's/^host\([[:space:]]\)/hostssl\1/' "$PGDATA/pg_hba.conf"

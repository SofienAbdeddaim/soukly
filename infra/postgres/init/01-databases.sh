#!/usr/bin/env bash
# Creates one database and one login role per backend service.
# Run by the postgres image on an empty data directory (docker-entrypoint-initdb.d), and again at
# every start of the stack by the one-shot postgres-init service (CHAT-01), so that a service added
# later gets its database on an existing data directory too. Idempotent: an existing role or
# database is left as it is (its password is not changed).
# Each role owns its database; CONNECT is revoked from PUBLIC so a role cannot open
# another service's database.
set -euo pipefail

: "${USER_SVC_DB_PASSWORD:?USER_SVC_DB_PASSWORD is required}"
: "${LISTING_SVC_DB_PASSWORD:?LISTING_SVC_DB_PASSWORD is required}"
: "${SOCIAL_SVC_DB_PASSWORD:?SOCIAL_SVC_DB_PASSWORD is required}"
: "${MESSAGING_SVC_DB_PASSWORD:?MESSAGING_SVC_DB_PASSWORD is required}"

create_service_db() {
  local db="$1" role="$2" password="$3"
  echo "Ensuring database ${db} owned by ${role}"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
    -v db="$db" -v role="$role" -v password="$password" <<'EOSQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'role', :'password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'role') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'db', :'role')
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = :'db') \gexec
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
EOSQL
}

create_service_db soukly_user user_svc "$USER_SVC_DB_PASSWORD"
create_service_db soukly_listing listing_svc "$LISTING_SVC_DB_PASSWORD"
create_service_db soukly_social social_svc "$SOCIAL_SVC_DB_PASSWORD"
create_service_db soukly_messaging messaging_svc "$MESSAGING_SVC_DB_PASSWORD"

#!/usr/bin/env bash
# Apply demo seed (#187). Local/demo PostgreSQL only — never production.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
BACKEND="$ROOT/backend"
ENV_FILE="$BACKEND/.env"
USE_DOCKER_PSQL=0
DEMO_SEED_CONFIRMED=0

refuse_prod() {
	local profile="${SPRING_PROFILES_ACTIVE:-}"
	local remake_env="${REMAKE_ENV:-}"
	local force="${DEMO_SEED_ALLOW_PROD:-}"
	if [[ "${force}" == "1" ]]; then
		echo "WARNING: DEMO_SEED_ALLOW_PROD=1 — prod profile/env guard bypassed (SQL guards still apply)." >&2
		return 0
	fi
	if [[ "$profile" == *prod* || "$remake_env" == "prod" || "$remake_env" == "production" ]]; then
		echo "Refusing demo seed: production profile/env detected ($profile / $remake_env)." >&2
		echo "Use a local/demo DB only. Override only with DEMO_SEED_ALLOW_PROD=1 if you really mean it." >&2
		exit 1
	fi
}

refuse_prod

if [[ ! -f "$ENV_FILE" ]]; then
	echo "Missing $ENV_FILE (DB_NAME, DB_USERNAME, DB_PASSWORD, DB_PORT)." >&2
	exit 1
fi

# shellcheck disable=SC1090
set -a
# .env may use KEY=value without export
source "$ENV_FILE"
set +a

: "${DB_NAME:?DB_NAME missing in backend/.env}"
: "${DB_USERNAME:?DB_USERNAME missing in backend/.env}"
: "${DB_PASSWORD:?DB_PASSWORD missing in backend/.env}"
DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-5432}"

# Explicit confirm must be host:port/name (DB_NAME alone is not enough — local and prod may share remake).
expected_confirm="${DB_HOST}:${DB_PORT}/${DB_NAME}"
if [[ -n "${DEMO_SEED_CONFIRM_DB:-}" ]]; then
	if [[ "${DEMO_SEED_CONFIRM_DB}" != "${expected_confirm}" ]]; then
		echo "Refusing demo seed: DEMO_SEED_CONFIRM_DB='${DEMO_SEED_CONFIRM_DB}' does not match ${expected_confirm}." >&2
		exit 1
	fi
	DEMO_SEED_CONFIRMED=1
elif [[ "${DB_HOST}" != "localhost" && "${DB_HOST}" != "127.0.0.1" ]]; then
	echo "Refusing demo seed: DB_HOST=${DB_HOST} is not local." >&2
	echo "Set DEMO_SEED_CONFIRM_DB='${expected_confirm}' to confirm." >&2
	exit 1
fi

run_sql_file() {
	local file="$1"
	local confirm_sql=""
	if [[ "${DEMO_SEED_CONFIRMED}" == "1" ]]; then
		confirm_sql="SELECT set_config('demo_seed.confirmed', '1', false);"
	fi
	if command -v psql >/dev/null 2>&1; then
		USE_DOCKER_PSQL=0
		if [[ -n "${confirm_sql}" ]]; then
			PGPASSWORD="$DB_PASSWORD" psql -v ON_ERROR_STOP=1 \
				-h "$DB_HOST" -p "$DB_PORT" -U "$DB_USERNAME" -d "$DB_NAME" \
				-c "${confirm_sql}" -f "$file"
		else
			PGPASSWORD="$DB_PASSWORD" psql -v ON_ERROR_STOP=1 \
				-h "$DB_HOST" -p "$DB_PORT" -U "$DB_USERNAME" -d "$DB_NAME" \
				-f "$file"
		fi
		return
	fi
	# WSL/dev machines often have only the compose Postgres image.
	if docker ps --format '{{.Names}}' 2>/dev/null | grep -qx 'remake-postgres'; then
		USE_DOCKER_PSQL=1
		if [[ -n "${confirm_sql}" ]]; then
			{
				echo "${confirm_sql}"
				cat "$file"
			} | docker exec -i -e PGPASSWORD="$DB_PASSWORD" remake-postgres \
				psql -v ON_ERROR_STOP=1 -U "$DB_USERNAME" -d "$DB_NAME"
		else
			docker exec -i -e PGPASSWORD="$DB_PASSWORD" remake-postgres \
				psql -v ON_ERROR_STOP=1 -U "$DB_USERNAME" -d "$DB_NAME" < "$file"
		fi
		return
	fi
	echo "psql not found and container remake-postgres is not running." >&2
	exit 1
}

if command -v psql >/dev/null 2>&1; then
	echo "Seeding demo data into ${DB_HOST}:${DB_PORT}/${DB_NAME} ..."
elif docker ps --format '{{.Names}}' 2>/dev/null | grep -qx 'remake-postgres'; then
	echo "Seeding demo data into remake-postgres container (DB ${DB_NAME}) ..."
else
	echo "Seeding demo data into ${DB_HOST}:${DB_PORT}/${DB_NAME} ..."
fi
run_sql_file "$BACKEND/sql/demo/seed_demo.sql"
echo "Verifying is_seed exclusion ..."
run_sql_file "$BACKEND/sql/demo/verify_seed_excluded.sql"
echo "Done. Mock login codes: demo-seed-main | demo-seed-peer | demo-seed-admin | demo-seed-new"

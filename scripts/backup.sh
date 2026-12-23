#!/bin/sh
# Runs inside the backup container. See docs/deployment/backup.md
#   docker compose run --rm backup                      saves the database and the uploaded files
#   docker compose run --rm backup restore 20261223-0100
set -eu
umask 077
export PGHOST=postgres PGUSER="$DB_USER" PGPASSWORD="$DB_PASSWORD" PGDATABASE="$DB_NAME"

if [ "${1:-save}" = save ]; then
    name=$(date -u +%Y%m%d-%H%M%S)
    # Built under another name first, so that an interrupted backup is never taken for a complete one.
    target="/backups/unfinished-$name"
    mkdir "$target"
    # The database first: a file added in between is then extra, and never missing.
    pg_dump --format=custom --file="$target/database.dump"
    tar -C /files -cf "$target/files.tar" .
    (cd "$target" && sha256sum database.dump files.tar > SHA256SUMS)
    mv "$target" "/backups/$name"
    echo "Saved backups/$name"
    # Only folders with a name from this script, and only the ones that are old enough.
    find /backups -mindepth 1 -maxdepth 1 -type d -name '20[0-9][0-9][0-9][0-9][0-9][0-9]-[0-9]*' \
        -mtime +"${BACKUP_KEEP_DAYS:-14}" -print -exec rm -r -- {} +
elif [ "$1" = restore ] && [ -d "/backups/${2:?Which backup?}" ]; then
    cd "/backups/$2"
    sha256sum -c SHA256SUMS
    if [ "$(psql -Atc "select count(*) from pg_stat_activity where datname = current_database() and pid <> pg_backend_pid()")" != 0 ]; then
        echo "The database is in use. Stop the backend first: docker compose --profile app stop backend"
        exit 1
    fi
    pg_restore --clean --if-exists --no-owner --single-transaction --exit-on-error --dbname="$PGDATABASE" database.dump
    tar -C /files -xf files.tar
    echo "Restored backups/$2"
else
    echo "Use: backup [save | restore NAME]"
    exit 1
fi

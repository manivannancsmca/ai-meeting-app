# Backup and restore

A backup contains the database and all uploaded files. **It is as confidential as the application itself.**

## Make a backup

```sh
docker compose run --rm backup
```

It creates a folder such as `backups/20261223-010000`. The application can keep running.
Backups older than 14 days are deleted. Change this with `BACKUP_KEEP_DAYS` in `.env`.

Every night on Linux, with `crontab -e`:

```
0 1 * * * cd /path/to/ai-meeting && docker compose run --rm backup >> backups/backup.log 2>&1
```

**Copy the folder to another place, encrypted.** A backup on the same disk does not help when the disk breaks.

Each backup has all files again. When recordings need much space, use snapshots of the disk or the storage instead, and only the database part of this script.

## Restore

This replaces the current database. Changes since the backup are lost, so make a new backup first if the database still works.

```sh
docker compose stop backend
docker compose run --rm backup restore 20261223-010000
docker compose up -d backend
```

- The checksums are tested first. While the backend is running, the script refuses to start.
- If something fails, the database stays as it was.
- Files that were uploaded after the backup stay in `data/files`, but no longer belong to a meeting.
- On a new server, first follow [Install](README.md#install), start only `docker compose up -d postgres`, then restore.

`.env` is **not** in the backup. Keep it in a password manager.
On Windows for local use, add `--profile app` to `stop` and `up`.

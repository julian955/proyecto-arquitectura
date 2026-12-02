#!/bin/sh
set -eu

# Bootstrap once. Existing data is never removed or reinitialized.
if [ ! -s "$PGDATA/PG_VERSION" ]; then
  pg_basebackup -d "host=postgres port=5432 user=uch password=$PGPASSWORD application_name=catalog-replica" \
    -D "$PGDATA" -Fp -Xs -R --checkpoint=fast
fi
if [ ! -f "$PGDATA/standby.signal" ]; then
  echo 'Refusing to start: this volume is not a standby.' >&2
  exit 1
fi
chmod 700 "$PGDATA"
exec postgres -D "$PGDATA" -c hot_standby=on -c hba_file=/etc/postgresql/pg_hba.conf

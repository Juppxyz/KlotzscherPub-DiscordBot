#!/bin/sh
# Einmaliger Umzug der aktiven Zeiten (Tabelle "stammkunden") von MongoDB nach PostgreSQL.
#
# Auf dem Server im Projektordner:
#   1. In die .env: POSTGRES_PASSWORD=... ergänzen. CONNECTION_STRING noch stehen lassen.
#   2. sh tools/umzug.sh
#   3. docker compose up -d --build
# Danach können CONNECTION_STRING und MONGO_NETWORK aus der .env.
#
# Die MongoDB wird nur gelesen und bleibt unverändert, sie ist damit die Sicherung. Alte Logs ziehen nicht mit um.
# Schlägt etwas fehl, ist in PostgreSQL nichts übernommen und das Skript kann nochmal laufen.
# Wichtig: den neuen Bot nicht vorher starten, der Umzug läuft nur in eine leere Tabelle.
set -eu
cd "$(dirname "$0")/.."

dc() { docker compose -f docker-compose.yml -f tools/umzug.yml "$@"; }
sql() { dc exec -T postgres psql -X -q -v ON_ERROR_STOP=1 -U discord -d discord "$@"; }

pruefe_leer() {
    existing=$(sql -At -c "SELECT count(*) FROM stammkunden" < /dev/null)
    [ "$existing" = "0" ] && return 0
    cat >&2 <<HINWEIS
Abbruch: In PostgreSQL stehen schon $existing Mitglieder. Wenn der Umzug schon gelaufen ist, ist alles erledigt.
Lief stattdessen der neue Bot schon vor dem Umzug? Dann die paar neuen Zeiten verwerfen und nochmal starten:
    docker compose exec postgres psql -U discord -d discord -c "TRUNCATE stammkunden"
    sh tools/umzug.sh
HINWEIS
    exit 1
}

echo "1/4 PostgreSQL starten, Bot anhalten"
dc up -d --wait postgres
sql < src/main/resources/schema.sql
pruefe_leer
trap '[ $? = 0 ] || echo "Der Bot ist angehalten. Wieder starten mit: docker start discordbot" >&2' EXIT
dc stop discordbot
pruefe_leer # ein laufender neuer Bot speichert beim Anhalten noch offene Sitzungen

echo "2/4 MongoDB auslesen"
exported=$(dc run --rm -T mongo-export < /dev/null)
members=$(printf '%s\n' "$exported" | grep '^{' || true)
if [ -z "$members" ]; then
    echo "Abbruch: In der MongoDB (Datenbank \"discord\", Collection \"stammkunden\") steht nichts." >&2
    exit 1
fi

echo "3/4 Nach PostgreSQL übernehmen"
{
    cat <<'SQL'
BEGIN;
CREATE TEMP TABLE alt (mitglied jsonb) ON COMMIT DROP;
COPY alt FROM STDIN WITH (FORMAT csv, QUOTE E'\x01', DELIMITER E'\x02');
SQL
    printf '%s\n' "$members"
    cat <<'SQL'
\.
INSERT INTO stammkunden (member_id, member_name, active_time)
SELECT DISTINCT ON (mitglied->>'member_id')
       mitglied->>'member_id', mitglied->>'member_name', (mitglied->>'active_time')::numeric::bigint
FROM alt
ORDER BY mitglied->>'member_id', (mitglied->>'active_time')::numeric DESC;
COMMIT;
SQL
} | sql

echo "4/4 Prüfen"
echo "aus MongoDB gelesen:  $(printf '%s\n' "$members" | wc -l | tr -d ' ') Einträge"
sql -At -c "SELECT 'in PostgreSQL jetzt:  ' || count(*) || ' Mitglieder, zusammen ' || sum(active_time) / 3600000 || ' Stunden' FROM stammkunden" < /dev/null
sql -At -c "SELECT '  ' || member_name || ': ' || active_time / 3600000 || ' h' FROM stammkunden ORDER BY active_time DESC LIMIT 5" < /dev/null
echo "Fertig. Weiter mit: docker compose up -d --build"

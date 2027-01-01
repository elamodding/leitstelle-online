#!/usr/bin/env bash
# Installer für Leitstelle-Live. Läuft aus dem entpackten Paket heraus (siehe run-header.sh).
# Jeder Schritt ist wiederholbar: Vorhandene Passwörter, Daten und der Routing-Graph bleiben erhalten.
set -Eeuo pipefail
umask 022

PACKAGE=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
TEMPLATES="$PACKAGE/installer/templates"
TOOL="$PACKAGE/installer/bin/leitstelle-live"
RELEASE="$PACKAGE/release"
# In einer Installation liegt der Installer neben dem Programm, so rufen ihn Aufträge aus dem Admin-Bereich auf.
[[ -d $RELEASE ]] || RELEASE=$PACKAGE
VERSION=$(cat "$RELEASE/VERSION")

OPT=/opt/leitstelle-live
ETC=/etc/leitstelle-live
DATA=/var/lib/leitstelle-live
LOGS=/var/log/leitstelle-live
IMPORT_LOG="$LOGS/import.log"
# Woran das laufende Update scheitert, siehe reason.
REASONS="$LOGS/update-grund"
UPDATING=false
TASKS=/var/lib/leitstelle-live-tasks
ROUTING="$DATA/routing"
ENV_FILE="$ETC/.env"
CONF_FILE="$ETC/installer.conf"
DONE_MARK="$ETC/installed"
UPDATE_STATE="$ETC/update-laeuft"
SITE=/etc/nginx/sites-available/leitstelle-live
# Weitere Websites des Spiels, jede unter einer eigenen Subdomain. Das Backend kennt dieselbe Liste (Subsites).
SUBSITES=(forum wiki news donation)
DB=leitstelle_live
# Spiel, Routing, Datenbank und Redis, nur auf diesem Rechner erreichbar.
INTERNAL_PORTS='8080 8990 5432 6379'
SERVICES=(leitstelle-live-routing leitstelle-live)
GERMANY_URL=https://download.geofabrik.de/europe/germany-latest.osm.pbf

MODE=auto
INTERACTIVE=true
PURGE=false
ASSUME_YES=false
DOMAIN=
LE_EMAIL=
ADMIN_USER=
ADMIN_EMAIL=
ADMIN_PASSWORD=${ADMIN_PASSWORD:-}
OSM_URL=
# Leer oder 80: Nginx bedient 80 und 443 selbst. Sonst läuft das Spiel auf diesem Port hinter einem vorhandenen Proxy.
HTTP_PORT=
SAVED_PORT=80
SAVED_URL=
PORT_GIVEN=false
WARNINGS=()
RESULT=0
STEP=0
TOTAL=0
# Fortschrittszeile nur im Terminal. Dateideskriptor 7 führt am Protokoll vorbei dorthin.
LIVE=false
[[ ! -t 1 ]] || LIVE=true
# Ohne Terminal seltener, außer der Admin-Bereich zeigt die Ausgabe an.
REPORT_SECONDS=300
[[ -z ${LEITSTELLE_TASK:-} ]] || REPORT_SECONDS=20

# ---------------------------------------------------------------- Ausgabe
if [[ -t 1 ]]; then RED=$'\e[31m' GREEN=$'\e[32m' YELLOW=$'\e[33m' BOLD=$'\e[1m' OFF=$'\e[0m'
else RED='' GREEN='' YELLOW='' BOLD='' OFF=''; fi
step() { STEP=$((STEP + 1)); echo; echo "${BOLD}[$STEP/$TOTAL] $*${OFF}$(overall)"; }
# Bei der Installation dauern die Routing-Daten (Schritt 13) fast die ganze Zeit.
overall() {
  if ((TOTAL != 17)); then return 0; fi
  if ((STEP <= 13)); then echo " (gesamt ca. $(((STEP - 1) * 5 / 12)) %)"; else echo " (gesamt ca. $((82 + STEP)) %)"; fi
}
ok() { echo "  ${GREEN}✓${OFF} $*"; }
info() { echo "  $*"; }
warn() { echo "  ${YELLOW}! $*${OFF}"; WARNINGS+=("$*"); }
die() { trap - ERR; reason "$*"; echo "${RED}FEHLER: $*${OFF}" >&2; exit 1; }
on_error() {
  # Der eigentliche Grund steht dann schon da, zum Beispiel aus der Gesundheitsprüfung.
  [[ -s $REASONS ]] || reason "Schritt „$2“ in Zeile $1."
  echo "${RED}FEHLER in Zeile $1: $2${OFF}" >&2
  echo "Vollständiges Protokoll: $LOGS/install.log. Nach der Behebung kannst du denselben Befehl erneut ausführen." >&2
}

# ---------------------------------------------------------------- Fortschritt
duration() {
  if (($1 >= 3600)); then echo "$(($1 / 3600)) h $(($1 % 3600 / 60)) min"; elif (($1 >= 60)); then echo "$(($1 / 60)) min"; else echo "$1 s"; fi
}

# Überschreibt die Zeile im Terminal, ohne Text wird sie gelöscht. Ein geschlossenes Terminal ist kein Fehler.
live_line() {
  $LIVE || return 0
  local cols
  cols=$(stty size <&7 2>/dev/null | cut -d' ' -f2) || true
  ((${cols:-0} > 20)) || cols=80
  { printf '\r\e[K%s' "${1:0:cols-1}" >&7; } 2>/dev/null || true
  # Normale Ausgaben laufen über tee und sollen nicht vor dem Löschen ankommen.
  [[ -n $1 ]] || sleep 0.1
}

# Führt einen langen Befehl aus und zeigt, wie weit er ist und ob er noch arbeitet. Aufruf nur mit „|| ...“.
# VON und BIS: Anteil am Ganzen. ZIEL: Datei für die übrige Ausgabe oder „-“, um sie anzuzeigen.
with_progress() { # VON BIS ZIEL TEXT BEFEHL...
  local from=$1 to=$2 target=$3 text=$4
  shift 4
  "$@" 2>&1 | show_progress "$from" "$to" "$target" "$text"
}

# Liest Meldungen der Form „@@ Prozent Text“. Bei Downloads zählt die Größe von PROGRESS_FILE.
show_progress() {
  local from=$1 to=$2 target=$3 text=$4 percent=0 part line='' rc
  local began=$SECONDS phase_began=$SECONDS drawn=-1 reported=$SECONDS heard='' spin='-/|+'
  while true; do
    rc=0 part=''
    IFS= read -r -t 1 part || rc=$?
    # Nach Ablauf der Wartezeit fehlt der Rest der Zeile noch.
    line+=$part
    if ((rc <= 128)) && [[ -n $line ]]; then
      if [[ $line =~ ^@@\ ([0-9]+)\ (.*)$ ]]; then
        percent=${BASH_REMATCH[1]}
        if [[ $text != "${BASH_REMATCH[2]}" ]]; then
          if [[ -n $heard ]]; then progress_text "  ${GREEN}✓${OFF} $text ($(duration $((SECONDS - phase_began))))"; fi
          text=${BASH_REMATCH[2]} phase_began=$SECONDS
        fi
        heard=$SECONDS
      elif [[ $target == - ]]; then progress_text "  $line"
      else echo "$line" >> "$target"; fi
      line=''
    fi
    ((rc == 0 || rc > 128)) || break
    ((SECONDS != drawn)) || continue
    drawn=$SECONDS
    draw_progress
  done
  live_line ''
}

progress_text() { live_line ''; echo "$1"; if $LIVE; then sleep 0.1; fi; }

# Verwendet die Variablen von show_progress.
draw_progress() {
  local shown=$text all bar size silent=''
  if [[ -n ${PROGRESS_FILE:-} ]] && ((${PROGRESS_SIZE:-0} > 0)); then
    size=$(stat -c %s "$PROGRESS_FILE" 2>/dev/null || echo 0)
    percent=$((size * 100 / PROGRESS_SIZE))
    ((percent <= 100)) || percent=100
    shown="$text, $((size / 1000000)) von $((PROGRESS_SIZE / 1000000)) MB"
  fi
  if [[ -n $heard ]] && ((SECONDS - heard > 90)); then silent=", KEINE RÜCKMELDUNG seit $(duration $((SECONDS - heard)))"; fi
  all=$((from + percent * (to - from) / 100))
  if $LIVE; then
    printf -v bar '%*s' $((all / 5)) ''
    printf -v bar '%-20s' "${bar// /#}"
    live_line "  ${spin:SECONDS%4:1} [${bar// /.}] gesamt ca. $all % | $(duration $((SECONDS - began)))$silent | $shown"
  elif ((SECONDS - reported >= REPORT_SECONDS)); then
    reported=$SECONDS
    echo "  ... gesamt ca. $all %, $shown, seit $(duration $((SECONDS - began)))$silent"
  fi
}

usage() {
  cat <<HILFE
Leitstelle-Live $VERSION – Installer

Aufruf: sudo bash leitstelle-live-installer-$VERSION.run [Optionen]

Ohne Optionen: Neuinstallation mit Abfragen oder Update einer vorhandenen Installation.

Modus:
  --update            vorhandene Installation aktualisieren
  --repair            Dienste, Nginx, TLS und Rechte neu einrichten
  --rebuild-routing   OSM-Daten neu laden und Routing-Graph neu berechnen
  --backup-now        sofortiges Backup
  --uninstall         Programm entfernen, Datenbank und Konfiguration bleiben erhalten
      --purge         zusätzlich Datenbank, Konfiguration, Routing-Daten und Backups löschen
      --yes           Sicherheitsabfrage überspringen
  --help              diese Hilfe

Einstellungen:
  --domain NAME       Domain des Spiels oder „keine“ für Betrieb über die IP ohne TLS
  --email ADRESSE     E-Mail-Adresse für Let's Encrypt
  --port PORT         eigener Port, wenn 80 und 443 schon belegt sind (z. B. 8090). Mit --domain
                      übernimmt der vorhandene Proxy (z. B. in Docker) das TLS. 80 hebt das wieder auf.
  --admin-user NAME   Name des ersten Admin-Kontos
  --admin-email ADR   E-Mail-Adresse des Admin-Kontos (Standard: Wert von --email)
  --osm-url URL       anderer Geofabrik-Ausschnitt, z. B. ein Bundesland für kleine Server
  --non-interactive   keine Abfragen. Das Admin-Passwort kommt aus der Umgebungsvariable
                      ADMIN_PASSWORD oder wird erzeugt und in /root/leitstelle-live-admin.txt abgelegt.
HILFE
}

parse_args() {
  local need_value='--domain --email --admin-user --admin-email --osm-url --port'
  while (($#)); do
    if [[ " $need_value " == *" $1 "* && ($# -lt 2 || ${2:-} == --*) ]]; then die "Für $1 fehlt ein Wert."; fi
    case $1 in
      --update) MODE=update ;;
      --repair) MODE=repair ;;
      --rebuild-routing) MODE=routing ;;
      --backup-now) MODE=backup ;;
      --uninstall) MODE=uninstall ;;
      --purge) PURGE=true ;;
      --yes) ASSUME_YES=true ;;
      --port) HTTP_PORT=$2 PORT_GIVEN=true; shift ;;
      --non-interactive) INTERACTIVE=false ;;
      --domain) DOMAIN=$2; shift ;;
      --email) LE_EMAIL=$2; shift ;;
      --admin-user) ADMIN_USER=$2; shift ;;
      --admin-email) ADMIN_EMAIL=$2; shift ;;
      --osm-url) OSM_URL=$2; shift ;;
      --help | -h) usage; exit 0 ;;
      *) die "Unbekannte Option: $1 (Hilfe: --help)" ;;
    esac
    shift
  done
  [[ -z $HTTP_PORT || $HTTP_PORT == 80 ]] || { [[ $HTTP_PORT =~ ^[1-9][0-9]{3,4}$ ]] && ((HTTP_PORT >= 1024 && HTTP_PORT <= 65535)); } ||
    die "Ungültiger Port: $HTTP_PORT. Erlaubt sind 1024 bis 65535 oder 80."
  [[ " $INTERNAL_PORTS " != *" $HTTP_PORT "* ]] || die "Den Port $HTTP_PORT braucht das Spiel intern. Wähle einen anderen, z. B. 8090."
}

# ---------------------------------------------------------------- Hilfsfunktionen
as_postgres() { (cd / && runuser -u postgres -- "$@"); }
sql() { as_postgres psql -v ON_ERROR_STOP=1 -qAt "$@"; }
random_secret() { openssl rand -hex 24; }
env_value() { if [[ -f $ENV_FILE ]]; then sed -n "s/^$1=//p" "$ENV_FILE"; fi; }

# Setzt einen Wert in .env. Ohne „force“ bleibt ein vorhandener Wert unverändert.
set_env() {
  local key=$1 value=$2 force=${3:-}
  if grep -q "^$key=" "$ENV_FILE"; then
    [[ $force == force ]] && sed -i "s|^$key=.*|$key=$value|" "$ENV_FILE"
  else
    echo "$key=$value" >> "$ENV_FILE"
  fi
  return 0
}

save_conf() {
  printf 'DOMAIN=%q\nLE_EMAIL=%q\nOSM_URL=%q\nHTTP_PORT=%q\n' "$DOMAIN" "$LE_EMAIL" "$OSM_URL" "$HTTP_PORT" > "$CONF_FILE"
}

# Gespeicherte Angaben laden, Werte von der Kommandozeile haben Vorrang.
load_conf() {
  [[ -f $CONF_FILE ]] || return 0
  local domain=$DOMAIN email=$LE_EMAIL url=$OSM_URL port=$HTTP_PORT
  HTTP_PORT=
  # shellcheck source=/dev/null
  . "$CONF_FILE"
  SAVED_PORT=${HTTP_PORT:-80} SAVED_URL=$OSM_URL
  DOMAIN=${domain:-$DOMAIN} LE_EMAIL=${email:-$LE_EMAIL} OSM_URL=${url:-$OSM_URL} HTTP_PORT=${port:-$HTTP_PORT}
}

ram_gb() { awk '/MemTotal/ {printf "%d", ($2 + 524288) / 1048576}' /proc/meminfo; }
# Beim Schreiben der Konfiguration gewürfelt, siehe setup_subsites.
SUBSITE_MARK=$(tr -dc a-z0-9 < /dev/urandom | head -c 24 || true)
has_ipv6() { [[ -s /proc/net/if_inet6 ]]; }
has_domain() { [[ -n $DOMAIN && $DOMAIN != keine ]]; }
own_port() { [[ -n $HTTP_PORT && $HTTP_PORT != 80 ]]; }
has_tls() { has_domain && [[ -f /etc/letsencrypt/live/$DOMAIN/fullchain.pem ]]; }
server_ip() { ip -4 route get 1.1.1.1 2>/dev/null | sed -n 's/.* src \([0-9.]*\).*/\1/p' | head -1; }
base_url() {
  if own_port; then
    if has_domain; then echo "https://$DOMAIN"; else echo "http://$(server_ip):$HTTP_PORT"; fi
  elif has_tls && grep -qs ssl_certificate "$SITE"; then echo "https://$DOMAIN"; elif has_domain; then echo "http://$DOMAIN"; else echo "http://$(server_ip)"; fi
}

# Ob ein Port einem Dienst des Spiels gehört. Java kann auch zu einem fremden Programm gehören.
is_own_service() {
  local pid
  [[ $1 != @(postgres|redis-server) ]] || return 0
  pid=$(ss -ltnpH "sport = :$2" | sed -n 's/.*pid=\([0-9]*\).*/\1/p' | head -1)
  [[ $1 == java && $(stat -c %U "/proc/$pid" 2>/dev/null) == leitstelle ]]
}
port_owner() { ss -ltnpH "sport = :$1" | sed -n 's/.*users:(("\([^"]*\)".*/\1/p' | sort -u | head -1; }

# ---------------------------------------------------------------- Installationsschritte
check_system() {
  step "System prüfen"
  local os_id os_version os_name
  # In einer Subshell, weil die Datei auch eine Variable VERSION setzt.
  # shellcheck source=/dev/null
  IFS='|' read -r os_id os_version os_name < <(. /etc/os-release && echo "$ID|${VERSION_ID:-}|$PRETTY_NAME")
  [[ $os_id == debian && $os_version == 12 ]] || die "Dieser Installer unterstützt Debian 12. Gefunden: $os_name."
  ok "$os_name"
  check_ports

  local ram disk
  ram=$(ram_gb)
  disk=$(df --output=avail -BG /var/lib | tail -1 | tr -dc 0-9)
  if [[ $OSM_URL == "$GERMANY_URL" && ! -f $ROUTING/format ]]; then
    ((ram >= 15)) || die "Für die Routing-Daten ganz Deutschlands sind mindestens 16 GB RAM nötig, vorhanden: $ram GB. Mit --osm-url kannst du ein einzelnes Bundesland verwenden."
    ((disk >= 40)) || die "Für die Routing-Daten sind mindestens 40 GB freier Speicher nötig, vorhanden: $disk GB."
  fi
  ok "$ram GB RAM, $disk GB freier Speicher"
}

# Vor jeder Änderung: Einen belegten Port meldet Nginx beim Neuladen nicht als Fehler.
check_ports() {
  local port owner ports='80 443'
  if own_port; then ports=$HTTP_PORT; fi
  for port in $ports; do
    owner=$(port_owner "$port")
    [[ -z $owner || $owner == nginx ]] || die "Port $port ist durch „$owner“ belegt$([[ $owner != docker-proxy ]] || echo ", also durch einen Docker-Container"). Wird der Dienst nicht mehr gebraucht, beende ihn. Soll er weiterlaufen, installiere das Spiel mit --port auf einem freien Port, z. B. --port 8090 (siehe INSTALL.md)."
  done
  for port in $INTERNAL_PORTS; do
    owner=$(port_owner "$port")
    [[ -z $owner ]] || is_own_service "$owner" "$port" ||
      die "Das Spiel braucht intern den Port $port, er ist durch „$owner“ belegt. Lege den anderen Dienst auf einen anderen Port."
  done
  ok "Benötigte Ports sind verfügbar"
}

ask_settings() {
  step "Einstellungen"
  if $INTERACTIVE; then
    [[ -t 0 ]] || die "Keine Eingabe möglich. Bitte im Terminal starten oder --non-interactive verwenden."
    [[ -n $DOMAIN ]] || read -rp "  Domain (z. B. spiel.example.de, leer = nur über IP ohne TLS): " DOMAIN
    DOMAIN=${DOMAIN:-keine}
    if has_domain && [[ -z $LE_EMAIL ]]; then read -rp "  E-Mail-Adresse für Let's Encrypt: " LE_EMAIL; fi
    [[ -n $ADMIN_USER ]] || read -rp "  Admin-Benutzername: " ADMIN_USER
    [[ -n $ADMIN_EMAIL ]] || read -rp "  Admin-E-Mail-Adresse${LE_EMAIL:+ [$LE_EMAIL]}: " ADMIN_EMAIL
    local repeat
    while [[ -z $ADMIN_PASSWORD ]]; do
      read -rsp "  Admin-Passwort (mindestens 10 Zeichen): " ADMIN_PASSWORD; echo
      read -rsp "  Passwort wiederholen: " repeat; echo
      if [[ $ADMIN_PASSWORD != "$repeat" ]]; then info "Die Passwörter stimmen nicht überein."; ADMIN_PASSWORD=
      elif ((${#ADMIN_PASSWORD} < 10)); then info "Das Passwort ist zu kurz."; ADMIN_PASSWORD=; fi
    done
  else
    DOMAIN=${DOMAIN:-keine}
    if [[ -z $ADMIN_PASSWORD ]]; then
      ADMIN_PASSWORD=$(openssl rand -base64 18)
      (umask 077; printf 'Benutzer: %s\nPasswort: %s\n' "$ADMIN_USER" "$ADMIN_PASSWORD" > /root/leitstelle-live-admin.txt)
      info "Erzeugtes Admin-Passwort liegt in /root/leitstelle-live-admin.txt"
    fi
  fi
  ADMIN_EMAIL=${ADMIN_EMAIL:-$LE_EMAIL}
  if has_domain; then
    [[ $DOMAIN =~ ^([a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}$ ]] || die "Ungültige Domain: $DOMAIN"
    [[ $LE_EMAIL == *@*.* ]] || die "Für TLS wird eine gültige E-Mail-Adresse benötigt (--email)."
  fi
  [[ $ADMIN_USER =~ ^[[:alnum:]_.-]{3,24}$ ]] || die "Der Admin-Name braucht 3 bis 24 Zeichen: Buchstaben, Ziffern, Punkt, Binde- oder Unterstrich (--admin-user)."
  [[ $ADMIN_EMAIL == *@*.* ]] || die "Bitte gib eine gültige Admin-E-Mail-Adresse an (--admin-email)."
  ((${#ADMIN_PASSWORD} >= 10)) || die "Das Admin-Passwort braucht mindestens 10 Zeichen."
  ok "Angaben vollständig"
}

install_packages() {
  step "Pakete installieren"
  export DEBIAN_FRONTEND=noninteractive
  local packages=(postgresql-15 postgresql-15-postgis-3 redis-server nginx certbot python3-certbot-nginx ufw curl
    openssl ca-certificates cron logrotate iproute2 python3)
  local major
  major=$(java -version 2>&1 | sed -n 's/.* version "\([0-9]*\).*/\1/p' | head -1 || true)
  if [[ ! -x /usr/bin/java ]] || ((${major:-0} < 17)); then packages+=(openjdk-17-jre-headless); fi
  apt-get update -q
  # Debian startet Nginx sofort mit einer Beispielseite, die IPv6 verlangt. Ohne IPv6 oder mit belegtem Port 80 würde
  # die Paketinstallation daran scheitern, deshalb bleibt der Dienst solange gesperrt.
  local masked=false
  if { ! has_ipv6 || own_port; } && ! systemctl is-active -q nginx; then systemctl mask -q nginx; masked=true; fi
  if ! apt-get install -y -q --no-install-recommends "${packages[@]}"; then
    if $masked; then systemctl unmask -q nginx; fi
    die "Die Paketinstallation ist fehlgeschlagen (siehe oben)."
  fi
  if $masked; then systemctl unmask -q nginx; fi
  systemctl enable -q --now postgresql redis-server cron
  # Gestartet wird Nginx erst in setup_nginx mit der eigenen Konfiguration.
  systemctl enable -q nginx
  ok "Alle Pakete vorhanden"
}

prepare_directories() {
  step "Systembenutzer und Verzeichnisse"
  id leitstelle &>/dev/null || useradd --system --home-dir "$DATA" --no-create-home --shell /usr/sbin/nologin leitstelle
  install -d -m 755 "$OPT" "$OPT/releases"
  install -d -m 700 "$ETC" /var/backups/leitstelle-live
  install -d -m 750 -o leitstelle -g leitstelle "$DATA" "$ROUTING"
  install -d -m 750 "$LOGS"
  ok "Benutzer „leitstelle“ und Verzeichnisse angelegt"
}

prepare_secrets() {
  step "Zugangsdaten und Konfiguration"
  local ram app_heap=1g routing_heap=2g
  ram=$(ram_gb)
  if ((ram >= 15)); then app_heap=4g routing_heap=6g; elif ((ram >= 8)); then app_heap=2g routing_heap=3g; fi
  [[ -f $ENV_FILE ]] || install -m 600 /dev/null "$ENV_FILE"
  chmod 600 "$ENV_FILE"
  set_env DB_URL "jdbc:postgresql://127.0.0.1:5432/$DB"
  set_env DB_USER leitstelle
  set_env DB_PASSWORD "$(random_secret)"
  # Läuft Redis hier schon mit Passwort, wird es übernommen, damit andere Programme weiter funktionieren.
  local existing
  existing=$(sed -n 's/^requirepass  *//p' /etc/redis/redis.conf | tail -1 | tr -d '"')
  set_env REDIS_PASSWORD "${existing:-$(random_secret)}"
  set_env INTERNAL_TOKEN "$(random_secret)"
  set_env ROUTING_GRAPH_DIR "$ROUTING/graph"
  set_env COOKIE_SECURE false
  set_env APP_HEAP "$app_heap"
  set_env ROUTING_HEAP "$routing_heap"
  save_conf
  chmod 600 "$CONF_FILE"
  ok "Konfiguration in $ENV_FILE (nur für root lesbar)"
}

setup_database() {
  step "Datenbank einrichten"
  local password
  password=$(env_value DB_PASSWORD)
  # Über stdin, damit das Passwort nicht in der Prozessliste erscheint.
  if [[ -z $(sql -c "SELECT 1 FROM pg_roles WHERE rolname = 'leitstelle'") ]]; then
    sql <<< "CREATE ROLE leitstelle LOGIN PASSWORD '$password'"
  else
    sql <<< "ALTER ROLE leitstelle PASSWORD '$password'"
  fi
  if [[ -z $(sql -c "SELECT 1 FROM pg_database WHERE datname = '$DB'") ]]; then
    as_postgres createdb -O leitstelle -E UTF8 -T template0 --locale=C.UTF-8 "$DB"
  fi
  sql -d "$DB" -c 'SET client_min_messages = warning; CREATE EXTENSION IF NOT EXISTS postgis' >/dev/null
  ok "PostgreSQL-Datenbank „$DB“ mit PostGIS"
}

setup_redis() {
  step "Redis einrichten"
  local conf=/etc/redis/leitstelle-live.conf
  if ! grep -q '^requirepass ' /etc/redis/redis.conf; then
    printf '# Von Leitstelle-Live verwaltet\nbind 127.0.0.1 -::1\nrequirepass %s\n' "$(env_value REDIS_PASSWORD)" > "$conf"
    chown redis:redis "$conf"
    chmod 640 "$conf"
    grep -qxF "include $conf" /etc/redis/redis.conf || printf '\ninclude %s\n' "$conf" >> /etc/redis/redis.conf
    systemctl restart redis-server
  fi
  REDISCLI_AUTH=$(env_value REDIS_PASSWORD) redis-cli -h 127.0.0.1 ping | grep -q PONG || die "Redis antwortet nicht."
  ok "Redis läuft nur lokal und mit Passwort"
}

# Kopiert die neue Version nach releases/ und stellt den Symlink um.
install_release() {
  step "Version $VERSION installieren"
  local target="$OPT/releases/$VERSION"
  if [[ $(readlink -f "$OPT/current" || true) == "$target" ]]; then target="$target-$(date +%s)"; fi
  rm -rf "$target"
  cp -r "$RELEASE" "$target"
  chown -R root:root "$target"
  chmod -R u=rwX,go=rX "$target"
  activate_release "$target"
  install -m 755 "$TOOL" /usr/local/bin/leitstelle-live
  ok "Aktiv: $target"
}

activate_release() {
  ln -sfn "$1" "$OPT/current.neu"
  mv -T "$OPT/current.neu" "$OPT/current"
}

setup_units() {
  step "systemd-Dienste einrichten"
  install -m 644 "$TEMPLATES"/leitstelle-live{,-routing}.service /etc/systemd/system/
  # Nach einem Rollback auf eine Version ohne Aufträge verschwinden auch deren Dienste.
  if [[ -f $TEMPLATES/leitstelle-live-task.path ]]; then
    install -m 644 "$TEMPLATES"/leitstelle-live-task.{path,service} /etc/systemd/system/
    # Das Datenverzeichnis gehört dem Backend, deshalb legt es den Ordner auch selbst an.
    (cd / && runuser -u leitstelle -- mkdir -p -m 750 "$DATA/requests")
    install -d -m 750 -o root -g leitstelle "$TASKS"
    bash "$TOOL" task
    systemctl daemon-reload
    systemctl enable -q leitstelle-live-task.service
    systemctl enable -q --now leitstelle-live-task.path
  else
    systemctl disable -q --now leitstelle-live-task.{path,service} 2>/dev/null || true
    rm -rf /etc/systemd/system/leitstelle-live-task.{path,service} "$DATA/requests" "$TASKS"
  fi
  if [[ -f $TEMPLATES/leitstelle-live-info.path ]]; then
    install -m 644 "$TEMPLATES"/leitstelle-live-info.{path,service} /etc/systemd/system/
    systemctl daemon-reload
    systemctl enable -q --now leitstelle-live-info.path
  else
    systemctl disable -q --now leitstelle-live-info.path 2>/dev/null || true
    rm -f /etc/systemd/system/leitstelle-live-info.{path,service}
  fi
  systemctl daemon-reload
  systemctl enable -q "${SERVICES[@]}"
  ok "Dienste angelegt und aktiviert"
}

write_nginx_app() {
  local resolvers
  resolvers=$(awk '/^nameserver/ {print ($2 ~ /:/) ? "[" $2 "]" : $2}' /etc/resolv.conf | grep -v '%' | head -3 | paste -sd' ' || true)
  install -d /etc/nginx/leitstelle-live /var/cache/nginx
  install -d -m 700 -o www-data -g root /var/cache/nginx/leitstelle-tiles
  install -m 644 "$TEMPLATES/nginx-http.conf" /etc/nginx/conf.d/leitstelle-live.conf
  install -m 644 "$TEMPLATES/nginx-proxy.conf" /etc/nginx/leitstelle-live/proxy.conf
  # Hinter einem fremden Proxy kommt die Verschlüsselung und die Adresse des Spielers von dort.
  if own_port; then
    # shellcheck disable=SC2016 # Nginx-Variable
    sed -i -e 's|^proxy_set_header X-Forwarded-Proto .*|&\nproxy_set_header X-Forwarded-Port $server_port;|' \
      /etc/nginx/leitstelle-live/proxy.conf
    if has_domain; then
      sed -i -e "s|^proxy_set_header Host .*|proxy_set_header Host $DOMAIN;|" \
        -e 's|^proxy_set_header X-Forwarded-Proto .*|proxy_set_header X-Forwarded-Proto https;|' \
        -e 's|^proxy_set_header X-Forwarded-Port .*|proxy_set_header X-Forwarded-Port 443;|' \
        /etc/nginx/leitstelle-live/proxy.conf
    fi
  fi
  sed -e "s|@RESOLVER@|${resolvers:-1.1.1.1}|" -e "s|@VERSION@|$VERSION|" -e "s|@BASE_URL@|$(base_url)|g" \
    "$TEMPLATES/nginx-app.conf" > /etc/nginx/leitstelle-live/app.conf
  # Versionen vor 0.96.0 haben keine weiteren Websites. Nach einem Rollback bleiben deren Dateien einfach liegen.
  [[ -f $TEMPLATES/nginx-subsite.conf ]] || return 0
  # Das Backend soll immer die Adresse des Spiels sehen, nie die der Subdomain.
  if has_domain; then
    sed "s|^proxy_set_header Host .*|proxy_set_header Host $DOMAIN;|" /etc/nginx/leitstelle-live/proxy.conf > /etc/nginx/leitstelle-live/subsite-proxy.conf
  else cp /etc/nginx/leitstelle-live/proxy.conf /etc/nginx/leitstelle-live/subsite-proxy.conf; fi
  local page
  for page in "${SUBSITES[@]}"; do
    sed -e "s|@PAGE@|$page|g" -e "s|@MARK@|$SUBSITE_MARK|" "$TEMPLATES/nginx-subsite.conf" > "/etc/nginx/leitstelle-live/subsite-$page.conf"
  done
}

subsite_host() { echo "$1.${DOMAIN#www.}"; }

remove_subsite() { rm -f "/etc/nginx/sites-enabled/leitstelle-live-$1" "$SITE-$1"; }

# Schreibt die Site-Datei einer Subdomain und nimmt sie wieder weg, wenn Nginx sie nicht annimmt.
write_subsite() { # SEITE
  local page=$1 host port=80
  host=$(subsite_host "$page")
  if own_port; then port=$HTTP_PORT; fi
  sed -e "s|@SERVER_NAME@|$host|" -e "s|@PORT@|$port|" -e "s|@PAGE@|$page|" "$TEMPLATES/nginx-subsite-site.conf" > "$SITE-$page"
  if own_port; then
    # Wie beim Spiel kommt nur der Proxy durch, und von ihm stammt die Adresse des Besuchers.
    sed -n '/if (\$leitstelle_from_proxy/,/real_ip_recursive/p' "$TEMPLATES/nginx-site-proxy.conf" > "$SITE-$page.neu"
    sed -i -e "/server_name/r $SITE-$page.neu" "$SITE-$page"
    rm "$SITE-$page.neu"
  fi
  has_ipv6 || sed -i '/listen \[::\]/d' "$SITE-$page"
  ln -sfn "$SITE-$page" "/etc/nginx/sites-enabled/leitstelle-live-$page"
  if ! nginx -t 2> /dev/null; then
    remove_subsite "$page"
    return 1
  fi
  systemctl reload nginx
}

# Nach einem Wechsel von Domain oder Port passen die alten Dateien nicht mehr und hielten Nginx an. setup_subsites legt sie neu an.
drop_stale_subsites() {
  local page file
  for page in "${SUBSITES[@]}"; do
    file="$SITE-$page"
    [[ -e $file || -L /etc/nginx/sites-enabled/leitstelle-live-$page ]] || continue
    if has_domain && grep -qsF "server_name $(subsite_host "$page");" "$file"; then
      if own_port; then
        if grep -qs leitstelle_from_proxy "$file" && grep -qsE "listen ${HTTP_PORT}[; ]" "$file"; then continue; fi
      elif ! grep -qs leitstelle_from_proxy "$file"; then continue; fi
    fi
    remove_subsite "$page"
  done
}

# Eine kaputte Nebenseite, zum Beispiel ohne ihr Zertifikat, darf das Spiel nicht aufhalten. Liegt es nicht an ihr, bleibt sie.
drop_broken_subsites() {
  local page linked=()
  if nginx -t 2> /dev/null; then return; fi
  for page in "${SUBSITES[@]}"; do
    if [[ -L /etc/nginx/sites-enabled/leitstelle-live-$page ]]; then linked+=("$page"); fi
  done
  if ((${#linked[@]} == 0)); then return; fi
  for page in "${linked[@]}"; do rm "/etc/nginx/sites-enabled/leitstelle-live-$page"; done
  if nginx -t 2> /dev/null; then
    for page in "${linked[@]}"; do
      ln -s "$SITE-$page" "/etc/nginx/sites-enabled/leitstelle-live-$page"
      nginx -t 2> /dev/null && continue
      remove_subsite "$page"
      warn "Die Seite $(subsite_host "$page") war kaputt und wurde abgeschaltet. Der Installer richtet sie mit --repair neu ein."
    done
  else
    for page in "${linked[@]}"; do ln -s "$SITE-$page" "/etc/nginx/sites-enabled/leitstelle-live-$page"; done
  fi
}

# Führt die Adresse auf diesen Server? Nginx braucht nach dem Neuladen einen Moment, bis es die neue Seite kennt.
leads_here() { # ADRESSE
  local end=$((SECONDS + 15))
  while true; do
    if [[ $(curl -fsS -m 5 "http://$1/.well-known/leitstelle-live" 2> /dev/null || true) == "$SUBSITE_MARK" ]]; then return 0; fi
    if ((SECONDS >= end)) || ! getent ahosts "$1" > /dev/null; then return 1; fi
    sleep 1
  done
}

# Richtet die Subdomains ein. Klappt das bei einer nicht, läuft das Spiel trotzdem weiter.
setup_subsites() {
  local page host file
  for page in "${SUBSITES[@]}"; do
    host=$(subsite_host "$page") file="$SITE-$page"
    if ! has_domain || [[ $DOMAIN != *.* ]]; then
      remove_subsite "$page"
      continue
    fi
    # Bedient Nginx die Adresse schon mit einer anderen Seite, bleibt sie unangetastet.
    if grep -RlsE "^[^#]*server_name[^;]*[[:space:]]${host//./\\.}[;[:space:]]" /etc/nginx/sites-enabled /etc/nginx/conf.d | grep -qv "/leitstelle-live-$page$"; then
      warn "$host gehört auf diesem Server schon zu einer anderen Seite und wurde nicht eingerichtet."
      continue
    fi
    if own_port; then
      if write_subsite "$page"; then info "https://$host ist vorbereitet. Leite die Adresse in deinem Proxy genauso weiter wie das Spiel, an Port $HTTP_PORT."
      else warn "$host konnte nicht eingerichtet werden."; fi
      continue
    fi
    # certbot hat TLS in die vorhandene Datei eingetragen, sie bleibt darum stehen.
    if grep -qs ssl_certificate "$file" && grep -qF "server_name $host;" "$file" && nginx -t 2> /dev/null; then
      certbot --nginx -d "$host" -m "$LE_EMAIL" --agree-tos --no-eff-email --redirect --non-interactive --keep-until-expiring > /dev/null 2>&1 ||
        warn "Das Zertifikat für $host konnte nicht geprüft werden. Das vorhandene bleibt aktiv."
      continue
    fi
    if ! write_subsite "$page"; then
      warn "$host konnte nicht eingerichtet werden."
      continue
    fi
    # Nur fragen, wenn die Adresse wirklich hierher führt. Let's Encrypt sperrt nach mehreren Fehlversuchen.
    if ! leads_here "$host"; then
      remove_subsite "$page"
      systemctl reload nginx
      info "$host zeigt noch nicht auf diesen Server. Lege beim Anbieter der Domain einen A-Eintrag an und wähle danach im Admin-Bereich „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“."
    elif ! has_tls; then
      ok "http://$host eingerichtet"
    elif certbot --nginx -d "$host" -m "$LE_EMAIL" --agree-tos --no-eff-email --redirect --non-interactive --keep-until-expiring; then
      ok "https://$host eingerichtet"
    else
      remove_subsite "$page"
      systemctl reload nginx
      warn "Für $host gab es kein Zertifikat. Ist Port 80 von außen erreichbar? Danach: Installer mit --repair starten."
    fi
  done
}

setup_nginx() {
  step "Nginx einrichten"
  local name=$DOMAIN default=''
  if ! has_domain; then
    name=_
    default=' default_server'
  fi
  if own_port; then default=' default_server'; fi
  # Die mitgelieferte Beispielseite beansprucht ebenfalls default_server und braucht IPv6.
  if [[ -L /etc/nginx/sites-enabled/default ]] && { ! has_domain || ! has_ipv6; } && ! own_port; then
    rm /etc/nginx/sites-enabled/default
  elif own_port && [[ -L /etc/nginx/sites-enabled/default ]]; then
    # Liefert Nginx auf Port 80 schon eine andere Seite aus, bleibt sie erhalten.
    if [[ $(port_owner 80) == nginx ]]; then
      warn "Nginx bedient auf Port 80 weiterhin die Seite /etc/nginx/sites-enabled/default. Wird sie nicht gebraucht, lösche diese Verknüpfung und lade Nginx neu."
    else
      rm /etc/nginx/sites-enabled/default
    fi
  fi
  write_nginx_app
  drop_stale_subsites
  ln -sfn "$SITE" /etc/nginx/sites-enabled/leitstelle-live
  # Vor der Prüfung, sonst verlöre das Spiel wegen einer Nebenseite sein TLS.
  drop_broken_subsites
  # Eine funktionierende Datei bleibt stehen, weil certbot darin TLS eingetragen hat.
  local used wanted=80 template=nginx-site.conf
  used=$(sed -n 's/^# Eigener Port: //p' "$SITE" 2>/dev/null || true)
  if own_port; then
    wanted=$HTTP_PORT
    if has_domain; then template=nginx-site-proxy.conf; fi
  fi
  if ! grep -qsF "server_name $name;" "$SITE" || [[ ${used:-80} != "$wanted" ]] || ! nginx -t 2>/dev/null; then
    sed -e "s|@SERVER_NAME@|$name|" -e "s|@DEFAULT@|$default|" -e "s|@PORT@|$wanted|" "$TEMPLATES/$template" > "$SITE"
    if own_port; then sed -i "1i # Eigener Port: $HTTP_PORT" "$SITE"; fi
    has_ipv6 || sed -i '/listen \[::\]/d' "$SITE"
  fi
  drop_broken_subsites
  nginx -t 2>&1 | sed 's/^/  /'
  systemctl reload-or-restart nginx
  ok "Webserver ausgeliefert unter $(base_url)"
}

setup_tls() {
  step "TLS-Zertifikat"
  if own_port && has_domain; then
    set_env COOKIE_SECURE true force
    warn "TLS übernimmt dein vorhandener Proxy. Leite dort https://$DOMAIN an http://<Adresse dieses Servers>:$HTTP_PORT weiter, mit WebSocket-Unterstützung (siehe INSTALL.md). Erst dann ist das Spiel erreichbar."
    return
  fi
  if ! has_domain; then
    set_env COOKIE_SECURE false force
    warn "Ohne Domain läuft das Spiel unverschlüsselt über HTTP. Passwörter werden dabei im Klartext übertragen."
    return
  fi
  if certbot --nginx -d "$DOMAIN" -m "$LE_EMAIL" --agree-tos --no-eff-email --redirect --non-interactive \
    --keep-until-expiring; then
    set_env COOKIE_SECURE true force
    write_nginx_app
    systemctl reload nginx
    systemctl enable -q --now certbot.timer
    ok "Zertifikat für $DOMAIN aktiv, die Verlängerung läuft automatisch"
  elif has_tls && grep -q ssl_certificate "$SITE"; then
    warn "Das Zertifikat konnte nicht geprüft oder erneuert werden. Das vorhandene bleibt aktiv."
  else
    set_env COOKIE_SECURE false force
    warn "Kein Zertifikat erhalten. Zeigt der DNS-Eintrag von $DOMAIN auf diesen Server, und ist Port 80 von außen erreichbar? Danach: Installer mit --repair starten."
  fi
}

setup_firewall() {
  step "Firewall einrichten"
  if own_port; then
    # Auf diesem Server laufen schon andere Dienste, deshalb wird keine Firewall neu eingeschaltet.
    if ! ufw status | grep -q 'Status: active'; then
      warn "Die Firewall ufw ist nicht aktiv. Wegen der anderen Dienste auf diesem Server schaltet der Installer sie nicht ein."
    elif has_domain; then
      local net
      for net in 10.0.0.0/8 172.16.0.0/12 192.168.0.0/16; do
        ufw allow from "$net" to any port "$HTTP_PORT" proto tcp comment Leitstelle-Live >/dev/null
      done
      ok "Port $HTTP_PORT ist für den Proxy auf diesem Server freigegeben"
    else
      ufw allow "$HTTP_PORT/tcp" comment Leitstelle-Live >/dev/null
      ok "Port $HTTP_PORT ist freigegeben"
    fi
    return
  fi
  local ports port others answer
  # Alle tatsächlichen SSH-Ports freigeben, bevor die Firewall aktiv wird.
  ports=$( {
    /usr/sbin/sshd -T 2>/dev/null | awk '$1 == "port" {print $2}'
    ss -ltnpH | awk '/"sshd"/ {print $4}' | sed 's/.*://'
    [[ -z ${SSH_CONNECTION:-} ]] || awk '{print $4}' <<< "$SSH_CONNECTION"
  } | sort -un)
  for port in ${ports:-22}; do ufw allow "$port/tcp" comment SSH >/dev/null; done
  ufw allow 80/tcp comment Leitstelle-Live >/dev/null
  ufw allow 443/tcp comment Leitstelle-Live >/dev/null
  if ufw status | grep -q 'Status: active'; then
    ok "Firewall war schon aktiv, die nötigen Ports sind freigegeben"
    return
  fi
  # Andere öffentliche Dienste dieses Servers nicht unbemerkt aussperren.
  # shellcheck disable=SC2086 # Die Ports sollen einzeln übergeben werden.
  others=$( {
    ss -ltnH | awk '{print $4 "/tcp"}'
    ss -lunH | awk '{print $4 "/udp"}'
  } | grep -vE '^(127\.|\[::1\]|\[?fe80|[0-9.]+%lo)' | sed 's/.*://' | sort -u |
    grep -vxE "$(printf '%s/tcp|' ${ports:-22})80/tcp|443/tcp|68/udp|546/udp" || true)
  if [[ -n $others ]]; then
    info "Weitere öffentlich erreichbare Dienste: $(paste -sd' ' <<< "$others")"
    answer=j
    if $INTERACTIVE; then read -rp "  Diese Ports weiterhin offen lassen? [J/n] " answer; fi
    if [[ ${answer:-j} == [jJ]* ]]; then
      for port in $others; do ufw allow "$port" comment 'vorhandener Dienst' >/dev/null; done
      warn "Offen gelassen, bitte prüfen: $(paste -sd' ' <<< "$others")"
    fi
  fi
  ufw --force enable >/dev/null
  ok "Firewall aktiv, SSH bleibt offen auf Port $(paste -sd, <<< "${ports:-22}")"
}

osm_size() { curl -fsSIL --retry 5 "$OSM_URL" | tr -d '\r' | awk 'tolower($1) == "content-length:" {n = $2} END {print n + 0}'; }

download_osm() { # DATEI VON BIS
  local target=$1 expected actual attempt PROGRESS_FILE=$1 PROGRESS_SIZE
  PROGRESS_SIZE=$(osm_size || true)
  # Fortsetzen ist nur mit derselben Quelle sinnvoll.
  [[ $(cat "$target.url" 2>/dev/null || true) == "$OSM_URL" ]] || rm -f "$target"
  echo "$OSM_URL" > "$target.url"
  for attempt in 1 2; do
    expected=$(curl -fsSL --retry 5 "$OSM_URL.md5" | awk '{print $1}')
    [[ $expected =~ ^[0-9a-f]{32}$ ]] || die "Prüfsumme nicht abrufbar: $OSM_URL.md5"
    with_progress "$2" "$3" - "OSM-Daten werden geladen" \
      curl -fsSL --retry 5 --retry-delay 10 --speed-limit 1000 --speed-time 60 -C - -o "$target" "$OSM_URL" ||
      die "Download fehlgeschlagen: $OSM_URL. Beim nächsten Start wird er fortgesetzt."
    info "Prüfe den Download ..."
    actual=$(md5sum "$target" | cut -d' ' -f1)
    if [[ $actual == "$expected" ]]; then return 0; fi
    # Meist hat Geofabrik zwischen Abbruch und Fortsetzung einen neuen Stand veröffentlicht.
    info "Prüfsumme stimmt nicht (Versuch $attempt), lade neu."
    rm -f "$target"
  done
  die "Die Prüfsumme der OSM-Daten stimmt wiederholt nicht."
}

# Gespeicherte Routen passen nur zu dem Graphen, mit dem sie berechnet wurden.
clear_route_cache() {
  local -x REDISCLI_AUTH
  REDISCLI_AUTH=$(env_value REDIS_PASSWORD)
  local pattern
  for pattern in 'leitstelle:route:*' 'leitstelle:coverage:*'; do
    redis-cli -h 127.0.0.1 --scan --pattern "$pattern" | xargs -r redis-cli -h 127.0.0.1 unlink >/dev/null
  done
}

restore_routing() {
  rm -rf "$ROUTING/neu"
  [[ -d $ROUTING/alt/graph ]] || return 0
  rm -rf "$ROUTING/graph"
  mv "$ROUTING/alt/graph" "$ROUTING/alt/format" "$ROUTING/"
  rm -rf "$ROUTING/alt"
  clear_route_cache
}

show_import_error() {
  { grep -E 'Exception|Error|Caused by' "$IMPORT_LOG" || tail -n 5 "$IMPORT_LOG"; } | tail -n 5 | cut -c1-300 | sed 's/^/  /' || true
}

# Ohne ExitOnOutOfMemoryError kann GraphHopper bei Speichermangel endlos auf einen beendeten Thread warten.
run_routing_app() { # GB ARGUMENTE...
  local heap=$1
  shift
  (cd / && exec runuser -u leitstelle -- java "-Xmx${heap}g" -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 \
    -jar "$OPT/current/app/leitstelle-live-routing.jar" "$@")
}

setup_routing() {
  local force=${1:-} heap pbf="$DATA/osm.pbf" fresh="$ROUTING/neu"
  step "Routing-Daten"
  if [[ -z $force ]] && cmp -s "$ROUTING/format" "$RELEASE/ROUTING_FORMAT" && [[ -d $ROUTING/graph ]]; then
    ok "Routing-Graph ist vorhanden"
    return
  fi
  info "Lade OSM-Daten: $OSM_URL"
  download_osm "$pbf" 5 20
  chown leitstelle: "$pbf"
  ok "Download geprüft"
  heap=$(($(ram_gb) * 6 / 10))
  ((heap <= 12)) || heap=12
  ((heap >= 2)) || heap=2
  info "Berechne den Routing-Graphen mit $heap GB Speicher. Für ganz Deutschland dauert das etwa 30 bis 90 Minuten."
  info "Bei einer SSH-Verbindung empfiehlt sich tmux oder screen. Ein Abbruch schadet nicht, der Schritt beginnt dann neu."
  info "Einzelheiten stehen in $IMPORT_LOG."
  systemctl stop "${SERVICES[@]}" 2>/dev/null || true
  rm -rf "$fresh"
  install -d -m 750 -o leitstelle -g leitstelle "$fresh"
  : > "$IMPORT_LOG"
  with_progress 20 88 "$IMPORT_LOG" "Import startet" run_routing_app "$heap" --import "$pbf" "$fresh/graph" "$fresh/geodata.tsv.gz" || {
    show_import_error
    die "Der Import ist fehlgeschlagen. Häufigste Ursache ist zu wenig Arbeitsspeicher (siehe INSTALL.md). Einzelheiten: $IMPORT_LOG"
  }
  with_progress 88 95 - "Orte und Adressen werden in die Datenbank übernommen" \
    leitstelle-live run-app --import-geodata "--file=$fresh/geodata.tsv.gz" ||
    die "Die Ortsdaten konnten nicht importiert werden."
  # Der alte Graph bleibt liegen, bis die neue Version nachweislich läuft (siehe restore_routing).
  rm -rf "$ROUTING/alt"
  if [[ -d $ROUTING/graph ]]; then
    install -d -m 750 "$ROUTING/alt"
    mv "$ROUTING/graph" "$ROUTING/format" "$ROUTING/alt/"
  fi
  mv "$fresh/graph" "$ROUTING/graph"
  cp "$RELEASE/ROUTING_FORMAT" "$ROUTING/format"
  clear_route_cache
  rm -rf "$fresh" "$pbf" "$pbf.url"
  ok "Routing-Graph und Ortsdaten importiert"
}

# Versionen vor 0.9.0 haben kein Gelände (Ufer, Berge, Küste) eingelesen, Versionen vor 0.21.0 keine Straßen für die
# Adresssuche, Versionen vor 0.63.0 keine Schulen, Bahnhöfe und anderen Orte für Einsätze, Versionen vor 0.64.0 keine
# Übungsplätze, Grenzübergänge, Häfen und Höhlen, Versionen vor 0.69.0 keine Kreisgrenzen, Versionen vor 0.74.0 keine Stadtgrenzen, Versionen vor 0.147.0 keine
# Chemieparks und großen Flüsse. Den Stand der Ortsarten vermerkt der Import (GeodataImporter.VERSION).
# Das holt ein Update nach, während das Spiel schon läuft. Ein Fehler ist kein Grund für ein Rollback.
refresh_geodata() {
  step "Ortsdaten"
  local known="SELECT EXISTS (SELECT 1 FROM terrain) AND EXISTS (SELECT 1 FROM streets) AND EXISTS (SELECT 1 FROM pois)
    AND obj_description('pois'::regclass) = 'ortsarten-8'"
  if [[ $(sql -d "$DB" -c "$known") == t ]]; then
    ok "Ortsdaten sind vorhanden"
    return
  fi
  info "Lese Adressen, Gelände, Schulen, Bahnhöfe und weitere Orte aus den OSM-Daten. Das Spiel läuft dabei weiter."
  if (load_geodata); then
    ok "Orte, Adressen und Gelände importiert"
  else
    warn "Die Ortsdaten sind noch nicht vollständig. Bis dahin entstehen Einsätze an beliebigen Adressen statt an passenden Orten, und nach einem Update von einer älteren Version können Adresssuche und Gelände fehlen. Führe das Update erneut aus."
  fi
}

# Auf demselben Datenträger liegt meist auch die Datenbank des laufenden Spiels, die darf nicht volllaufen.
enough_space() {
  local size free loaded
  size=$(osm_size)
  loaded=$(stat -c %s "$1" 2>/dev/null || echo 0)
  free=$(df --output=avail -B1 "$DATA" | tail -1)
  if ((free < size - loaded + 9000000000)); then
    warn "Für die Ortsdaten sind unter $DATA zu wenig Bytes frei: $free, nötig sind $((size - loaded + 9000000000))."
    return 1
  fi
}

# Bricht nur die eigene Subshell ab, deshalb prüft jeder Schritt sein Ergebnis selbst.
load_geodata() {
  trap - ERR
  local pbf="$DATA/osm.pbf" geodata="$DATA/geodata.tsv.gz"
  enough_space "$pbf" || return 1
  download_osm "$pbf" 0 40
  chown leitstelle: "$pbf" || return 1
  : > "$IMPORT_LOG"
  with_progress 40 85 "$IMPORT_LOG" "Import startet" run_routing_app 2 --geodata "$pbf" "$geodata" || {
    show_import_error
    return 1
  }
  with_progress 85 100 - "Orte und Adressen werden in die Datenbank übernommen" \
    leitstelle-live run-app --import-geodata "--file=$geodata" || return 1
  rm -f "$pbf" "$pbf.url" "$geodata"
}

create_admin() {
  step "Admin-Konto anlegen"
  leitstelle-live run-app --create-admin "--name=$ADMIN_USER" "--email=$ADMIN_EMAIL" --role=OWNER \
    <<< "$ADMIN_PASSWORD" | sed 's/^/  /'
}

setup_maintenance_jobs() {
  step "Backups und Logrotation"
  install -m 644 "$TEMPLATES/cron" /etc/cron.d/leitstelle-live
  install -m 644 "$TEMPLATES/logrotate" /etc/logrotate.d/leitstelle-live
  ok "Tägliches Backup um 04:17 Uhr, 14 Tage Aufbewahrung in /var/backups/leitstelle-live"
}

# Bis zu 10 Minuten: Sind beim Neustart viele Spieler online, verbinden sich alle zugleich neu und holen Fahrten nach.
# Stürzt das Spiel dabei immer wieder ab, etwa an einer Migration, steht das schon vorher fest.
wait_for_health() {
  local began=$SECONDS crashes before
  before=$(systemctl show -p NRestarts --value leitstelle-live 2>/dev/null) || true
  while ((SECONDS - began < 600)); do
    if curl -fsS -m 20 -o /dev/null http://127.0.0.1:8080/api/health 2>/dev/null; then live_line ''; return 0; fi
    crashes=$(systemctl show -p NRestarts --value leitstelle-live 2>/dev/null) || true
    crashes=$((${crashes:-0} - ${before:-0}))
    if ((crashes >= 4)); then
      live_line ''
      reason "Das Spiel ist beim Start ${crashes}-mal abgestürzt."
      return 1
    fi
    live_line "  Das Spiel startet, seit $(duration $((SECONDS - began)))"
    sleep 2
  done
  live_line ''
  reason "Das Spiel war nach 10 Minuten nicht bereit: $(curl -sS -m 20 http://127.0.0.1:8080/api/health 2>&1 | tr -d '\n' | cut -c1-200)"
  return 1
}

# Merkt sich, woran das Update scheitert. Eine Datei, weil die Schritte in einer Subshell laufen.
reason() { ! $UPDATING || echo "$*" >> "$REASONS"; }

# Versucht eine Prüfung mehrmals. Kurz nach dem Start ist das Spiel oft noch ausgelastet, ein Aussetzer ist kein Fehlschlag.
# Alle Prüfungen teilen sich die Zeit bis CHECK_UNTIL, jede läuft mindestens einmal.
patiently() { # BEFEHL...
  while true; do
    if "$@"; then return 0; fi
    ((SECONDS < CHECK_UNTIL)) || return 1
    sleep 5
  done
}

# Erst ganz laden, dann suchen: Hinter einer Pipe bräche grep -q den Abruf beim ersten Treffer ab.
page_has() { # TEXT CURL-ARGUMENTE...
  local text=$1 body
  shift
  body=$(curl -f "$@" 2>/dev/null) || return 1
  [[ $body == *"$text"* ]]
}

socket_guarded() { # CURL-ARGUMENTE...
  SOCKET_CODE=$(curl "$@" --http1.1 -o /dev/null -w '%{http_code}' -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
    -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGVzdHRlc3R0ZXN0dGVzdA==' 2>/dev/null) || true
  [[ $SOCKET_CODE == 401 ]]
}

start_services() {
  step "Dienste starten"
  systemctl restart "${SERVICES[@]}"
  info "Warte auf das Spiel-Backend (meist unter 3, höchstens 10 Minuten) ..."
  if ! wait_for_health; then
    journalctl -u leitstelle-live -u leitstelle-live-routing -n 40 --no-pager || true
    return 1
  fi
  ok "Backend, Datenbank, Redis und Routing antworten"
}

# Prüft den Weg, den auch Spieler nehmen: über Nginx.
check_health() {
  step "Gesundheitsprüfung"
  local url target code problem failed=false SOCKET_CODE='' CHECK_UNTIL=$((SECONDS + 180))
  url=$(base_url)
  target=127.0.0.1
  local host=${url#*://} curl_opts=(-sS -m 15)
  if own_port; then
    # Der Weg über den fremden Proxy lässt sich erst prüfen, wenn er eingerichtet ist.
    url=http://127.0.0.1:$HTTP_PORT
  else
    for code in 80 443; do curl_opts+=(--resolve "$host:$code:$target"); done
  fi
  if patiently page_has '"status":"ok"' "${curl_opts[@]}" "$url/api/health"; then ok "API über $url erreichbar"
  else warn "Die API ist über Nginx nicht erreichbar."; reason "Die API ist über Nginx nicht erreichbar."; failed=true; fi
  if patiently page_has 'id="app"' "${curl_opts[@]}" "$url/"; then ok "Frontend wird ausgeliefert"
  else warn "Das Frontend wird nicht ausgeliefert."; reason "Das Frontend wird nicht ausgeliefert."; failed=true; fi
  # Ohne Anmeldung muss der WebSocket-Endpunkt mit 401 antworten.
  if patiently socket_guarded "${curl_opts[@]}" "$url/ws"; then ok "WebSocket-Endpunkt erreichbar (verlangt Anmeldung)"
  else problem="WebSocket-Endpunkt antwortet mit ${SOCKET_CODE:-nichts} statt 401."; warn "$problem"; reason "$problem"; failed=true; fi
  if [[ $(sql -d "$DB" -c 'SELECT bool_and(success) FROM flyway_schema_history') == t ]]; then
    ok "Datenbank-Migrationen vollständig"
  else warn "Nicht alle Datenbank-Migrationen waren erfolgreich."; reason "Nicht alle Datenbank-Migrationen waren erfolgreich."; failed=true; fi
  if [[ $OSM_URL == "$GERMANY_URL" ]]; then
    if patiently page_has '"timeMs"' -sS -m 30 'http://127.0.0.1:8990/route?fromLat=52.5200&fromLon=13.4050&toLat=52.3906&toLon=13.0645'; then ok "Testroute Berlin → Potsdam berechnet"
    else warn "Die Testroute Berlin → Potsdam ist fehlgeschlagen."; reason "Die Testroute Berlin → Potsdam ist fehlgeschlagen."; failed=true; fi
  fi
  ! $failed
}

summary() {
  echo
  echo "${GREEN}${BOLD}Leitstelle-Live $(cat "$OPT/current/VERSION") läuft.${OFF}"
  echo "  Spiel:          $(base_url)"
  echo "  Admin-Bereich:  $(base_url)/admin"
  [[ -z $ADMIN_USER ]] || echo "  Admin-Konto:    $ADMIN_USER"
  echo "  Konfiguration:  $ENV_FILE"
  echo "  Protokoll:      $LOGS/install.log"
  echo
  echo "  leitstelle-live status | logs -f | restart | backup | update <datei>"
  show_warnings
}

show_warnings() {
  ((${#WARNINGS[@]})) || return 0
  echo
  echo "${YELLOW}Hinweise:${OFF}"
  printf '  - %s\n' "${WARNINGS[@]}"
}

# ---------------------------------------------------------------- Abläufe
run_install() {
  TOTAL=17
  [[ -n $OSM_URL ]] || OSM_URL=$GERMANY_URL
  check_system
  ask_settings
  install_packages
  prepare_directories
  prepare_secrets
  setup_database
  setup_redis
  install_release
  setup_units
  setup_nginx
  setup_tls
  setup_subsites
  setup_firewall
  setup_routing
  create_admin
  setup_maintenance_jobs
  start_services || die "Das Backend startet nicht. Details: leitstelle-live logs"
  touch "$DONE_MARK"
  rm -rf "$ROUTING/alt"
  prune_releases
  check_health || warn "Mindestens eine Prüfung ist fehlgeschlagen (siehe oben)."
  summary
}

migration_rank() { sql -d "$DB" -c 'SELECT coalesce(max(installed_rank), 0) FROM flyway_schema_history'; }

run_update() {
  TOTAL=7
  local previous old_rank backup
  # shellcheck source=/dev/null
  [[ ! -f $UPDATE_STATE ]] || . "$UPDATE_STATE"
  if [[ -f $UPDATE_STATE && $(readlink -f "$OPT/current") != "$previous" ]] &&
    systemctl is-active -q leitstelle-live && wait_for_health; then
    # Nach einem Neustart des Servers läuft die neue Version längst. Ein Rollback würde den Spielstand seitdem löschen.
    info "Das letzte Update wurde unterbrochen, die neue Version läuft aber. Sie bleibt erhalten."
    finish_update
  elif [[ -f $UPDATE_STATE ]]; then
    info "Das letzte Update wurde unterbrochen. Stelle zuerst die vorige Version wieder her."
    local version=$VERSION templates=$TEMPLATES
    trap '' INT TERM HUP
    rollback "$previous" "$old_rank" "$backup"
    trap - INT TERM HUP
    VERSION=$version TEMPLATES=$templates STEP=0
  fi
  previous=$(readlink -f "$OPT/current")
  if [[ $(printf '%s\n' "$VERSION" "$(cat "$previous/VERSION")" | sort -V | tail -1) != "$VERSION" ]]; then
    die "Installiert ist die neuere Version $(cat "$previous/VERSION"). Ein Wechsel auf $VERSION ist nicht möglich."
  fi
  info "Update von $(cat "$previous/VERSION") auf $VERSION"
  # Versionen vor 0.50.1 kennen den Hinweis nicht, und ohne ihn läuft das Update genauso.
  bash "$TOOL" announce-update on 2> /dev/null || true
  step "Datenbank sichern"
  backup=$(bash "$TOOL" backup | sed -n 's/^Backup erstellt: //p') || true
  if [[ ! -s $backup ]]; then
    bash "$TOOL" announce-update off 2> /dev/null || true
    die "Das Backup ist fehlgeschlagen, das Update wurde nicht begonnen."
  fi
  ok "$backup"
  old_rank=$(migration_rank)
  # Überlebt auch Absturz und Stromausfall: Der nächste Lauf stellt dann zuerst die alte Version wieder her.
  printf 'previous=%q\nold_rank=%q\nbackup=%q\n' "$previous" "$old_rank" "$backup" > "$UPDATE_STATE"
  # Bei Strg+C oder abgebrochener SSH-Verbindung endet nur der laufende Schritt, danach folgt das Rollback.
  trap : INT TERM HUP
  rm -f "$REASONS"
  UPDATING=true
  guarded apply_update
  UPDATING=false
  trap '' INT TERM HUP
  if ((RESULT == 0)); then
    rm -f "$UPDATE_STATE"
    trap : INT TERM HUP
    setup_subsites
    STEP=6
    refresh_geodata
    trap - INT TERM HUP
    show_warnings
    return
  fi
  local failed=$VERSION why
  why=$(paste -sd' ' "$REASONS" 2> /dev/null | cut -c1-500 | iconv -c -f UTF-8 -t UTF-8) || true
  rm -f "$REASONS"
  rollback "$previous" "$old_rank" "$backup"
  die "Das Update auf $failed ist fehlgeschlagen${why:+. Grund: ${why%.}}. Version $VERSION läuft wieder. Details: $LOGS/install.log"
}

# Ab hier gibt es kein Zurück mehr zur vorigen Version.
finish_update() { rm -rf "$ROUTING/alt" "$UPDATE_STATE"; }

# Führt Schritte in einer Subshell aus und legt das Ergebnis in RESULT ab. Nicht in „if“ aufrufen,
# denn dort würde bash Fehler innerhalb der Schritte übergehen.
guarded() {
  trap - ERR
  set +e
  (
    set -e
    trap 'on_error $LINENO "$BASH_COMMAND"' ERR
    "$@"
  )
  RESULT=$?
  set -e
  trap 'on_error $LINENO "$BASH_COMMAND"' ERR
}

apply_update() {
  install_release
  setup_units
  write_nginx_app
  drop_broken_subsites
  nginx -t 2>&1 | sed 's/^/  /'
  systemctl reload nginx
  setup_routing
  start_services
  check_health
  rm -rf "$ROUTING/alt"
  prune_releases
  summary
}

# Stellt Programm, Dienste, Nginx-Einbindung, Verwaltungsbefehl, Graph und wenn nötig die Datenbank zurück.
rollback() {
  local previous=$1 old_rank=$2 backup=$3
  echo
  echo "${RED}Stelle die vorige Version wieder her ...${OFF}"
  systemctl stop "${SERVICES[@]}" || true
  activate_release "$previous"
  restore_routing
  VERSION=$(cat "$previous/VERSION")
  TEMPLATES="$previous/installer/templates"
  setup_units
  write_nginx_app
  systemctl reload nginx || warn "Nginx konnte nicht neu geladen werden, bitte mit nginx -t prüfen."
  # Nur wenn die neue Version das Datenbankschema geändert hat, kommt das Backup zurück.
  if [[ $(migration_rank) != "$old_rank" ]]; then
    bash "$TOOL" restore "$backup" --yes ||
      die "Der Spielstand konnte nicht zurückgespielt werden, das Spiel ist gestoppt. Behebe die Ursache und starte den Installer erneut. Backup: $backup"
  fi
  install -m 755 "$previous/installer/bin/leitstelle-live" /usr/local/bin/leitstelle-live
  systemctl restart "${SERVICES[@]}"
  wait_for_health ||
    die "Auch die vorige Version $VERSION startet nicht. Backup: $backup. Details: leitstelle-live logs"
  rm -f "$UPDATE_STATE"
}

# Behält die drei neuesten Versionen, die aktive immer.
prune_releases() {
  local current dir
  current=$(readlink -f "$OPT/current")
  find "$OPT/releases" -mindepth 1 -maxdepth 1 -type d -printf '%T@ %p\n' | sort -rn | tail -n +4 | cut -d' ' -f2- |
    while read -r dir; do [[ $dir == "$current" ]] || rm -rf "$dir"; done
}

run_repair() {
  TOTAL=12
  check_ports
  install_packages
  prepare_directories
  prepare_secrets
  setup_database
  setup_redis
  setup_units
  setup_nginx
  setup_tls
  setup_subsites
  setup_firewall
  setup_maintenance_jobs
  install -m 755 "$TOOL" /usr/local/bin/leitstelle-live
  start_services || die "Das Backend startet nicht. Details: leitstelle-live logs"
  finish_update
  check_health || warn "Mindestens eine Prüfung ist fehlgeschlagen (siehe oben)."
  summary
}

rebuild_routing() {
  setup_routing force
  start_services
}

run_routing() {
  TOTAL=3
  [[ $OSM_URL != "$GERMANY_URL" ]] || (($(ram_gb) >= 15)) ||
    die "Für die Routing-Daten ganz Deutschlands sind mindestens 16 GB RAM nötig, vorhanden: $(ram_gb) GB. Wähle ein einzelnes Bundesland."
  local disk
  disk=$(df --output=avail -BG "$DATA" | tail -1 | tr -dc 0-9)
  [[ $OSM_URL != "$GERMANY_URL" || $SAVED_URL == "$GERMANY_URL" ]] || ((disk >= 40)) ||
    die "Für die Routing-Daten ganz Deutschlands sind mindestens 40 GB freier Speicher nötig, vorhanden: $disk GB."
  trap : INT TERM HUP
  guarded rebuild_routing
  if ((RESULT != 0)); then
    trap '' INT TERM HUP
    systemctl stop "${SERVICES[@]}" || true
    restore_routing
    systemctl start "${SERVICES[@]}"
    wait_for_health || die "Das Spiel startet auch mit den bisherigen Routing-Daten nicht. Details: leitstelle-live logs"
    die "Die Routing-Daten wurden nicht erneuert. Das Spiel läuft mit dem bisherigen Straßennetz weiter. Bei einem Wechsel der Region wiederhole den Befehl, damit auch die Ortssuche dazu passt."
  fi
  trap - INT TERM HUP
  STEP=2
  save_conf
  rm -rf "$ROUTING/alt"
  check_health || warn "Mindestens eine Prüfung ist fehlgeschlagen (siehe oben)."
  show_warnings
}

run_uninstall() {
  local answer word=entfernen
  if $PURGE; then
    word=ALLES-LOESCHEN
    echo "${RED}Datenbank, Konfiguration, Routing-Daten und alle Backups werden unwiderruflich gelöscht.${OFF}"
  else
    echo "Das Programm wird entfernt. Datenbank, Konfiguration, Routing-Daten und Backups bleiben erhalten."
  fi
  if ! $ASSUME_YES; then
    read -rp "Zum Bestätigen „$word“ eingeben: " answer
    [[ $answer == "$word" ]] || die "Abgebrochen."
  fi
  systemctl disable -q --now leitstelle-live leitstelle-live-routing leitstelle-live-task.{path,service} leitstelle-live-info.path 2>/dev/null || true
  rm -f /etc/systemd/system/leitstelle-live{,-routing,-task,-info}.service /etc/systemd/system/leitstelle-live-{task,info}.path /etc/cron.d/leitstelle-live \
    /etc/logrotate.d/leitstelle-live /etc/nginx/sites-enabled/leitstelle-live "$SITE" \
    /etc/nginx/sites-enabled/leitstelle-live-* "$SITE"-* /etc/nginx/conf.d/leitstelle-live.conf /usr/local/bin/leitstelle-live "$DONE_MARK"
  rm -rf "$TASKS" /etc/nginx/leitstelle-live /var/cache/nginx/leitstelle-tiles "$OPT"
  systemctl daemon-reload
  systemctl reload nginx 2>/dev/null || true
  if $PURGE; then
    as_postgres dropdb --if-exists --force "$DB"
    as_postgres dropuser --if-exists leitstelle
    if [[ -f /etc/redis/leitstelle-live.conf ]]; then
      sed -i '\|^include /etc/redis/leitstelle-live.conf$|d' /etc/redis/redis.conf
      rm -f /etc/redis/leitstelle-live.conf
      systemctl restart redis-server || true
    fi
    rm -rf "$ETC" "$DATA" /var/backups/leitstelle-live /root/leitstelle-live-admin.txt
    userdel leitstelle 2>/dev/null || true
  fi
  echo "Leitstelle-Live wurde entfernt. Pakete, Firewall-Regeln und Zertifikate sind unverändert."
}

main() {
  parse_args "$@"
  [[ $EUID -eq 0 ]] || die "Bitte als root ausführen: sudo bash leitstelle-live-installer-$VERSION.run"
  install -d -m 750 "$LOGS"
  exec 7>&1
  # tee überlebt Strg+C und Verbindungsabbruch, damit ein Rollback bis zum Ende protokolliert wird.
  exec > >(trap '' INT TERM HUP; exec tee -a "$LOGS/install.log") 2>&1
  trap 'on_error $LINENO "$BASH_COMMAND"' ERR
  exec 9> /run/leitstelle-live-installer.lock
  flock -n 9 || die "Der Installer läuft bereits."
  echo "${BOLD}Leitstelle-Live $VERSION${OFF}, $(date '+%d.%m.%Y %H:%M')"

  local installed=false
  [[ -f $DONE_MARK && -e $OPT/current ]] && installed=true
  if [[ $MODE == auto ]]; then if $installed; then MODE=update; else MODE=install; fi; fi
  if [[ $MODE != install && $MODE != uninstall ]] && ! $installed; then
    die "Es gibt noch keine abgeschlossene Installation. Starte den Installer ohne Option."
  fi
  load_conf
  if $PORT_GIVEN && [[ $HTTP_PORT != "$SAVED_PORT" ]]; then
    [[ $MODE != @(update|routing) ]] || die "Den Port ändert nur --repair --port $HTTP_PORT."
    [[ $MODE != repair || $VERSION == "$(cat "$OPT/current/VERSION")" ]] ||
      die "Installiert ist Version $(cat "$OPT/current/VERSION"). Aktualisiere zuerst auf $VERSION, danach ändere den Port mit --repair --port $HTTP_PORT."
  fi
  case $MODE in
    install) run_install ;;
    update) run_update ;;
    repair) run_repair ;;
    routing) run_routing ;;
    backup) bash "$TOOL" backup ;;
    uninstall) run_uninstall ;;
  esac
}

main "$@"

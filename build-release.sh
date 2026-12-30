#!/usr/bin/env bash
# Baut Backend, Routing-Dienst und Frontend und erzeugt daraus eine einzige Installer-Datei:
#   dist/leitstelle-live-installer-<version>.run
# Voraussetzungen: JDK 17 oder neuer, Maven, Node.js 22 oder neuer.
# Optionen: --skip-tests  Tests nicht ausführen (z. B. ohne lokale Testdatenbank)
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"
VERSION=$(tr -d '[:space:]' < VERSION)
[[ $VERSION =~ ^[0-9]+\.[0-9]+\.[0-9]+([-.][0-9A-Za-z.]+)?$ ]] || { echo "Ungültige Version in VERSION: $VERSION" >&2; exit 1; }

MAVEN_ARGS=(-B -q "-Drevision=$VERSION")
RUN_TESTS=true
for arg in "$@"; do
  case $arg in
    --skip-tests) RUN_TESTS=false; MAVEN_ARGS+=(-DskipTests) ;;
    *) echo "Unbekannte Option: $arg" >&2; exit 2 ;;
  esac
done
for tool in java mvn node npm tar sha256sum; do
  command -v "$tool" >/dev/null || { echo "Benötigtes Programm fehlt: $tool" >&2; exit 1; }
done

echo "==> [1/4] Backend und Routing-Dienst $VERSION bauen"
(cd backend && mvn "${MAVEN_ARGS[@]}" clean package)

echo "==> [2/4] Frontend und Plugin für das Stream Deck bauen"
(
  cd frontend
  npm ci --no-audit --no-fund
  if $RUN_TESTS; then npm run lint; npm test; fi
  npm run build
)
(
  # Das Plugin für das Stream Deck liegt später im Spiel zum Herunterladen bereit.
  cd streamdeck
  npm ci --no-audit --no-fund
  if $RUN_TESTS; then npm run lint; npm test; fi
  npm run build
)

echo "==> [3/4] Paketinhalt zusammenstellen"
STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT
mkdir -p "$STAGE/release/app" dist
cp backend/app/target/leitstelle-live.jar backend/routing/target/leitstelle-live-routing.jar "$STAGE/release/app/"
cp -r frontend/dist "$STAGE/release/web"
mkdir -p "$STAGE/release/web/streamdeck"
cp streamdeck/dist/leitstelle-live.streamDeckPlugin "$STAGE/release/web/streamdeck/"
cp -r installer "$STAGE/installer"
# Auch in der installierten Version, damit ein Rollback die passenden Vorlagen findet.
cp -r installer "$STAGE/release/installer"
cp VERSION installer/ROUTING_FORMAT "$STAGE/release/"
cp CHANGELOG.md INSTALL.md "$STAGE/release/"

echo "==> [4/4] Installer-Datei erzeugen"
PAYLOAD="$STAGE/payload.tar.gz"
tar -C "$STAGE" --owner=0 --group=0 -czf "$PAYLOAD" release installer
TARGET="dist/leitstelle-live-installer-$VERSION.run"
LINES=$(($(wc -l < installer/run-header.sh) + 1))
SHA=$(sha256sum "$PAYLOAD" | cut -d' ' -f1)
sed -e "s/@VERSION@/$VERSION/g" -e "s/@LINES@/$LINES/" -e "s/@SHA256@/$SHA/" installer/run-header.sh > "$TARGET"
cat "$PAYLOAD" >> "$TARGET"
chmod +x "$TARGET"
(cd dist && sha256sum "leitstelle-live-installer-$VERSION.run" > "leitstelle-live-installer-$VERSION.run.sha256")
echo "Fertig: $TARGET ($(du -h "$TARGET" | cut -f1))"

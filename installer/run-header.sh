#!/usr/bin/env bash
# Leitstelle-Live @VERSION@ – selbstentpackender Installer
# Aufruf: sudo bash leitstelle-live-installer-@VERSION@.run [--help]
set -euo pipefail
SKIP=@LINES@
EXPECTED=@SHA256@
FILE=${BASH_SOURCE[0]}

ACTUAL=$(tail -n +"$SKIP" "$FILE" | sha256sum | cut -d' ' -f1)
if [[ $ACTUAL != "$EXPECTED" ]]; then
  echo "FEHLER: Die Datei ist beschädigt (Prüfsumme stimmt nicht). Bitte lade sie erneut hoch." >&2
  exit 1
fi
WORK=$(mktemp -d "${TMPDIR:-/tmp}/leitstelle-live.XXXXXX")
trap 'rm -rf "$WORK"' EXIT
# Bei Abbruch wartet diese Hülle, bis install.sh aufgeräumt hat. Erst dann verschwindet das Paket.
trap : INT TERM HUP
tail -n +"$SKIP" "$FILE" | tar -xzf - -C "$WORK"
bash "$WORK/installer/install.sh" "$@"
exit 0

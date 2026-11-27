#!/bin/sh
set -e
HERE="$(CDPATH= cd -- "$(dirname "$0")" && pwd)"
OUT="${1:-$HERE/reboot_to_debian.zip}"
cd "$HERE/reboot_to_debian"
chmod 0755 switch.sh action.sh
zip -r9 "$OUT" module.prop action.sh switch.sh webroot
echo "Wrote $OUT"

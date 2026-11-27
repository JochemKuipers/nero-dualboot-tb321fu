#!/usr/bin/env bash
# Flash Nero Debian to slot B (device in fastboot).
# Env: NERO= path to Nero image dir, ESP= path to debian_esp.img
set -euo pipefail
ROOT="$(CDPATH= cd -- "$(dirname "$0")" && pwd)"
NERO="${NERO:?set NERO to Nero image directory (boot.img + userdata.simg)}"
ESP="${ESP:?set ESP to debian_esp.img}"
fastboot flash boot_b "$NERO/boot.img"
fastboot flash debian_esp "$ESP"
# Prefer raw over sparse if ABL sparse is flaky on your unit:
if [[ -f "${ROOT_IMG:-}" ]]; then
  echo "Use reflash_debian_root.sh for raw dd via adb, or:"
  echo "  fastboot flash debian_root \$ROOT_IMG"
else
  fastboot -S 256M flash debian_root "$NERO/userdata.simg"
fi
echo "Flashed. Next: fastboot set_active b && fastboot reboot"

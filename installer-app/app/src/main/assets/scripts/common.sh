#!/system/bin/sh
MODDIR="${MODDIR:-/data/adb/nero_dualboot}"
WORKDIR=/data/adb/nero_dualboot
IMGDIR=/sdcard/nero
BYNAME=/dev/block/by-name
STATUS="$WORKDIR/status.env"
LOG="$WORKDIR/install.log"

mkdir -p "$WORKDIR" "$IMGDIR" 2>/dev/null

log() { echo "$@" | tee -a "$LOG"; }
die() { log "ERROR: $*"; exit 1; }
require_root() { [ "$(id -u)" = "0" ] || die "need root"; }

bb() {
  if [ -x /data/adb/ksu/bin/busybox ]; then /data/adb/ksu/bin/busybox "$@"
  elif [ -x /data/adb/magisk/busybox ]; then /data/adb/magisk/busybox "$@"
  else "$@"; fi
}

panel_name() {
  pt="$(getprop ro.vendor.display.paneltype 2>/dev/null)"
  case "$pt" in
    1) echo BOE ;;
    0) echo CSOT ;;
    *) echo UNKNOWN ;;
  esac
}

part_path() {
  if [ -e "$BYNAME/$1" ]; then echo "$BYNAME/$1"
  elif [ -e "$BYNAME/${1}_a" ]; then echo "$BYNAME/${1}_a"
  else return 1
  fi
}

find_python() {
  for p in python3 python /data/data/com.termux/files/usr/bin/python3; do
    command -v "$p" >/dev/null 2>&1 && { echo "$p"; return 0; }
    [ -x "$p" ] && { echo "$p"; return 0; }
  done
  return 1
}

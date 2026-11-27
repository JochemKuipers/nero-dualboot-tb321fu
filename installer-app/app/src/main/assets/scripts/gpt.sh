#!/system/bin/sh
# Dump LUN0 GPT, split userdata into userdata + debian_esp + debian_root, write back.
# Env: ANDROID_GIB (default 128), ESP_MIB (default 288), CONFIRM=YES
MODDIR="${MODDIR:-/data/adb/nero_dualboot}"
. "$MODDIR/scripts/common.sh"
require_root

ANDROID_GIB="${ANDROID_GIB:-128}"
ESP_MIB="${ESP_MIB:-288}"
[ "$CONFIRM" = "YES" ] || die "set CONFIRM=YES to write GPT (destructive)"

DISK="${DISK:-/dev/block/sda}"
[ -e "$DISK" ] || die "missing $DISK"

if [ -e "$BYNAME/debian_root" ]; then
  log "debian_root already exists — GPT already split"
  exit 0
fi

PY=$(find_python) || die "python3 required for GPT split (install Termux python, or push gpt from PC)"
GPTDIR="$WORKDIR/gpt"
mkdir -p "$GPTDIR"

BS=4096
log "Dumping GPT from $DISK..."
dd if="$DISK" of="$GPTDIR/primary.bin" bs=$BS count=6 status=none || die "dd primary"
# backup GPT: last 5 blocks
SECTORS=$(bb blockdev --getsz "$DISK")
[ -n "$SECTORS" ] || die "cannot read disk size"
# sda uses 4096-byte logical blocks on this device; blockdev --getsz returns 512-byte sectors
# Prefer sysfs size (512-byte units) then convert
SIZE512=$(cat /sys/block/sda/size)
# number of 4096-byte blocks = SIZE512 / 8
BLOCKS=$((SIZE512 / 8))
START=$((BLOCKS - 5))
dd if="$DISK" of="$GPTDIR/backup.bin" bs=$BS skip=$START count=5 status=none || die "dd backup"

log "Splitting: Android userdata ${ANDROID_GIB}GiB, ESP ${ESP_MIB}MiB..."
"$PY" "$MODDIR/bin/gpt_split.py" \
  "$GPTDIR/primary.bin" "$GPTDIR/backup.bin" \
  "$GPTDIR/new_primary.bin" "$GPTDIR/new_backup.bin" \
  --android-gib "$ANDROID_GIB" --esp-mib "$ESP_MIB" \
  || die "gpt_split.py failed"

log "Writing new GPT (this shrinks Android userdata)..."
dd if="$GPTDIR/new_primary.bin" of="$DISK" bs=$BS seek=0 count=6 status=none || die "write primary"
dd if="$GPTDIR/new_backup.bin" of="$DISK" bs=$BS seek=$START count=5 status=none || die "write backup"
sync
bb blockdev --rereadpt "$DISK" 2>/dev/null || true
sleep 1

[ -e "$BYNAME/debian_root" ] || die "debian_root missing after GPT write — reboot and check"
[ -e "$BYNAME/debian_esp" ] || die "debian_esp missing after GPT write"

log "GPT split OK. Factory-reset Android once so userdata is reformatted to the new size."
echo "GPT_OK=1"

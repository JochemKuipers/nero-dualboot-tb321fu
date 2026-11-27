#!/system/bin/sh
# Full install pipeline. Env from app:
#   ANDROID_GIB ESP_MIB PANEL BOOT_IMG ESP_IMG ROOT_IMG
#   DO_GPT DO_FLASH DO_INJECT CONFIRM=YES
MODDIR="${MODDIR:-/data/adb/nero_dualboot}"
. "$MODDIR/scripts/common.sh"
require_root
[ "$CONFIRM" = "YES" ] || die "set CONFIRM=YES"

: > "$LOG"
log "=== Nero dual-boot install $(date) ==="
log "panel=${PANEL:-auto} android_gib=${ANDROID_GIB:-128} esp_mib=${ESP_MIB:-288}"

export CONFIRM=YES
export ANDROID_GIB ESP_MIB PANEL BOOT_IMG ESP_IMG ROOT_IMG MODDIR

if [ "${DO_GPT:-1}" = "1" ]; then
  log "--- GPT ---"
  sh "$MODDIR/scripts/gpt.sh" || die "GPT failed"
fi

if [ "${DO_FLASH:-1}" = "1" ]; then
  log "--- Flash ---"
  sh "$MODDIR/scripts/flash.sh" || die "Flash failed"
fi

if [ "${DO_INJECT:-1}" = "1" ]; then
  log "--- Inject fixes ---"
  sh "$MODDIR/scripts/inject_fixes.sh" || die "Inject failed"
fi

log "=== DONE ==="
log "Next: factory-reset Android if GPT was just split, then use Switch to Debian."
echo "INSTALL_OK=1"

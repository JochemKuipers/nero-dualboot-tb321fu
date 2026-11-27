#!/system/bin/sh
# Flash Nero images into slot-B / debian partitions.
# Env: BOOT_IMG ESP_IMG ROOT_IMG CONFIRM=YES PANEL=BOE|CSOT
MODDIR="${MODDIR:-/data/adb/nero_dualboot}"
. "$MODDIR/scripts/common.sh"
require_root
[ "$CONFIRM" = "YES" ] || die "set CONFIRM=YES to flash"

BOOT_IMG="${BOOT_IMG:?}"
ESP_IMG="${ESP_IMG:?}"
ROOT_IMG="${ROOT_IMG:?}"
PANEL="${PANEL:-$(panel_name)}"

[ -f "$BOOT_IMG" ] || die "missing BOOT_IMG=$BOOT_IMG"
[ -f "$ESP_IMG" ] || die "missing ESP_IMG=$ESP_IMG"
[ -f "$ROOT_IMG" ] || die "missing ROOT_IMG=$ROOT_IMG"
[ -e "$BYNAME/boot_b" ] || die "missing boot_b"
[ -e "$BYNAME/debian_esp" ] || die "missing debian_esp — run GPT split first"
[ -e "$BYNAME/debian_root" ] || die "missing debian_root — run GPT split first"

log "Flashing boot_b from $BOOT_IMG..."
dd if="$BOOT_IMG" of="$BYNAME/boot_b" bs=4M status=none || die "boot_b flash failed"
sync

log "Flashing debian_esp from $ESP_IMG..."
dd if="$ESP_IMG" of="$BYNAME/debian_esp" bs=4M status=none || die "debian_esp flash failed"
sync

# Patch GRUB default for panel on mounted ESP
MNT="$WORKDIR/mnt_esp"
mkdir -p "$MNT"
umount "$MNT" 2>/dev/null || true
if mount -t vfat "$BYNAME/debian_esp" "$MNT" 2>/dev/null || mount "$BYNAME/debian_esp" "$MNT"; then
  GRUB="$MNT/boot/grub/grub.cfg"
  if [ -f "$GRUB" ]; then
    case "$PANEL" in
      BOE)
        # Prefer nodp BOE entry if present; set default index of nodp if we can find it
        if grep -q "sm8650-lenovo-tb321fu-nodp.dtb" "$GRUB"; then
          # rewrite default to first nodp PARTLABEL entry — simplest: set default=1 when entry 0 is non-nodp
          if grep -n "nodp" "$GRUB" | head -1 | grep -q .; then
            sed -i 's/^set default=.*/set default=1/' "$GRUB" 2>/dev/null \
              || log "warn: could not sed grub default"
          fi
          log "ESP GRUB: panel=BOE (nodp preferred)"
        fi
        ;;
      CSOT)
        if grep -q "csot" "$GRUB"; then
          sed -i 's/^set default=.*/set default=0/' "$GRUB" 2>/dev/null || true
          log "ESP GRUB: panel=CSOT"
        else
          log "warn: CSOT panel but GRUB may be BOE-only — boot menu may need manual DTB"
        fi
        ;;
    esac
  fi
  umount "$MNT" || die "umount esp failed"
else
  log "warn: could not mount debian_esp to patch GRUB"
fi

log "Flashing debian_root from $ROOT_IMG (slow)..."
case "$ROOT_IMG" in
  *.simg)
    if command -v simg2img >/dev/null 2>&1; then
      TMP="$WORKDIR/root.raw"
      rm -f "$TMP"
      simg2img "$ROOT_IMG" "$TMP" || die "simg2img failed"
      dd if="$TMP" of="$BYNAME/debian_root" bs=4M status=none || die "debian_root flash failed"
      rm -f "$TMP"
    else
      die "ROOT_IMG is sparse (.simg) but simg2img not found — use userdata.raw"
    fi
    ;;
  *)
    dd if="$ROOT_IMG" of="$BYNAME/debian_root" bs=4M status=none || die "debian_root flash failed"
    ;;
esac
sync

log "Flash complete."
echo "FLASH_OK=1"

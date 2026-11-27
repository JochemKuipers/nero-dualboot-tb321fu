#!/system/bin/sh
# Flash Nero images into slot-B / debian partitions.
# Env: BOOT_IMG ESP_IMG ROOT_IMG CONFIRM=YES PANEL=BOE|CSOT
# ESP_IMG may be Nero's stock FAT super.img — GRUB is rewritten for PARTLABEL=debian_root.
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

# Dual-boot GRUB: PARTLABEL=debian_root (+ panel default). Works for stock Nero super.img too.
MNT="$WORKDIR/mnt_esp"
mkdir -p "$MNT"
umount "$MNT" 2>/dev/null || true
if mount -t vfat "$BYNAME/debian_esp" "$MNT" 2>/dev/null || mount "$BYNAME/debian_esp" "$MNT"; then
  GRUB_DIR="$MNT/boot/grub"
  mkdir -p "$GRUB_DIR" "$MNT/EFI/BOOT"
  case "$PANEL" in
    CSOT) DEF=3 ;; # CSOT PARTLABEL entry below
    *) DEF=1 ;;    # BOE nodp PARTLABEL
  esac
  cat > "$GRUB_DIR/grub.cfg" <<EOF
set timeout_style=menu
set timeout=8
set default=$DEF
set gfxpayload=keep

menuentry 'Debian - BOE + ESP kernel + PARTLABEL' {
    devicetree /dtb/sm8650-lenovo-tb321fu.dtb
    linux /Image-kirby-snap root=PARTLABEL=debian_root rootfstype=ext4 ro rootwait console=tty0 earlycon=efifb keep_bootcon loglevel=8 efi=novamap fbcon=map:0 fbcon=nodefer swiotlb=8192
    initrd /initramfs-kirby-snap.img
}

menuentry 'Debian - BOE nodp + ESP kernel + PARTLABEL' {
    devicetree /dtb/sm8650-lenovo-tb321fu-nodp.dtb
    linux /Image-kirby-snap root=PARTLABEL=debian_root rootfstype=ext4 ro rootwait console=tty0 earlycon=efifb keep_bootcon loglevel=8 efi=novamap fbcon=map:0 fbcon=nodefer swiotlb=8192
    initrd /initramfs-kirby-snap.img
}

menuentry 'Debian - BOE + rootfs kernel + PARTLABEL' {
    devicetree /dtb/sm8650-lenovo-tb321fu.dtb
    insmod part_gpt
    insmod ext2
    insmod search_part_label
    search --no-floppy --part-label --set=kirbyroot debian_root
    linux (\$kirbyroot)/boot/Image-kirby-integrated root=PARTLABEL=debian_root rootfstype=ext4 ro rootwait console=tty0 earlycon=efifb keep_bootcon loglevel=8 efi=novamap fbcon=map:0 fbcon=nodefer swiotlb=8192 kirby.rtc_offset=1
    initrd /initramfs-kirby-snap.img
}

menuentry 'Debian - CSOT + ESP kernel + PARTLABEL' {
    devicetree /dtb/csot-kirby-integrated.dtb
    linux /Image-kirby-snap root=PARTLABEL=debian_root rootfstype=ext4 ro rootwait console=tty0 earlycon=efifb keep_bootcon loglevel=8 efi=novamap fbcon=map:0 fbcon=nodefer swiotlb=8192
    initrd /initramfs-kirby-snap.img
}

menuentry 'Debian - BOE nodp + stock Nero UUID (fallback)' {
    devicetree /dtb/sm8650-lenovo-tb321fu-nodp.dtb
    linux /Image-kirby-snap root=UUID=7993d2e3-3180-41e6-adba-627919c458ee rootfstype=ext4 ro rootwait console=tty0 loglevel=8 efi=novamap
    initrd /initramfs-kirby-snap.img
}
EOF
  # Unquoted heredoc expands $DEF; escape \$kirbyroot so GRUB sees $kirbyroot
  echo 'configfile /boot/grub/grub.cfg' > "$MNT/EFI/BOOT/grub.cfg"
  sync
  umount "$MNT" || die "umount esp failed"
  log "ESP GRUB: dual-boot PARTLABEL (panel=$PANEL default=$DEF)"
else
  die "could not mount debian_esp to write dual-boot GRUB"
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

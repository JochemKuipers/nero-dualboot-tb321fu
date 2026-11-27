#!/usr/bin/env bash
# Build dual-boot debian_esp.img from Nero's FAT "super.img" (label Y700BOOT).
# Nero flashes that ESP to Android's super; we keep Android super and put this
# on debian_esp instead, with GRUB rooted on PARTLABEL=debian_root.
#
# Usage:
#   ./tools/prepare_debian_esp.sh /path/to/Nero/super.img [out/debian_esp.img]
#
# Needs: sudo (loop mount), python3. Pads image to ESP_MIB (default 288).
set -euo pipefail

SRC="${1:?usage: $0 <Nero/super.img> [debian_esp.img]}"
OUT="${2:-debian_esp.img}"
ESP_MIB="${ESP_MIB:-288}"
MNT="$(mktemp -d /tmp/nero-esp.XXXXXX)"
cleanup() { sudo umount "$MNT" 2>/dev/null || true; rmdir "$MNT" 2>/dev/null || true; }
trap cleanup EXIT

[[ -f "$SRC" ]] || { echo "missing $SRC" >&2; exit 1; }

cp -a -- "$SRC" "$OUT"
sudo mount -o loop,rw "$OUT" "$MNT"

sudo tee "$MNT/boot/grub/grub.cfg" >/dev/null <<'EOF'
set timeout_style=menu
set timeout=8
set default=1
set gfxpayload=keep

# Dual-boot: root on GPT PARTLABEL=debian_root (not Nero's stock UUID on userdata).
# Installer may rewrite set default= for BOE (nodp) vs CSOT.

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
    linux ($kirbyroot)/boot/Image-kirby-integrated root=PARTLABEL=debian_root rootfstype=ext4 ro rootwait console=tty0 earlycon=efifb keep_bootcon loglevel=8 efi=novamap fbcon=map:0 fbcon=nodefer swiotlb=8192 kirby.rtc_offset=1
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

mkdir -p "$MNT/EFI/BOOT"
echo 'configfile /boot/grub/grub.cfg' | sudo tee "$MNT/EFI/BOOT/grub.cfg" >/dev/null
sync
sudo umount "$MNT"
trap - EXIT
rmdir "$MNT" 2>/dev/null || true

python3 - "$OUT" "$ESP_MIB" <<'PY'
import os, sys
path, mib = sys.argv[1], int(sys.argv[2])
target = mib * 1024 * 1024
sz = os.path.getsize(path)
if sz < target:
    with open(path, "ab") as f:
        f.truncate(target)
    print(f"padded {sz} -> {target}")
elif sz > target:
    raise SystemExit(f"{path} is {sz} bytes > {target} (ESP_MIB={mib}); enlarge GPT --esp-mib or shrink image")
else:
    print(f"size ok {sz}")
PY

echo "wrote $OUT"
echo "Add it to the Nero zip next to boot.img and userdata.simg / userdata.raw."

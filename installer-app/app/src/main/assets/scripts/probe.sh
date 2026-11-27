#!/system/bin/sh
# Write machine-readable probe info for the installer app.
MODDIR="${MODDIR:-/data/adb/nero_dualboot}"
. "$MODDIR/scripts/common.sh"
require_root

MODEL="$(getprop ro.product.model)"
SERIAL="$(getprop ro.serialno)"
SLOT="$(getprop ro.boot.slot_suffix)"
PANEL="$(panel_name)"
PANELTYPE="$(getprop ro.vendor.display.paneltype)"
BUILD="$(getprop ro.build.display.id)"

DISK=""
DISK_BYTES=0
if [ -e /dev/block/sda ]; then
  DISK=/dev/block/sda
  DISK_BYTES=$(bb blockdev --getsize64 "$DISK" 2>/dev/null || cat /sys/block/sda/size 2>/dev/null | awk '{print $1*512}')
fi

has_debian=0
[ -e "$BYNAME/debian_root" ] && has_debian=1
has_esp=0
[ -e "$BYNAME/debian_esp" ] && has_esp=1

UD_BYTES=0
if p=$(part_path userdata); then
  UD_BYTES=$(bb blockdev --getsize64 "$p" 2>/dev/null || echo 0)
fi

boot_img=""
esp_img=""
root_img=""
for f in "$IMGDIR/boot.img" /sdcard/Download/boot.img; do [ -f "$f" ] && boot_img=$f && break; done
for f in "$IMGDIR/debian_esp.img" "$IMGDIR/debian_esp-fix.img" "$IMGDIR/super.img" /sdcard/Download/debian_esp.img /sdcard/Download/super.img; do [ -f "$f" ] && esp_img=$f && break; done
for f in "$IMGDIR/userdata.raw" "$IMGDIR/debian_root.img" "$IMGDIR/userdata.simg" /sdcard/Download/userdata.raw; do
  [ -f "$f" ] && root_img=$f && break
done

cat > "$STATUS" <<EOF
MODEL=$MODEL
SERIAL=$SERIAL
SLOT=$SLOT
PANEL=$PANEL
PANELTYPE=$PANELTYPE
BUILD=$BUILD
DISK=$DISK
DISK_BYTES=$DISK_BYTES
USERDATA_BYTES=$UD_BYTES
HAS_DEBIAN_ROOT=$has_debian
HAS_DEBIAN_ESP=$has_esp
BOOT_IMG=$boot_img
ESP_IMG=$esp_img
ROOT_IMG=$root_img
EOF

# Also print for the app log
cat "$STATUS"

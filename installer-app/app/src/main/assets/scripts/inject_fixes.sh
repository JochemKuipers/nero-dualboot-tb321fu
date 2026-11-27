#!/system/bin/sh
# Inject BOE touch firmware, autorotate +90 map, and Debian switcher into debian_root.
# Env: PANEL=BOE|CSOT CONFIRM=YES
MODDIR="${MODDIR:-/data/adb/nero_dualboot}"
. "$MODDIR/scripts/common.sh"
require_root
[ "$CONFIRM" = "YES" ] || die "set CONFIRM=YES"
PANEL="${PANEL:-$(panel_name)}"

[ -e "$BYNAME/debian_root" ] || die "debian_root missing"

MNT="$WORKDIR/mnt_root"
mkdir -p "$MNT"
umount "$MNT" 2>/dev/null || true
mount -t ext4 -o rw "$BYNAME/debian_root" "$MNT" || die "mount debian_root failed"

cleanup() { umount "$MNT" 2>/dev/null || true; }
trap cleanup EXIT

# Grow note: resize2fs runs on first Debian boot via firstboot unit
install -d "$MNT/usr/local/sbin" "$MNT/usr/local/bin" "$MNT/usr/share/applications" \
  "$MNT/etc/systemd/system" "$MNT/etc/sudoers.d" \
  "$MNT/usr/share/gnome-shell/extensions/y700-auto-rotate@local" \
  "$MNT/lib/firmware/qcom/sm8650/lenovo/tb321fu" \
  "$MNT/usr/local/libexec/nero-firstboot"

# Slot switcher + mark-success
install -m 0755 "$MODDIR/debian/y700-slotctl" "$MNT/usr/local/sbin/y700-slotctl"
install -m 0755 "$MODDIR/debian/reboot-to-android" "$MNT/usr/local/bin/reboot-to-android"
install -m 0644 "$MODDIR/debian/reboot-to-android.desktop" "$MNT/usr/share/applications/reboot-to-android.desktop"
install -m 0644 "$MODDIR/debian/y700-mark-boot-successful.service" "$MNT/etc/systemd/system/y700-mark-boot-successful.service"
printf '%s\n' '%sudo ALL=(root) NOPASSWD: /usr/local/sbin/y700-slotctl' \
  > "$MNT/etc/sudoers.d/y700-slotctl"
chmod 0440 "$MNT/etc/sudoers.d/y700-slotctl"

# Autorotate +90° map (TB321FU SensorProxy offset)
if [ -f "$MODDIR/debian/rotate.py" ]; then
  install -m 0644 "$MODDIR/debian/rotate.py" \
    "$MNT/usr/share/gnome-shell/extensions/y700-auto-rotate@local/rotate.py"
  log "Installed autorotate +90 map"
fi

# BOE touch firmware
if [ "$PANEL" = "BOE" ]; then
  FWSRC=""
  if [ -f /vendor/firmware/novatek_ts_boe_fw.bin ]; then
    FWSRC=/vendor/firmware
  elif [ -f "$MODDIR/firmware/novatek_ts_boe_fw.bin" ]; then
    FWSRC="$MODDIR/firmware"
  fi
  if [ -n "$FWSRC" ]; then
    install -m 0644 "$FWSRC/novatek_ts_boe_fw.bin" \
      "$MNT/lib/firmware/qcom/sm8650/lenovo/tb321fu/novatek_ts_boe_fw.bin"
    install -m 0644 "$FWSRC/novatek_ts_boe_mp.bin" \
      "$MNT/lib/firmware/qcom/sm8650/lenovo/tb321fu/novatek_ts_boe_mp.bin"
    log "Installed BOE touch firmware from $FWSRC"
  else
    log "warn: BOE panel but novatek_ts_boe_fw.bin not found"
  fi
fi

# First-boot: enable mark-success + resize2fs
cat > "$MNT/usr/local/libexec/nero-firstboot/firstboot.sh" <<'SH'
#!/bin/sh
set -e
if [ -e /dev/disk/by-partlabel/debian_root ]; then
  resize2fs /dev/disk/by-partlabel/debian_root || true
fi
systemctl enable --now y700-mark-boot-successful.service || true
# one-shot
systemctl disable nero-firstboot.service 2>/dev/null || true
rm -f /etc/systemd/system/multi-user.target.wants/nero-firstboot.service
SH
chmod 0755 "$MNT/usr/local/libexec/nero-firstboot/firstboot.sh"

cat > "$MNT/etc/systemd/system/nero-firstboot.service" <<'UNIT'
[Unit]
Description=Nero dual-boot first boot (resize + slot success)
After=local-fs.target
ConditionPathExists=/usr/local/libexec/nero-firstboot/firstboot.sh

[Service]
Type=oneshot
ExecStart=/usr/local/libexec/nero-firstboot/firstboot.sh
RemainAfterExit=yes

[Install]
WantedBy=multi-user.target
UNIT

mkdir -p "$MNT/etc/systemd/system/multi-user.target.wants"
ln -sf /etc/systemd/system/nero-firstboot.service \
  "$MNT/etc/systemd/system/multi-user.target.wants/nero-firstboot.service"

sync
log "Inject OK (panel=$PANEL)"
echo "INJECT_OK=1"

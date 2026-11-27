#!/bin/sh
# Install Debian-side dual-boot helpers into a live root (or chroot).
set -e
ROOT="${1:-/}"
HERE="$(CDPATH= cd -- "$(dirname "$0")" && pwd)"
install -d "$ROOT/usr/local/sbin" "$ROOT/usr/local/bin" "$ROOT/usr/share/applications" \
  "$ROOT/etc/systemd/system" "$ROOT/etc/sudoers.d"
install -m 0755 "$HERE/y700-slotctl" "$ROOT/usr/local/sbin/y700-slotctl"
install -m 0755 "$HERE/reboot-to-android" "$ROOT/usr/local/bin/reboot-to-android"
install -m 0644 "$HERE/reboot-to-android.desktop" "$ROOT/usr/share/applications/reboot-to-android.desktop"
install -m 0644 "$HERE/y700-mark-boot-successful.service" "$ROOT/etc/systemd/system/y700-mark-boot-successful.service"
printf '%s\n' '%sudo ALL=(root) NOPASSWD: /usr/local/sbin/y700-slotctl' \
  > "$ROOT/etc/sudoers.d/y700-slotctl"
chmod 0440 "$ROOT/etc/sudoers.d/y700-slotctl"
if [ "$ROOT" = "/" ] && command -v systemctl >/dev/null 2>&1; then
  systemctl daemon-reload
  systemctl enable --now y700-mark-boot-successful.service || true
fi
echo "Installed Reboot to Android + mark-boot-successful"

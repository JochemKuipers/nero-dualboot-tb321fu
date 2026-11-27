#!/system/bin/sh
# Switch next boot to slot B (Debian) via bootctl, with ZUI AIDL fallback.
set_slot() {
  if command -v bootctl >/dev/null 2>&1; then
    bootctl set-active-boot-slot 1 && return 0
  fi
  return 1
}

get_slot() {
  if command -v bootctl >/dev/null 2>&1; then
    bootctl get-active-boot-slot 2>/dev/null
    return 0
  fi
  return 1
}

if ! set_slot; then
  # ZUI 17.5 vendor exposes AIDL IBootControl; GSI/stock bootctl may only speak HIDL.
  service call android.hardware.boot.IBootControl/default 9 i32 1 >/dev/null 2>&1 \
    || { echo "Failed: could not set active boot slot to B"; exit 1; }
fi

active="$(get_slot)"
if [ "$active" != "1" ]; then
  # Recheck via AIDL getActiveBootSlot (transaction 1)
  out="$(service call android.hardware.boot.IBootControl/default 1 2>/dev/null)"
  echo "$out" | grep -q "00000001" || {
    echo "Failed: next slot is not B (got: $active / $out)"
    exit 1
  }
fi

echo "Switched to Debian (slot B), rebooting..."
sync
sleep 1
svc power reboot || reboot

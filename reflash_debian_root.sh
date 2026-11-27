#!/usr/bin/env bash
# Stream a raw root image onto debian_root from a booted Android (adb root).
# Use when fastboot sparse flash corrupts the ext4.
set -euo pipefail
RAW="${1:?usage: $0 /path/to/userdata.raw}"
test -f "$RAW"
echo "Raw: $RAW ($(stat -c%s "$RAW") bytes)"
adb wait-for-device
adb shell "su -c 'test -e /dev/block/by-name/debian_root'"
echo "Streaming (several minutes)…"
adb shell "su -c 'dd of=/dev/block/by-name/debian_root bs=4M status=none'" < "$RAW"
adb shell "su -c 'sync'"
HOST=$(dd if="$RAW" bs=1M count=64 status=none | sha256sum | awk '{print $1}')
DEV=$(adb shell "su -c 'dd if=/dev/block/by-name/debian_root bs=1M count=64 status=none 2>/dev/null | sha256sum'" | awk '{print $1}' | tr -d '\r')
echo "host=$HOST"
echo "dev =$DEV"
test "$HOST" = "$DEV"
echo "OK"

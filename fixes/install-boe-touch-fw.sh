#!/bin/sh
# BOE panel needs novatek_ts_boe_fw.bin (Nero image only ships CSOT).
# Extract from Android vendor: /vendor/firmware/novatek_ts_boe_{fw,mp}.bin
set -eu
DEST=/lib/firmware/qcom/sm8650/lenovo/tb321fu
SRC=${1:-$(dirname "$0")/firmware}
install -m 0644 "$SRC/novatek_ts_boe_fw.bin" "$DEST/novatek_ts_boe_fw.bin"
install -m 0644 "$SRC/novatek_ts_boe_mp.bin" "$DEST/novatek_ts_boe_mp.bin"
if [ -e /sys/bus/spi/drivers/NVT-ts-spi/spi0.0 ]; then
  echo spi0.0 > /sys/bus/spi/drivers/NVT-ts-spi/unbind
  sleep 1
fi
echo spi0.0 > /sys/bus/spi/drivers/NVT-ts-spi/bind

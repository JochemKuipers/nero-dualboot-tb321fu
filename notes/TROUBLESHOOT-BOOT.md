# Boot troubleshooting (blank panel / initramfs)

## Symptoms

| What you see | Likely cause |
|--------------|--------------|
| Backlight on, black UI | Wrong panel DTB — try **nodp** (`sm8650-lenovo-tb321fu-nodp.dtb` on BOE) |
| Initramfs / emergency shell | `root=` wrong or `debian_root` not mounted |

Prefer GRUB entries with `root=PARTLABEL=debian_root` (not a baked-in UUID from someone else’s image).

## On the initramfs shell

```sh
cat /proc/cmdline
ls /dev/disk/by-partlabel/
blkid
dmesg | grep -iE 'ext4|error|debian|partlabel|uuid' | tail -40
```

If `debian_root` exists:

```sh
mkdir /r
mount -t ext4 /dev/disk/by-partlabel/debian_root /r
ls /r/boot
exec switch_root /r /sbin/init
```

## Touch dead on BOE

Kernel log looks for `novatek_ts_boe_fw.bin`. The installer app injects it; or copy from Android `/vendor/firmware/` into Debian:

`/lib/firmware/qcom/sm8650/lenovo/tb321fu/novatek_ts_boe_{fw,mp}.bin`

then rebind `NVT-ts-spi` or reboot.

## Autorotate wrong by 90°

Kirby’s SensorProxy mapping often needs a +90° offset — see `fixes/rotate.py` (also injected by the app).

## Rescue

1. Soft: restore original GPT, `fastboot set_active a`, wipe data  
2. Hard: Lenovo Software Fix / EDL 9008 for TB321FU  
3. After stock flash: restore `persist` / modemst / fsg from **your** private backup if needed  

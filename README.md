# Nero dual-boot for Lenovo Legion Y700 TB321FU (Kirby)

Unofficial dual-boot of **stock ZUI Android** (slot A) and **Nero Debian** (slot B) by shrinking `userdata` and adding `debian_esp` + `debian_root`. Android’s `super` is not replaced.

> **Brick / data-loss risk:** This rewrites the GPT, shrinks `userdata`, and flashes boot/ESP/root images. A bad flash, wrong panel choice, interrupted write, or buggy script can soft-brick the tablet, wipe Android data, or leave Debian unbootable. Keep a full stock backup and a working **Lenovo Software Fix / 9008 (EDL)** recovery path **before** you start. You are solely responsible for what happens to your device.
>
> **AI disclosure:** Large parts of this kit (installer app, scripts, docs) were written or edited with AI assistance. Treat it as experimental community tooling, not a vendor-supported product. Read the scripts, verify on your own hardware, and do not assume every path has been tested on every panel or firmware.

## Nero image

- Download: [Google Drive](https://drive.google.com/file/d/1LChH5eKeH34e56zkGqkU0Khnf54eA38W/view?usp=sharing)
- Original post: [t.me/haloroms/280](https://t.me/haloroms/280)

This kit does **not** redistribute Nero; grab the zip from the links above and feed it to the installer app as-is.

## What you get

| Piece | Role |
|-------|------|
| **Installer app** (`installer-app/`) | Rooted APK: pick stock Nero zip, GPT + flash + GRUB patch + inject; then **Reboot to Debian** |
| **Host tools** | `tools/gpt_split.py`; optional `tools/prepare_debian_esp.sh` (PC-only flash) |
| **Debian switcher** | Injected by the app (`y700-slotctl`, Reboot to Android) |
| **Optional KSU module** | `switchers/android/reboot_to_debian` — slot-B reboot only |

## Requirements

- TB321FU, unlocked bootloader, rooted Android (KernelSU / Magisk)
- Stock Nero zip (`boot.img`, FAT `super.img` ESP, `userdata.simg` / `.raw`)
- ~32+ GiB free for Debian after you choose Android userdata size

### Panel

| `getprop ro.vendor.display.paneltype` | Panel |
|--------------------------------------|--------|
| `1` | **BOE** (needs `novatek_ts_boe_fw.bin`; app injects it) |
| `0` / other | **CSOT** (Nero already ships CSOT touch FW) |

On many BOE units the working display DTB is **`sm8650-lenovo-tb321fu-nodp.dtb`**.

## Quick path (installer app)

1. Build and install the app:

   ```bash
   cd installer-app
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

2. Put the **stock Nero zip** on the tablet (no PC prep). It must contain:

   - `boot.img`
   - `super.img` (Nero’s FAT ESP — the app flashes it to `debian_esp` and rewrites GRUB for `PARTLABEL=debian_root`)
   - `userdata.simg` **or** `userdata.raw` **or** `debian_root.img`

   A pre-patched `debian_esp.img` is also accepted if you prefer.

3. On the tablet (rooted): open **Nero Dual Boot** → grant root → select the zip → set Android GiB / panel → **Install**.

4. If GPT was rewritten: **factory-reset Android** once so userdata matches the new size, re-root if needed.

5. App shows **Reboot to Debian** when `debian_root` exists.

6. In Debian: finish GNOME setup; first boot runs resize + slot-success. Use **Reboot to Android** to return.

GPT split and sparse unsparse run **inside the app** (no Termux).

## Host-only GPT / flash (optional)

```bash
# Dump GPT on device, pull, then:
python3 tools/gpt_split.py primary.bin backup.bin new_primary.bin new_backup.bin \
  --android-gib 128 --esp-mib 288
# Write new_* back to /dev/block/sda (4096-byte blocks), then flash images.
```

For host flash, build ESP with `./tools/prepare_debian_esp.sh Nero/super.img debian_esp.img` (the app does this on-device). See `flash_slot_b.sh` / `reflash_debian_root.sh`.

## Layout after split

```
userdata     → Android (size you chose)
debian_esp   → FAT ESP (GRUB + kernel/DTB)
debian_root  → ext4 Nero root
boot_b       → Nero UEFI boot.img
```

## Known fixes the app injects

- **BOE touch:** `novatek_ts_boe_{fw,mp}.bin` (Nero image often ships CSOT only)
- **Autorotate:** +90° SensorProxy map for Kirby
- **Switchers:** `y700-slotctl`, mark-boot-successful, Reboot to Android

## Troubleshooting

See [notes/TROUBLESHOOT-BOOT.md](notes/TROUBLESHOOT-BOOT.md).

## Privacy

Do **not** publish `backup/` (full partition dumps / personal data). It is gitignored. Keep Software Fix packages and GPT dumps offline for your own recovery.

## License

MIT — see [LICENSE](LICENSE). Nero Debian images and Lenovo firmware remain under their own terms; this repo does not redistribute them.

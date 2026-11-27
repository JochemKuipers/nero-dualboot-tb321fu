# Nero dual-boot for Lenovo Legion Y700 TB321FU (Kirby)

Unofficial dual-boot of **stock ZUI Android** (slot A) and **Nero Debian** (slot B) by shrinking `userdata` and adding `debian_esp` + `debian_root`. Android’s `super` is not replaced.

> **Risk:** rewrites the GPT and erases Android user data when you split. Keep a full stock backup and a working **Lenovo Software Fix / 9008** path before you start.

## Nero image

- Download: [Google Drive](https://drive.google.com/file/d/1LChH5eKeH34e56zkGqkU0Khnf54eA38W/view?usp=sharing)
- Original post: [t.me/haloroms/280](https://t.me/haloroms/280)

This kit does **not** redistribute Nero; grab the zip from the links above, then build `debian_esp.img` from Nero’s FAT `super.img` (see below) and add it to the zip.

## What you get

| Piece | Role |
|-------|------|
| **Installer app** (`installer-app/`) | Rooted APK: pick a zip, set Android size / panel, GPT + flash + inject; then **Reboot to Debian** |
| **Host tools** | `tools/prepare_debian_esp.sh`, `tools/gpt_split.py` |
| **Debian switcher** | Injected by the app (`y700-slotctl`, Reboot to Android) |
| **Optional KSU module** | `switchers/android/reboot_to_debian` — slot-B reboot only |

## Requirements

- TB321FU, unlocked bootloader, rooted Android (KernelSU / Magisk)
- Nero Debian images (`boot.img`, rootfs as `userdata.raw` or `.simg`)
- Dual-boot **`debian_esp.img`** built from Nero’s `super.img` (below)
- ~32+ GiB free for Debian after you choose Android userdata size

### Panel

| `getprop ro.vendor.display.paneltype` | Panel |
|--------------------------------------|--------|
| `1` | **BOE** (needs `novatek_ts_boe_fw.bin`; app injects it) |
| `0` / other | **CSOT** (Nero already ships CSOT touch FW) |

On many BOE units the working display DTB is **`sm8650-lenovo-tb321fu-nodp.dtb`**.

## Build `debian_esp.img`

Nero’s package ships a FAT ESP as **`super.img`** (label `Y700BOOT`: GRUB + Kirby kernel/DTBs). Stock Nero flashes that over Android `super`. Dual-boot keeps Android `super` and puts a patched copy on `debian_esp` instead:

```bash
# from the unzipped Nero folder (has boot.img, super.img, userdata.simg):
./tools/prepare_debian_esp.sh /path/to/Nero/super.img debian_esp.img
# then zip boot.img + debian_esp.img + userdata.simg (or .raw) together
```

The script rewrites GRUB to `root=PARTLABEL=debian_root`, adds BOE / BOE-nodp / CSOT entries, and pads to 288 MiB (override with `ESP_MIB=`). Needs `sudo` for the loop mount.

## Quick path (installer app)

1. Build and install the app:

   ```bash
   cd installer-app
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

2. Make a zip that contains:

   - `boot.img`
   - `debian_esp.img` (from `prepare_debian_esp.sh` above)
   - `userdata.raw` **or** `userdata.simg` **or** `debian_root.img`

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

See `flash_slot_b.sh` / `reflash_debian_root.sh` for example flash flows (edit paths).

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

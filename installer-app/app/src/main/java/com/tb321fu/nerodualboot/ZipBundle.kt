package com.tb321fu.nerodualboot

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipInputStream

object ZipBundle {
    data class Images(
        val boot: File,
        val esp: File,
        val root: File
    )

    private val BOOT_NAMES = listOf("boot.img", "boot_b.img")
    // Nero ships the FAT ESP as super.img; prefer an already-patched debian_esp if present.
    private val ESP_NAMES = listOf(
        "debian_esp-fix.img", "debian_esp.img", "esp.img", "super.img"
    )
    private val ROOT_NAMES = listOf(
        "userdata.raw", "debian_root.img", "userdata.simg", "userdata.img"
    )

    fun extract(context: Context, uri: Uri, destDir: File, log: (String) -> Unit): Images {
        destDir.mkdirs()
        destDir.listFiles()?.forEach { it.deleteRecursively() }

        log("Extracting zip…")
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = File(entry.name).name
                    if (name.startsWith(".") || name.startsWith("__MACOSX")) continue
                    val interesting = (BOOT_NAMES + ESP_NAMES + ROOT_NAMES).any {
                        name.equals(it, ignoreCase = true)
                    }
                    if (!interesting) {
                        zis.closeEntry()
                        continue
                    }
                    val out = File(destDir, name)
                    log("  $name")
                    out.outputStream().use { zis.copyTo(it) }
                    zis.closeEntry()
                }
            }
        } ?: error("cannot open zip")

        fun find(names: List<String>): File? =
            names.map { File(destDir, it) }.firstOrNull { it.isFile }
                ?: destDir.walkTopDown().firstOrNull { f ->
                    f.isFile && names.any { it.equals(f.name, ignoreCase = true) }
                }

        val boot = find(BOOT_NAMES) ?: error("zip missing boot.img")
        val esp = find(ESP_NAMES)
            ?: error("zip missing super.img / debian_esp.img (Nero ESP)")
        val root = find(ROOT_NAMES)
            ?: error("zip missing userdata.raw / userdata.simg / debian_root.img")
        if (esp.name.equals("super.img", ignoreCase = true)) {
            log("Using Nero super.img as ESP (GRUB will be patched for debian_root on flash)")
        }
        return Images(boot, esp, root)
    }
}

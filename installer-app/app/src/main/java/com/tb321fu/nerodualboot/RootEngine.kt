package com.tb321fu.nerodualboot

import android.content.Context
import com.topjohnwu.superuser.Shell
import java.io.File

object RootEngine {
    const val MODDIR = "/data/adb/nero_dualboot"

    init {
        Shell.enableVerboseLogging = false
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(120)
        )
    }

    fun isRooted(): Boolean = Shell.isAppGrantedRoot() == true || Shell.getShell().isRoot

    fun ensureAssets(context: Context) {
        val root = File(MODDIR)
        Shell.cmd(
            "mkdir -p $MODDIR/scripts $MODDIR/firmware $MODDIR/debian $MODDIR/bin",
            "chmod 755 $MODDIR"
        ).exec()

        fun copyAssetDir(assetPath: String, destPath: String) {
            val am = context.assets
            val list = am.list(assetPath)
            if (list.isNullOrEmpty()) {
                // File (list is null) or empty dir — try open as file.
                runCatching {
                    am.open(assetPath).use { input ->
                        val tmp = File(context.cacheDir, File(assetPath).name)
                        tmp.outputStream().use { input.copyTo(it) }
                        val parent = File(destPath).parent ?: MODDIR
                        Shell.cmd(
                            "mkdir -p '$parent'",
                            "cp -f '${tmp.absolutePath}' '$destPath'"
                        ).exec()
                    }
                }
                return
            }
            Shell.cmd("mkdir -p '$destPath'").exec()
            for (name in list) {
                copyAssetDir("$assetPath/$name", "$destPath/$name")
            }
        }

        copyAssetDir("scripts", "$MODDIR/scripts")
        copyAssetDir("firmware", "$MODDIR/firmware")
        copyAssetDir("debian", "$MODDIR/debian")
        copyAssetDir("bin", "$MODDIR/bin")
        Shell.cmd(
            "chmod 755 $MODDIR/scripts/*.sh $MODDIR/debian/y700-slotctl $MODDIR/debian/reboot-to-android 2>/dev/null || true"
        ).exec()
    }

    fun run(vararg lines: String): Shell.Result =
        Shell.cmd(*lines).exec()

    fun runLogged(script: String, env: Map<String, String> = emptyMap()): Shell.Result {
        val exports = env.entries.joinToString(" ") { (k, v) ->
            "$k='${v.replace("'", "'\\''")}'"
        }
        val cmd = "MODDIR='$MODDIR' $exports sh '$MODDIR/scripts/$script'"
        return Shell.cmd(cmd).exec()
    }

    fun readStatus(): Map<String, String> {
        val out = Shell.cmd("cat $MODDIR/status.env 2>/dev/null").exec().out
        return out.mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()
    }
}

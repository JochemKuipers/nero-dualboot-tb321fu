package com.tb321fu.nerodualboot

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class PanelChoice { Auto, BOE, CSOT }

class InstallerViewModel(app: Application) : AndroidViewModel(app) {
    var rooted by mutableStateOf<Boolean?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var log by mutableStateOf("")
        private set
    var status by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var androidGib by mutableIntStateOf(128)
    var espMib by mutableIntStateOf(288)
    var panel by mutableStateOf(PanelChoice.Auto)
    var zipName by mutableStateOf<String?>(null)
        private set
    private var zipUri by mutableStateOf<Uri?>(null)

    var doGpt by mutableStateOf(true)
    var doFlash by mutableStateOf(true)
    var doInject by mutableStateOf(true)

    val debianInstalled: Boolean
        get() = status["HAS_DEBIAN_ROOT"] == "1"

    init {
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(3600)
        )
        viewModelScope.launch { bootstrap() }
    }

    private fun append(msg: String) {
        log = if (log.isEmpty()) msg else log + "\n" + msg
    }

    private suspend fun bootstrap() = withContext(Dispatchers.IO) {
        val ok = try {
            RootEngine.ensureAssets(getApplication())
            RootEngine.isRooted()
        } catch (e: Exception) {
            append("Root init failed: ${e.message}")
            false
        }
        rooted = ok
        if (ok) probeInternal()
        else append("Root required. Grant Superuser to Nero Dual Boot.")
    }

    fun probe() {
        viewModelScope.launch {
            busy = true
            withContext(Dispatchers.IO) { probeInternal() }
            busy = false
        }
    }

    private fun probeInternal() {
        RootEngine.ensureAssets(getApplication())
        val r = RootEngine.runLogged("probe.sh")
        append(r.out.joinToString("\n"))
        if (r.err.isNotEmpty()) append(r.err.joinToString("\n"))
        status = RootEngine.readStatus()
    }

    fun setZip(uri: Uri, displayName: String?) {
        zipUri = uri
        zipName = displayName ?: uri.lastPathSegment ?: "bundle.zip"
        append("Selected zip: $zipName")
    }

    private fun resolvedPanel(): String = when (panel) {
        PanelChoice.BOE -> "BOE"
        PanelChoice.CSOT -> "CSOT"
        PanelChoice.Auto -> status["PANEL"]?.takeIf { it == "BOE" || it == "CSOT" } ?: "BOE"
    }

    fun install() {
        val uri = zipUri
        if (uri == null) {
            append("Pick a Nero dual-boot zip first.")
            return
        }
        viewModelScope.launch {
            busy = true
            append("Starting install…")
            withContext(Dispatchers.IO) {
                try {
                    RootEngine.ensureAssets(getApplication())
                    val work = File(RootEngine.MODDIR, "work").also {
                        Shell.cmd("mkdir -p '${it.absolutePath}'", "chmod 777 '${it.absolutePath}'").exec()
                    }
                    // App-accessible extract dir then move with root if needed
                    val extractDir = File(getApplication<Application>().cacheDir, "nero_zip").also {
                        it.deleteRecursively()
                        it.mkdirs()
                    }
                    val images = ZipBundle.extract(getApplication(), uri, extractDir, ::append)
                    val imgDir = File(RootEngine.MODDIR, "images")
                    Shell.cmd(
                        "rm -rf '${imgDir.absolutePath}'",
                        "mkdir -p '${imgDir.absolutePath}'",
                        "cp -f '${images.boot.absolutePath}' '${imgDir.absolutePath}/boot.img'",
                        "cp -f '${images.esp.absolutePath}' '${imgDir.absolutePath}/debian_esp.img'",
                        "cp -f '${images.root.absolutePath}' '${imgDir.absolutePath}/${images.root.name}'"
                    ).exec()

                    var rootFile = File(imgDir, images.root.name)
                    if (SparseImage.isSparse(rootFile) || rootFile.name.endsWith(".simg", true)) {
                        val rawOut = File(getApplication<Application>().cacheDir, "userdata.raw")
                        // unsparse in app sandbox from copied file in cache
                        val localSparse = File(extractDir, images.root.name)
                        val raw = SparseImage.ensureRaw(localSparse, getApplication<Application>().cacheDir, ::append)
                        Shell.cmd(
                            "cp -f '${raw.absolutePath}' '${imgDir.absolutePath}/userdata.raw'"
                        ).exec()
                        rootFile = File(imgDir, "userdata.raw")
                        rawOut.delete()
                    }

                    val bootImg = File(imgDir, "boot.img").absolutePath
                    val espImg = File(imgDir, "debian_esp.img").absolutePath
                    val rootImg = rootFile.absolutePath

                    if (doGpt) {
                        append("--- GPT split (in-app, no Termux) ---")
                        splitGptWithKotlin(work)
                    }
                    if (doFlash) {
                        append("--- Flash ---")
                        val r = RootEngine.runLogged(
                            "flash.sh",
                            mapOf(
                                "CONFIRM" to "YES",
                                "PANEL" to resolvedPanel(),
                                "BOOT_IMG" to bootImg,
                                "ESP_IMG" to espImg,
                                "ROOT_IMG" to rootImg
                            )
                        )
                        append(r.out.joinToString("\n"))
                        if (r.err.isNotEmpty()) append(r.err.joinToString("\n"))
                        check(r.isSuccess) { "flash failed (${r.code})" }
                    }
                    if (doInject) {
                        append("--- Inject fixes ---")
                        val r = RootEngine.runLogged(
                            "inject_fixes.sh",
                            mapOf("CONFIRM" to "YES", "PANEL" to resolvedPanel())
                        )
                        append(r.out.joinToString("\n"))
                        if (r.err.isNotEmpty()) append(r.err.joinToString("\n"))
                        check(r.isSuccess) { "inject failed (${r.code})" }
                    }
                    append("=== DONE ===")
                    append("If GPT was rewritten: factory-reset Android once, then use Boot switch.")
                } catch (e: Exception) {
                    append("ERROR: ${e.message}")
                }
                probeInternal()
            }
            busy = false
        }
    }

    private fun splitGptWithKotlin(work: File) {
        if (status["HAS_DEBIAN_ROOT"] == "1") {
            append("debian_root already present — skipping GPT")
            return
        }
        val disk = status["DISK"].orEmpty().ifBlank { "/dev/block/sda" }
        val gptDir = File(work, "gpt").also { it.mkdirs() }
        // Make work writable from app uid for reading dumps after root dd
        Shell.cmd("mkdir -p '${gptDir.absolutePath}'", "chmod 777 '${work.absolutePath}' '${gptDir.absolutePath}'").exec()

        val primary = File(gptDir, "primary.bin")
        val backup = File(gptDir, "backup.bin")
        val size512 = Shell.cmd("cat /sys/block/sda/size").exec().out.firstOrNull()?.trim()?.toLongOrNull()
            ?: error("cannot read /sys/block/sda/size")
        val blocks = size512 / 8
        val backupStart = blocks - 5

        append("Dumping GPT from $disk…")
        var r = Shell.cmd(
            "dd if='$disk' of='${primary.absolutePath}' bs=4096 count=6 status=none",
            "dd if='$disk' of='${backup.absolutePath}' bs=4096 skip=$backupStart count=5 status=none",
            "chmod 666 '${primary.absolutePath}' '${backup.absolutePath}'"
        ).exec()
        check(r.isSuccess && primary.length() == 6L * 4096) { "GPT dump failed: ${r.err}" }

        val primBytes = primary.readBytes()
        val bakBytes = backup.readBytes()
        val desc = GptSplit.describe(primBytes, androidGib, espMib)
        append("Plan: userdata ${desc.userdata}, esp ${desc.esp}, root ${desc.root}")

        val (newPrim, newBak) = GptSplit.split(primBytes, bakBytes, androidGib, espMib)
        val outP = File(gptDir, "new_primary.bin")
        val outB = File(gptDir, "new_backup.bin")
        GptSplit.writeFiles(outP, outB, newPrim, newBak)
        Shell.cmd("chmod 644 '${outP.absolutePath}' '${outB.absolutePath}'").exec()

        append("Writing GPT…")
        r = Shell.cmd(
            "dd if='${outP.absolutePath}' of='$disk' bs=4096 seek=0 count=6 status=none",
            "dd if='${outB.absolutePath}' of='$disk' bs=4096 seek=$backupStart count=5 status=none",
            "sync",
            "blockdev --rereadpt '$disk' 2>/dev/null || true",
            "sleep 1",
            "test -e /dev/block/by-name/debian_root",
            "test -e /dev/block/by-name/debian_esp"
        ).exec()
        append(r.out.joinToString("\n"))
        if (r.err.isNotEmpty()) append(r.err.joinToString("\n"))
        check(r.isSuccess) { "GPT write/verify failed" }
        append("GPT OK — factory-reset Android so userdata matches the new size.")
    }

    fun switchToDebian() {
        viewModelScope.launch {
            busy = true
            append("Switching to Debian (slot B)…")
            withContext(Dispatchers.IO) {
                RootEngine.ensureAssets(getApplication())
                val r = RootEngine.runLogged("switch_to_debian.sh")
                append(r.out.joinToString("\n"))
                if (r.err.isNotEmpty()) append(r.err.joinToString("\n"))
                if (!r.isSuccess) append("Switch failed (exit ${r.code}).")
            }
            busy = false
        }
    }

    fun clearLog() { log = "" }
}

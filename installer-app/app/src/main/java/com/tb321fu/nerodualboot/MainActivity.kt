package com.tb321fu.nerodualboot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: InstallerViewModel by viewModels()

    private val pickZip = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
        }.getOrNull()
        vm.setZip(uri, name)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                InstallerApp(
                    vm = vm,
                    onPickZip = {
                        pickZip.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstallerApp(
    vm: InstallerViewModel,
    onPickZip: () -> Unit
) {
    var confirmInstall by remember { mutableStateOf(false) }
    var confirmSwitch by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Nero Dual Boot") }) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (vm.rooted) {
                null -> Text("Checking root…", Modifier.padding(16.dp))
                false -> Text(
                    "Root required. Grant Superuser, then reopen the app.",
                    Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
                true -> {
                    if (vm.debianInstalled) {
                        SwitchScreen(vm, onSwitch = { confirmSwitch = true }, Modifier.weight(1f))
                    } else {
                        InstallScreen(
                            vm = vm,
                            onPickZip = onPickZip,
                            onInstall = { confirmInstall = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (confirmInstall) {
        AlertDialog(
            onDismissRequest = { confirmInstall = false },
            title = { Text("Install Debian dual-boot?") },
            text = {
                Text(
                    "Can shrink Android userdata and flash slot B.\n\n" +
                        "Zip: ${vm.zipName ?: "(none)"}\n" +
                        "Android: ${vm.androidGib} GiB · Panel: ${vm.panel}\n" +
                        "GPT=${vm.doGpt} Flash=${vm.doFlash} Inject=${vm.doInject}"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmInstall = false
                    vm.install()
                }) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstall = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmSwitch) {
        AlertDialog(
            onDismissRequest = { confirmSwitch = false },
            title = { Text("Reboot to Debian?") },
            text = { Text("Sets slot B active and reboots now.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSwitch = false
                    vm.switchToDebian()
                }) { Text("Reboot") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSwitch = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun InstallScreen(
    vm: InstallerViewModel,
    onPickZip: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProbeCard(vm)
        Text(
            "Debian is not installed yet. Pick a stock Nero zip (boot.img, super.img, userdata.simg) — the app patches the ESP for dual-boot.",
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedButton(onClick = onPickZip, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
            Text(vm.zipName?.let { "Zip: $it" } ?: "Select Nero dual-boot zip")
        }

        Text("Android userdata: ${vm.androidGib} GiB", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = vm.androidGib.toFloat(),
            onValueChange = { vm.androidGib = it.toInt().coerceIn(32, 400) },
            valueRange = 32f..400f,
            steps = 45
        )
        Text("debian_esp: ${vm.espMib} MiB")
        Slider(
            value = vm.espMib.toFloat(),
            onValueChange = { vm.espMib = it.toInt().coerceIn(256, 512) },
            valueRange = 256f..512f
        )

        Text("Panel", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelChoice.entries.forEach { choice ->
                FilterChip(
                    selected = vm.panel == choice,
                    onClick = { vm.panel = choice },
                    label = { Text(choice.name) }
                )
            }
        }

        Text("Steps", style = MaterialTheme.typography.titleMedium)
        CheckRow("Split GPT (shrink Android)", vm.doGpt) { vm.doGpt = it }
        CheckRow("Flash boot_b / esp / root", vm.doFlash) { vm.doFlash = it }
        CheckRow("Inject BOE touch + rotate + switchers", vm.doInject) { vm.doInject = it }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.probe() }, enabled = !vm.busy) { Text("Probe") }
            Button(
                onClick = onInstall,
                enabled = !vm.busy && vm.zipName != null
            ) { Text("Install") }
        }

        LogBox(vm)
    }
}

@Composable
private fun SwitchScreen(
    vm: InstallerViewModel,
    onSwitch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProbeCard(vm)
        Text(
            "Debian partitions are present. Switch to slot B and reboot.",
            style = MaterialTheme.typography.bodyMedium
        )
        Button(
            onClick = onSwitch,
            enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Reboot to Debian") }
        OutlinedButton(onClick = { vm.probe() }, enabled = !vm.busy) { Text("Refresh") }
        LogBox(vm)
    }
}

@Composable
private fun ProbeCard(vm: InstallerViewModel) {
    val s = vm.status
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Device", style = MaterialTheme.typography.titleMedium)
        Text("Model: ${s["MODEL"] ?: "—"}  Serial: ${s["SERIAL"] ?: "—"}")
        Text("Slot: ${s["SLOT"] ?: "—"}  Panel: ${s["PANEL"] ?: "—"} (${s["PANELTYPE"] ?: "?"})")
        Text("debian_esp=${s["HAS_DEBIAN_ESP"] ?: "0"}  debian_root=${s["HAS_DEBIAN_ROOT"] ?: "0"}")
        val disk = s["DISK_BYTES"]?.toLongOrNull()
        if (disk != null && disk > 0) {
            Text("Disk: %.1f GiB".format(disk / 1024.0 / 1024.0 / 1024.0))
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

@Composable
private fun LogBox(vm: InstallerViewModel) {
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Log", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { vm.clearLog() }) { Text("Clear") }
    }
    SelectionContainer {
        Text(
            text = vm.log.ifBlank { "—" },
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

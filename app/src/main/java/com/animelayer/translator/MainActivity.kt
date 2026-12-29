package com.animelayer.translator

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) { Surface(Modifier.fillMaxSize()) { Home() } }
        }
    }

    @Composable
    private fun Home() {
        val prefs = remember { Prefs(this) }
        var lang by rememberSaveable { mutableStateOf(prefs.lang) }
        var auto by rememberSaveable { mutableStateOf(prefs.auto) }
        var model by rememberSaveable { mutableStateOf(prefs.model) }
        var key by remember { mutableStateOf(prefs.apiKey) }
        var opacity by remember { mutableStateOf(prefs.opacity) }
        var textSize by remember { mutableStateOf(prefs.textSize) }
        var saveHistory by remember { mutableStateOf(prefs.history) }
        val history = remember { History(this) }
        var entries by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
        val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val data = it.data
            if (it.resultCode == RESULT_OK && data != null) {
                startForegroundService(
                    Intent(this, CaptureService::class.java)
                        .putExtra("code", it.resultCode)
                        .putExtra("data", data)
                )
                moveTaskToBack(true)
            }
        }
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Anime Layer Translator", style = MaterialTheme.typography.headlineSmall)
            Text("Bahasa sumber:")
            listOf("auto" to "Otomatis", "ja" to "Jepang", "en" to "Inggris", "zh" to "Mandarin", "ko" to "Korea").forEach { (code, name) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = lang == code, onClick = { lang = code })
                    Text(name)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = auto, onCheckedChange = { auto = it })
                Text("Mode otomatis")
            }
            OutlinedTextField(key, { key = it }, label = { Text("API key Gemini (opsional)") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true)
            OutlinedTextField(model, { model = it }, label = { Text("Model Gemini") }, singleLine = true)
            Text("Jika API key diisi, teks hasil OCR dikirim ke Google.")
            Text("Kepekatan overlay: ${(opacity * 100).toInt()}%")
            Slider(opacity, { opacity = it }, valueRange = 0.4f..1f, onValueChangeFinished = { prefs.opacity = opacity })
            if (opacity > 0.8f) Text("Di atas 80%, ketukan pada kotak terjemahan menutupnya.")
            Text("Ukuran huruf maksimum: ${textSize.toInt()}")
            Slider(textSize, { textSize = it }, valueRange = 12f..28f, onValueChangeFinished = { prefs.textSize = textSize })
            Button(onClick = {
                prefs.lang = lang
                prefs.auto = auto
                prefs.model = model
                prefs.apiKey = key
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    stopService(Intent(this@MainActivity, CaptureService::class.java))
                    consent.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                }
            }) { Text("Mulai") }
            OutlinedButton(onClick = { stopService(Intent(this@MainActivity, CaptureService::class.java)) }) { Text("Berhenti") }
            Text("Manual: ketuk T untuk menerjemahkan atau menghapus. Otomatis: ketuk T untuk jeda. Tahan untuk membuka menu.")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = saveHistory, onCheckedChange = { saveHistory = it; prefs.history = it })
                Text("Simpan riwayat")
            }
            OutlinedButton(onClick = { entries = if (entries == null) history.all() else null }) { Text("Riwayat") }
            entries?.let { list ->
                if (list.isEmpty()) Text("Riwayat kosong")
                else TextButton(onClick = { history.save(emptyList()); entries = emptyList() }) { Text("Hapus semua") }
                list.indices.reversed().take(50).forEach { i ->
                    Text(list[i].first, style = MaterialTheme.typography.bodySmall)
                    Text(list[i].second)
                    TextButton(onClick = {
                        val next = list.filterIndexed { j, _ -> j != i }
                        history.save(next)
                        entries = next
                    }) { Text("Hapus") }
                }
            }
        }
    }
}

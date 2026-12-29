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
        var lang by rememberSaveable { mutableStateOf("ja") }
        val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val data = it.data
            if (it.resultCode == RESULT_OK && data != null) {
                startForegroundService(
                    Intent(this, CaptureService::class.java)
                        .putExtra("code", it.resultCode)
                        .putExtra("data", data)
                        .putExtra("lang", lang)
                )
                moveTaskToBack(true)
            }
        }
        Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Anime Layer Translator", style = MaterialTheme.typography.headlineSmall)
            Text("Bahasa sumber:")
            listOf("ja" to "Jepang", "en" to "Inggris", "zh" to "Mandarin", "ko" to "Korea").forEach { (code, name) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = lang == code, onClick = { lang = code })
                    Text(name)
                }
            }
            Button(onClick = {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    stopService(Intent(this@MainActivity, CaptureService::class.java))
                    consent.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                }
            }) { Text("Mulai") }
            OutlinedButton(onClick = { stopService(Intent(this@MainActivity, CaptureService::class.java)) }) { Text("Berhenti") }
            Text("Ketuk tombol T untuk menerjemahkan, ketuk lagi untuk menghapus. Tahan untuk berhenti.")
        }
    }
}

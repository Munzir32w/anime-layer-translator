@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.animelayer.translator

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Yellow = Color(0xFFFFD600)
private val Black = Color(0xFF111111)
private val Funnel = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
    Font(R.font.funnel_display, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
})
private val Sharp = RoundedCornerShape(topStart = 2.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 2.dp)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { Prefs(this) }
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val data = it.data
        if (it.resultCode == RESULT_OK && data != null) {
            startForegroundService(Intent(this, CaptureService::class.java).putExtra("code", it.resultCode).putExtra("data", data))
            moveTaskToBack(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var theme by remember { mutableStateOf(prefs.theme) }
            val dark = theme == 2 || (theme == 0 && isSystemInDarkTheme())
            val colors = if (dark) darkColorScheme(
                primary = Yellow, onPrimary = Black, background = Black, surface = Color(0xFF242424), onBackground = Color.White, onSurface = Color.White,
            ) else lightColorScheme(
                primary = Black, onPrimary = Color.White, background = Color.White, surface = Color(0xFFF5F5F2), onBackground = Black, onSurface = Black,
            )
            val base = Typography()
            fun styled(s: androidx.compose.ui.text.TextStyle) = s.copy(fontFamily = Funnel)
            MaterialTheme(colors, typography = Typography(
                displayMedium = styled(base.displayMedium).copy(fontWeight = FontWeight.Bold),
                titleLarge = styled(base.titleLarge).copy(fontWeight = FontWeight.SemiBold),
                bodyLarge = styled(base.bodyLarge), bodyMedium = styled(base.bodyMedium),
                bodySmall = styled(base.bodySmall).copy(fontWeight = FontWeight.Medium),
                labelLarge = styled(base.labelLarge).copy(fontWeight = FontWeight.Bold),
            )) { App { theme = it; prefs.theme = it } }
        }
    }

    private fun toggle() {
        val service = Intent(this, CaptureService::class.java)
        if (CaptureService.running.value) stopService(service)
        else if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } else consent.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    @Composable
    private fun App(setTheme: (Int) -> Unit) {
        var tab by rememberSaveable { mutableStateOf(0) }
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Crossfade(tab, Modifier.weight(1f), label = "page") { page ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (page) {
                            0 -> Home { tab = it }
                            1 -> Translate()
                            2 -> Recent()
                            else -> Options(setTheme)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().background(Black)) {
                    listOf("Home", "Translate", "History", "Settings").forEachIndexed { i, name ->
                        Column(Modifier.weight(1f).clickable { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth(0.6f).height(4.dp).background(if (tab == i) Yellow else Color.Transparent))
                            Text(name, Modifier.padding(vertical = 16.dp), color = if (tab == i) Yellow else Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Action() {
        val running = CaptureService.running.value
        Button(
            onClick = { toggle() }, shape = Sharp, modifier = Modifier.fillMaxWidth().height(60.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Yellow, contentColor = Black),
        ) { Text(if (running) "Stop Translation" else "Start Translation", fontSize = 18.sp) }
    }

    @Composable
    private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleLarge)

    @Composable
    private fun Home(go: (Int) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.ic_fg), null, Modifier.size(56.dp))
            Title("Anime Layer Translator")
        }
        Text("Halo, siap membaca?")
        Text("Understand\nEvery Scene.", style = MaterialTheme.typography.displayMedium)
        Action()
        Text("Mesin: " + if (prefs.apiKey.isBlank()) "ML Kit offline" else "Gemini")
        OutlinedButton({ go(1) }, shape = Sharp) { Text("Jepang → Indonesia") }
        OutlinedButton({ go(3) }, shape = Sharp) { Text("Atur bahasa dan overlay") }
        Title("Terbaru")
        val recent = History(this@MainActivity).all().takeLast(3).reversed()
        if (recent.isEmpty()) Text("Belum ada. Aktifkan riwayat di Settings.")
        recent.forEach { Text(it.second) }
    }

    @Composable
    private fun Choices(options: List<String>, selected: Int, pick: (Int) -> Unit) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, name -> FilterChip(i == selected, { pick(i) }, { Text(name) }) }
        }
    }

    @Composable
    private fun Toggle(label: String, initial: Boolean, save: (Boolean) -> Unit) {
        var on by remember { mutableStateOf(initial) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(label)
            Switch(on, { on = it; save(it) })
        }
    }

    @Composable
    private fun Amount(label: String, initial: Float, range: ClosedFloatingPointRange<Float>, save: (Float) -> Unit) {
        var value by remember { mutableStateOf(initial) }
        Text("$label: ${"%.1f".format(value)}")
        Slider(value, { value = it }, valueRange = range, onValueChangeFinished = { save(value) })
    }

    @Composable
    private fun Translate() {
        val running = CaptureService.running.value
        Title(if (running) "Sedang aktif" else "Tidak aktif")
        Box(Modifier.fillMaxWidth().height(6.dp).background(if (running) Yellow else Color.Gray))
        Text("Bahasa sumber (tujuan: Indonesia)")
        val codes = listOf("auto", "ja", "en", "zh", "ko")
        var lang by remember { mutableStateOf(prefs.lang) }
        Choices(listOf("Otomatis", "Jepang", "Inggris", "Mandarin", "Korea"), codes.indexOf(lang)) { lang = codes[it]; prefs.lang = lang }
        Text("Mode (bahasa dan otomatis berlaku saat mulai ulang)")
        var manga by remember { mutableStateOf(prefs.manga) }
        Choices(listOf("Standard", "Manga"), if (manga) 1 else 0) { manga = it == 1; prefs.manga = manga }
        Toggle("Terjemahan otomatis", prefs.auto) { prefs.auto = it }
        Action()
        Text("Tombol mengambang: ketuk untuk terjemahkan atau jeda, tahan untuk menu.")
    }

    @Composable
    private fun Recent() {
        val history = remember { History(this) }
        var list by remember { mutableStateOf(history.all()) }
        var query by rememberSaveable { mutableStateOf("") }
        Title("History")
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Cari") }, singleLine = true)
        if (list.isEmpty()) Text("Riwayat kosong")
        else TextButton({ history.save(emptyList()); list = emptyList() }) { Text("Hapus semua") }
        list.indices.reversed().filter { list[it].first.contains(query, true) || list[it].second.contains(query, true) }.take(50).forEach { i ->
            Text(list[i].second)
            Text(list[i].first, style = MaterialTheme.typography.bodySmall)
            TextButton({ list = list.filterIndexed { j, _ -> j != i }; history.save(list) }) { Text("Hapus") }
            HorizontalDivider()
        }
    }

    @Composable
    private fun Options(setTheme: (Int) -> Unit) {
        Title("General")
        var theme by remember { mutableStateOf(prefs.theme) }
        Choices(listOf("Ikuti sistem", "Terang", "Gelap"), theme) { theme = it; setTheme(it) }
        Title("Translation")
        var apiKey by remember { mutableStateOf(prefs.apiKey) }
        var model by remember { mutableStateOf(prefs.model) }
        OutlinedTextField(apiKey, { apiKey = it; prefs.apiKey = it }, Modifier.fillMaxWidth(), label = { Text("API key Gemini (opsional)") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true)
        OutlinedTextField(model, { model = it; prefs.model = it }, Modifier.fillMaxWidth(), label = { Text("Model Gemini") }, singleLine = true)
        Text("Dengan API key, teks hasil OCR dikirim ke Google.", style = MaterialTheme.typography.bodySmall)
        Toggle("Simpan riwayat", prefs.history) { prefs.history = it }
        var version by remember { mutableStateOf(0) }
        key(version) {
            Title("Overlay")
            Amount("Kepekatan (di atas 0,8 kotak menangkap ketukan)", prefs.opacity, 0.4f..1f) { prefs.opacity = it }
            Amount("Ukuran huruf", prefs.textSize, 12f..28f) { prefs.textSize = it }
            Title("Manga")
            Toggle("Font komik", prefs.comic) { prefs.comic = it }
            Toggle("Teks rata tengah", prefs.center) { prefs.center = it }
            Amount("Jarak baris", prefs.spacing, 0.8f..1.4f) { prefs.spacing = it }
            Amount("Padding", prefs.padding, 0f..10f) { prefs.padding = it }
        }
        TextButton({ prefs.resetStyle(); version++ }) { Text("Reset to Default") }
        Title("About")
        Text("Versi 0.6.0. Gambar layar diproses di perangkat dan tidak disimpan.")
    }
}

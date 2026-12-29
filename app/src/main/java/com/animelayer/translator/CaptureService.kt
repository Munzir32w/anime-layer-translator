package com.animelayer.translator

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.util.LruCache
import java.util.concurrent.Executors
import android.view.*
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class CaptureService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var button: View? = null
    private val boxes = mutableListOf<View>()
    private var lastTexts = emptyList<String>()
    private var lastRects = emptyList<Rect>()
    private var sourceLang = "ja"
    private var recognizers = emptyList<TextRecognizer>()
    private val translators = mutableMapOf<String, Translator>()
    private var busy = false
    private var alive = true
    private val prefs by lazy { Prefs(this) }
    private val network = Executors.newSingleThreadExecutor()
    private val cache = LruCache<String, String>(500)
    private var auto = false
    private var paused = false
    private var waiting = true
    private var menu: View? = null
    private var reference: IntArray? = null
    private var lastMessage: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null || projection != null) {
            if (projection == null) stopSelf()
            return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("capture", "Penerjemah aktif", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, "capture")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Penerjemah aktif")
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }

        val lang = prefs.lang
        auto = prefs.auto
        recognizers = (if (lang == "auto") listOf("ja", "zh", "ko") else listOf(lang)).map {
            TextRecognition.getClient(
                when (it) {
                    "ja" -> JapaneseTextRecognizerOptions.Builder().build()
                    "zh" -> ChineseTextRecognizerOptions.Builder().build()
                    "ko" -> KoreanTextRecognizerOptions.Builder().build()
                    else -> TextRecognizerOptions.DEFAULT_OPTIONS
                }
            )
        }

        val active = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(intent.getIntExtra("code", 0), data)
        if (active == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        projection = active
        active.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stopSelf()
        }, main)
        val m = metrics()
        display = active.createVirtualDisplay(
            "alt", m.widthPixels, m.heightPixels, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null
        )
        addButton()
        main.postDelayed(::tick, 800)
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun metrics() = DisplayMetrics().also {
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    private fun params(size: Int, flags: Int) = WindowManager.LayoutParams(
        size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or flags, PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun addButton() {
        val size = (52 * resources.displayMetrics.density).toInt()
        val place = params(size, WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).apply { y = size * 3 }
        val view = TextView(this).apply {
            text = "T"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.DKGRAY)
        }
        var startX = 0
        var startY = 0
        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                startX = place.x
                startY = place.y
                return true
            }
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (menu != null) closeMenu() else if (auto) {
                    paused = !paused
                    view.alpha = if (paused) 0.4f else 1f
                    if (paused) clearOverlay()
                    lastTexts = emptyList()
                    waiting = true
                    reference = null
                } else if (boxes.isNotEmpty()) clearOverlay() else capture()
                return true
            }
            override fun onLongPress(e: MotionEvent) = openMenu()
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null) return false
                place.x = startX + (e2.rawX - e1.rawX).toInt()
                place.y = startY + (e2.rawY - e1.rawY).toInt()
                windows.updateViewLayout(view, place)
                return true
            }
        })
        view.setOnTouchListener { _, event ->
            // A tap elsewhere usually advances dialog or scrolls, so check the text again.
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                waiting = true
                reference = null
                true
            } else gestures.onTouchEvent(event)
        }
        windows.addView(view, place)
        button = view
    }

    private fun openMenu() {
        if (busy || menu != null) return
        releaseReader()
        clearOverlay()
        lastTexts = emptyList()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.DKGRAY)
        }
        val pad = (14 * resources.displayMetrics.density).toInt()
        fun item(label: String, action: () -> Unit) {
            list.addView(TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    closeMenu()
                    action()
                }
            })
        }
        fun setPaused(value: Boolean) {
            paused = value
            button?.alpha = if (value) 0.4f else 1f
        }
        item("Terjemahkan") {
            setPaused(false)
            capture()
        }
        item(if (auto) "Matikan mode otomatis" else "Nyalakan mode otomatis") {
            auto = !auto
            prefs.auto = auto
            setPaused(false)
        }
        item("Pengaturan") {
            setPaused(auto)
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        item("Berhenti") { stopSelf() }
        item("Tutup") {}
        val place = params(WindowManager.LayoutParams.WRAP_CONTENT, 0)
        place.gravity = Gravity.CENTER
        windows.addView(list, place)
        menu = list
    }

    private fun closeMenu() {
        menu?.let { windows.removeView(it) }
        menu = null
        waiting = true
        reference = null
    }

    private fun capture() {
        if (busy) return
        busy = true
        releaseReader()
        button?.visibility = View.INVISIBLE
        boxes.forEach { it.visibility = View.INVISIBLE }
        main.postDelayed({
            if (alive) grab({ read(it) }, { finish("Gagal mengambil layar, coba lagi") })
        }, 150)
    }

    private fun grab(onFrame: (Bitmap) -> Unit, onFail: () -> Unit) {
        val m = metrics()
        val next = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2)
        reader = next
        next.setOnImageAvailableListener({ source ->
            if (reader !== source) return@setOnImageAvailableListener
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            val plane = image.planes[0]
            val padded = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            val bitmap = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            image.close()
            releaseReader()
            onFrame(bitmap)
        }, main)
        display?.resize(m.widthPixels, m.heightPixels, m.densityDpi)
        display?.surface = next.surface
        main.postDelayed({
            if (reader === next) {
                releaseReader()
                onFail()
            }
        }, 2000)
    }

    private fun tick() {
        if (auto && menu == null && !busy && !paused && reader == null) grab({ frame ->
            if (busy || paused || menu != null) return@grab
            val now = signature(frame)
            val before = reference
            if (before == null) {
                reference = now
            } else if (waiting) {
                reference = now
                if (!differs(before, now, frame.width, frame.height)) capture()
            } else if (differs(before, now, frame.width, frame.height)) {
                waiting = true
                reference = now
            }
        }, {})
        main.postDelayed(::tick, 800)
    }

    private fun signature(frame: Bitmap): IntArray {
        val small = Bitmap.createScaledBitmap(frame, 96, 192, true)
        val pixels = IntArray(96 * 184)
        small.getPixels(pixels, 0, 96, 0, 8, 96, 184)
        return IntArray(pixels.size) { (Color.red(pixels[it]) * 3 + Color.green(pixels[it]) * 6 + Color.blue(pixels[it])) / 10 }
    }

    // With a translation on screen only the text areas count, so background animation is ignored.
    private fun differs(a: IntArray, b: IntArray, width: Int, height: Int): Boolean {
        val areas = if (boxes.isEmpty()) emptyList() else lastRects.map {
            Rect(it.left * 96 / width - 2, it.top * 192 / height - 10, it.right * 96 / width + 3, it.bottom * 192 / height - 5)
        }
        var total = 0
        var changed = 0
        for (i in a.indices) {
            if (areas.isNotEmpty() && areas.none { it.contains(i % 96, i / 96) }) continue
            total++
            if (kotlin.math.abs(a[i] - b[i]) > 10) changed++
        }
        return changed > maxOf(6, total / if (areas.isEmpty()) 500 else 50)
    }

    private fun releaseReader() {
        display?.surface = null
        reader?.close()
        reader = null
    }

    private fun notify(message: String) {
        if (!alive || (auto && message == lastMessage)) return
        lastMessage = message
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun finish(message: String?) {
        busy = false
        waiting = false
        reference = null
        button?.visibility = View.VISIBLE
        boxes.forEach { it.visibility = View.VISIBLE }
        if (message != null) notify(message)
    }

    private fun read(bitmap: Bitmap) {
        button?.visibility = View.VISIBLE
        val image = InputImage.fromBitmap(bitmap, 0)
        Tasks.whenAllSuccess<Text>(recognizers.map { it.process(image) })
            .addOnSuccessListener { results ->
                if (!alive) return@addOnSuccessListener
                val result = results.firstOrNull { r -> r.text.count { it in '\u3040'..'\u30ff' } >= 2 }
                    ?: results.firstOrNull { r -> r.text.count { it in '\uac00'..'\ud7a3' } >= 2 }
                    ?: results.maxByOrNull { r -> r.text.count { it.isLetter() } }
                    ?: return@addOnSuccessListener finish("Gagal membaca teks")
                val blocks = result.textBlocks.filter { (it.boundingBox?.bottom ?: 0) > bitmap.height / 24 }
                val texts = blocks.map { block -> block.text.filter { it.isLetterOrDigit() } }
                val rects = blocks.map { it.boundingBox!! }
                val same = texts == lastTexts && rects.indices.all {
                    kotlin.math.abs(rects[it].left - lastRects[it].left) < 24 && kotlin.math.abs(rects[it].top - lastRects[it].top) < 24
                }
                if (auto && same) return@addOnSuccessListener finish(null)
                lastTexts = texts
                lastRects = rects
                if (blocks.isEmpty()) {
                    clearOverlay()
                    return@addOnSuccessListener finish(if (auto) null else "Tidak ada teks")
                }
                sourceLang = if (prefs.lang == "auto") detect(result.text) else prefs.lang
                translate(blocks.map { it.boundingBox!! to it.text })
            }
            .addOnFailureListener { finish("Gagal membaca teks") }
    }

    private fun detect(text: String) = when {
        text.any { it in '\u3040'..'\u30ff' } -> "ja"
        text.any { it in '\uac00'..'\ud7a3' } -> "ko"
        text.any { it in '\u4e00'..'\u9fff' } -> "zh"
        else -> "en"
    }

    private fun translate(blocks: List<Pair<Rect, String>>) {
        val missing = blocks.map { it.second }.distinct().filter { cache.get(it) == null }
        val done = {
            if (prefs.history && missing.isNotEmpty()) {
                History(this).add(missing.mapNotNull { source -> cache.get(source)?.let { source to it } })
            }
            show(blocks.map { it.first to (cache.get(it.second) ?: it.second) })
        }
        if (missing.isEmpty()) return done()
        if (!auto) notify("Menerjemahkan...")
        val key = prefs.apiKey
        if (key.isBlank()) return offline(missing, done)
        val model = prefs.model
        network.execute {
            val result = runCatching { gemini(key, model, missing) }
            main.post {
                if (!alive) return@post
                result.onSuccess { texts ->
                    missing.forEachIndexed { i, source -> cache.put(source, texts[i]) }
                    done()
                }.onFailure {
                    notify("Gemini gagal (${it.message}), memakai offline")
                    offline(missing, done)
                }
            }
        }
    }

    private fun offline(missing: List<String>, done: () -> Unit) {
        val engine = translators.getOrPut(sourceLang) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(sourceLang).setTargetLanguage("id").build())
        }
        engine.downloadModelIfNeeded()
            .addOnSuccessListener {
                if (!alive) return@addOnSuccessListener
                Tasks.whenAllSuccess<String>(missing.map { engine.translate(it) })
                    .addOnSuccessListener { texts ->
                        if (!alive) return@addOnSuccessListener
                        missing.forEachIndexed { i, source -> cache.put(source, texts[i]) }
                        done()
                    }
                    .addOnFailureListener { finish("Terjemahan gagal") }
            }
            .addOnFailureListener { finish("Unduh model gagal, periksa internet") }
    }

    private fun show(items: List<Pair<Rect, String>>) {
        clearOverlay()
        if (paused) return finish(null)
        val opacity = prefs.opacity
        // Android 12+ blocks touches under a pass-through window above 0.8, so opaque boxes take taps and close.
        val opaque = opacity > 0.8f
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            if (opaque) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        for ((box, value) in items) {
            val view = OverlayView(this, box, value, prefs.textSize)
            val place = params(0, flags)
            place.width = view.boxWidth
            place.height = view.boxHeight
            place.x = box.left
            place.y = box.top
            place.alpha = opacity
            if (Build.VERSION.SDK_INT >= 28) {
                place.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= 30) place.fitInsetsTypes = 0
            if (opaque) view.setOnClickListener { clearOverlay() }
            windows.addView(view, place)
            boxes.add(view)
        }
        finish(null)
    }

    private fun clearOverlay() {
        boxes.forEach { windows.removeView(it) }
        boxes.clear()
    }

    override fun onDestroy() {
        alive = false
        main.removeCallbacksAndMessages(null)
        clearOverlay()
        closeMenu()
        button?.let { windows.removeView(it) }
        releaseReader()
        display?.release()
        projection?.stop()
        network.shutdownNow()
        recognizers.forEach { it.close() }
        translators.values.forEach { it.close() }
        super.onDestroy()
    }
}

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
import android.view.*
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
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
    private var overlay: View? = null
    private var recognizer: TextRecognizer? = null
    private var translator: Translator? = null
    private var busy = false
    private var alive = true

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

        val lang = intent.getStringExtra("lang") ?: "ja"
        recognizer = TextRecognition.getClient(
            when (lang) {
                "ja" -> JapaneseTextRecognizerOptions.Builder().build()
                "zh" -> ChineseTextRecognizerOptions.Builder().build()
                "ko" -> KoreanTextRecognizerOptions.Builder().build()
                else -> TextRecognizerOptions.DEFAULT_OPTIONS
            }
        )
        translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(lang).setTargetLanguage("id").build()
        )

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
        val place = params(size, 0).apply { y = size * 3 }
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
                if (overlay != null) clearOverlay() else capture()
                return true
            }
            override fun onLongPress(e: MotionEvent) = stopSelf()
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null) return false
                place.x = startX + (e2.rawX - e1.rawX).toInt()
                place.y = startY + (e2.rawY - e1.rawY).toInt()
                windows.updateViewLayout(view, place)
                return true
            }
        })
        view.setOnTouchListener { _, event -> gestures.onTouchEvent(event) }
        windows.addView(view, place)
        button = view
    }

    private fun capture() {
        if (busy) return
        busy = true
        button?.visibility = View.INVISIBLE
        main.postDelayed({
            if (!alive) return@postDelayed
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
                button?.visibility = View.VISIBLE
                read(bitmap)
            }, main)
            display?.resize(m.widthPixels, m.heightPixels, m.densityDpi)
            display?.surface = next.surface
            main.postDelayed({
                if (reader === next) {
                    releaseReader()
                    finish("Gagal mengambil layar, coba lagi")
                }
            }, 2000)
        }, 150)
    }

    private fun releaseReader() {
        display?.surface = null
        reader?.close()
        reader = null
    }

    private fun finish(message: String?) {
        busy = false
        button?.visibility = View.VISIBLE
        if (message != null && alive) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun read(bitmap: Bitmap) {
        val ocr = recognizer ?: return
        val engine = translator ?: return
        ocr.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                if (!alive) return@addOnSuccessListener
                val blocks = result.textBlocks.filter { it.boundingBox != null }
                if (blocks.isEmpty()) return@addOnSuccessListener finish("Tidak ada teks")
                Toast.makeText(this, "Menerjemahkan...", Toast.LENGTH_SHORT).show()
                engine.downloadModelIfNeeded()
                    .addOnSuccessListener {
                        if (!alive) return@addOnSuccessListener
                        Tasks.whenAllSuccess<String>(blocks.map { engine.translate(it.text) })
                            .addOnSuccessListener { texts ->
                                if (alive) show(blocks.mapIndexed { i, b -> b.boundingBox!! to texts[i] })
                            }
                            .addOnFailureListener { finish("Terjemahan gagal") }
                    }
                    .addOnFailureListener { finish("Unduh model gagal, periksa internet") }
            }
            .addOnFailureListener { finish("Gagal membaca teks") }
    }

    private fun show(items: List<Pair<Rect, String>>) {
        clearOverlay()
        val place = params(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )
        place.alpha = 0.8f
        if (Build.VERSION.SDK_INT >= 28) {
            place.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        overlay = OverlayView(this, items).also { windows.addView(it, place) }
        finish(null)
    }

    private fun clearOverlay() {
        overlay?.let { windows.removeView(it) }
        overlay = null
    }

    override fun onDestroy() {
        alive = false
        main.removeCallbacksAndMessages(null)
        clearOverlay()
        button?.let { windows.removeView(it) }
        releaseReader()
        display?.release()
        projection?.stop()
        recognizer?.close()
        translator?.close()
        super.onDestroy()
    }
}

package com.solsrng.autofisher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.Image
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock

/** Mantém a captura de tela ligada e publica quadros pequenos em [ScreenGrabber]. */
class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private lateinit var bg: Handler
    private var curLandscape = true
    private var lastProcess = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        goForeground()
        val code = intent.getIntExtra("code", 0)
        val data = intent.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        try {
            startCapture(code, data)
            Logger.add("Captura de tela ligada")
        } catch (e: Exception) {
            Logger.add("Falha ao ligar a captura: ${e.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("capture", "Captura de tela", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "capture")
            .setContentTitle("Sol's RNG Auto Fisher")
            .setContentText("Lendo a tela para pescar")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(7, n)
        }
    }

    private fun startCapture(code: Int, data: Intent) {
        val t = HandlerThread("fisher-capture")
        t.start()
        thread = t
        bg = Handler(t.looper)
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(code, data)
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                ScreenGrabber.active = false
                ScreenGrabber.latest = null
                Logger.add("Captura de tela encerrada")
                stopSelf()
            }
        }, bg)
        projection = p
        val sz = Macro.realSize(this)
        curLandscape = sz[0] >= sz[1]
        val (cw, ch) = captureSize(sz[0], sz[1])
        val r = newReader(cw, ch)
        reader = r
        vd = p.createVirtualDisplay(
            "fisher", cw, ch, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, bg
        )
        ScreenGrabber.active = true
    }

    private fun captureSize(w: Int, h: Int): Pair<Int, Int> =
        Pair(maxOf(192, w / 3), maxOf(108, h / 3))

    private fun newReader(cw: Int, ch: Int): ImageReader {
        val r = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (e: Exception) { null }
            if (img != null) {
                try {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastProcess >= 150) {
                        lastProcess = now
                        process(img)
                        checkRotation()
                    }
                } finally {
                    img.close()
                }
            }
        }, bg)
        return r
    }

    private fun checkRotation() {
        val sz = Macro.realSize(this)
        val land = sz[0] >= sz[1]
        if (land == curLandscape) return
        curLandscape = land
        bg.post {
            try {
                val (cw, ch) = captureSize(sz[0], sz[1])
                val old = reader
                val nr = newReader(cw, ch)
                reader = nr
                vd?.resize(cw, ch, resources.displayMetrics.densityDpi)
                vd?.surface = nr.surface
                old?.close()
                Logger.add("Tela girou: ${if (land) "paisagem" else "retrato"} (recalibre se mudou de orientação)")
            } catch (e: Exception) {
                Logger.add("Erro ao ajustar a captura: ${e.message}")
            }
        }
    }

    private fun process(img: Image) {
        val plane = img.planes[0]
        val buf = plane.buffer
        val rs = plane.rowStride
        val ps = plane.pixelStride
        val w = img.width
        val h = img.height
        val landscape = w >= h
        val gw = if (landscape) ScreenGrabber.LONG_SIDE else ScreenGrabber.SHORT_SIDE
        val gh = if (landscape) ScreenGrabber.SHORT_SIDE else ScreenGrabber.LONG_SIDE
        val grid = IntArray(gw * gh)
        val colorGrid = IntArray(gw * gh)
        val limit = buf.limit()
        for (gy in 0 until gh) {
            val y0 = gy * h / gh
            val y1 = maxOf(y0 + 1, (gy + 1) * h / gh)
            for (gx in 0 until gw) {
                val x0 = gx * w / gw
                val x1 = maxOf(x0 + 1, (gx + 1) * w / gw)
                var sum = 0
                var sumR = 0
                var sumG = 0
                var sumB = 0
                var n = 0
                var y = y0
                while (y < y1) {
                    var x = x0
                    while (x < x1) {
                        val o = y * rs + x * ps
                        if (o + 2 < limit) {
                            val r = buf.get(o).toInt() and 0xFF
                            val g = buf.get(o + 1).toInt() and 0xFF
                            val b = buf.get(o + 2).toInt() and 0xFF
                            sum += (r * 299 + g * 587 + b * 114) / 1000
                            sumR += r; sumG += g; sumB += b
                            n++
                        }
                        x++
                    }
                    y++
                }
                grid[gy * gw + gx] = if (n > 0) sum / n else 0
                colorGrid[gy * gw + gx] = if (n > 0)
                    (0xFF shl 24) or ((sumR / n) shl 16) or ((sumG / n) shl 8) or (sumB / n)
                else 0xFF000000.toInt()
            }
        }
        ScreenGrabber.publish(grid, colorGrid, gw, gh)
    }

    override fun onDestroy() {
        ScreenGrabber.active = false
        ScreenGrabber.latest = null
        try { vd?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        thread?.quitSafely()
        super.onDestroy()
    }
}

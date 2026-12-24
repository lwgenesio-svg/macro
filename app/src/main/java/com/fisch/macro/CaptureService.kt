package com.fisch.macro
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.Display

class Frame(val w: Int, val h: Int, private val data: ByteArray, private val row: Int) {
    fun bitmap(): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(row / 4, h, android.graphics.Bitmap.Config.ARGB_8888)
        b.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(data.copyOf(row * h)))
        return android.graphics.Bitmap.createBitmap(b, 0, 0, w, h)
    }
    fun rgb(x: Int, y: Int): IntArray {
        val i = y.coerceIn(0, h - 1) * row + x.coerceIn(0, w - 1) * 4
        return intArrayOf(data[i].toInt() and 255, data[i + 1].toInt() and 255, data[i + 2].toInt() and 255)
    }
}

class CaptureService : Service() {
    companion object { var instance: CaptureService? = null }
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var last: Frame? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i == null) return START_NOT_STICKY
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("c", "Macro", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "c").setContentTitle("Isca Auto capturando a tela")
            .setSmallIcon(android.R.drawable.ic_menu_view).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        @Suppress("DEPRECATION") val data = i.getParcelableExtra<Intent>("data")!!
        projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(i.getIntExtra("res", 0), data)
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { instance = null; stopSelf() }
        }, Handler(Looper.getMainLooper()))
        instance = this
        return START_NOT_STICKY
    }

    @Synchronized fun frame(): Frame? {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m)
        if (reader?.width != m.widthPixels || reader?.height != m.heightPixels) {
            val r = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2)
            if (display == null) display = projection?.createVirtualDisplay("m", m.widthPixels, m.heightPixels,
                m.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null)
            else { display!!.resize(m.widthPixels, m.heightPixels, m.densityDpi); display!!.surface = r.surface }
            reader?.close(); reader = r; last = null
        }
        reader?.acquireLatestImage()?.use { img ->
            val p = img.planes[0]
            val bytes = ByteArray(p.buffer.remaining()).also { p.buffer.get(it) }
            last = Frame(img.width, img.height, bytes, p.rowStride)
        }
        return last
    }
}

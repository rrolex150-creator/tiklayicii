package com.mtfarm.bot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * MediaProjection ile ekran görüntüsü alır. Ekran döndürülürse (dikey/yatay)
 * sanal ekranı otomatik yeniden boyutlandırır.
 */
class ScreenCapture(private val ctx: Context, private val projection: MediaProjection) {
    var width = 0
        private set
    var height = 0
        private set
    private var dpi = 320
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var last: Bitmap? = null

    private fun metrics(): DisplayMetrics {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm
    }

    @Synchronized
    fun start() {
        val dm = metrics()
        width = dm.widthPixels
        height = dm.heightPixels
        dpi = dm.densityDpi
        val r = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader = r
        display = projection.createVirtualDisplay(
            "mtfarm", width, height, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
    }

    private fun reconfigure(w: Int, h: Int) {
        width = w
        height = h
        reader?.close()
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = r
        display?.resize(w, h, dpi)
        display?.surface = r.surface
        last?.recycle()
        last = null
    }

    /** Son kareyi KOPYA olarak verir; çağıran recycle etmelidir. Kare yoksa null. */
    @Synchronized
    fun grab(): Bitmap? {
        val dm = metrics()
        if (dm.widthPixels != width || dm.heightPixels != height) {
            reconfigure(dm.widthPixels, dm.heightPixels)
            return null
        }
        val img = reader?.acquireLatestImage()
        if (img != null) {
            try {
                val plane = img.planes[0]
                val pixelStride = plane.pixelStride
                val rowPadding = plane.rowStride - pixelStride * width
                val wide = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
                wide.copyPixelsFromBuffer(plane.buffer)
                val fresh = if (rowPadding == 0) wide else {
                    val c = Bitmap.createBitmap(wide, 0, 0, width, height)
                    wide.recycle()
                    c
                }
                last?.recycle()
                last = fresh
            } finally {
                img.close()
            }
        }
        return last?.copy(Bitmap.Config.ARGB_8888, false)
    }

    @Synchronized
    fun stop() {
        try { display?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        display = null
        reader = null
        last?.recycle()
        last = null
    }
}

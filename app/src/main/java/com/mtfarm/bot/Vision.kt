package com.mtfarm.bot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class Template(val cat: String, val file: String, val variants: List<Mat>) {
    fun release() {
        for (v in variants) v.release()
    }
}

/** Merkez koordinatı TAM ÇÖZÜNÜRLÜK ekran pikselleridir. */
data class Match(val x: Int, val y: Int, val score: Double, val w: Int, val h: Int)

object Vision {
    /** Eşleştirme hızı için ekran yarıya küçültülür. */
    private const val DS = 0.5
    private val scales = doubleArrayOf(1.0, 0.88, 1.14)

    fun init(): Boolean = try {
        OpenCVLoader.initLocal()
    } catch (t: Throwable) {
        false
    }

    private fun grayOf(bmp: Bitmap, scale: Double): Mat {
        val rgba = Mat()
        Utils.bitmapToMat(bmp, rgba)
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        if (scale == 1.0) return gray
        val small = Mat()
        Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
        gray.release()
        return small
    }

    fun prepare(bmp: Bitmap): Mat = grayOf(bmp, DS)

    fun loadTemplates(dir: File): Map<String, List<Template>> {
        val out = HashMap<String, MutableList<Template>>()
        dir.mkdirs()
        val files = dir.listFiles { f -> f.extension == "png" }?.sortedBy { it.name } ?: return out
        for (f in files) {
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: continue
            val src = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
            val base = grayOf(src, DS)
            if (src !== bmp) src.recycle()
            bmp.recycle()
            val vars = ArrayList<Mat>()
            for (s in scales) {
                if (s == 1.0) {
                    vars.add(base)
                } else {
                    val m = Mat()
                    Imgproc.resize(base, m, Size(), s, s, Imgproc.INTER_AREA)
                    if (m.cols() < 6 || m.rows() < 6) m.release() else vars.add(m)
                }
            }
            if (base.cols() < 6 || base.rows() < 6) {
                for (v in vars) v.release()
                continue
            }
            val cat = f.name.substringBefore('_')
            out.getOrPut(cat) { ArrayList() }.add(Template(cat, f.name, vars))
        }
        return out
    }

    fun find(screen: Mat, tpls: List<Template>, thr: Double, limit: Int = 4): List<Match> {
        val found = ArrayList<Match>()
        for (t in tpls) {
            for (v in t.variants) {
                if (v.cols() >= screen.cols() || v.rows() >= screen.rows()) continue
                val res = Mat()
                Imgproc.matchTemplate(screen, v, res, Imgproc.TM_CCOEFF_NORMED)
                var n = 0
                while (n < limit) {
                    val mm = Core.minMaxLoc(res)
                    if (mm.maxVal.isNaN() || mm.maxVal < thr) break
                    val cx = ((mm.maxLoc.x + v.cols() / 2.0) / DS).toInt()
                    val cy = ((mm.maxLoc.y + v.rows() / 2.0) / DS).toInt()
                    found.add(Match(cx, cy, mm.maxVal, (v.cols() / DS).toInt(), (v.rows() / DS).toInt()))
                    val x0 = max(0.0, mm.maxLoc.x - v.cols() / 2.0)
                    val y0 = max(0.0, mm.maxLoc.y - v.rows() / 2.0)
                    val x1 = min((res.cols() - 1).toDouble(), mm.maxLoc.x + v.cols() / 2.0)
                    val y1 = min((res.rows() - 1).toDouble(), mm.maxLoc.y + v.rows() / 2.0)
                    Imgproc.rectangle(res, Point(x0, y0), Point(x1, y1), Scalar(-1.0), -1)
                    n++
                }
                res.release()
            }
        }
        found.sortByDescending { it.score }
        val kept = ArrayList<Match>()
        for (m in found) {
            val close = kept.any { k -> hypot((k.x - m.x).toDouble(), (k.y - m.y).toDouble()) < max(m.w, m.h) * 0.5 }
            if (!close) kept.add(m)
        }
        return if (kept.size > limit) kept.subList(0, limit) else kept
    }

    /** Takılma tespiti için küçük ekran imzası. */
    fun signature(gray: Mat): Mat {
        val s = Mat()
        Imgproc.resize(gray, s, Size(48.0, 48.0), 0.0, 0.0, Imgproc.INTER_AREA)
        return s
    }

    fun diff(a: Mat, b: Mat): Double {
        val d = Mat()
        Core.absdiff(a, b, d)
        val m = Core.mean(d).`val`[0]
        d.release()
        return m
    }

    fun colorDist(a: Int, b: Int): Int =
        Math.abs(Color.red(a) - Color.red(b)) +
            Math.abs(Color.green(a) - Color.green(b)) +
            Math.abs(Color.blue(a) - Color.blue(b))
}

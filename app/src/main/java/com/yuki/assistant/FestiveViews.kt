package com.yuki.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Цвета экрана настроек: новогодняя ночь или обычная лавандовая тема. */
class Palette(val festive: Boolean) {
    val bgTop = Color.parseColor(if (festive) "#0A1330" else "#F7F3FF")
    val bgBottom = Color.parseColor(if (festive) "#1F2E5E" else "#E9E0FF")
    val card = if (festive) Color.argb(30, 255, 255, 255) else Color.WHITE
    val cardStroke = if (festive) Color.argb(46, 255, 255, 255) else Color.parseColor("#E4DCF7")
    val ink = Color.parseColor(if (festive) "#F3F5FF" else "#2E2640")
    val muted = Color.parseColor(if (festive) "#A8B2D8" else "#6F6688")
    val header = Color.parseColor(if (festive) "#F5C451" else "#7C5CD6")
    val accent = Color.parseColor(if (festive) "#FF5A64" else "#8B6FD6")
    val primaryA = Color.parseColor(if (festive) "#E5484D" else "#9C7BEA")
    val primaryB = Color.parseColor(if (festive) "#B3122A" else "#7556CF")
    val button = if (festive) Color.argb(34, 255, 255, 255) else Color.parseColor("#F0EAFD")
    val field = if (festive) Color.argb(26, 255, 255, 255) else Color.parseColor("#F7F3FF")
}

/** Фон: градиент неба; в новогоднем режиме — звёзды и падающий снег. */
class SkyView(context: Context, private val pal: Palette) : View(context) {
    private val t0 = SystemClock.uptimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(2027)
    private val flakes = List(70) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 1.6f, rnd.nextFloat() * 6f) }
    private val stars = List(40) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat() * 0.55f, rnd.nextFloat() * 6f) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = Color.BLACK   // сброс прозрачности, оставшейся от прошлого кадра
        paint.shader = LinearGradient(0f, 0f, 0f, h, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        if (!pal.festive) return

        val t = (SystemClock.uptimeMillis() - t0) / 1000f
        val d = resources.displayMetrics.density
        for (s in stars) {
            val a = (0.35f + 0.65f * abs(sin(t * 0.9f + s[2]))) * 200
            paint.color = Color.argb(a.toInt(), 255, 255, 240)
            c.drawCircle(s[0] * w, s[1] * h, 1.1f * d, paint)
        }
        for (f in flakes) {
            val speed = 18f + f[2] * 22f
            val y = ((f[1] * (h + 40 * d)) + t * speed * d) % (h + 40 * d) - 20 * d
            val x = f[0] * w + sin(t * 0.7f + f[3]) * 14f * d
            paint.color = Color.argb((120 + f[2] * 60).toInt().coerceAtMost(255), 255, 255, 255)
            c.drawCircle(x, y, f[2] * 1.6f * d, paint)
        }
        // сугроб внизу
        paint.color = Color.argb(55, 236, 242, 255)
        val p = Path()
        p.moveTo(0f, h)
        p.lineTo(0f, h - 26 * d)
        p.quadTo(w * 0.2f, h - 44 * d, w * 0.42f, h - 28 * d)
        p.quadTo(w * 0.66f, h - 12 * d, w * 0.82f, h - 34 * d)
        p.quadTo(w * 0.93f, h - 46 * d, w, h - 30 * d)
        p.lineTo(w, h)
        p.close()
        c.drawPath(p, paint)
        postInvalidateDelayed(33)
    }
}

/** Гирлянда с мигающими лампочками. */
class GarlandView(context: Context) : View(context) {
    private val t0 = SystemClock.uptimeMillis()
    private val wire = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#2C3A2E"); strokeWidth = 3f
    }
    private val bulb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(
        Color.parseColor("#FF4D5E"), Color.parseColor("#FFD45C"),
        Color.parseColor("#4CD97B"), Color.parseColor("#5AB8FF"), Color.parseColor("#FF8CE0")
    )

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        val t = (SystemClock.uptimeMillis() - t0) / 1000f
        val swags = 3
        val sag = h * 0.55f
        fun yAt(x: Float): Float {
            val seg = w / swags
            val u = (x % seg) / seg
            return 6 * d + sag * sin(u * PI).toFloat()
        }
        val path = Path()
        path.moveTo(0f, yAt(0f))
        var x = 0f
        while (x <= w) { path.lineTo(x, yAt(x)); x += 4f }
        c.drawPath(path, wire)

        val step = 30 * d
        var i = 0
        var bx = step / 2
        while (bx < w) {
            val by = yAt(bx) + 9 * d
            val col = colors[i % colors.size]
            val on = sin(t * 3f + i * 1.7f) > -0.2f
            val r = 5.5f * d
            if (on) {
                glow.shader = RadialGradient(bx, by, r * 3f, Color.argb(120, Color.red(col), Color.green(col), Color.blue(col)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawCircle(bx, by, r * 3f, glow)
            }
            bulb.color = if (on) col else Color.argb(150, Color.red(col) / 2, Color.green(col) / 2, Color.blue(col) / 2)
            c.drawOval(bx - r * 0.75f, by - r, bx + r * 0.75f, by + r * 1.1f, bulb)
            bulb.color = Color.parseColor("#55605A")
            c.drawRect(bx - r * 0.45f, by - r * 1.45f, bx + r * 0.45f, by - r * 0.8f, bulb)
            if (on) {
                bulb.color = Color.argb(200, 255, 255, 255)
                c.drawCircle(bx - r * 0.25f, by - r * 0.3f, r * 0.22f, bulb)
            }
            bx += step
            i++
        }
        postInvalidateDelayed(50)
    }
}

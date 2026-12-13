package com.yuki.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Юки: беловолосая тихоня-дандэрэ в аниме-стиле, нарисованная векторами прямо в коде.
 * Объёмные волосы с прядями и бликами, слоистые глаза, мягкие тени на лице и одежде.
 * Моргает, дышит, качает головой, водит глазами, шевелит губами при речи
 * и меняет выражение лица под эмоцию.
 * Внутренняя система координат — 200 x 260.
 */
class AvatarView(context: Context) : View(context) {

    var emotion: Emotion = Emotion.NEUTRAL
    var speaking = false
    /** Пока её тащат пальцем — удивляется. */
    var held = false
    /** Новогодний наряд: шапка, шарф и снежинки вокруг. */
    var festive = false
    /** Внешнее управление взглядом (например, пока идёт). null — смотрит сама. */
    var lookOverride: PointF? = null

    private val t0 = SystemClock.uptimeMillis()
    private var lookX = 0f
    private var lookY = 0f
    private var glanceX = 0f
    private var glanceY = 0f
    private var nextGlance = 0L
    private var nextBlink = 0L
    private var blinkEnd = 0L

    // ---------- Палитра ----------
    private val hairLine = Color.parseColor("#A99FCB")
    private val hairStrand = Color.parseColor("#CBC2E6")
    private val hairBackStrand = Color.parseColor("#A398CC")
    private val skinShade = Color.parseColor("#F4CFC2")
    private val neckSkin = Color.parseColor("#F8DCD0")
    private val neckShadow = Color.parseColor("#E7B9AA")
    private val eyeLine = Color.parseColor("#2E2142")
    private val irisRim = Color.parseColor("#24164A")
    private val pupil = Color.parseColor("#170E30")
    private val eyeWhite = Color.parseColor("#FBFAFF")
    private val crease = Color.parseColor("#C79B9E")
    private val lowerLash = Color.parseColor("#7A5A72")
    private val brow = Color.parseColor("#B5ABD0")
    private val mouthLine = Color.parseColor("#B85A6B")
    private val mouthFill = Color.parseColor("#B44E62")
    private val lip = Color.parseColor("#EDA6AE")
    private val tongue = Color.parseColor("#F29AA5")
    private val noseShade = Color.parseColor("#DDA595")
    private val hoodDark = Color.parseColor("#5A6E9C")
    private val hoodFold = Color.parseColor("#4E6190")
    private val hoodLight = Color.parseColor("#B7C6E6")
    private val pin = Color.parseColor("#6CB8EE")
    private val fxColor = Color.parseColor("#8A7FB5")

    // ---------- Кисти ----------
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()
    private val path2 = Path()
    private val rect = RectF()

    // Градиенты в локальных координатах (холст двигается вместе с ней).
    private fun vgrad(y0: Float, y1: Float, vararg colors: String) = LinearGradient(
        0f, y0, 0f, y1, colors.map { Color.parseColor(it) }.toIntArray(), null, Shader.TileMode.CLAMP
    )
    private val shBackHair = vgrad(20f, 250f, "#ECE8F8", "#ADA3D6")
    private val shBangs = vgrad(30f, 115f, "#FFFFFF", "#E2DCF4")
    private val shLock = vgrad(80f, 220f, "#FBFAFF", "#CFC6EA")
    private val shSkin = vgrad(55f, 180f, "#FFF3EC", "#FCE3D8")
    private val shHoodie = vgrad(200f, 262f, "#93A7D1", "#5D71A0")
    /** Радужка рисуется в своих координатах с центром в 0,0. */
    private val shIris = LinearGradient(0f, -12.5f, 0f, 12.5f,
        intArrayOf(Color.parseColor("#2E1E62"), Color.parseColor("#7650C6"), Color.parseColor("#F4A2CF")),
        floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    private val shBlush = RadialGradient(0f, 0f, 14f,
        Color.argb(140, 255, 143, 168), Color.argb(0, 255, 143, 168), Shader.TileMode.CLAMP)

    private fun f(c: Int): Paint { fill.shader = null; fill.color = c; return fill }
    private fun f(c: Int, alpha: Int): Paint { fill.shader = null; fill.color = c; fill.alpha = alpha; return fill }
    private fun g(s: Shader, alpha: Int = 255): Paint { grad.shader = s; grad.alpha = alpha; return grad }
    private fun s(c: Int, w: Float): Paint { line.color = c; line.strokeWidth = w; return line }
    private fun s(c: Int, w: Float, alpha: Int): Paint { line.color = c; line.strokeWidth = w; line.alpha = alpha; return line }

    private val shown: Emotion get() = if (held) Emotion.SURPRISED else emotion

    // ---------- Режим иллюстраций (кадры из assets/yuki/*.png) ----------

    companion object {
        private val cache = HashMap<String, Bitmap?>()
        @Volatile private var loaded = false

        /** Грузит кадры один раз на всё приложение. Нет файла — null. */
        fun frames(ctx: Context): Map<String, Bitmap?> {
            if (!loaded) synchronized(cache) {
                if (!loaded) {
                    val names = listOf("neutral", "blink", "talk", "happy", "shy", "thinking",
                        "surprised", "sad", "sleepy", "annoyed",
                        "xmas_neutral", "xmas_blink", "xmas_talk", "xmas_happy", "xmas_shy")
                    for (n in names) {
                        cache[n] = try {
                            ctx.assets.open("yuki/$n.png").use { BitmapFactory.decodeStream(it) }
                        } catch (_: Exception) { null }
                    }
                    loaded = true
                }
            }
            return cache
        }
    }

    private val sprites: Map<String, Bitmap?> by lazy { frames(context.applicationContext) }
    /** Если задана — всегда показывается эта картинка (например, праздничный портрет в меню). */
    var fixedFrame: Bitmap? = null
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var curFrame: Bitmap? = null
    private var prevFrame: Bitmap? = null
    private var frameChangedAt = 0L
    private val dst = RectF()

    private fun emotionFrame(e: Emotion): String = when (e) {
        Emotion.HAPPY -> "happy"
        Emotion.SHY -> "shy"
        Emotion.THINKING -> "thinking"
        Emotion.SURPRISED -> "surprised"
        Emotion.SAD -> "sad"
        Emotion.SLEEPY -> "sleepy"
        Emotion.ANNOYED -> "annoyed"
        else -> "neutral"
    }

    /** Ищет кадр: сначала новогодний (если включён), потом обычный, потом нейтральный. */
    private fun pick(name: String): Bitmap? {
        fixedFrame?.let { return it }
        if (festive) sprites["xmas_$name"]?.let { return it }
        sprites[name]?.let { return it }
        if (festive) sprites["xmas_neutral"]?.let { return it }
        return sprites["neutral"]
    }

    private fun drawSprites(c: Canvas, now: Long, t: Float): Boolean {
        if (fixedFrame == null && sprites["neutral"] == null) return false
        val e = shown
        var name = emotionFrame(e)
        if (speaking) {
            // губы: чередуем «рот открыт» и спокойное лицо
            val open = sin(t * 11f) * abs(sin(t * 3.7f)) > 0.15f
            name = if (open) "talk" else "neutral"
        } else if (now < blinkEnd && name == "neutral") {
            name = "blink"
        }
        val frame = pick(name)
        if (frame !== curFrame) {
            prevFrame = curFrame
            curFrame = frame
            frameChangedAt = now
        }
        val bmp = curFrame ?: return false

        val breathe = sin(t * 2.1f)
        val tilt = sin(t * 0.6f) * 1.2f + when (e) {
            Emotion.THINKING -> 2.5f
            Emotion.SHY -> -2f
            Emotion.LISTENING -> 1.5f
            Emotion.SLEEPY -> 2f
            else -> 0f
        } + if (held) sin(t * 30f) * 1.5f else 0f

        val k = min(width / bmp.width.toFloat(), height / bmp.height.toFloat())
        val w = bmp.width * k
        val h = bmp.height * k
        val left = (width - w) / 2f
        val top = height - h
        dst.set(left, top, left + w, top + h)

        c.save()
        c.rotate(tilt, width / 2f, height.toFloat())
        c.scale(1f, 1f + breathe * 0.006f, width / 2f, height.toFloat())
        c.translate(0f, breathe * 0.6f)
        // мягкая смена кадров (кроме моргания и речи — там мгновенно)
        val fade = ((now - frameChangedAt) / 160f).coerceIn(0f, 1f)
        val instant = speaking || name == "blink" || prevFrame == null
        val p = prevFrame
        if (!instant && fade < 1f && p != null) {
            bmpPaint.alpha = 255
            c.drawBitmap(p, null, dst, bmpPaint)
            bmpPaint.alpha = (fade * 255).toInt()
        } else {
            bmpPaint.alpha = 255
        }
        c.drawBitmap(bmp, null, dst, bmpPaint)
        bmpPaint.alpha = 255
        c.restore()

        // эффекты (точки, «z», снег) — в той же системе 200x260
        val sc = min(width / 200f, height / 260f)
        c.save()
        c.translate((width - 200f * sc) / 2f, height - 260f * sc)
        c.scale(sc, sc)
        drawEffects(c, t)
        if (festive) drawSnow(c, t)
        c.restore()
        return true
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val t = (now - t0) / 1000f
        updateEyes(now)
        if (drawSprites(c, now, t)) {
            postInvalidateDelayed(33)
            return
        }

        val sc = min(width / 200f, height / 260f)
        c.save()
        c.translate((width - 200f * sc) / 2f, height - 260f * sc)
        c.scale(sc, sc)

        val breathe = sin(t * 2.1f)
        val tilt = sin(t * 0.6f) * 2f + when (shown) {
            Emotion.THINKING -> 7f
            Emotion.SHY -> -5f
            Emotion.SAD -> -3f
            Emotion.LISTENING -> 4f
            Emotion.SLEEPY -> 6f
            else -> 0f
        }
        val sway = sin(t * 1.3f) * 2.5f

        c.save(); head(c, breathe, tilt); drawBackHair(c, sway); c.restore()
        drawBody(c, breathe)
        if (festive) drawScarf(c, breathe)
        c.save(); head(c, breathe, tilt)
        drawFace(c)
        drawEyes(c, now)
        drawBlush(c)
        drawNose(c)
        drawMouth(c, t)
        drawBangs(c, t)
        drawBrows(c)
        drawLocks(c, sway)
        if (festive) drawHat(c)
        drawPin(c, t)
        c.restore()
        drawEffects(c, t)
        if (festive) drawSnow(c, t)

        c.restore()
        postInvalidateDelayed(33)
    }

    private fun head(c: Canvas, breathe: Float, tilt: Float) {
        c.translate(0f, breathe * 1.2f)
        c.rotate(tilt, 100f, 190f)
    }

    private fun updateEyes(now: Long) {
        if (now > nextBlink) {
            blinkEnd = now + 130
            nextBlink = now + 2500 + (Math.random() * 3500).toLong()
        }
        if (now > nextGlance) {
            glanceX = ((Math.random() * 2 - 1) * 0.7).toFloat()
            glanceY = ((Math.random() * 2 - 1) * 0.4).toFloat()
            nextGlance = now + 1500 + (Math.random() * 3000).toLong()
        }
        val o = lookOverride
        val (tx, ty) = if (o != null) o.x to o.y else when (shown) {
            Emotion.SHY -> -0.7f to 0.7f
            Emotion.THINKING -> -0.6f to -0.8f
            Emotion.SAD -> 0f to 0.8f
            Emotion.LISTENING, Emotion.SURPRISED -> 0f to 0f
            Emotion.SLEEPY -> 0f to 0.5f
            else -> glanceX to glanceY
        }
        lookX += (tx - lookX) * 0.15f
        lookY += (ty - lookY) * 0.15f
    }

    // ---------- Волосы сзади ----------

    private fun drawBackHair(c: Canvas, sway: Float) {
        path.reset()
        path.moveTo(100f, 20f)
        path.cubicTo(26f, 20f, 18f, 112f, 26f + sway, 244f)
        path.quadTo(100f, 254f, 174f + sway, 244f)
        path.cubicTo(182f, 112f, 174f, 20f, 100f, 20f)
        path.close()
        c.drawPath(path, g(shBackHair))
        c.drawPath(path, s(Color.parseColor("#9C91C6"), 1.2f))
        // тень за шеей — глубина
        path.reset()
        path.moveTo(68f, 120f)
        path.cubicTo(64f, 170f, 68f, 210f, 72f + sway * 0.5f, 238f)
        path.lineTo(128f + sway * 0.5f, 238f)
        path.cubicTo(132f, 210f, 136f, 170f, 132f, 120f)
        path.close()
        c.drawPath(path, f(Color.parseColor("#9A8FC3"), 140))
        // пряди
        val strands = floatArrayOf(40f, 34f, 52f, 48f, 148f, 152f, 160f, 166f)
        var i = 0
        while (i < strands.size) {
            path.reset()
            path.moveTo(strands[i], 70f)
            path.quadTo(strands[i] - 4f, 160f, strands[i + 1] + sway, 238f)
            c.drawPath(path, s(hairBackStrand, 1.3f, 180))
            i += 2
        }
        line.alpha = 255
    }

    // ---------- Тело ----------

    private fun drawBody(c: Canvas, breathe: Float) {
        c.save()
        c.scale(1f, 1f + breathe * 0.008f, 100f, 260f)
        // шея и тень от подбородка
        path.reset()
        path.moveTo(90f, 150f); path.lineTo(110f, 150f); path.lineTo(112f, 206f); path.lineTo(88f, 206f); path.close()
        c.drawPath(path, f(neckSkin))
        path.reset()
        path.moveTo(88f, 166f); path.quadTo(100f, 182f, 112f, 166f)
        path.lineTo(112f, 180f); path.quadTo(100f, 192f, 88f, 180f); path.close()
        c.drawPath(path, f(neckShadow, 180))
        // капюшон за шеей
        path.reset()
        path.moveTo(70f, 206f); path.quadTo(72f, 190f, 88f, 186f)
        path.quadTo(100f, 196f, 112f, 186f); path.quadTo(128f, 190f, 130f, 206f); path.close()
        c.drawPath(path, f(hoodDark))
        // худи
        path.reset()
        path.moveTo(22f, 262f)
        path.cubicTo(28f, 214f, 60f, 200f, 100f, 200f)
        path.cubicTo(140f, 200f, 172f, 214f, 178f, 262f)
        path.close()
        c.drawPath(path, g(shHoodie))
        // вырез с футболкой
        path.reset(); path.moveTo(84f, 200f); path.lineTo(100f, 220f); path.lineTo(116f, 200f); path.close()
        c.drawPath(path, f(Color.parseColor("#F3F1FA")))
        path.reset(); path.moveTo(90f, 200f); path.lineTo(100f, 212f); path.lineTo(110f, 200f); path.close()
        c.drawPath(path, f(neckSkin))
        path.reset(); path.moveTo(84f, 200f); path.lineTo(100f, 221f); path.lineTo(116f, 200f)
        c.drawPath(path, s(Color.parseColor("#C9C6DA"), 1.2f))
        // блики на плечах и складки
        path.reset(); path.moveTo(40f, 226f); path.quadTo(48f, 214f, 66f, 207f)
        c.drawPath(path, s(hoodLight, 2f, 180))
        path.reset(); path.moveTo(160f, 226f); path.quadTo(152f, 214f, 134f, 207f)
        c.drawPath(path, s(hoodLight, 2f, 130))
        line.alpha = 255
        path.reset()
        path.moveTo(58f, 236f); path.quadTo(62f, 248f, 60f, 262f)
        path.moveTo(142f, 236f); path.quadTo(138f, 248f, 140f, 262f)
        path.moveTo(80f, 232f); path.quadTo(84f, 246f, 82f, 262f)
        c.drawPath(path, s(hoodFold, 1.6f, 200))
        line.alpha = 255
        // шнурки с наконечниками
        if (!festive) {
            path.reset()
            path.moveTo(94f, 221f); path.quadTo(92f, 236f, 92f, 247f)
            path.moveTo(106f, 221f); path.quadTo(108f, 236f, 108f, 247f)
            c.drawPath(path, s(Color.parseColor("#F3F3FA"), 1.8f))
            rect.set(90.5f, 246f, 93.5f, 252f); c.drawRoundRect(rect, 1f, 1f, f(Color.parseColor("#C8CDD9")))
            rect.set(106.5f, 246f, 109.5f, 252f); c.drawRoundRect(rect, 1f, 1f, f(Color.parseColor("#C8CDD9")))
        }
        c.restore()
    }

    // ---------- Лицо ----------

    private val facePath = Path().apply {
        moveTo(58f, 92f)
        cubicTo(58f, 140f, 80f, 172f, 100f, 178f)
        cubicTo(120f, 172f, 142f, 140f, 142f, 92f)
        cubicTo(142f, 54f, 58f, 54f, 58f, 92f)
        close()
    }

    private fun drawFace(c: Canvas) {
        c.drawPath(facePath, g(shSkin))
        c.save()
        c.clipPath(facePath)
        // тень по правой скуле (свет слева сверху)
        path.reset()
        path.moveTo(142f, 92f)
        path.cubicTo(142f, 140f, 120f, 172f, 100f, 178f)
        path.cubicTo(114f, 168f, 132f, 140f, 134f, 100f)
        path.close()
        c.drawPath(path, f(skinShade, 190))
        // тень от чёлки
        path.reset()
        path.moveTo(50f, 104f); path.lineTo(60f, 96f); path.lineTo(66f, 111f); path.lineTo(77f, 98f)
        path.lineTo(89f, 113f); path.lineTo(101f, 97f); path.lineTo(115f, 114f); path.lineTo(126f, 99f)
        path.lineTo(138f, 115f); path.lineTo(144f, 102f); path.lineTo(150f, 118f); path.lineTo(150f, 90f)
        path.lineTo(50f, 90f); path.close()
        c.drawPath(path, f(Color.parseColor("#EFC6B8"), 140))
        c.restore()
    }

    private fun eyeOpen(): Float = when (shown) {
        Emotion.LISTENING -> 1.0f
        Emotion.SURPRISED -> 1.08f
        Emotion.SLEEPY -> 0.4f
        Emotion.SHY, Emotion.SAD -> 0.78f
        Emotion.ANNOYED -> 0.6f
        else -> 0.9f
    }

    private fun drawEyes(c: Canvas, now: Long) {
        val blinking = now < blinkEnd
        for (side in 0..1) {
            val cx = if (side == 0) 79f else 121f
            val cy = 125f
            val out = if (side == 0) -1f else 1f

            if (shown == Emotion.HAPPY) {
                path.reset()
                path.moveTo(cx - 12f, cy + 4f)
                path.quadTo(cx, cy - 8f, cx + 12f, cy + 4f)
                c.drawPath(path, s(eyeLine, 3f))
                c.drawLine(cx + out * 12f, cy + 4f, cx + out * 16f, cy, s(eyeLine, 2f))
                continue
            }
            if (blinking) {
                path.reset()
                path.moveTo(cx - 13f, cy + 8f)
                path.quadTo(cx, cy + 13f, cx + 13f, cy + 8f)
                c.drawPath(path, s(eyeLine, 2.8f))
                c.drawLine(cx + out * 13f, cy + 8f, cx + out * 16f, cy + 5f, s(eyeLine, 1.6f))
                continue
            }

            val bottom = cy + 14f
            val top = bottom - 30f * eyeOpen()
            rect.set(cx - 13f, top, cx + 13f, bottom)

            c.save()
            path.reset(); path.addOval(rect, Path.Direction.CW)
            c.clipPath(path)
            c.drawRect(cx - 14f, top - 2f, cx + 14f, bottom + 2f, f(eyeWhite))

            val ix = cx + lookX * 4f
            val iy = cy + 2f + lookY * 3f
            c.save()
            c.translate(ix, iy)
            c.drawOval(-10f, -12.5f, 10f, 12.5f, g(shIris))
            c.drawOval(-10f, -12.5f, 10f, 12.5f, s(irisRim, 1.3f))
            // светлое полукольцо снизу
            path2.reset(); path2.moveTo(-7f, 6f); path2.quadTo(0f, 11f, 7f, 6f)
            c.drawPath(path2, s(Color.parseColor("#FFD1EA"), 2f, 180))
            // волокна радужки
            var a = 0
            while (a < 360) {
                val r = Math.toRadians(a.toDouble())
                val cs = cos(r).toFloat()
                val sn = sin(r).toFloat()
                c.drawLine(cs * 5.5f, sn * 6.8f, cs * 8.8f, sn * 11f, s(Color.parseColor("#B48AE6"), 0.7f, 130))
                a += 40
            }
            line.alpha = 255
            c.drawOval(-4.4f, -5.8f, 4.4f, 5.8f, f(pupil))
            c.restore()

            // тень века
            c.drawRect(cx - 14f, top - 2f, cx + 14f, top + 4.5f, f(Color.parseColor("#6E5AA8"), 97))
            // блики
            c.drawOval(ix - 7.2f, iy - 8.2f, ix - 0.4f, iy - 2.8f, f(Color.WHITE))
            c.drawCircle(ix + 4f, iy + 4.5f, 1.4f, f(Color.WHITE))
            c.drawCircle(ix + 3.5f, iy - 6.5f, 0.9f, f(Color.WHITE, 230))
            c.restore()

            // верхние ресницы — утолщаются к внешнему уголку
            path.reset()
            path.moveTo(cx - out * 13f, top + 4.5f)
            path.quadTo(cx - out * 2f, top - 3.5f, cx + out * 14f, top + 1.5f)
            path.lineTo(cx + out * 18f, top - 2.5f)
            path.lineTo(cx + out * 14.5f, top + 4f)
            path.quadTo(cx, top - 0.5f, cx - out * 13f, top + 4.5f)
            path.close()
            c.drawPath(path, f(eyeLine))
            c.drawLine(cx + out * 10f, top, cx + out * 13f, top - 4.5f, s(eyeLine, 1.4f))
            c.drawLine(cx + out * 14.5f, top + 2f, cx + out * 19f, top + 1f, s(eyeLine, 1.4f))
            // складка века
            path.reset()
            path.moveTo(cx - out * 9f, top - 3.5f)
            path.quadTo(cx + out * 1f, top - 8.5f, cx + out * 12f, top - 4f)
            c.drawPath(path, s(crease, 1f, 200))
            line.alpha = 255
            // нижние ресницы
            path.reset()
            path.moveTo(cx + out * 3f, bottom + 0.8f)
            path.quadTo(cx + out * 9f, bottom, cx + out * 12.5f, bottom - 3f)
            c.drawPath(path, s(lowerLash, 1.1f))
        }
    }

    private fun drawBrows(c: Canvas) {
        val raise = when (shown) {
            Emotion.SURPRISED -> -5f
            Emotion.LISTENING -> -2f
            Emotion.ANNOYED -> 2f
            else -> 0f
        }
        val inner = when (shown) {
            Emotion.SAD, Emotion.SHY -> -4f
            Emotion.ANNOYED -> 4f
            Emotion.THINKING -> -2f
            else -> 0f
        }
        for (side in 0..1) {
            val cx = if (side == 0) 79f else 121f
            val out = if (side == 0) -1f else 1f
            path.reset()
            path.moveTo(cx + out * 10f, 104f + raise)
            path.quadTo(cx, 101f + raise, cx - out * 8f, 104f + raise + inner)
            // сквозь чёлку брови видны полупрозрачно — как в аниме
            c.drawPath(path, s(brow, 1.8f, 200))
        }
        line.alpha = 255
    }

    private fun drawBlush(c: Canvas) {
        val b = when (shown) {
            Emotion.SHY -> 1f
            Emotion.HAPPY -> 0.75f
            Emotion.SURPRISED -> 0.6f
            else -> 0.45f
        }
        for (x in floatArrayOf(73f, 127f)) {
            c.save()
            c.translate(x, 146f)
            c.scale(1f, 0.5f)
            c.drawCircle(0f, 0f, 14f, g(shBlush, (b * 255).toInt()))
            c.restore()
        }
        grad.alpha = 255
        if (shown == Emotion.SHY) {
            for (k in 0..2) {
                c.drawLine(66f + k * 5f, 148f, 69f + k * 5f, 142f, s(Color.parseColor("#E07C8E"), 0.9f))
                c.drawLine(120f + k * 5f, 148f, 123f + k * 5f, 142f, s(Color.parseColor("#E07C8E"), 0.9f))
            }
        }
    }

    private fun drawNose(c: Canvas) {
        path.reset()
        path.moveTo(102f, 138f)
        path.quadTo(104.5f, 143f, 100.5f, 145f)
        c.drawPath(path, s(noseShade, 1.3f))
        c.drawCircle(99f, 141f, 0.8f, f(Color.WHITE, 200))
    }

    private fun drawMouth(c: Canvas, t: Float) {
        if (speaking) {
            val o = (0.35f + 0.65f * abs(sin(t * 11f))) * (0.6f + 0.4f * abs(sin(t * 3.7f)))
            val h = 2f + 7f * o
            c.drawOval(95.5f, 155f, 104.5f, 155f + h, f(mouthFill))
            if (h > 5f) c.drawOval(97f, 155f + h * 0.55f, 103f, 155f + h, f(tongue))
            return
        }
        path.reset()
        when (shown) {
            Emotion.HAPPY -> {
                path.moveTo(94f, 156f); path.quadTo(100f, 164f, 106f, 156f); path.quadTo(100f, 158.5f, 94f, 156f); path.close()
                c.drawPath(path, f(mouthFill))
                path.reset(); path.moveTo(97f, 160.5f); path.quadTo(100f, 162f, 103f, 160.5f)
                c.drawPath(path, s(Color.parseColor("#F49AAA"), 1.2f))
                return
            }
            Emotion.SHY -> {
                path.moveTo(95f, 158f)
                path.quadTo(97.5f, 156f, 100f, 158f)
                path.quadTo(102.5f, 160f, 105f, 158f)
            }
            Emotion.SURPRISED -> { c.drawOval(97f, 154f, 103f, 162f, f(Color.parseColor("#9E4257"))); return }
            Emotion.SAD -> { path.moveTo(95.5f, 160f); path.quadTo(100f, 155.5f, 104.5f, 160f) }
            Emotion.ANNOYED -> { path.moveTo(95.5f, 159f); path.lineTo(104.5f, 157f) }
            Emotion.THINKING -> { path.moveTo(99f, 158f); path.quadTo(103f, 159.5f, 107f, 157f) }
            Emotion.SLEEPY -> { c.drawOval(98.5f, 157f, 101.5f, 160f, f(mouthFill)); return }
            else -> {
                path.moveTo(95.5f, 158f); path.quadTo(100f, 159.6f, 104.5f, 158f)
                c.drawPath(path, s(mouthLine, 1.5f))
                path.reset(); path.moveTo(98f, 161.5f); path.quadTo(100f, 162.3f, 102f, 161.5f)
                c.drawPath(path, s(lip, 1.2f))
                return
            }
        }
        c.drawPath(path, s(mouthLine, 1.5f))
    }

    // ---------- Волосы спереди ----------

    private fun drawBangs(c: Canvas, t: Float) {
        // хохолок-ахоге (под новогодней шапкой прячется)
        if (!festive) {
            c.save()
            c.rotate(sin(t * 2.5f) * 8f, 100f, 34f)
            path.reset()
            path.moveTo(98f, 36f)
            path.cubicTo(92f, 12f, 114f, 4f, 120f, 15f)
            path.cubicTo(111f, 11f, 105f, 19f, 103f, 36f)
            path.close()
            c.drawPath(path, g(shBangs))
            c.drawPath(path, s(hairLine, 1.2f))
            c.restore()
        }

        path.reset()
        path.moveTo(48f, 114f)
        path.cubicTo(36f, 28f, 164f, 28f, 152f, 114f)
        path.lineTo(146f, 98f); path.lineTo(139f, 113f); path.lineTo(127f, 92f)
        path.lineTo(117f, 110f); path.lineTo(103f, 90f); path.lineTo(91f, 109f)
        path.lineTo(78f, 93f); path.lineTo(66f, 111f); path.lineTo(59f, 97f)
        path.close()
        c.drawPath(path, g(shBangs))
        c.drawPath(path, s(hairLine, 1.2f))

        // пряди
        path2.reset()
        path2.moveTo(100f, 38f); path2.quadTo(96f, 62f, 103f, 90f)
        path2.moveTo(84f, 42f); path2.quadTo(76f, 68f, 78f, 93f)
        path2.moveTo(118f, 42f); path2.quadTo(126f, 68f, 127f, 92f)
        path2.moveTo(68f, 56f); path2.quadTo(62f, 80f, 66f, 111f)
        path2.moveTo(134f, 56f); path2.quadTo(142f, 82f, 139f, 113f)
        path2.moveTo(92f, 60f); path2.quadTo(88f, 90f, 91f, 109f)
        path2.moveTo(110f, 60f); path2.quadTo(114f, 88f, 117f, 110f)
        c.drawPath(path2, s(hairStrand, 1.3f))
        // «ангельское кольцо» — блик
        path2.reset(); path2.moveTo(62f, 62f); path2.quadTo(100f, 40f, 138f, 62f)
        c.drawPath(path2, s(Color.WHITE, 5f, 240))
        line.alpha = 255
        path2.reset(); path2.moveTo(70f, 60f); path2.quadTo(100f, 46f, 130f, 60f)
        c.drawPath(path2, s(Color.parseColor("#E7F0FF"), 1.5f))
    }

    private fun drawLocks(c: Canvas, sway: Float) {
        for (m in listOf(false, true)) {
            fun x(v: Float) = if (m) 200f - v else v
            path.reset()
            path.moveTo(x(55f), 82f)
            path.cubicTo(x(41f), 122f, x(38f + sway), 172f, x(46f + sway), 220f)
            path.lineTo(x(53f + sway), 208f)
            path.lineTo(x(58f + sway), 218f)
            path.lineTo(x(62f + sway), 206f)
            path.cubicTo(x(64f), 168f, x(59f), 128f, x(66f), 98f)
            path.close()
            c.drawPath(path, g(shLock))
            c.drawPath(path, s(hairLine, 1.1f))
            path2.reset()
            path2.moveTo(x(54f), 104f); path2.quadTo(x(48f), 150f, x(52f + sway * 0.6f), 200f)
            path2.moveTo(x(60f), 110f); path2.quadTo(x(57f), 150f, x(59f + sway * 0.6f), 190f)
            c.drawPath(path2, s(Color.parseColor("#C3B9E0"), 1.1f))
            path2.reset()
            path2.moveTo(x(64f), 104f); path2.quadTo(x(70f), 140f, x(66f), 168f)
            c.drawPath(path2, s(Color.parseColor("#F4F2FC"), 1.2f, 230))
            line.alpha = 255
        }
    }

    private fun drawPin(c: Canvas, t: Float) {
        // заколка-снежинка — фишка Юки
        c.save()
        c.rotate(t * 20f, 136f, 71f)
        val p = s(pin, 2.2f)
        c.drawLine(136f, 64f, 136f, 78f, p)
        c.drawLine(130f, 67.5f, 142f, 74.5f, p)
        c.drawLine(130f, 74.5f, 142f, 67.5f, p)
        c.restore()
        c.drawCircle(136f, 71f, 2.2f, f(Color.WHITE))
    }

    private fun drawEffects(c: Canvas, t: Float) {
        when (shown) {
            Emotion.THINKING -> {
                for (k in 0..2) {
                    val a = ((sin(t * 4f - k * 0.9f) + 1f) / 2f * 200f + 55f).toInt()
                    fill.shader = null; fill.color = fxColor; fill.alpha = a
                    c.drawCircle(150f + k * 10f, 50f - k * 6f, 3.2f, fill)
                }
            }
            Emotion.SURPRISED -> {
                text.color = Color.parseColor("#E56A8A"); text.textSize = 28f
                c.drawText("!", 160f, 62f, text)
            }
            Emotion.SLEEPY -> {
                text.color = fxColor
                val k = (t * 0.6f) % 1f
                text.textSize = 14f; text.alpha = ((1f - k) * 255).toInt()
                c.drawText("z", 148f + k * 8f, 64f - k * 20f, text)
                text.textSize = 19f; text.alpha = 255
                c.drawText("Z", 162f, 44f + sin(t * 2f) * 2f, text)
            }
            Emotion.LISTENING -> {
                for (k in 1..3) {
                    val a = ((sin(t * 5f - k) + 1f) / 2f * 180f + 40f).toInt()
                    line.color = Color.parseColor("#9C86E0"); line.strokeWidth = 2f; line.alpha = a
                    rect.set(150f - k * 7f, 116f - k * 9f, 150f + k * 7f, 116f + k * 9f)
                    c.drawArc(rect, -45f, 90f, false, line)
                }
                line.alpha = 255
            }
            Emotion.ANNOYED, Emotion.SAD -> {
                path.reset()
                path.moveTo(148f, 86f)
                path.quadTo(141f, 98f, 148f, 101f)
                path.quadTo(155f, 98f, 148f, 86f)
                c.drawPath(path, f(Color.parseColor("#A9D8F5")))
            }
            Emotion.SHY -> {
                text.color = fxColor; text.textSize = 18f; text.alpha = 200
                c.drawText("…", 158f, 64f, text)
                text.alpha = 255
            }
            Emotion.HAPPY -> {
                val a = ((sin(t * 3f) + 1f) / 2f)
                star(c, 40f, 58f, 5f + a * 2f)
                star(c, 164f, 46f, 7f - a * 2f)
            }
            else -> {}
        }
    }

    private fun star(c: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x, y - r)
        path.quadTo(x, y, x + r, y)
        path.quadTo(x, y, x, y + r)
        path.quadTo(x, y, x - r, y)
        path.quadTo(x, y, x, y - r)
        path.close()
        c.drawPath(path, f(Color.parseColor("#FFD36E")))
    }

    // ---------- Новогодний наряд ----------

    private val festRed = Color.parseColor("#D6283A")
    private val festRedDark = Color.parseColor("#A81B2B")
    private val festRedLight = Color.parseColor("#F0505F")
    private val furShade = Color.parseColor("#E3E8F2")

    private fun drawScarf(c: Canvas, breathe: Float) {
        c.save()
        c.scale(1f, 1f + breathe * 0.008f, 100f, 260f)
        path.reset()
        path.moveTo(80f, 192f); path.quadTo(100f, 206f, 120f, 192f)
        path.lineTo(124f, 208f); path.quadTo(100f, 224f, 76f, 208f); path.close()
        c.drawPath(path, f(festRed))
        path.reset()
        path.moveTo(84f, 200f); path.quadTo(100f, 211f, 116f, 200f)
        c.drawPath(path, s(festRedDark, 1.5f))
        path.reset()
        path.moveTo(104f, 212f); path.lineTo(118f, 210f); path.lineTo(122f, 250f); path.lineTo(106f, 252f); path.close()
        c.drawPath(path, f(festRed))
        c.drawLine(105f, 224f, 119f, 222f, s(Color.WHITE, 3f))
        c.drawLine(106f, 236f, 120f, 234f, s(Color.WHITE, 3f))
        val fr = s(festRed, 1.6f)
        c.drawLine(108f, 252f, 108f, 258f, fr)
        c.drawLine(112f, 252f, 112f, 259f, fr)
        c.drawLine(116f, 251f, 116f, 258f, fr)
        c.drawLine(120f, 251f, 120f, 257f, fr)
        c.restore()
    }

    private fun drawHat(c: Canvas) {
        path.reset()
        path.moveTo(54f, 66f)
        path.quadTo(60f, 20f, 104f, 12f)
        path.quadTo(150f, 6f, 172f, 34f)
        path.quadTo(180f, 48f, 170f, 56f)
        path.quadTo(160f, 40f, 142f, 40f)
        path.lineTo(148f, 66f)
        path.quadTo(100f, 30f, 54f, 66f)
        path.close()
        c.drawPath(path, f(festRed))
        c.drawPath(path, s(festRedDark, 1.4f))
        path.reset()
        path.moveTo(96f, 22f); path.quadTo(128f, 16f, 150f, 28f)
        c.drawPath(path, s(festRedLight, 3f))
        // меховая опушка
        path.reset()
        path.moveTo(50f, 72f); path.quadTo(100f, 26f, 150f, 72f)
        c.drawPath(path, s(Color.WHITE, 15f))
        for (k in 0..10) {
            val tt = k / 10f
            val x = (1 - tt) * (1 - tt) * 50f + 2 * (1 - tt) * tt * 100f + tt * tt * 150f
            val y = (1 - tt) * (1 - tt) * 72f + 2 * (1 - tt) * tt * 26f + tt * tt * 72f
            c.drawCircle(x, y + 1.5f, 1.1f, f(furShade))
        }
        // помпон
        c.drawCircle(171f, 57f, 9f, f(Color.WHITE))
        c.drawCircle(171f, 57f, 9f, s(furShade, 1.2f))
    }

    private fun drawSnow(c: Canvas, t: Float) {
        for (i in 0 until 9) {
            val seed = i * 37.3f
            val y = ((t * (10f + i % 3 * 4f) + seed * 1.7f) % 290f) - 20f
            val x = (seed * 5.3f % 200f) + sin(t * 0.8f + i) * 6f
            fill.shader = null
            fill.color = Color.WHITE
            fill.alpha = 170 + (i % 3) * 25
            c.drawCircle(x, y, 1.4f + (i % 3) * 0.6f, fill)
        }
    }
}

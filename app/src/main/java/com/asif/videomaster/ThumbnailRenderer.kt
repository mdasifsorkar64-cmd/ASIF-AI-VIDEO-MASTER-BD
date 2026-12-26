package com.asif.videomaster

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Color
import java.io.File
import java.io.FileOutputStream

/** Creates a separate 16:9 JPEG thumbnail; the video frames remain text-free apart from the channel logo. */
object ThumbnailRenderer {
    private const val W = 1280
    private const val H = 720

    fun render(plan: String, profile: Bitmap?, output: File) {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), intArrayOf(0xFF101A35.toInt(), 0xFF5C2D75.toInt(), 0xFFFFA64D.toInt()), null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44FFFFFF }
        canvas.drawCircle(1040f, 160f, 230f, glow)
        val hill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2D9B75.toInt() }
        canvas.drawOval(-100f, 490f, 850f, 900f, hill)
        hill.color = 0xFF1C745C.toInt()
        canvas.drawOval(500f, 540f, 1400f, 900f, hill)

        // Bright cartoon characters as a visual cue for the episode.
        drawCharacter(canvas, 875f, 390f, 0xFFFFC857.toInt(), 1f)
        drawCharacter(canvas, 1080f, 410f, 0xFF80D8FF.toInt(), 0.82f)

        val topic = plan.lineSequence().firstOrNull { it.startsWith("গল্পের বিষয়:") }
            ?.substringAfter(":")?.trim().orEmpty().ifBlank { "মজার বাংলা কার্টুন" }
        val title = if (topic.length > 42) topic.take(40) + "…" else topic
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA000000.toInt(); textSize = 58f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 58f; typeface = Typeface.create("sans-serif", Typeface.BOLD); setShadowLayer(8f, 3f, 4f, Color.BLACK) }
        canvas.drawRoundRect(RectF(48f, 100f, 760f, 410f), 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x77202A44 })
        drawWrapped(canvas, title, 88f, 210f, text, 620f, 76f)
        val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC857.toInt() }
        canvas.drawRoundRect(88f, 310f, 430f, 375f, 24f, 24f, pill)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF18213A.toInt(); textSize = 30f; typeface = Typeface.DEFAULT_BOLD }
        canvas.drawText("বাংলা কার্টুন", 120f, 354f, sub)

        val brand = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 34f; typeface = Typeface.DEFAULT_BOLD; setShadowLayer(5f, 2f, 2f, Color.BLACK) }
        canvas.drawText("ASIF AI VIDEO MASTER BD", 52f, 650f, brand)
        if (profile != null && !profile.isRecycled) {
            val cx = 1175f
            val cy = 105f
            val save = canvas.save()
            val path = android.graphics.Path().apply { addCircle(cx, cy, 54f, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            canvas.drawBitmap(profile, null, RectF(cx - 54f, cy - 54f, cx + 54f, cy + 54f), Paint(Paint.ANTI_ALIAS_FLAG))
            canvas.restoreToCount(save)
            canvas.drawCircle(cx, cy, 56f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 7f })
        }
        FileOutputStream(output).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
    }

    private fun drawCharacter(canvas: Canvas, x: Float, y: Float, shirt: Int, scale: Float) {
        val save = canvas.save()
        canvas.scale(scale, scale, x, y)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFFFD7B5.toInt()
        canvas.drawCircle(x, y, 75f, p)
        p.color = 0xFF30251F.toInt()
        canvas.drawArc(x - 76f, y - 78f, x + 76f, y + 38f, 180f, 180f, true, p)
        p.color = Color.BLACK
        canvas.drawCircle(x - 25f, y - 8f, 9f, p)
        canvas.drawCircle(x + 25f, y - 8f, 9f, p)
        p.color = 0xFF8D3434.toInt()
        canvas.drawOval(x - 14f, y + 22f, x + 14f, y + 48f, p)
        p.color = shirt
        canvas.drawRoundRect(x - 68f, y + 75f, x + 68f, y + 245f, 28f, 28f, p)
        p.color = 0xFFFFD7B5.toInt()
        p.strokeWidth = 20f
        p.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x - 50f, y + 110f, x - 120f, y + 30f, p)
        canvas.drawLine(x + 50f, y + 110f, x + 110f, y + 180f, p)
        p.color = 0xFF26364A.toInt()
        canvas.drawRoundRect(x - 45f, y + 230f, x - 8f, y + 330f, 12f, 12f, p)
        canvas.drawRoundRect(x + 8f, y + 230f, x + 45f, y + 330f, 12f, 12f, p)
        canvas.restoreToCount(save)
    }

    private fun drawWrapped(canvas: Canvas, value: String, x: Float, y: Float, paint: Paint, maxWidth: Float, lineHeight: Float) {
        val words = value.split(" ")
        var line = ""
        var row = 0
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line, x, y + row * lineHeight, paint)
                row++
                line = word
                if (row >= 2) break
            } else line = candidate
        }
        if (row < 2 && line.isNotEmpty()) canvas.drawText(line, x, y + row * lineHeight, paint)
    }
}

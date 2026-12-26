package com.asif.videomaster

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import java.io.File
import java.nio.ByteBuffer

/**
 * Free, fully on-device storyboard-to-video renderer.
 * It creates a simple animated title/storyboard video; it is not generative AI.
 */
object LocalVideoRenderer {
    private const val WIDTH = 720
    private const val HEIGHT = 1280
    private const val FPS = 24
    private const val SCENE_SECONDS = 4
    private const val MIME = "video/avc"

    fun render(plan: String, output: File, progress: (Int) -> Unit) {
        val codec = MediaCodec.createEncoderByType(MIME)
        var muxer: MediaMuxer? = null
        var inputSurface: Surface? = null
        var muxerStarted = false
        var trackIndex = -1
        try {
            val format = MediaFormat.createVideoFormat(MIME, WIDTH, HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(0)

            val fallbackScenes = listOf(
                "গল্পের শুরু" to "আজকের গল্পে আছে নতুন এক মজার ঘটনা!",
                "চরিত্র পরিচয়" to "দুই বন্ধু হাজির হয়েছে এক নতুন অভিযানে।",
                "মূল ঘটনা" to "হঠাৎ করেই ঘটল অপ্রত্যাশিত কাণ্ড!",
                "মজার মোড়" to "সবাই অবাক—এমনটা কেউ ভাবেনি!",
                "শেষ কথা" to "ভালো লাগলে লাইক ও সাবস্ক্রাইব করো!"
            )
            val planLines = plan.lineSequence().map { it.trim() }.toList()
            val parsedScenes = planLines.indices.filter { planLines[it].startsWith("দৃশ্য") }.mapNotNull { i ->
                val heading = planLines[i].substringAfter("—", planLines[i]).trim()
                val narration = planLines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("দৃশ্য") && !it.startsWith("মান যাচাই") }
                if (narration == null) null else heading to narration
            }
            val scenes = if (parsedScenes.size >= 5) parsedScenes.take(5) else fallbackScenes
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            val totalFrames = scenes.size * SCENE_SECONDS * FPS
            val storyTitle = plan.lineSequence().firstOrNull { it.startsWith("গল্পের বিষয়:") }
                ?.substringAfter(":")?.trim().orEmpty().ifBlank { "একটি মজার বাংলা কার্টুন গল্প" }
            var frame = 0
            scenes.forEachIndexed { sceneIndex, scene ->
                repeat(SCENE_SECONDS * FPS) { localFrame ->
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawScene(canvas, sceneIndex, scene.first, scene.second, storyTitle, paint, localFrame)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    frame++
                    progress((frame * 85 / totalFrames).coerceIn(1, 85))
                    drain(codec, muxer, false) { index -> if (!muxerStarted) { trackIndex = index; muxer!!.start(); muxerStarted = true } }
                    Thread.sleep(1000L / FPS)
                }
            }
            codec.signalEndOfInputStream()
            drain(codec, muxer, true) { index -> if (!muxerStarted) { trackIndex = index; muxer!!.start(); muxerStarted = true } }
            progress(100)
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            inputSurface?.release()
            try { muxer?.stop() } catch (_: Exception) {}
            muxer?.release()
        }
    }

    private fun drawScene(canvas: Canvas, index: Int, heading: String, line: String, storyTitle: String, paint: Paint, frame: Int) {
        val colors = arrayOf(
            intArrayOf(0xFF102A43.toInt(), 0xFF243B55.toInt()),
            intArrayOf(0xFF42275A.toInt(), 0xFF734B6D.toInt()),
            intArrayOf(0xFF134E5E.toInt(), 0xFF71B280.toInt()),
            intArrayOf(0xFF614385.toInt(), 0xFF516395.toInt()),
            intArrayOf(0xFF232526.toInt(), 0xFF414345.toInt())
        )
        val c = colors[index]
        canvas.drawColor(c[0])
        val paintBg = Paint(Paint.ANTI_ALIAS_FLAG)
        paintBg.shader = android.graphics.LinearGradient(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), c[0], c[1], android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paintBg)

        paint.textSize = 30f
        paint.color = 0xFFFFD166.toInt()
        canvas.drawText("ASIF AI VIDEO MASTER BD", WIDTH / 2f, 105f, paint)
        paint.color = AndroidColor.WHITE
        paint.textSize = 42f
        canvas.drawText("দৃশ্য ${index + 1} / ৫", WIDTH / 2f, 205f, paint)
        paint.textSize = 27f
        drawWrapped(canvas, storyTitle, WIDTH / 2f, 285f, paint, 620f, 38f)

        // Friendly original cartoon-style stick characters.
        val bob = (kotlin.math.sin(frame * 0.18) * 18).toFloat()
        drawCharacter(canvas, WIDTH * 0.34f, 500f + bob, 0xFFFFC857.toInt(), frame, index % 2 == 0)
        drawCharacter(canvas, WIDTH * 0.67f, 500f - bob, 0xFF80D8FF.toInt(), frame + 12, index % 2 != 0)

        // Animated speech-caption panel, kept inside the Shorts safe area.
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99081020.toInt() }
        canvas.drawRoundRect(48f, 900f, WIDTH - 48f, 1080f, 28f, 28f, panel)
        paint.color = 0xFFFFD166.toInt()
        paint.textSize = 24f
        canvas.drawText("গল্পের সংলাপ", WIDTH / 2f, 940f, paint)
        paint.color = AndroidColor.WHITE
        paint.textSize = 30f
        drawWrapped(canvas, line, WIDTH / 2f, 990f, paint, 570f, 38f)

        paint.color = AndroidColor.WHITE
        paint.textSize = 48f
        canvas.drawText(heading, WIDTH / 2f, 760f, paint)
        paint.textSize = 32f
        drawWrapped(canvas, line, 620f, 850f, paint, 590f, 44f)
        paint.textSize = 23f
        paint.color = 0xFFE4EAF5.toInt()
        canvas.drawText("একটি বাংলা কার্টুন গল্প", WIDTH / 2f, 1135f, paint)
        canvas.drawText("YouTube Shorts · 9:16", WIDTH / 2f, 1190f, paint)
    }

    private fun drawCharacter(canvas: Canvas, x: Float, y: Float, shirt: Int, frame: Int, wave: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val blink = frame % 83 in 0..4
        // Head and hair
        p.color = 0xFFFFD7B5.toInt()
        canvas.drawCircle(x, y, 66f, p)
        p.color = 0xFF30251F.toInt()
        canvas.drawArc(x - 67f, y - 68f, x + 67f, y + 28f, 180f, 180f, true, p)
        // Eyes blink periodically
        p.color = AndroidColor.BLACK
        if (blink) {
            p.strokeWidth = 5f
            p.style = Paint.Style.STROKE
            canvas.drawLine(x - 31f, y - 10f, x - 14f, y - 10f, p)
            canvas.drawLine(x + 14f, y - 10f, x + 31f, y - 10f, p)
            p.style = Paint.Style.FILL
        } else {
            canvas.drawCircle(x - 22f, y - 10f, 7f, p)
            canvas.drawCircle(x + 22f, y - 10f, 7f, p)
        }
        // Talking mouth changes shape on alternate frames
        p.color = 0xFF8D3434.toInt()
        if (frame % 12 < 6) canvas.drawOval(x - 10f, y + 17f, x + 10f, y + 37f, p)
        else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            canvas.drawArc(x - 22f, y + 8f, x + 22f, y + 42f, 10f, 160f, false, p)
            p.style = Paint.Style.FILL
        }
        // Shirt and neck
        p.color = 0xFFFFD7B5.toInt()
        canvas.drawRect(x - 15f, y + 55f, x + 15f, y + 95f, p)
        p.color = shirt
        canvas.drawRoundRect(x - 62f, y + 78f, x + 62f, y + 225f, 28f, 28f, p)
        // Arms, one waves during selected scenes
        p.color = 0xFFFFD7B5.toInt()
        p.strokeWidth = 18f
        p.strokeCap = Paint.Cap.ROUND
        if (wave) {
            val swing = kotlin.math.sin(frame * 0.22).toFloat() * 18f
            canvas.drawLine(x - 48f, y + 105f, x - 100f, y + 48f + swing, p)
            canvas.drawLine(x + 48f, y + 105f, x + 100f, y + 180f, p)
        } else {
            canvas.drawLine(x - 48f, y + 105f, x - 92f, y + 178f, p)
            canvas.drawLine(x + 48f, y + 105f, x + 92f, y + 178f, p)
        }
        // Legs and shoes
        p.color = 0xFF26364A.toInt()
        canvas.drawRoundRect(x - 43f, y + 210f, x - 8f, y + 285f, 12f, 12f, p)
        canvas.drawRoundRect(x + 8f, y + 210f, x + 43f, y + 285f, 12f, 12f, p)
        p.color = 0xFF202020.toInt()
        canvas.drawRoundRect(x - 55f, y + 270f, x - 3f, y + 292f, 10f, 10f, p)
        canvas.drawRoundRect(x + 3f, y + 270f, x + 55f, y + 292f, 10f, 10f, p)
    }

    private fun drawWrapped(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint, maxWidth: Float, lineHeight: Float) {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                lines.add(current)
                current = word
            } else current = candidate
        }
        if (current.isNotEmpty()) lines.add(current)
        lines.take(4).forEachIndexed { i, value -> canvas.drawText(value, x, y + i * lineHeight, paint) }
    }

    private fun drain(codec: MediaCodec, muxer: MediaMuxer, end: Boolean, onFormat: (Int) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var finished = false
        while (!finished) {
            val outputIndex = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!end) return
                    Thread.sleep(5)
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormat(muxer.addTrack(codec.outputFormat))
                outputIndex >= 0 -> {
                    val buffer: ByteBuffer? = codec.getOutputBuffer(outputIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(0, buffer, info)
                    }
                    finished = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(outputIndex, false)
                }
            }
        }
    }
}

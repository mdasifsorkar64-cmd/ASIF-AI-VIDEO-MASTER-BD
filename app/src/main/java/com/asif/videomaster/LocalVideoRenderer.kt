package com.asif.videomaster

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import android.graphics.Canvas
import android.graphics.Bitmap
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
    private var WIDTH = 720
    private var HEIGHT = 1280
    private const val FPS = 24
    private const val MIME = "video/avc"

    fun render(plan: String, output: File, logoBitmap: Bitmap?, captionsEnabled: Boolean, captionStyle: String, aspectRatio: String = "9:16", sceneDurationsMs: List<Long> = emptyList(), ctaDurationMs: Long = 0L, sceneAmplitudes: List<List<Float>> = emptyList(), progress: (Int) -> Unit) {
        WIDTH = if (aspectRatio == "16:9") 1280 else 720
        HEIGHT = if (aspectRatio == "16:9") 720 else 1280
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
                val nextScene = (i + 1 until planLines.size).firstOrNull { planLines[it].startsWith("দৃশ্য") } ?: planLines.size
                val dialogue = (i + 1 until nextScene).map { planLines[it] }
                    .firstOrNull { it.isNotBlank() && !it.startsWith("মান যাচাই") && !it.startsWith("ভিডিওর ভয়েস") && !it.startsWith("✓") }
                if (dialogue == null) null else heading to dialogue
            }
            val scenes = if (parsedScenes.isNotEmpty()) parsedScenes else fallbackScenes
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            val sceneFrames = scenes.mapIndexed { sceneIndex, scene ->
                val actualMs = sceneDurationsMs.getOrNull(sceneIndex) ?: 0L
                if (actualMs > 0L) kotlin.math.ceil(actualMs * FPS / 1000.0).toInt().coerceAtLeast(FPS)
                else (kotlin.math.ceil(scene.second.substringAfter(":", scene.second).trim().length / 5.0f).toInt().coerceAtLeast(4) * FPS)
            }
            val ctaText = "ভিডিওটি ভালো লাগলে ASIF AI VIDEO MASTER BD চ্যানেলটি সাবস্ক্রাইব করুন। নতুন মজার কার্টুন পেতে সঙ্গে থাকুন।"
            val ctaFrames = if (ctaDurationMs > 0L) kotlin.math.ceil(ctaDurationMs * FPS / 1000.0).toInt().coerceAtLeast(FPS)
                else (kotlin.math.ceil(ctaText.length / 10f).toInt().coerceAtLeast(5) * FPS)
            val totalFrames = sceneFrames.sum() + ctaFrames
            val storyTitle = plan.lineSequence().firstOrNull { it.startsWith("গল্পের বিষয়:") }
                ?.substringAfter(":")?.trim().orEmpty().ifBlank { "একটি মজার বাংলা কার্টুন গল্প" }
            var frame = 0
            scenes.forEachIndexed { sceneIndex, scene ->
                repeat(sceneFrames[sceneIndex]) { localFrame ->
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawScene(canvas, sceneIndex, scene.first, scene.second, storyTitle, paint, localFrame, sceneFrames[sceneIndex], sceneAmplitudes.getOrNull(sceneIndex)?.getOrNull(localFrame) ?: 0.0f, logoBitmap, captionsEnabled, captionStyle)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    frame++
                    progress((frame * 85 / totalFrames).coerceIn(1, 85))
                    drain(codec, muxer, false) { index -> if (!muxerStarted) { trackIndex = index; muxer!!.start(); muxerStarted = true } }
                    Thread.sleep(1000L / FPS)
                }
            }
            repeat(ctaFrames) { localFrame ->
                val canvas = inputSurface.lockCanvas(null)
                try {
                    drawEndCard(canvas, logoBitmap, localFrame)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                frame++
                progress((frame * 85 / totalFrames).coerceIn(1, 85))
                drain(codec, muxer, false) { index -> if (!muxerStarted) { trackIndex = index; muxer!!.start(); muxerStarted = true } }
                Thread.sleep(1000L / FPS)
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

    private fun drawEndCard(canvas: Canvas, logoBitmap: Bitmap?, frame: Int) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101A35.toInt() }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bg)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF263F68.toInt() }
        canvas.drawCircle(WIDTH / 2f, HEIGHT * 0.34f, minOf(WIDTH, HEIGHT) * 0.27f, glow)
        val radius = minOf(WIDTH, HEIGHT) * 0.13f
        val cx = WIDTH / 2f
        val cy = HEIGHT * 0.34f
        if (logoBitmap != null && !logoBitmap.isRecycled) {
            val dst = android.graphics.RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            val save = canvas.save()
            val path = android.graphics.Path().apply { addCircle(cx, cy, radius, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            canvas.drawBitmap(logoBitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restoreToCount(save)
        } else {
            canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC857.toInt() })
            val initials = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101A35.toInt(); textSize = radius * 0.65f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
            canvas.drawText("AS", cx, cy + radius * 0.22f, initials)
        }
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = 6f })
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; textSize = if (WIDTH > HEIGHT) 44f else 36f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        val subtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC857.toInt(); textSize = if (WIDTH > HEIGHT) 38f else 32f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        canvas.drawText("ASIF AI VIDEO MASTER BD", cx, HEIGHT * 0.62f, title)
        val pulse = 1f + kotlin.math.sin(frame * 0.12f) * 0.025f
        canvas.save()
        canvas.scale(pulse, pulse, cx, HEIGHT * 0.73f)
        canvas.drawRoundRect(cx - WIDTH * 0.28f, HEIGHT * 0.67f, cx + WIDTH * 0.28f, HEIGHT * 0.79f, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC857.toInt() })
        canvas.drawText("সাবস্ক্রাইব করুন", cx, HEIGHT * 0.75f, subtitle.apply { color = 0xFF101A35.toInt() })
        canvas.restore()
    }

    // Story environments with full-body characters and optional dialogue captions.
    private fun drawScene(canvas: Canvas, index: Int, heading: String, line: String, storyTitle: String, paint: Paint, frame: Int, sceneFrameCount: Int, voiceLevel: Float, logoBitmap: Bitmap?, captionsEnabled: Boolean, captionStyle: String) {
        canvas.save()
        val bg = Paint().apply { color = AndroidColor.BLACK }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bg)
        if (WIDTH > HEIGHT) {
            drawLandscapeScene(canvas, index, heading, line, frame, sceneFrameCount, voiceLevel, logoBitmap, captionsEnabled, captionStyle)
            canvas.restore()
            return
        }
        val fitScale = minOf(WIDTH / 720f, HEIGHT / 1280f)
        canvas.scale(fitScale, fitScale)
        canvas.translate((WIDTH / fitScale - 720f) / 2f, (HEIGHT / fitScale - 1280f) / 2f)
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = when(index % 5) {
            0 -> 0xFF8CCFF0.toInt(); 1 -> 0xFFFFC58E.toInt(); 2 -> 0xFF9CC8F0.toInt()
            3 -> 0xFF8DC9E8.toInt(); else -> 0xFFFFB9A8.toInt()
        } }
        canvas.drawRect(0f, 0f, 720f, 1280f, sky)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE18A.toInt() }
        canvas.drawCircle(590f, 145f, 58f, sun)
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF8FDFF.toInt() }
        val cx = ((frame * 0.55f) % 900f) - 100f
        canvas.drawCircle(cx, 245f, 35f, cloud); canvas.drawCircle(cx + 42f, 225f, 44f, cloud)
        canvas.drawCircle(cx + 82f, 248f, 32f, cloud)
        val distant = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF79B98A.toInt() }
        canvas.drawOval(-180f, 570f, 470f, 1030f, distant)
        canvas.drawOval(280f, 555f, 900f, 1040f, distant)
        val sceneText = (heading + " " + line).lowercase()
        when {
            listOf("বাজার", "দোকান", "কেনাকাটা", "market").any { sceneText.contains(it) } -> drawMarket(canvas, frame)
            listOf("স্কুল", "শিক্ষক", "ক্লাস", "ছাত্র").any { sceneText.contains(it) } -> drawSchool(canvas)
            listOf("মাঠ", "কৃষি", "ধান", "ফসল", "গ্রাম").any { sceneText.contains(it) } -> drawField(canvas, frame)
            listOf("রাস্তা", "গাড়ি", "বাস", "ভ্রমণ").any { sceneText.contains(it) } -> drawRoad(canvas)
            listOf("অফিস", "কম্পিউটার", "চাকরি", "মিটিং").any { sceneText.contains(it) } -> drawOffice(canvas, frame)
            else -> drawVillage(canvas, frame)
        }
        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF559B61.toInt() }
        canvas.drawRect(0f, 930f, 720f, 1280f, ground)
        val path = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB6A17B.toInt() }
        canvas.drawOval(-120f, 1010f, 850f, 1370f, path)
        val bob = (kotlin.math.sin(frame * 0.13) * 5f).toFloat()
        val step = (kotlin.math.sin(frame * 0.16) * 18f).toFloat()
        // Each storyboard scene names its speaker. Only that character animates speech and gestures.
        val speaker = when {
            line.startsWith("রহিম:") -> 0
            line.startsWith("করিম:") -> 1
            else -> index % 2
        }
        val words = line.substringAfter(":", line).trim()
        val isSpeaking = frame < sceneFrameCount
        drawCharacter(canvas, 245f + step, 475f + bob, 0xFFFFC857.toInt(), frame, speaker == 0 && isSpeaking && voiceLevel > 0.045f, speaker == 0 && isSpeaking)
        drawCharacter(canvas, 490f - step, 475f - bob, 0xFF55BDEB.toInt(), frame + 17, speaker == 1 && isSpeaking && voiceLevel > 0.045f, speaker == 1 && isSpeaking)
        drawChannelLogo(canvas, logoBitmap)
        if (captionsEnabled) drawDialogueCaption(canvas, line, captionStyle)
        canvas.restore()
    }

    private fun drawDialogueCaption(canvas: Canvas, rawLine: String, style: String) {
        val dialogue = rawLine.substringAfter(":", rawLine).trim()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (style == "হলুদ বক্স") 0xFF241A0A.toInt() else AndroidColor.WHITE
            textSize = 31f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setShadowLayer(2f, 1f, 2f, AndroidColor.BLACK)
        }
        val maxWidth = 630f
        val words = dialogue.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (textPaint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                lines.add(current)
                current = word
            } else current = candidate
        }
        if (current.isNotEmpty()) lines.add(current)
        val shown = lines.take(3)
        val lineHeight = 42f
        val boxHeight = shown.size * lineHeight + 34f
        val top = 1195f - boxHeight
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when(style) {
                "হলুদ বক্স" -> 0xFFFFD45C.toInt()
                "সাদা লেখা" -> 0x00000000
                else -> 0xCC090909.toInt()
            }
        }
        if (style != "সাদা লেখা") canvas.drawRoundRect(34f, top, 686f, 1195f, 22f, 22f, boxPaint)
        shown.forEachIndexed { i, value -> canvas.drawText(value, 360f, top + 43f + i * lineHeight, textPaint) }
    }

    private fun drawLandscapeScene(canvas: Canvas, index: Int, heading: String, line: String, frame: Int, sceneFrameCount: Int, voiceLevel: Float, logoBitmap: Bitmap?, captionsEnabled: Boolean, captionStyle: String) {
        val sceneText = (heading + " " + line).lowercase()
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (index % 2 == 0) 0xFF8CCFF0.toInt() else 0xFFFFC58E.toInt() }
        canvas.drawRect(0f, 0f, 1280f, 720f, sky)
        canvas.drawCircle(1110f, 105f, 54f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE18A.toInt() })
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF8FDFF.toInt() }
        val cloudX = ((frame * 0.8f) % 1500f) - 120f
        canvas.drawCircle(cloudX, 155f, 32f, cloud); canvas.drawCircle(cloudX + 40f, 135f, 40f, cloud); canvas.drawCircle(cloudX + 80f, 155f, 30f, cloud)
        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF559B61.toInt() }
        canvas.drawRect(0f, 470f, 1280f, 720f, ground)
        when {
            listOf("অফিস", "কম্পিউটার", "চাকরি", "মিটিং").any { sceneText.contains(it) } -> {
                canvas.drawRect(90f, 155f, 1190f, 500f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8EAF0.toInt() })
                canvas.drawRect(90f, 155f, 1190f, 205f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF455A78.toInt() })
                for (x in 150..1050 step 300) {
                    canvas.drawRect(x.toFloat(), 245f, x + 210f, 390f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF83C8E8.toInt() })
                    canvas.drawRect(x.toFloat(), 395f, x + 210f, 410f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9A7656.toInt() })
                }
            }
            listOf("বাজার", "দোকান", "কেনাকাটা").any { sceneText.contains(it) } -> {
                canvas.drawRect(90f, 220f, 1190f, 500f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE0A6.toInt() })
                canvas.drawRect(70f, 205f, 1210f, 270f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDA6655.toInt() })
                for (x in 100..1150 step 150) canvas.drawRect(x.toFloat(), 205f, x + 65f, 270f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF1D0.toInt() })
                canvas.drawRect(110f, 430f, 1170f, 495f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A5A3D.toInt() })
            }
            listOf("স্কুল", "শিক্ষক", "ক্লাস", "ছাত্র").any { sceneText.contains(it) } -> {
                canvas.drawRect(180f, 170f, 1100f, 500f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE7A8.toInt() })
                canvas.drawRect(150f, 145f, 1130f, 210f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB84D45.toInt() })
                for (x in listOf(260f, 470f, 680f, 890f)) canvas.drawRect(x, 260f, x + 115f, 380f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF70B9D8.toInt() })
            }
            else -> {
                canvas.drawOval(-120f, 300f, 600f, 650f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF79B98A.toInt() })
                canvas.drawOval(520f, 290f, 1400f, 660f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF68A97C.toInt() })
                drawTree(canvas, 150f, 515f, frame)
                drawTree(canvas, 1130f, 520f, frame + 20)
                canvas.drawRect(520f, 270f, 770f, 490f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD99B.toInt() })
                val roof = android.graphics.Path().apply { moveTo(490f, 280f); lineTo(645f, 165f); lineTo(800f, 280f); close() }
                canvas.drawPath(roof, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9A5140.toInt() })
            }
        }
        val bob = kotlin.math.sin(frame * 0.13f) * 4f
        val step = kotlin.math.sin(frame * 0.16f) * 12f
        val speaker = if (line.startsWith("করিম:")) 1 else 0
        val talking = frame < sceneFrameCount
        canvas.save()
        canvas.scale(0.78f, 0.78f, 420f + step, 160f + bob)
        drawCharacter(canvas, 420f + step, 160f + bob, 0xFFFFC857.toInt(), frame, speaker == 0 && talking && voiceLevel > 0.045f, speaker == 0 && talking)
        canvas.restore()
        canvas.save()
        canvas.scale(0.78f, 0.78f, 850f - step, 160f - bob)
        drawCharacter(canvas, 850f - step, 160f - bob, 0xFF55BDEB.toInt(), frame + 17, speaker == 1 && talking && voiceLevel > 0.045f, speaker == 1 && talking)
        canvas.restore()
        drawChannelLogo(canvas, logoBitmap)
        if (captionsEnabled) {
            val text = line.substringAfter(":", line).trim()
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (captionStyle == "হলুদ বক্স") 0xFF241A0A.toInt() else AndroidColor.WHITE; textSize = 30f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; setShadowLayer(2f, 1f, 2f, AndroidColor.BLACK) }
            val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = when(captionStyle) { "হলুদ বক্স" -> 0xFFFFD45C.toInt(); "সাদা লেখা" -> 0x00000000; else -> 0xCC090909.toInt() } }
            if (captionStyle != "সাদা লেখা") canvas.drawRoundRect(90f, 610f, 1190f, 690f, 18f, 18f, box)
            val words = text.split(Regex("\\s+"))
            var current = ""
            var row = 0
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (p.measureText(candidate) > 1040f && current.isNotEmpty()) {
                    canvas.drawText(current, 640f, 645f + row * 34f, p); row++; current = word
                } else current = candidate
                if (row >= 1) break
            }
            if (current.isNotEmpty()) canvas.drawText(current, 640f, 645f + row * 34f, p)
        }
    }

    private fun drawOffice(canvas: Canvas, frame: Int) {
        val wall = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDDE5EF.toInt() }
        canvas.drawRect(35f, 430f, 685f, 790f, wall)
        val window = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF75BDE0.toInt() }
        canvas.drawRect(75f, 490f, 285f, 680f, window)
        val desk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF805A43.toInt() }
        canvas.drawRect(340f, 690f, 670f, 745f, desk)
        canvas.drawRect(390f, 600f, 540f, 690f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF354B66.toInt() })
        canvas.drawRect(402f, 612f, 528f, 675f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8CCFF0.toInt() })
        drawTree(canvas, 610f, 900f, frame)
    }

    private fun drawVillage(canvas: Canvas, frame: Int) {
        val wall = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD99B.toInt() }
        val roof = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9A5140.toInt() }
        canvas.drawRect(35f, 500f, 265f, 770f, wall)
        canvas.drawRect(35f, 500f, 265f, 535f, roof)
        val roofPath = android.graphics.Path().apply { moveTo(15f,510f); lineTo(150f,405f); lineTo(285f,510f); close() }
        canvas.drawPath(roofPath, roof)
        val door = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF75452F.toInt() }
        canvas.drawRect(125f, 630f, 185f, 770f, door)
        drawTree(canvas, 600f, 720f, frame)
    }

    private fun drawMarket(canvas: Canvas, frame: Int) {
        val shop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE0A6.toInt() }
        canvas.drawRect(30f, 475f, 690f, 790f, shop)
        val awning = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDA6655.toInt() }
        canvas.drawRect(25f, 475f, 695f, 545f, awning)
        val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF1D0.toInt() }
        for(x in 45..675 step 90) canvas.drawRect(x.toFloat(),475f,x+38f,545f,stripe)
        val counter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A5A3D.toInt() }
        canvas.drawRect(35f, 735f, 685f, 805f, counter)
        drawTree(canvas, 620f, 920f, frame)
    }

    private fun drawSchool(canvas: Canvas) {
        val wall = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE7A8.toInt() }
        canvas.drawRect(55f, 440f, 665f, 790f, wall)
        val roof = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB84D45.toInt() }
        canvas.drawRect(35f, 420f, 685f, 480f, roof)
        val window = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF70B9D8.toInt() }
        for(x in listOf(110f, 270f, 430f, 550f)) canvas.drawRect(x,530f,x+75f,640f,window)
        val door = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF80543B.toInt() }
        canvas.drawRect(315f, 635f, 405f, 790f, door)
    }

    private fun drawField(canvas: Canvas, frame: Int) {
        val hill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4E9C64.toInt() }
        canvas.drawOval(-100f, 700f, 450f, 1120f, hill)
        canvas.drawOval(350f, 680f, 850f, 1120f, hill)
        for(x in 35..690 step 75) {
            val sway = kotlin.math.sin(frame * 0.04 + x).toFloat() * 8f
            val stem = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF347C4B.toInt(); strokeWidth = 5f }
            canvas.drawLine(x.toFloat(), 930f, x + sway, 850f, stem)
            val flower = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE17A.toInt() }
            canvas.drawCircle(x + sway, 842f, 9f, flower)
        }
    }

    private fun drawRoad(canvas: Canvas) {
        val road = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF777D83.toInt() }
        canvas.drawRect(0f, 800f, WIDTH.toFloat(), 1080f, road)
        val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; strokeWidth = 8f }
        for(x in 20..700 step 150) canvas.drawLine(x.toFloat(), 940f, x+75f, 940f, mark)
        drawTree(canvas, 90f, 780f, 0)
        drawTree(canvas, 630f, 780f, 20)
    }

    private fun drawTree(canvas: Canvas, x: Float, y: Float, frame: Int) {
        val trunk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF795238.toInt() }
        canvas.drawRoundRect(x-13f,y-130f,x+13f,y+5f,8f,8f,trunk)
        val leaves = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF347D50.toInt() }
        val sway = kotlin.math.sin(frame * 0.035).toFloat() * 5f
        canvas.drawCircle(x+sway,y-165f,62f,leaves)
        canvas.drawCircle(x-35f+sway,y-132f,42f,leaves)
        canvas.drawCircle(x+38f+sway,y-132f,43f,leaves)
    }

    private fun drawCharacter(canvas: Canvas, x: Float, y: Float, shirt: Int, frame: Int, speaking: Boolean, gesturing: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val blink = frame % 91 in 0..4
        val skin = 0xFFFFD7B5.toInt()
        // Soft shadow and complete body silhouette.
        p.color = 0x55334444
        canvas.drawOval(x-83f,y+355f,x+83f,y+378f,p)
        p.color = skin
        canvas.drawCircle(x,y,57f,p)
        p.color = 0xFF30251F.toInt()
        canvas.drawArc(x-58f,y-59f,x+58f,y+30f,180f,180f,true,p)
        p.color = AndroidColor.BLACK
        if(blink) {
            p.style=Paint.Style.STROKE; p.strokeWidth=5f
            canvas.drawLine(x-25f,y-9f,x-13f,y-9f,p); canvas.drawLine(x+13f,y-9f,x+25f,y-9f,p)
            p.style=Paint.Style.FILL
        } else {
            canvas.drawCircle(x-19f,y-9f,6f,p); canvas.drawCircle(x+19f,y-9f,6f,p)
        }
        p.color=0xFF8D3434.toInt()
        if(speaking) canvas.drawOval(x-12f,y+15f,x+12f,y+39f,p)
        else { p.style=Paint.Style.STROKE; p.strokeWidth=4f; canvas.drawArc(x-19f,y+12f,x+19f,y+39f,8f,164f,false,p); p.style=Paint.Style.FILL }
        // Neck, torso, arms, legs and shoes.
        p.color=skin; canvas.drawRect(x-13f,y+48f,x+13f,y+91f,p)
        p.color=shirt; canvas.drawRoundRect(x-49f,y+78f,x+49f,y+228f,25f,25f,p)
        p.color=skin; p.strokeWidth=17f; p.strokeCap=Paint.Cap.ROUND
        val gesture=(kotlin.math.sin(frame*0.20).toFloat()*28f)
        if(gesturing) {
            canvas.drawLine(x-38f,y+105f,x-83f,y+55f+gesture,p)
            canvas.drawLine(x+38f,y+105f,x+83f,y+55f-gesture,p)
        } else {
            val swing=kotlin.math.sin(frame*0.15).toFloat()*12f
            canvas.drawLine(x-38f,y+105f,x-69f,y+178f+swing,p)
            canvas.drawLine(x+38f,y+105f,x+69f,y+178f-swing,p)
        }
        p.color=0xFF26364A.toInt()
        val legSwing=kotlin.math.sin(frame*0.18).toFloat()*18f
        canvas.drawRoundRect(x-34f,y+215f,x-7f,y+325f+legSwing,12f,12f,p)
        canvas.drawRoundRect(x+7f,y+215f,x+34f,y+325f-legSwing,12f,12f,p)
        p.color=0xFF202020.toInt()
        canvas.drawRoundRect(x-45f,y+310f+legSwing,x-2f,y+335f+legSwing,10f,10f,p)
        canvas.drawRoundRect(x+2f,y+310f-legSwing,x+45f,y+335f-legSwing,10f,10f,p)
    }


    private fun drawChannelLogo(canvas: Canvas, logoBitmap: Bitmap?) {
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA101A35.toInt() }
        canvas.drawRoundRect(24f, 24f, 300f, 104f, 22f, 22f, panel)
        if (logoBitmap != null && !logoBitmap.isRecycled) {
            val dst = android.graphics.RectF(38f, 38f, 90f, 90f)
            val save = canvas.save()
            val clip = android.graphics.Path().apply {
                addCircle(64f, 64f, 26f, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clip)
            canvas.drawBitmap(logoBitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restoreToCount(save)
            canvas.drawCircle(64f, 64f, 27f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 3f
            })
        } else {
            canvas.drawCircle(64f, 64f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC857.toInt() })
            val initial = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF101A35.toInt()
                textSize = 25f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("AS", 64f, 73f, initial)
        }
        val brand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 18f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setShadowLayer(3f, 1f, 1f, AndroidColor.BLACK)
        }
        canvas.drawText("ASIF AI VIDEO MASTER BD", 105f, 70f, brand)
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

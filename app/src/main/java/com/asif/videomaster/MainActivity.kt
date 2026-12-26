package com.asif.videomaster

import android.content.Intent
import android.net.Uri
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.util.concurrent.Executors
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.widget.Toast
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF0B1020)
private val Gold = Color(0xFFFFC857)
private val CardNavy = Color(0xFF171F36)
private val Muted = Color(0xFFADB8D0)

class MainActivity : ComponentActivity() {
    private val exportExecutor = Executors.newSingleThreadExecutor()
    private var banglaTts: TextToSpeech? = null
    private var ttsReady = false
    private var banglaAvailable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        banglaTts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                val result = banglaTts?.setLanguage(Locale("bn", "BD"))
                banglaAvailable = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED && result != null && result >= 0
            }
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Gold, secondary = Color(0xFF80D8FF), background = Navy, surface = CardNavy)) {
            VideoMasterApp(
                onExport = { plan, photoUri, captions, captionStyle, aspectRatio -> exportVideo(plan, photoUri, captions, captionStyle, aspectRatio) },
                onShare = { text ->
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                    startActivity(Intent.createChooser(send, "ভিডিওর পরিকল্পনা শেয়ার করো"))
                },
                onSpeak = { text ->
                    when {
                        !ttsReady -> Toast.makeText(this, "ফোনের Text-to-Speech ইঞ্জিন প্রস্তুত হয়নি।", Toast.LENGTH_LONG).show()
                        !banglaAvailable -> Toast.makeText(this, "ফোনে বাংলা Text-to-Speech ভয়েস/ভাষা ডেটা নেই। Settings থেকে বাংলা ভয়েস ইনস্টল করো।", Toast.LENGTH_LONG).show()
                        else -> banglaTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "asif_video_plan")
                    }
                }
            )
        } }
    }

    private fun exportVideo(plan: String, photoUri: String?, captions: Boolean, captionStyle: String, aspectRatio: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "MP4 Export-এর জন্য Android 10 বা নতুন সংস্করণ প্রয়োজন।", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "কার্টুন ভিডিও তৈরি হচ্ছে—অ্যাপ খোলা রাখো।", Toast.LENGTH_LONG).show()
        exportExecutor.execute {
            val silentVideo = File(cacheDir, "asif_storyboard_silent.mp4")
            val voicedVideo = File(cacheDir, "asif_storyboard_with_voice.mp4")
            val voiceWav = File(cacheDir, "asif_cta_voice.wav")
            try {
                val logoBitmap = photoUri?.let { uriText -> try { contentResolver.openInputStream(Uri.parse(uriText))?.use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null } }
                if (!ttsReady || !banglaAvailable) throw IllegalStateException("ফোনে বাংলা Text-to-Speech ভয়েস ইনস্টল করুন: Settings → Text-to-Speech output → বাংলা।")
                val voiceTiming = synthesizeCharacterVoices(plan, voiceWav)
                LocalVideoRenderer.render(
                    plan, silentVideo, logoBitmap, captions, captionStyle, aspectRatio,
                    sceneDurationsMs = voiceTiming.first.dropLast(1),
                    ctaDurationMs = voiceTiming.first.lastOrNull() ?: 10_000L,
                    sceneAmplitudes = voiceTiming.second.dropLast(1)
                ) { percent ->
                    if (percent == 100) runOnUiThread { Toast.makeText(this, "ভিডিও তৈরি সম্পন্ন—Gallery-তে সেভ হচ্ছে।", Toast.LENGTH_SHORT).show() }
                }
                VoiceVideoMuxer.merge(silentVideo, voiceWav, voicedVideo)
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "ASIF_AI_Cartoon_" + System.currentTimeMillis() + ".mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ASIF AI VIDEO MASTER BD")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: throw IllegalStateException("Gallery-তে ফাইল তৈরি করা যায়নি")
                contentResolver.openOutputStream(uri)?.use { output -> voicedVideo.inputStream().use { input -> input.copyTo(output) } } ?: throw IllegalStateException("ভিডিও সেভ করা যায়নি")
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                contentResolver.update(uri, done, null, null)
                val thumb = File(cacheDir, "asif_thumbnail.jpg")
                ThumbnailRenderer.render(plan, logoBitmap, thumb)
                val thumbValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "ASIF_AI_Thumbnail_" + System.currentTimeMillis() + ".jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ASIF AI VIDEO MASTER BD")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val thumbUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, thumbValues)
                if (thumbUri != null) {
                    contentResolver.openOutputStream(thumbUri)?.use { out -> thumb.inputStream().use { it.copyTo(out) } }
                    val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    contentResolver.update(thumbUri, ready, null, null)
                }
                thumb.delete()
                logoBitmap?.recycle()
                runOnUiThread { Toast.makeText(this, "ভিডিও ও থাম্বনেল সেভ হয়েছে! Movies এবং Pictures → ASIF AI VIDEO MASTER BD", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "ভিডিও তৈরি হয়নি: " + (e.localizedMessage ?: "অজানা সমস্যা"), Toast.LENGTH_LONG).show() }
            } finally {
                silentVideo.delete()
                voicedVideo.delete()
                voiceWav.delete()
            }
        }
    }

    private fun extractVoiceScript(plan: String): String {
        val allLines = plan.lineSequence().map { it.trim() }.toList()
        val sceneLines = allLines.indices.filter { allLines[it].startsWith("দৃশ্য") }.mapNotNull { i ->
            val end = (i + 1 until allLines.size).firstOrNull { allLines[it].startsWith("দৃশ্য") } ?: allLines.size
            (i + 1 until end).map { allLines[it] }.firstOrNull {
                it.isNotBlank() && !it.startsWith("মান যাচাই") && !it.startsWith("ভিডিওর ভয়েস") && !it.startsWith("✓")
            }
        }
        val source = if (sceneLines.isNotEmpty()) sceneLines else {
            val section = plan.substringAfter("ভিডিওর ভয়েস স্ক্রিপ্ট:", "").substringBefore("মান যাচাই:")
            section.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("দৃশ্য") }.toList()
        }
        return source.joinToString(" ") { it.replace(Regex("^(রহিম|করিম):\\s*"), "") }
            .ifBlank { "আজকের গল্পে দুই বন্ধুর মজার ঘটনা।" }
    }

    private fun synthesizeCharacterVoices(plan: String, output: File): Pair<List<Long>, List<List<Float>>> {
        val engine = banglaTts ?: throw IllegalStateException("বাংলা ভয়েস ইঞ্জিন পাওয়া যায়নি")
        val dialogueLines = plan.lineSequence().map { it.trim() }
            .filter { it.startsWith("রহিম:") || it.startsWith("করিম:") }
            .map { line ->
                val rahim = line.startsWith("রহিম:")
                Triple(if (rahim) "রহিম" else "করিম", line.substringAfter(":").trim(), if (rahim) 1.16f else 0.86f)
            }.filter { it.second.isNotBlank() }.toList()
        // No narrator: only explicitly tagged character dialogue is spoken.
        val speech = dialogueLines
        val all = speech + listOf(Triple("চ্যানেল বার্তা",
            "ভিডিওটি ভালো লাগলে ASIF AI VIDEO MASTER BD চ্যানেলটি সাবস্ক্রাইব করুন। নতুন মজার কার্টুন পেতে সঙ্গে থাকুন.", 1.0f))
        val segments = mutableListOf<File>()
        val segmentDurations = mutableListOf<Long>()
        val segmentAmplitudes = mutableListOf<List<Float>>()
        val rawSpeech = File(cacheDir, "asif_speech_only.wav")
        val offlineBanglaVoices = engine.voices?.filter {
            it.locale.language == "bn" && !it.isNetworkConnectionRequired
        } ?: emptyList()
        try {
            all.forEachIndexed { index, item ->
                val segment = File(cacheDir, "asif_voice_segment_$index.wav")
                segments.add(segment)
                // Use genuinely different installed offline Bengali voices when the phone has them.
                // If only one is installed, retain distinct pitch/rate character styling as a fallback.
                if (offlineBanglaVoices.size > 1) {
                    val selected = when (item.first) {
                        "রহিম" -> offlineBanglaVoices[0]
                        "করিম" -> offlineBanglaVoices[1]
                        else -> offlineBanglaVoices[0]
                    }
                    engine.setVoice(selected)
                }
                engine.setPitch(item.third)
                engine.setSpeechRate(if (item.first == "রহিম") 0.96f else if (item.first == "করিম") 1.04f else 1.0f)
                synthesizeSegment(engine, segment, item.second)
                segmentDurations.add(VoiceVideoMuxer.wavDurationMs(segment))
                segmentAmplitudes.add(VoiceVideoMuxer.wavAmplitudeEnvelope(segment))
            }
            VoiceVideoMuxer.concatenateWavs(segments, rawSpeech)
            val effectStarts = segmentDurations.dropLast(1).runningFold(0L) { elapsed, duration -> elapsed + duration }.dropLast(1)
            VoiceVideoMuxer.mixWithGeneratedMusic(rawSpeech, output, effectStarts)
        } finally {
            engine.setPitch(1.0f)
            engine.setSpeechRate(1.0f)
            rawSpeech.delete()
            segments.forEach { it.delete() }
        }
        return segmentDurations to segmentAmplitudes
    }

    private fun synthesizeSegment(engine: TextToSpeech, output: File, text: String) {
        val latch = CountDownLatch(1)
        var error: String? = null
        val utteranceId = "asif_segment_" + System.currentTimeMillis() + "_" + output.name
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { if (id == utteranceId) latch.countDown() }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { if (id == utteranceId) { error = "বাংলা ভয়েস তৈরি করা যায়নি"; latch.countDown() } }
            override fun onError(id: String?, errorCode: Int) { if (id == utteranceId) { error = "বাংলা ভয়েস তৈরি করতে সমস্যা ($errorCode)"; latch.countDown() } }
        })
        val result = engine.synthesizeToFile(text, Bundle(), output, utteranceId)
        if (result != TextToSpeech.SUCCESS) throw IllegalStateException("বাংলা ভয়েস তৈরি শুরু করা যায়নি")
        if (!latch.await(90, TimeUnit.SECONDS)) throw IllegalStateException("বাংলা ভয়েস তৈরির সময় শেষ হয়ে গেছে")
        error?.let { throw IllegalStateException(it) }
        if (!output.exists() || output.length() < 1000) throw IllegalStateException("বাংলা ভয়েস ফাইল তৈরি হয়নি")
    }

    override fun onDestroy() {
        exportExecutor.shutdown()
        banglaTts?.stop()
        banglaTts?.shutdown()
        banglaTts = null
        super.onDestroy()
    }
}

@Composable
private fun VideoMasterApp(onShare: (String) -> Unit, onSpeak: (String) -> Unit, onExport: (String, String?, Boolean, String, String) -> Unit) {
    val context = LocalContext.current
    val projectPrefs = remember { context.getSharedPreferences("asif_video_projects", android.content.Context.MODE_PRIVATE) }
    var prompt by remember { mutableStateOf(projectPrefs.getString("last_prompt", "") ?: "") }
    var style by remember { mutableStateOf("2D কার্টুন") }
    var length by remember { mutableStateOf("গল্প অনুযায়ী · নির্দিষ্ট সময়সীমা নেই") }
    var mood by remember { mutableStateOf("মজার") }
    var language by remember { mutableStateOf("বাংলা") }
    var voice by remember { mutableStateOf("ফোনের বাংলা TTS কণ্ঠ") }
    var tab by remember { mutableStateOf("তৈরি") }
    var result by remember { mutableStateOf(projectPrefs.getString("last_plan", "") ?: "") }
    var captionsEnabled by remember { mutableStateOf(true) }
    var captionStyle by remember { mutableStateOf("কালো ট্রান্সপারেন্ট বক্স") }
    var aspectRatio by remember { mutableStateOf("9:16") }
    var notice by remember { mutableStateOf("তোমার আইডিয়া লিখে শুরু করো।") }
    var profilePhotoUri by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> profilePhotoUri = uri?.toString() }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(result, prompt) {
        projectPrefs.edit().putString("last_plan", result).putString("last_prompt", prompt).apply()
    }

    val sample = "রহিম: করিম, তুমি বাজারে গিয়ে শুধু একটা আলু কিনতে বলেছিলাম!\nকরিম: কিনেছি তো! কিন্তু দোকানদার একটা কিনলে একটা ফ্রি দিয়েছে!\nরহিম: তাহলে তোমার হাতে এতগুলো আলু কেন?\nকরিম: ফ্রি জিনিস ফেলে আসতে মন চায়নি!\nরহিম: বাহ, তুমি তো বাজারের সবচেয়ে বড় ব্যবসায়ী!"
    val fullPlan = if (result.isBlank()) "" else result

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B2A4A), Navy))).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = Gold, shape = RoundedCornerShape(17.dp), modifier = Modifier.size(54.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.MovieFilter, null, tint = Navy, modifier = Modifier.size(31.dp)) }
            }
            Column(Modifier.weight(1f)) {
                Text("ASIF AI", color = Gold, fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("VIDEO MASTER BD", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
            Surface(color = Color(0xFF243653), shape = CircleShape) { Text("BETA", color = Gold, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("তোমার গল্প, তোমার কার্টুন!", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("গল্প অনুযায়ী পূর্ণ দৈর্ঘ্যের বাংলা কার্টুন ভিডিও ও থাম্বনেল তৈরি করো।", color = Muted, fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("তৈরি", "আমার প্ল্যান", "সেটিংস").forEach { item ->
                FilterChip(selected = tab == item, onClick = { tab = item }, label = { Text(item) }, leadingIcon = if (tab == item) ({ Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }) else null)
            }
        }
        when (tab) {
            "তৈরি" -> {
                SectionCard("১ · ভিডিওর আইডিয়া", "সম্পূর্ণ গল্প লিখো বা পেস্ট করো। সব বাক্য দৃশ্য অনুযায়ী সাজানো হবে।") {
                    OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, placeholder = { Text("গল্প লিখো। সংলাপ এভাবে দাও: রহিম: ...\nকরিম: ...") }, label = { Text("তোমার গল্পের বিষয়") })
                    Text("শুধু রহিম:/করিম: দিয়ে শুরু হওয়া সংলাপ বলা হবে; গল্পের বর্ণনা ভয়েসে পড়া হবে না।", color = Gold, fontSize = 12.sp)
                    TextButton(onClick = { prompt = sample }) { Icon(Icons.Default.Lightbulb, null); Spacer(Modifier.width(5.dp)); Text("উদাহরণ ব্যবহার করো") }
                }
                SectionCard("২ · ভিডিওর লুক ও অনুভূতি", "পছন্দমতো নির্বাচন করো।") {
                    ChoiceGroup("কার্টুন স্টাইল", listOf("2D কার্টুন"), style) { style = it }
                    ChoiceGroup("ভিডিওর মুড", listOf("মজার", "শিক্ষামূলক", "অ্যাডভেঞ্চার", "পারিবারিক"), mood) { mood = it }
                    ChoiceGroup("ভিডিওর দৈর্ঘ্য", listOf("গল্প অনুযায়ী · নির্দিষ্ট সময়সীমা নেই"), length) { length = it }
                    Text("গল্পের সব সংলাপ ও দৃশ্য শেষ না হওয়া পর্যন্ত ভিডিও চলবে। ১০ বা ৫০ সেকেন্ডে কেটে দেওয়া হবে না।", color = Gold, fontSize = 12.sp)
                }
                SectionCard("৩ · ভাষা ও ভয়েস", "ফোনে বাংলা Text-to-Speech ভয়েস থাকলে ভিডিওতে বাংলা বর্ণনা যোগ হবে।") {
                    ChoiceGroup("ভাষা", listOf("বাংলা"), language) { language = it }
                    ChoiceGroup("কণ্ঠ", listOf("ফোনের বাংলা TTS কণ্ঠ"), voice) { voice = it }
                }
                Button(onClick = {
                    result = makePlan(prompt, style, mood, length, language, voice)
                    notice = if (prompt.isBlank()) "একটি নমুনা পরিকল্পনা তৈরি হয়েছে। নিজের আইডিয়া লিখে আবার তৈরি করতে পারো।" else "ভিডিওর স্টোরিবোর্ড তৈরি হয়েছে।"
                    tab = "আমার প্ল্যান"
                }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(9.dp)); Text("আমার ভিডিওর প্ল্যান তৈরি করো", fontWeight = FontWeight.Bold)
                }
            }
            "আমার প্ল্যান" -> {
                SectionCard("তোমার ভিডিওর স্টোরিবোর্ড", "সংলাপ বদলাও, ক্যাপশন সাজাও, তারপর ভিডিও তৈরি করো।") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("সর্বশেষ প্রজেক্ট", color = Gold, fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            val saved = projectPrefs.getString("last_plan", "").orEmpty()
                            if (saved.isNotBlank()) { result = saved; prompt = projectPrefs.getString("last_prompt", "").orEmpty(); notice = "আগের সংরক্ষিত প্রজেক্ট খুলেছে।" }
                            else notice = "এখনো কোনো সংরক্ষিত প্রজেক্ট নেই।"
                        }) { Icon(Icons.Default.FolderOpen, null); Text("আগের প্রজেক্ট খুলুন") }
                    }
                    if (fullPlan.isBlank()) {
                        Text("এখনো কোনো পরিকল্পনা তৈরি হয়নি।", color = Muted)
                        Button(onClick = { tab = "তৈরি" }) { Text("ভিডিও তৈরি শুরু") }
                    } else {
                        Text("ভিডিও এডিট", color = Gold, fontWeight = FontWeight.Bold)
                        Text("এই প্রজেক্ট স্বয়ংক্রিয়ভাবে ফোনে সেভ হয়। অ্যাপ বন্ধ করলেও পরে আবার খুলে সম্পাদনা করতে পারবে।", color = Muted, fontSize = 11.sp)
                        OutlinedTextField(value = result, onValueChange = { result = it }, modifier = Modifier.fillMaxWidth(), minLines = 8, maxLines = 16, label = { Text("সংলাপ ও গল্প সম্পাদনা") })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = captionsEnabled, onCheckedChange = { captionsEnabled = it })
                            Text("ভিডিওতে বাংলা ক্যাপশন দেখাও", color = Color.White, fontSize = 13.sp)
                        }
                        ChoiceGroup("ক্যাপশনের ডিজাইন", listOf("কালো ট্রান্সপারেন্ট বক্স", "হলুদ বক্স", "সাদা লেখা"), captionStyle) { captionStyle = it }
                        ChoiceGroup("ভিডিওর অনুপাত", listOf("9:16", "16:9"), aspectRatio) { aspectRatio = it }
                        Text(if (aspectRatio == "9:16") "YouTube Shorts · Portrait" else "YouTube সাধারণ ভিডিও · Landscape", color = Gold, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(fullPlan)); notice = "প্ল্যান কপি হয়েছে।" }) { Icon(Icons.Default.ContentCopy, null); Text("কপি") }
                            OutlinedButton(onClick = { onSpeak(fullPlan); notice = "ফোনের বাংলা TTS ভয়েস দিয়ে প্ল্যান পড়ার চেষ্টা করা হচ্ছে।" }) { Icon(Icons.Default.VolumeUp, null); Text("শুনুন") }
                            Button(onClick = { onShare(fullPlan) }) { Icon(Icons.Default.Share, null); Text("শেয়ার") }
                        }
                        Button(onClick = { onExport(result, profilePhotoUri, captionsEnabled, captionStyle, aspectRatio) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Movie, null); Spacer(Modifier.width(8.dp)); Text("MP4 কার্টুন ভিডিও তৈরি ও Gallery-তে সেভ")
                        }
                        Text("সংলাপ সম্পাদনা, ক্যাপশন চালু/বন্ধ ও ক্যাপশনের ডিজাইন বেছে নিয়ে MP4 তৈরি করো।", color = Muted, fontSize = 11.sp)
                    }
                }
                SectionCard("ভিডিও তৈরির তথ্য", "ফোনেই 2D অ্যানিমেশন ও বাংলা ভয়েস তৈরি হয়।") {
                    Text("ভিডিওতে দৃশ্যভিত্তিক ব্যাকগ্রাউন্ড, পূর্ণদেহ 2D চরিত্র, চরিত্রভিত্তিক সংলাপ, আনুমানিক মুখ/হাতের অ্যানিমেশন এবং ফোনের বাংলা TTS ভয়েস যুক্ত হয়। বাংলা ভয়েসের প্রাপ্যতা ফোনের TTS ইঞ্জিনের ওপর নির্ভরশীল। এটি 3D বা phoneme-level নিখুঁত lip-sync নয়।", color = Muted)
                    Text("প্রকাশের আগে ভিডিও preview ও তোমার অনুমতি বাধ্যতামূলক থাকবে।", color = Gold, fontWeight = FontWeight.SemiBold)
                }
            }
            else -> {
                SectionCard("অ্যাপ সেটিংস", "প্রাথমিক সংস্করণ") {
                    SettingLine("ভিডিও ফরম্যাট", "9:16 Shorts / 16:9 Landscape")
                    SettingLine("ভিডিও রেজোলিউশন", "720×1280 Shorts / 1280×720 Landscape")
                    SettingLine("প্রজেক্ট সংরক্ষণ", "সর্বশেষ গল্প স্বয়ংক্রিয়ভাবে সেভ")
                    SettingLine("ব্র্যান্ডিং", "ASIF AI VIDEO MASTER BD")
                    OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.AddAPhoto, null); Spacer(Modifier.width(8.dp))
                        Text(if (profilePhotoUri == null) "চ্যানেলের প্রোফাইল ছবি নির্বাচন" else "প্রোফাইল ছবি নির্বাচিত · বদলাতে চাপ দাও")
                    }
                    Text("এই ছবিটি ভিডিওর এক কোণে ছোট লোগো এবং থাম্বনেলে ব্যবহার হবে।", color = Muted, fontSize = 11.sp)
                    SettingLine("ডেটা নিরাপত্তা", "API key অ্যাপের ভিতরে রাখা হবে না")
                    SettingLine("YouTube প্রকাশ", "শুধু অনুমোদনের পরে")
                }
                SectionCard("গুরুত্বপূর্ণ", "ফ্রি ব্যবহারের সীমা") {
                    Text("সম্পূর্ণ ফ্রি অন-ডিভাইস 2D অ্যানিমেশন, বাংলা TTS ভয়েস, আলাদা JPG থাম্বনেল, ক্যাপশন ও ছোট চ্যানেল লোগো। সর্বশেষ প্রজেক্ট স্বয়ংক্রিয়ভাবে সেভ হয়। এটি জেনারেটিভ AI 3D নয়; আলাদা চরিত্র-কণ্ঠ ও নিখুঁত phoneme-level lip-sync এখনো সমর্থিত নয়।", color = Muted)
                }
            }
        }
        Surface(color = Color(0xFF263653), shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, null, tint = Gold)
                Spacer(Modifier.width(9.dp))
                Text(notice, color = Color.White, fontSize = 12.sp)
            }
        }
        Text("Made for creators in Bangladesh · Preview before publish", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardNavy), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(subtitle, color = Muted, fontSize = 12.sp)
            content()
        }
    }
}

@Composable
private fun ChoiceGroup(title: String, options: List<String>, selected: String, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { option ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selected == option, onClick = { onPick(option) })
                    Text(option, color = if (selected == option) Gold else Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun makePlan(prompt: String, style: String, mood: String, length: String, language: String, voice: String): String {
    val story = prompt.trim().ifBlank { "রহিম: আজ বাজারে গিয়ে কী কিনব বুঝতে পারছি না!\nকরিম: আগে মানিব্যাগটা দেখো, টাকা আছে তো?" }
    val dialogues = mutableListOf<Pair<String, String>>()
    val explicit = Regex("^(রহিম|করিম)\\s*[:：]\\s*(.+)$")
    story.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
        val tagged = explicit.find(line)
        if (tagged != null) dialogues.add(tagged.groupValues[1] to tagged.groupValues[2].trim())
        else {
            val quoted = Regex("(রহিম|করিম)\\s*(?:বলল|বলে উঠল|জিজ্ঞেস করল|চিৎকার করল|উত্তর দিল)[^“\\\"]*[“\\\"]([^”\\\"]+)[”\\\"]")
            quoted.findAll(line).forEach { dialogues.add(it.groupValues[1] to it.groupValues[2].trim()) }
        }
    }
    val sceneText = dialogues.mapIndexed { i, d -> "দৃশ্য ${i + 1} — সংলাপ ${i + 1}" + System.lineSeparator() + "${d.first}: ${d.second}" }
        .joinToString(System.lineSeparator() + System.lineSeparator())
        .ifBlank { "কোনো সংলাপ পাওয়া যায়নি। প্রতিটি কথা আলাদা লাইনে লিখুন: রহিম: সংলাপ / করিম: সংলাপ।" }
    val voiceText = dialogues.joinToString(System.lineSeparator()) { "${it.first}: ${it.second}" }
    return """ASIF AI VIDEO MASTER BD · VIDEO PLAN

গল্পের বিষয়: ${story.take(90)}
সম্পূর্ণ গল্প: ${story}
স্টাইল: ${style}
মুড: ${mood}
দৈর্ঘ্য: গল্প অনুযায়ী · নির্দিষ্ট সময়সীমা নেই
ভাষা: ${language}
ভয়েস: ${voice}

${sceneText}

ভিডিওর ভয়েস স্ক্রিপ্ট:
${voiceText.ifBlank { "কোনো সংলাপ নেই — বর্ণনাকারীর ভয়েস বন্ধ।" }}

শেষের চ্যানেল বার্তা:
ভিডিওটি ভালো লাগলে ASIF AI VIDEO MASTER BD চ্যানেলটি সাবস্ক্রাইব করুন। নতুন মজার কার্টুন পেতে সঙ্গে থাকুন।

✓ শুধু চিহ্নিত চরিত্রের সংলাপ বলা হবে
✓ বর্ণনা, শিরোনাম ও দৃশ্যের নির্দেশনা বলা হবে না
✓ সাবটাইটেলে বক্তার নাম থাকবে না
✓ শেষের সাবস্ক্রাইব বার্তা থাকবে

নোট: ফোনের বাংলা TTS ও অন-ডিভাইস 2D অ্যানিমেশন; এটি এখনো জেনারেটিভ AI বা phoneme-level নিখুঁত lip-sync নয়।
""".trimIndent()
}

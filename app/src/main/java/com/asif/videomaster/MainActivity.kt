package com.asif.videomaster

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF101426)
private val Gold = Color(0xFFFFC857)
private val Panel = Color(0xFF202944)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Ink, surface = Panel)) { VideoMasterHome() } }
    }
}

@Composable
private fun VideoMasterHome() {
    var prompt by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("3D সুন্দর কার্টুন") }
    var duration by remember { mutableStateOf("৩০–৬০ সেকেন্ড") }
    var status by remember { mutableStateOf("তোমার আইডিয়া লিখে ভিডিও তৈরির পরিকল্পনা শুরু করো।") }
    val styles = listOf("3D সুন্দর কার্টুন", "2D রঙিন কার্টুন", "Anime-inspired")
    val durations = listOf("৩০–৬০ সেকেন্ড", "৬০–৯০ সেকেন্ড", "৩ মিনিট")
    Column(
        modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF18213C), Ink))).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(16.dp), color = Gold, modifier = Modifier.size(54.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Movie, null, tint = Ink, modifier = Modifier.size(30.dp)) }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("ASIF AI", color = Gold, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text("VIDEO MASTER BD", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("তোমার আইডিয়া, AI-এর জাদু!", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("বাংলা গল্প থেকে আকর্ষণীয় কার্টুন Shorts তৈরির জায়গা।", color = Color.LightGray)
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("১. কী ধরনের ভিডিও বানাতে চাও?", color = Gold, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), minLines = 4,
                    placeholder = { Text("যেমন: গ্রামের দুই বন্ধুর মজার ঘটনা...") }, label = { Text("ভিডিওর আইডিয়া") })
                Text("২. কার্টুনের ধরন", color = Gold, fontWeight = FontWeight.Bold)
                ChoiceRow(styles, style) { style = it }
                Text("৩. ভিডিওর দৈর্ঘ্য", color = Gold, fontWeight = FontWeight.Bold)
                ChoiceRow(durations, duration) { duration = it }
                Button(onClick = {
                    status = if (prompt.isBlank()) "আগে ভিডিওর আইডিয়া লিখো।" else
                        "তোমার আইডিয়া প্রস্তুত! AI গল্প, চরিত্র, বাংলা ভয়েস ও দৃশ্য তৈরির সার্ভিস যুক্ত হলে পূর্ণ ভিডিও তৈরি হবে।"
                }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.AutoAwesome, null)
                    Spacer(Modifier.width(8.dp))
                    Text("AI দিয়ে ভিডিওর পরিকল্পনা তৈরি করো", fontWeight = FontWeight.Bold)
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF293451)), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PlayArrow, null, tint = Gold)
                    Text("তৈরির অবস্থা", color = Gold, fontWeight = FontWeight.Bold)
                }
                Text(status, color = Color.White)
            }
        }
        Text("পরবর্তী ধাপ: AI ভিডিও, বাংলা ভয়েস, অ্যানিমেশন, সাবটাইটেল ও MP4 export সংযোগ।", color = Color.LightGray, fontSize = 12.sp)
        Text("প্রথমে Preview • তারপর তোমার অনুমতিতে প্রকাশ", color = Gold, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            FilterChip(selected = selected == option, onClick = { onSelect(option) }, label = { Text(option) })
        }
    }
}

package com.example.smartaagent

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale("ta", "IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale("en", "IN")
                }
                tts?.setSpeechRate(0.94f)
                tts?.setPitch(1.06f)
            }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF8B8CFF),
                background = Color(0xFF080D19),
                surface = Color(0xFF141C30)
            )) {
                AgentScreen(onSpeak = { text ->
                    val isTamil = text.any { it.code in 0x0B80..0x0BFF }
                    tts?.setLanguage(if (isTamil) Locale("ta", "IN") else Locale("en", "IN"))
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                })
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

data class ChatLine(val fromUser: Boolean, val text: String)

class AgentViewModel : ViewModel() {
    var provider by mutableStateOf("openai")
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var assistantState by mutableStateOf("Ready")
    val lines = mutableStateListOf(
        ChatLine(false, "வணக்கம்! நான் உங்கள் Smart AI Agent. என்ன உதவி வேண்டும்?")
    )
    private val api = AgentApi.create()

    fun send(onReply: (String) -> Unit) {
        val message = input.trim()
        if (message.isEmpty() || busy) return
        lines.add(ChatLine(true, message))
        input = ""
        busy = true
        assistantState = "Thinking..."
        error = ""
        viewModelScope.launch {
            try {
                val answer = api.chat(ChatRequest(provider, message)).answer
                lines.add(ChatLine(false, answer))
                assistantState = "Speaking..."
                onReply(answer)
                assistantState = "Ready"
            } catch (e: Exception) {
                error = e.message ?: "Could not connect. Check your server URL and internet."
                assistantState = "Ready"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun AgentScreen(onSpeak: (String) -> Unit, vm: AgentViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            vm.input = spoken
            vm.assistantState = "Ready"
        }
    }

    val transition = rememberInfiniteTransition(label = "avatar_breath")
    val breathing by transition.animateFloat(
        initialValue = 0.985f, targetValue = 1.025f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "breathing"
    )
    val listening = vm.assistantState == "Listening..."
    val avatarScale = if (listening || vm.busy) breathing * 1.025f else breathing

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF101A3A), Color(0xFF080D19))))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SMART AI AGENT", color = Color(0xFF9BC8FF), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("உங்கள் தனிப்பட்ட AI உதவியாளர்", color = Color.LightGray, fontSize = 13.sp)
            }
            AssistChip(onClick = { vm.provider = if (vm.provider == "openai") "gemini" else "openai" },
                label = { Text(if (vm.provider == "openai") "GPT" else "Gemini") })
        }

        Spacer(Modifier.height(12.dp))

        // Character artwork with gentle breathing animation and live state ring.
        Box(
            Modifier.fillMaxWidth().height(248.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(226.dp).scale(avatarScale)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFF254B9A), Color(0xFF121B45), Color.Transparent)))
            )
            Image(
                painter = painterResource(R.drawable.ai_girl_avatar),
                contentDescription = "3D style female AI assistant",
                modifier = Modifier.fillMaxHeight().width(220.dp)
            )
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter),
                color = Color(0xDD101A35),
                shape = RoundedCornerShape(50),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF647DFF))
            ) {
                Text(
                    when {
                        vm.busy -> "✦  ${vm.assistantState}"
                        listening -> "●  Listening..."
                        else -> "✦  ${vm.assistantState}"
                    },
                    Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                    color = Color(0xFFC8D6FF), fontSize = 13.sp
                )
            }
        }

        Text("வணக்கம்! என்ன செய்ய வேண்டும்?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("Speak or type your command", color = Color(0xFFB5C0D8), fontSize = 12.sp)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = vm.provider == "openai", onClick = { vm.provider = "openai" }, label = { Text("OpenAI") })
            FilterChip(selected = vm.provider == "gemini", onClick = { vm.provider = "gemini" }, label = { Text("Gemini") })
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Color(0x66121B30)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(vm.lines) { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement =
                    if (line.fromUser) Arrangement.End else Arrangement.Start) {
                    Surface(
                        color = if (line.fromUser) Color(0xFF244C86) else Color(0xFF202B43),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.widthIn(max = 300.dp)
                    ) {
                        Text(line.text, Modifier.padding(11.dp), color = Color.White, fontSize = 14.sp)
                    }
                }
            }
            if (vm.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }

        if (vm.error.isNotBlank()) Text(vm.error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = vm.input, onValueChange = { vm.input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("தமிழில் அல்லது English-ல் கேளுங்கள்...") },
            maxLines = 3,
            shape = RoundedCornerShape(18.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalIconButton(
                onClick = {
                    vm.assistantState = "Listening..."
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ta-IN")
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "உங்கள் கட்டளையைச் சொல்லுங்கள்")
                    }
                    try { speechLauncher.launch(intent) }
                    catch (_: Exception) { vm.assistantState = "Ready"; vm.error = "Speech recognition unavailable." }
                },
                modifier = Modifier.size(54.dp)
            ) { Icon(Icons.Default.Mic, contentDescription = "Speak") }

            Button(
                onClick = { vm.send(onSpeak) },
                modifier = Modifier.weight(1f).height(54.dp),
                enabled = !vm.busy,
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Send to AI")
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))) },
                modifier = Modifier.weight(1f)
            ) { Text("Call / Dialer") }
            OutlinedButton(
                onClick = {
                    val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                    if (launch != null) context.startActivity(launch)
                    else vm.error = "WhatsApp is not installed."
                },
                modifier = Modifier.weight(1f)
            ) { Text("WhatsApp") }
        }
        Text(
            "Mic starts only when tapped • Calls and messages need your confirmation",
            color = Color.Gray, fontSize = 10.sp
        )
    }
}

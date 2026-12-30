package com.example.smartaagent

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import java.util.Locale

private const val PREFS_NAME = "smart_ai_agent_prefs"
private const val KEY_SERVER_URL = "server_url"
private const val KEY_PROVIDER = "provider"
private const val KEY_AUTO_SPEAK = "auto_speak"
private const val KEY_SPEECH_LANG = "speech_lang"
private const val WELCOME_MESSAGE = "வணக்கம்! நான் உங்கள் Smart AI Agent. என்ன உதவி வேண்டும்?"

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakingListener: ((Boolean) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                val result = tts?.setLanguage(Locale("ta", "IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    tts?.language = Locale("en", "IN")
                }
                tts?.setSpeechRate(0.94f)
                tts?.setPitch(1.06f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        runOnUiThread { speakingListener?.invoke(true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnUiThread { speakingListener?.invoke(false) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        runOnUiThread { speakingListener?.invoke(false) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        runOnUiThread { speakingListener?.invoke(false) }
                    }
                })
            }
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF7B93FF),
                    secondary = Color(0xFF47C5FF),
                    background = Color(0xFF070C18),
                    surface = Color(0xFF131C32),
                    error = Color(0xFFFF7B7B)
                )
            ) {
                AgentScreen(
                    registerSpeakingListener = { listener -> speakingListener = listener },
                    onSpeak = { text ->
                        if (!ttsReady || text.isBlank()) {
                            speakingListener?.invoke(false)
                        } else {
                            val isTamil = text.any { it.code in 0x0B80..0x0BFF }
                            val targetLocale = if (isTamil) Locale("ta", "IN") else Locale("en", "IN")
                            val langRes = tts?.setLanguage(targetLocale)
                            if (langRes == TextToSpeech.LANG_MISSING_DATA ||
                                langRes == TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                tts?.language = Locale.ENGLISH
                            }
                            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                        }
                    },
                    onStopSpeak = {
                        tts?.stop()
                        speakingListener?.invoke(false)
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        speakingListener = null
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

data class ChatLine(val fromUser: Boolean, val text: String)

class AgentViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var serverUrl by mutableStateOf(
        prefs.getString(KEY_SERVER_URL, BuildConfig.API_BASE_URL) ?: BuildConfig.API_BASE_URL
    )
    var provider by mutableStateOf(prefs.getString(KEY_PROVIDER, "openai") ?: "openai")
    var autoSpeak by mutableStateOf(prefs.getBoolean(KEY_AUTO_SPEAK, true))
    var speechLang by mutableStateOf(prefs.getString(KEY_SPEECH_LANG, "ta-IN") ?: "ta-IN")
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var isSpeaking by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
    var assistantState by mutableStateOf("Ready")
    var connectionStatus by mutableStateOf("")
    var testingConnection by mutableStateOf(false)
    val lines = mutableStateListOf(ChatLine(false, WELCOME_MESSAGE))

    fun setListening(active: Boolean) {
        if (active) {
            assistantState = "Listening..."
        } else if (!busy && !isSpeaking) {
            assistantState = "Ready"
        }
    }

    fun updateSpeaking(active: Boolean) {
        isSpeaking = active
        if (active) {
            assistantState = "Speaking..."
        } else if (!busy && assistantState == "Speaking...") {
            assistantState = "Ready"
        }
    }

    fun toggleSpeechLang() {
        speechLang = if (speechLang == "ta-IN") "en-IN" else "ta-IN"
        prefs.edit().putString(KEY_SPEECH_LANG, speechLang).apply()
    }

    fun selectProvider(newProvider: String) {
        provider = newProvider
        prefs.edit().putString(KEY_PROVIDER, newProvider).apply()
    }

    fun saveSettings(newUrl: String, newAutoSpeak: Boolean): Boolean {
        return try {
            val normalized = AgentApi.normalizeBaseUrl(newUrl)
            serverUrl = normalized
            autoSpeak = newAutoSpeak
            prefs.edit()
                .putString(KEY_SERVER_URL, normalized)
                .putBoolean(KEY_AUTO_SPEAK, newAutoSpeak)
                .apply()
            error = ""
            true
        } catch (e: Exception) {
            connectionStatus = "Error: ${e.message}"
            false
        }
    }

    fun testConnection(candidateUrl: String) {
        testingConnection = true
        connectionStatus = "Checking server..."
        viewModelScope.launch {
            try {
                val api = AgentApi.create(candidateUrl)
                val health = api.health()
                if (health.ok) {
                    val providers = health.providers
                    val detail = if (providers != null) {
                        val ready = buildList {
                            if (providers.openai) add("OpenAI")
                            if (providers.gemini) add("Gemini")
                        }
                        if (ready.isEmpty()) "No API keys set on server yet"
                        else "Ready: ${ready.joinToString(", ")}"
                    } else {
                        "Backend reachable"
                    }
                    connectionStatus = "Connected • $detail"
                } else {
                    connectionStatus = "Server responded but reported not ready."
                }
            } catch (e: Exception) {
                connectionStatus = "Failed: ${AgentApi.extractErrorMessage(e)}"
            } finally {
                testingConnection = false
            }
        }
    }

    fun clearChat() {
        lines.clear()
        lines.add(ChatLine(false, WELCOME_MESSAGE))
        error = ""
    }

    fun send(onReply: (String) -> Unit) {
        val message = input.trim()
        if (message.isEmpty() || busy) return

        val history = lines
            .drop(1) // skip static welcome message
            .takeLast(6)
            .map { ChatMessage(role = if (it.fromUser) "user" else "assistant", content = it.text) }

        lines.add(ChatLine(true, message))
        input = ""
        busy = true
        assistantState = "Thinking..."
        error = ""

        viewModelScope.launch {
            try {
                val api = AgentApi.create(serverUrl)
                val response = api.chat(ChatRequest(provider = provider, message = message, history = history))
                val answer = response.answer?.takeIf { it.isNotBlank() }
                    ?: response.error?.takeIf { it.isNotBlank() }?.let { "Error: $it" }
                    ?: "I couldn't generate a response. Please try again."
                lines.add(ChatLine(false, answer))
                if (autoSpeak && !answer.startsWith("Error:")) {
                    assistantState = "Speaking..."
                    onReply(answer)
                } else {
                    assistantState = "Ready"
                }
            } catch (e: Exception) {
                error = AgentApi.extractErrorMessage(e)
                assistantState = "Ready"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun AgentScreen(
    registerSpeakingListener: ((Boolean) -> Unit) -> Unit,
    onSpeak: (String) -> Unit,
    onStopSpeak: () -> Unit,
    vm: AgentViewModel = viewModel()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    var showSettings by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        registerSpeakingListener { speaking -> vm.updateSpeaking(speaking) }
        onDispose { registerSpeakingListener {} }
    }

    LaunchedEffect(vm.lines.size, vm.busy) {
        val target = (vm.lines.size - 1).coerceAtLeast(0)
        listState.animateScrollToItem(target)
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                vm.input = spoken
            }
        }
        vm.setListening(false)
    }

    val transition = rememberInfiniteTransition(label = "avatar_breath")
    val breathing by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1700), RepeatMode.Reverse),
        label = "breathing"
    )
    val listening = vm.assistantState == "Listening..."
    val activeGlow = when {
        listening -> Color(0xFF39D98A)
        vm.busy -> Color(0xFF8B8CFF)
        vm.isSpeaking -> Color(0xFF38BDF8)
        else -> Color(0xFF5378FF)
    }
    val ringScale = if (listening || vm.busy || vm.isSpeaking) breathing * 1.03f else breathing

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E1836), Color(0xFF070C18))))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top header bar
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "SMART AI AGENT",
                    color = Color(0xFFA6CEFF),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "உங்கள் தனிப்பட்ட AI உதவியாளர்",
                    color = Color(0xFFB7C3DB),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                onStopSpeak()
                vm.clearChat()
            }) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Clear chat", tint = Color(0xFFB7C3DB))
            }
            IconButton(onClick = {
                vm.connectionStatus = ""
                showSettings = true
            }) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color(0xFFA6CEFF))
            }
        }

        Spacer(Modifier.height(6.dp))

        // Animated circular avatar portrait
        Box(
            Modifier
                .fillMaxWidth()
                .height(176.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(164.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(activeGlow.copy(alpha = 0.55f), Color(0xFF142254), Color.Transparent)
                        )
                    )
            )
            Image(
                painter = painterResource(R.drawable.ai_girl_avatar),
                contentDescription = "3D style female AI assistant",
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .size(144.dp)
                    .clip(CircleShape)
                    .border(2.5.dp, activeGlow.copy(alpha = 0.9f), CircleShape)
            )
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter),
                color = Color(0xEE0F1830),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, activeGlow.copy(alpha = 0.85f))
            ) {
                Text(
                    when {
                        listening -> "●  Listening..."
                        vm.isSpeaking -> "♪  Speaking..."
                        vm.busy -> "✦  Thinking..."
                        else -> "✦  Ready"
                    },
                    Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                    color = Color(0xFFE3ECFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Provider + Language + Stop controls
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = vm.provider == "openai",
                onClick = { vm.selectProvider("openai") },
                label = { Text("OpenAI", fontSize = 12.sp) }
            )
            FilterChip(
                selected = vm.provider == "gemini",
                onClick = { vm.selectProvider("gemini") },
                label = { Text("Gemini", fontSize = 12.sp) }
            )
            Spacer(Modifier.weight(1f))
            if (vm.isSpeaking) {
                AssistChip(
                    onClick = onStopSpeak,
                    label = { Text("Stop", fontSize = 12.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
            } else {
                AssistChip(
                    onClick = { vm.toggleSpeechLang() },
                    label = { Text(if (vm.speechLang == "ta-IN") "தமிழ்" else "EN", fontSize = 12.sp) }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Chat transcript
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x66121B30))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(vm.lines) { line ->
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = if (line.fromUser) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        color = if (line.fromUser) Color(0xFF265394) else Color(0xFF1D2842),
                        shape = RoundedCornerShape(
                            topStart = 14.dp,
                            topEnd = 14.dp,
                            bottomStart = if (line.fromUser) 14.dp else 4.dp,
                            bottomEnd = if (line.fromUser) 4.dp else 14.dp
                        ),
                        modifier = Modifier.widthIn(max = 290.dp)
                    ) {
                        Text(
                            line.text,
                            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            color = Color.White,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                    if (!line.fromUser) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(top = 2.dp, start = 2.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    onStopSpeak()
                                    onSpeak(line.text)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.VolumeUp,
                                    contentDescription = "Speak reply",
                                    tint = Color(0xFF8CA6D9),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(line.text))
                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy reply",
                                    tint = Color(0xFF8CA6D9),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (vm.busy) {
                item {
                    LinearProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
            }
        }

        if (vm.lines.size == 1 && !vm.busy) {
            Spacer(Modifier.height(6.dp))
            val starters = listOf("வணக்கம்!", "Today's plan", "Tell a joke", "Tamil quote")
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                starters.forEach { prompt ->
                    SuggestionChip(
                        onClick = {
                            vm.input = prompt
                            onStopSpeak()
                            vm.send(onSpeak)
                        },
                        label = { Text(prompt, fontSize = 12.sp) }
                    )
                }
            }
        }

        if (vm.error.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
                color = Color(0x33FF5E5E),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        vm.error,
                        color = Color(0xFFFFB4B4),
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (vm.error.contains("server", ignoreCase = true) ||
                        vm.error.contains("connect", ignoreCase = true) ||
                        vm.error.contains("URL", ignoreCase = true)
                    ) {
                        TextButton(
                            onClick = {
                                vm.connectionStatus = ""
                                showSettings = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Settings", color = Color(0xFFA6CEFF), fontSize = 12.sp)
                        }
                    }
                    IconButton(
                        onClick = { vm.error = "" },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color(0xFFFFB4B4), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Message composer
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            FilledTonalIconButton(
                onClick = {
                    onStopSpeak()
                    vm.setListening(true)
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, vm.speechLang)
                        putExtra(
                            RecognizerIntent.EXTRA_PROMPT,
                            if (vm.speechLang == "ta-IN") "உங்கள் கட்டளையைச் சொல்லுங்கள்" else "Speak your command"
                        )
                    }
                    try {
                        speechLauncher.launch(intent)
                    } catch (_: Exception) {
                        vm.setListening(false)
                        vm.error = "Speech recognition unavailable on this device."
                    }
                },
                modifier = Modifier.size(52.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = "Speak")
            }

            OutlinedTextField(
                value = vm.input,
                onValueChange = { vm.input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("தமிழில் அல்லது English-ல்...", fontSize = 13.sp) },
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (!vm.busy && vm.input.isNotBlank()) {
                            onStopSpeak()
                            vm.send(onSpeak)
                        }
                    }
                )
            )

            Button(
                onClick = {
                    onStopSpeak()
                    vm.send(onSpeak)
                },
                modifier = Modifier.size(52.dp),
                contentPadding = PaddingValues(0.dp),
                enabled = !vm.busy && vm.input.isNotBlank(),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = "Send")
            }
        }

        Spacer(Modifier.height(8.dp))

        // Safe quick shortcuts
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
                    } catch (_: Exception) {
                        vm.error = "Dialer app is not available on this device."
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Call / Dialer", fontSize = 13.sp) }
            OutlinedButton(
                onClick = {
                    val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                    if (launch != null) {
                        context.startActivity(launch)
                    } else {
                        vm.error = "WhatsApp is not installed."
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("WhatsApp", fontSize = 13.sp) }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Mic starts only when tapped • Calls and messages need your confirmation",
            color = Color(0xFF7D88A3),
            fontSize = 10.sp
        )
    }

    if (showSettings) {
        SettingsDialog(
            initialUrl = vm.serverUrl,
            initialAutoSpeak = vm.autoSpeak,
            connectionStatus = vm.connectionStatus,
            testingConnection = vm.testingConnection,
            onTest = { url -> vm.testConnection(url) },
            onSave = { url, autoSpeak ->
                if (vm.saveSettings(url, autoSpeak)) {
                    showSettings = false
                }
            },
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun SettingsDialog(
    initialUrl: String,
    initialAutoSpeak: Boolean,
    connectionStatus: String,
    testingConnection: Boolean,
    onTest: (String) -> Unit,
    onSave: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var urlDraft by remember(initialUrl) { mutableStateOf(initialUrl) }
    var autoSpeakDraft by remember(initialAutoSpeak) { mutableStateOf(initialAutoSpeak) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Backend Server URL (no API keys here):",
                    fontSize = 13.sp,
                    color = Color(0xFFB7C3DB)
                )
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    singleLine = true,
                    placeholder = { Text("https://your-server.example/") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Emulator: http://10.0.2.2:3000/\nPhone on Wi-Fi: http://<PC-IP>:3000/\nDeployed server: https://your-host/",
                    fontSize = 11.sp,
                    color = Color(0xFF8C97B2),
                    lineHeight = 15.sp
                )
                OutlinedButton(
                    onClick = { onTest(urlDraft) },
                    enabled = !testingConnection && urlDraft.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (testingConnection) "Testing..." else "Test Connection")
                }
                if (connectionStatus.isNotBlank()) {
                    Text(
                        connectionStatus,
                        fontSize = 12.sp,
                        color = if (connectionStatus.startsWith("Connected")) Color(0xFF6EF2AE) else Color(0xFFFFA5A5)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Auto-speak replies", fontSize = 14.sp)
                    Switch(checked = autoSpeakDraft, onCheckedChange = { autoSpeakDraft = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(urlDraft, autoSpeakDraft) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

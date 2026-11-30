package com.example.ui.viewmodel

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import android.util.Log
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.BotDatabase
import com.example.data.database.BotConfigEntity
import com.example.data.database.BotMessageEntity
import com.example.data.repository.BotRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogType {
    INFO, SUCCESS, WARNING, ERROR, TG_IN, TG_OUT, AI_SYS
}

data class ConsoleLogItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val message: String,
    val type: LogType,
    val timestamp: Long = System.currentTimeMillis()
) {
    val formattedTime: String
        get() = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
}

class BotViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: BotRepository
    
    // --- Persistence for App Style Themes ---
    private val sharedPrefs = application.getSharedPreferences("app_theme_prefs", android.content.Context.MODE_PRIVATE)

    private val _isAmoled = MutableStateFlow(sharedPrefs.getBoolean("is_amoled", true))
    val isAmoled: StateFlow<Boolean> = _isAmoled.asStateFlow()

    private val _accentColorHex = MutableStateFlow(sharedPrefs.getString("accent_color_hex", "#38BDF8") ?: "#38BDF8")
    val accentColorHex: StateFlow<String> = _accentColorHex.asStateFlow()

    fun updateTheme(amoled: Boolean, accentHex: String) {
        _isAmoled.value = amoled
        _accentColorHex.value = accentHex
        sharedPrefs.edit()
            .putBoolean("is_amoled", amoled)
            .putString("accent_color_hex", accentHex)
            .apply()
    }

    // --- Persistence for Notification Preferences ---
    private val _notifSystemOn = MutableStateFlow(sharedPrefs.getBoolean("notif_system_on", true))
    val notifSystemOn: StateFlow<Boolean> = _notifSystemOn.asStateFlow()

    private val _notifMessagesOn = MutableStateFlow(sharedPrefs.getBoolean("notif_messages_on", true))
    val notifMessagesOn: StateFlow<Boolean> = _notifMessagesOn.asStateFlow()

    private val _notifUpdatesOn = MutableStateFlow(sharedPrefs.getBoolean("notif_updates_on", true))
    val notifUpdatesOn: StateFlow<Boolean> = _notifUpdatesOn.asStateFlow()

    private val _notifIntegrationsOn = MutableStateFlow(sharedPrefs.getBoolean("notif_integrations_on", true))
    val notifIntegrationsOn: StateFlow<Boolean> = _notifIntegrationsOn.asStateFlow()

    private val _notifSecurityOn = MutableStateFlow(sharedPrefs.getBoolean("notif_security_on", true))
    val notifSecurityOn: StateFlow<Boolean> = _notifSecurityOn.asStateFlow()

    private val _notifSilentMode = MutableStateFlow(sharedPrefs.getBoolean("notif_silent_mode", false))
    val notifSilentMode: StateFlow<Boolean> = _notifSilentMode.asStateFlow()

    private val _soundEffectsOn = MutableStateFlow(sharedPrefs.getBoolean("sound_effects_on", false))
    val soundEffectsOn: StateFlow<Boolean> = _soundEffectsOn.asStateFlow()

    private val _hapticsOn = MutableStateFlow(sharedPrefs.getBoolean("haptics_on", true))
    val hapticsOn: StateFlow<Boolean> = _hapticsOn.asStateFlow()

    private val _hapticIntensity = MutableStateFlow(sharedPrefs.getString("haptic_intensity", "medium") ?: "medium")
    val hapticIntensity: StateFlow<String> = _hapticIntensity.asStateFlow()

    private val _highContrastOn = MutableStateFlow(sharedPrefs.getBoolean("high_contrast_on", false))
    val highContrastOn: StateFlow<Boolean> = _highContrastOn.asStateFlow()

    private val _reduceMotionOn = MutableStateFlow(sharedPrefs.getBoolean("reduce_motion_on", false))
    val reduceMotionOn: StateFlow<Boolean> = _reduceMotionOn.asStateFlow()

    private val _readHoverOn = MutableStateFlow(sharedPrefs.getBoolean("read_hover_on", false))
    val readHoverOn: StateFlow<Boolean> = _readHoverOn.asStateFlow()

    private val _speechRate = MutableStateFlow(sharedPrefs.getFloat("speech_rate", 1.0f))
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _speechPitch = MutableStateFlow(sharedPrefs.getFloat("speech_pitch", 1.0f))
    val speechPitch: StateFlow<Float> = _speechPitch.asStateFlow()

    private val _speechVoiceGender = MutableStateFlow(sharedPrefs.getString("speech_voice_gender", "female") ?: "female")
    val speechVoiceGender: StateFlow<String> = _speechVoiceGender.asStateFlow()

    private var textToSpeech: TextToSpeech? = null
    private val _isTtsReady = MutableStateFlow(false)
    val isTtsReady: StateFlow<Boolean> = _isTtsReady.asStateFlow()

    private var toneGenerator: ToneGenerator? = null

    fun updateAccessibilitySetting(key: String, value: Any) {
        val editor = sharedPrefs.edit()
        when (value) {
            is Boolean -> {
                editor.putBoolean(key, value)
                when (key) {
                    "haptics_on" -> _hapticsOn.value = value
                    "high_contrast_on" -> _highContrastOn.value = value
                    "reduce_motion_on" -> _reduceMotionOn.value = value
                    "read_hover_on" -> _readHoverOn.value = value
                }
            }
            is String -> {
                editor.putString(key, value)
                when (key) {
                    "haptic_intensity" -> _hapticIntensity.value = value
                    "speech_voice_gender" -> _speechVoiceGender.value = value
                }
            }
            is Float -> {
                editor.putFloat(key, value)
                when (key) {
                    "speech_rate" -> _speechRate.value = value
                    "speech_pitch" -> _speechPitch.value = value
                }
            }
        }
        editor.apply()
    }

    fun updateNotificationSetting(key: String, value: Boolean) {
        sharedPrefs.edit().putBoolean(key, value).apply()
        when (key) {
            "notif_system_on" -> _notifSystemOn.value = value
            "notif_messages_on" -> _notifMessagesOn.value = value
            "notif_updates_on" -> _notifUpdatesOn.value = value
            "notif_integrations_on" -> _notifIntegrationsOn.value = value
            "notif_security_on" -> _notifSecurityOn.value = value
            "notif_silent_mode" -> _notifSilentMode.value = value
            "sound_effects_on" -> _soundEffectsOn.value = value
        }
    }

    private fun ensureNotificationChannel(channelId: String, channelName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val app = getApplication<Application>()
            val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (notificationManager.getNotificationChannel(channelId) == null) {
                val channel = NotificationChannel(
                    channelId,
                    channelName,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Canal de notificações para $channelName"
                    enableVibration(true)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    fun sendPushNotification(title: String, message: String, category: String = "system") {
        if (_notifSilentMode.value) return

        val shouldSend = when (category) {
            "messages" -> _notifMessagesOn.value
            "updates" -> _notifUpdatesOn.value
            "integrations" -> _notifIntegrationsOn.value
            "security" -> _notifSecurityOn.value
            else -> _notifSystemOn.value
        }
        if (!shouldSend) return

        try {
            val app = getApplication<Application>()
            val channelId = "synapse_${category}_channel"
            val channelName = when (category) {
                "messages" -> "Mensagens & Chat"
                "updates" -> "Atualizações do Sistema"
                "integrations" -> "Integrações & Webhooks"
                "security" -> "Segurança e Autenticação"
                else -> "Geral & Notificações"
            }
            ensureNotificationChannel(channelId, channelName)

            val intent = app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = if (intent != null) {
                PendingIntent.getActivity(
                    app,
                    System.currentTimeMillis().toInt(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else null

            val builder = NotificationCompat.Builder(app, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)

            if (pendingIntent != null) {
                builder.setContentIntent(pendingIntent)
            }

            val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notifId = (System.currentTimeMillis() % 100000).toInt()
            notificationManager.notify(notifId, builder.build())
            playSound("notification")
        } catch (e: Exception) {
            Log.e("BotViewModel", "Erro ao disparar notificação: ${e.message}")
        }
    }

    fun playSound(type: String) {
        if (!_soundEffectsOn.value) return
        viewModelScope.launch(Dispatchers.Default) {
            try {
                if (toneGenerator == null) {
                    toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
                }
                when (type) {
                    "click" -> {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 50)
                    }
                    "send" -> {
                        toneGenerator?.startTone(ToneGenerator.TONE_DTMF_1, 80)
                    }
                    "success", "login", "signup" -> {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 150)
                    }
                    "error", "warning" -> {
                        toneGenerator?.startTone(ToneGenerator.TONE_SUP_ERROR, 200)
                    }
                    "notification" -> {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 100)
                    }
                    "menu" -> {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
                    }
                }
            } catch (e: Exception) {
                Log.e("BotViewModel", "Error playing sound effect: ${e.message}")
            }
        }
    }

    fun speakText(text: String) {
        val tts = textToSpeech ?: return
        if (!_isTtsReady.value) {
            Log.e("BotViewModel", "TTS not ready")
            return
        }
        viewModelScope.launch(Dispatchers.Main) {
            try {
                tts.setSpeechRate(_speechRate.value)
                tts.setPitch(_speechPitch.value)
                
                val voices = tts.voices
                if (!voices.isNullOrEmpty()) {
                    val currentLocale = Locale.getDefault()
                    val targetLocale = Locale("pt", "BR")
                    val langVoices = voices.filter {
                        it.locale.language == targetLocale.language || it.locale.language == currentLocale.language
                    }
                    
                    if (langVoices.isNotEmpty()) {
                        val genderPreferred = _speechVoiceGender.value
                        var selectedVoice: Voice? = null
                        if (genderPreferred != "neutral") {
                            selectedVoice = langVoices.find { voice ->
                                val nameLower = voice.name.lowercase()
                                val matchesMale = nameLower.contains("male") || nameLower.contains("masc") || nameLower.contains("felipe") || nameLower.contains("daniel")
                                val matchesFemale = nameLower.contains("female") || nameLower.contains("fem") || nameLower.contains("maria") || nameLower.contains("luciana")
                                if (genderPreferred == "male") matchesMale else matchesFemale
                            }
                        }
                        if (selectedVoice == null) {
                            selectedVoice = langVoices.firstOrNull()
                        }
                        if (selectedVoice != null) {
                            tts.voice = selectedVoice
                        }
                    }
                }
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "synth_test_id")
            } catch (e: Exception) {
                Log.e("BotViewModel", "Error in speakText: ${e.message}")
            }
        }
    }
    
    // --- Database Flows for UI ---
    val configState: StateFlow<BotConfigEntity?>
    val messagesState: StateFlow<List<BotMessageEntity>>
    val distinctChatsState: StateFlow<Int>
    val totalMessagesState: StateFlow<Int>
    val aiResponsesState: StateFlow<Int>

    companion object {
        private val globalServerRunning = MutableStateFlow(false)
        private var globalPollingJob: Job? = null
        private val globalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var globalLastUpdateId: Long? = null
    }

    // --- UI state variables ---
    private val _consoleLogs = MutableStateFlow<List<ConsoleLogItem>>(emptyList())
    val consoleLogs: StateFlow<List<ConsoleLogItem>> = _consoleLogs.asStateFlow()

    val isServerRunning: StateFlow<Boolean> = globalServerRunning.asStateFlow()

    private val _botVerificationStatus = MutableStateFlow<String?>(null) // null = idle, "VERIFYING", "VALID", "INVALID"
    val botVerificationStatus: StateFlow<String?> = _botVerificationStatus.asStateFlow()

    private val _verifiedBotName = MutableStateFlow<String?>(null)
    val verifiedBotName: StateFlow<String?> = _verifiedBotName.asStateFlow()

    private val _verifiedBotUsername = MutableStateFlow<String?>(null)
    val verifiedBotUsername: StateFlow<String?> = _verifiedBotUsername.asStateFlow()

    // --- Local Test Chat State ---
    private val _localTestMessages = MutableStateFlow<List<BotMessageEntity>>(emptyList())
    val localTestMessages: StateFlow<List<BotMessageEntity>> = _localTestMessages.asStateFlow()

    private val _isAiThinkingLocal = MutableStateFlow(false)
    val isAiThinkingLocal: StateFlow<Boolean> = _isAiThinkingLocal.asStateFlow()

    init {
        val database = BotDatabase.getDatabase(application)
        repository = BotRepository(database.botDao())

        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
        } catch (e: Exception) {
            Log.e("BotViewModel", "Error initializing ToneGenerator", e)
        }

        try {
            textToSpeech = TextToSpeech(application) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    _isTtsReady.value = true
                    textToSpeech?.language = Locale("pt", "BR")
                } else {
                    Log.e("BotViewModel", "TTS initialization failed")
                }
            }
        } catch (e: Exception) {
            Log.e("BotViewModel", "Failed to construct TextToSpeech", e)
        }

        // Setup db observations
        configState = repository.configFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

        messagesState = repository.allMessagesFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        distinctChatsState = repository.distinctChatsCountFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

        totalMessagesState = repository.messagesCountFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

        aiResponsesState = repository.aiResponsesCountFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

        // Seed initial configuration if database has nothing
        viewModelScope.launch {
            val currentConfig = repository.getConfig()
            if (currentConfig == null) {
                val initialConfig = BotConfigEntity(
                    token = "8664441309:AAFVXRIDBu0nCDhLNhGf729XM2Yzq5ianEs",
                    systemPrompt = "Você é o assistente virtual do Telegram, alimentado por inteligência artificial (Gemini). Responda sempre em português brasileiro de forma educada, prestativa e inteligente. Mantenha as mensagens organizadas e legíveis.",
                    temperature = 0.7f,
                    isActive = true
                )
                repository.saveConfig(initialConfig)
                addLog("Configuração inicial do Bot criada e carregada com sucesso.", LogType.SUCCESS)
                if (!isServerRunning.value) {
                    startBotServer(initialConfig)
                }
            } else {
                addLog("Configurações anteriores recuperadas do banco de dados.", LogType.INFO)
                // Force active state to true to establish the connection directly on launch as requested
                val activeConfig = currentConfig.copy(isActive = true)
                repository.saveConfig(activeConfig)
                if (!isServerRunning.value) {
                    startBotServer(activeConfig)
                }
            }
        }

        // Listen for internal message flow changes to keep local test chat synchronized
        viewModelScope.launch {
            repository.allMessagesFlow.collect { list ->
                // Filter messages belonging to local emulator chatId: 999999
                _localTestMessages.value = list.filter { it.chatId == 999999L }.sortedBy { it.timestamp }
            }
        }
    }

    fun addLog(msg: String, type: LogType) {
        val item = ConsoleLogItem(message = msg, type = type)
        _consoleLogs.value = (_consoleLogs.value + item).takeLast(150) // keep last 150 entries
        Log.d("BotConsole", "[${type.name}] $msg")
    }

    fun clearLogs() {
        _consoleLogs.value = emptyList()
    }

    // --- Server Control Actions ---
    fun toggleServer() {
        viewModelScope.launch {
            val config = configState.value ?: return@launch
            val nextState = !config.isActive
            
            val updatedConfig = config.copy(isActive = nextState)
            repository.saveConfig(updatedConfig)

            if (nextState) {
                startBotServer(updatedConfig)
            } else {
                stopBotServer()
            }
        }
    }

    fun updateConfig(
        token: String,
        systemPrompt: String,
        temperature: Float,
        aiApiKey: String,
        aiApiType: String,
        aiBaseUrl: String,
        aiModel: String
    ) {
        viewModelScope.launch {
            val config = configState.value
            val isCurrentlyRunning = config?.isActive ?: false
            
            if (isCurrentlyRunning) {
                stopBotServer()
            }

            // Save update preserving other database states
            val newConfig = config?.copy(
                token = token,
                systemPrompt = systemPrompt,
                temperature = temperature,
                isActive = isCurrentlyRunning,
                aiApiKey = aiApiKey,
                aiApiType = aiApiType,
                aiBaseUrl = aiBaseUrl,
                aiModel = aiModel
            ) ?: BotConfigEntity(
                token = token,
                systemPrompt = systemPrompt,
                temperature = temperature,
                isActive = isCurrentlyRunning,
                aiApiKey = aiApiKey,
                aiApiType = aiApiType,
                aiBaseUrl = aiBaseUrl,
                aiModel = aiModel
            )
            repository.saveConfig(newConfig)
            addLog("Configurações do Servidor e da IA salvas com sucesso.", LogType.SUCCESS)

            if (isCurrentlyRunning) {
                startBotServer(newConfig)
            }
        }
    }

    fun verifyBotTokenDirectly(token: String) {
        _botVerificationStatus.value = "VERIFYING"
        addLog("Iniciando verificação do token com Telegram...", LogType.INFO)
        
        viewModelScope.launch {
            try {
                val botUser = withContext(Dispatchers.IO) {
                    repository.verifyBotToken(token)
                }
                _botVerificationStatus.value = "VALID"
                _verifiedBotName.value = botUser.firstName
                _verifiedBotUsername.value = botUser.username
                
                // Update local configuration with tested credentials and save token immediately
                val config = configState.value
                if (config != null) {
                    val updatedConfig = config.copy(
                        token = token,
                        botName = botUser.firstName,
                        botUsername = botUser.username ?: ""
                    )
                    withContext(Dispatchers.IO) {
                        repository.saveConfig(updatedConfig)
                    }
                    if (globalServerRunning.value) {
                        startBotServer(updatedConfig)
                    }
                }
                
                addLog("Token Válido! Conectado a: @${botUser.username} (${botUser.firstName})", LogType.SUCCESS)

                // Verificação extra de Webhook ativo (Conflito de Escuta)
                try {
                    val whInfo = withContext(Dispatchers.IO) {
                        repository.getTelegramWebhookInfo(token)
                    }
                    if (whInfo != null && whInfo.url.isNotBlank()) {
                         addLog("[CONFLITO DETECTADO] O bot '@${botUser.username}' possui o Webhook ativo: '${whInfo.url}'. Telegram BLOQUEOU o Long Polling! Limpe o Webhook para fazer as mensagens chegarem aqui.", LogType.WARNING)
                    } else {
                         addLog("Webhook Status check: OK! Nenhum webhook ativo impedindo a chegada de mensagens.", LogType.SUCCESS)
                    }
                } catch (whEx: Exception) {
                    Log.e("BotViewModel", "Erro ao buscar webhook info", whEx)
                }
            } catch (e: Exception) {
                _botVerificationStatus.value = "INVALID"
                _verifiedBotName.value = null
                _verifiedBotUsername.value = null
                val errStr = e.localizedMessage ?: e.message ?: "Erro de rede"
                addLog("Erro na Autenticação do Telegram: $errStr", LogType.ERROR)
            }
        }
    }

    fun clearTelegramWebhook() {
        val config = configState.value ?: return
        val currentToken = config.token
        if (currentToken.isBlank()) {
            addLog("Aviso: configure um Token de Bot válido primeiro.", LogType.WARNING)
            return
        }
        _botVerificationStatus.value = "VERIFYING"
        addLog("Solicitando remoção de Webhook ao Telegram...", LogType.INFO)
        viewModelScope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    repository.deleteTelegramWebhook(currentToken)
                }
                if (success) {
                    addLog("Concluído! Webhook removido do Bot com sucesso. As mensagens já podem chegar por Long Polling!", LogType.SUCCESS)
                    // Re-verify token to update status messages
                    _botVerificationStatus.value = "VALID"
                } else {
                    addLog("Erro: a API do Telegram recusou a remoção do Webhook.", LogType.ERROR)
                    _botVerificationStatus.value = "INVALID"
                }
            } catch (e: Exception) {
                val errStr = e.localizedMessage ?: e.message ?: "rede"
                addLog("Erro ao falar com o Telegram: $errStr", LogType.ERROR)
                _botVerificationStatus.value = "INVALID"
            }
        }
    }

    private suspend fun startBotServer(config: BotConfigEntity) {
        if (config.token.isBlank()) {
            addLog("Aviso: Token do bot está vazio. Configure seu token na aba Configurar.", LogType.WARNING)
            globalServerRunning.value = false
            return
        }
        
        // Garante que qualquer job de polling anterior seja cancelado imediatamente antes
        globalPollingJob?.cancel()
        globalPollingJob = null
        
        globalServerRunning.value = true
        addLog("Iniciando servidor de Inteligência Artificial...", LogType.AI_SYS)

        // Reset offset to process incoming from scratch or current
        globalLastUpdateId = null

        // Try to clear webhooks automatically on start of native polling
        try {
            addLog("Limpando possíveis conflitos de Webhook no bot do Telegram...", LogType.INFO)
            val deleted = repository.deleteTelegramWebhook(config.token)
            if (deleted) {
                addLog("[Sucesso] Webhook removido do Telegram. O Long Polling funcionará sem bloqueios!", LogType.SUCCESS)
            }
        } catch (e: Exception) {
            addLog("Aviso ao limpar Webhook: ${e.message}", LogType.WARNING)
        }

        globalPollingJob = globalScope.launch {
            var finalBotDetails = com.example.data.model.TelegramUser(
                id = 8664441309L,
                isBot = true,
                firstName = if (!config.botName.isNullOrEmpty()) config.botName else "IA Bot Server",
                username = if (!config.botUsername.isNullOrEmpty()) config.botUsername else "telegram_bot_ai"
            )

            try {
                addLog("Verificando conexão com Telegram...", LogType.INFO)
                val botDetails = repository.verifyBotToken(config.token)
                finalBotDetails = botDetails
                
                repository.saveConfig(config.copy(
                    botName = finalBotDetails.firstName,
                    botUsername = finalBotDetails.username ?: "",
                    isActive = true
                ))
                addLog("Conexão garantida! Bot online: @${finalBotDetails.username} (${finalBotDetails.firstName})", LogType.SUCCESS)
            } catch (e: Exception) {
                val errDesc = e.localizedMessage ?: e.message ?: "sem sinal de internet"
                addLog("Aviso de Conectividade: $errDesc. Iniciando em modo de escuta resiliente...", LogType.WARNING)
            }

            addLog("Escutando novas mensagens no Telegram via Long Polling...", LogType.INFO)

            while (isActive && globalServerRunning.value) {
                try {
                    val updates = repository.getTelegramUpdates(config.token, globalLastUpdateId)
                    
                    if (updates.isNotEmpty()) {
                        for (update in updates) {
                            globalLastUpdateId = update.updateId + 1
                            val msg = update.message
                            
                            // Process valid text messages only
                            if (msg?.text != null) {
                                val senderName = "${msg.from?.firstName ?: ""} ${msg.from?.lastName ?: ""}".trim()
                                val senderId = msg.from?.id ?: 0L
                                val chatId = msg.chat.id
                                
                                addLog("Telegram IN [${chatId}]: de <$senderName>: \"${msg.text}\"", LogType.TG_IN)
                                
                                // 1. Save user message in DB
                                val userMessageEntity = BotMessageEntity(
                                    chatId = chatId,
                                    senderId = senderId,
                                    senderName = senderName,
                                    messageText = msg.text,
                                    isBotReply = false
                                )
                                repository.insertMessage(userMessageEntity)

                                // 2. Trigger AI Response using context history
                                addLog("IA pensando para <$senderName>...", LogType.AI_SYS)
                                val aiReply = try {
                                    repository.generateAiContent(
                                        userMessage = msg.text,
                                        systemPrompt = config.systemPrompt,
                                        temperature = config.temperature,
                                        chatId = chatId
                                    )
                                } catch (e: Exception) {
                                    "Erro ao gerar resposta com a IA: ${e.message}"
                                }

                                // 3. Send AI response back to user
                                addLog("Enviando resposta gerada para o Telegram...", LogType.INFO)
                                try {
                                    val sent = repository.sendTelegramMessage(config.token, chatId, aiReply)
                                    if (sent) {
                                        // 4. Save AI Reply in DB
                                        val aiMessageEntity = BotMessageEntity(
                                            chatId = chatId,
                                            senderId = finalBotDetails.id,
                                            senderName = finalBotDetails.firstName,
                                            messageText = aiReply,
                                            isBotReply = true
                                        )
                                        repository.insertMessage(aiMessageEntity)
                                        try {
                                            val previewText = if (aiReply.length > 120) aiReply.take(120) + "..." else aiReply
                                            sendPushNotification(
                                                title = "💬 Telegram: " + finalBotDetails.firstName,
                                                message = previewText,
                                                category = "messages"
                                            )
                                        } catch (e: Exception) {}
                                        addLog("Telegram OUT: Resposta enviada com sucesso!", LogType.TG_OUT)
                                    }
                                } catch (err: Exception) {
                                    val sendErr = err.localizedMessage ?: err.message ?: "Desconhecido"
                                    addLog("Erro ao enviar mensagem para Telegram: $sendErr", LogType.ERROR)
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    val polErr = e.localizedMessage ?: e.message ?: "Desconhecido"
                    addLog("Erro na escuta do servidor: $polErr", LogType.ERROR)
                    delay(5000) // Sleep 5s on error to prevent infinite busy spinning
                }
                delay(1000) // Delay 1s between updates
            }
        }
    }

    private suspend fun stopBotServer() {
        globalServerRunning.value = false
        globalPollingJob?.cancel()
        globalPollingJob = null
        repository.updateActiveState(false)
        addLog("Servidor interrompido. Bot Offline.", LogType.WARNING)
    }

    // --- On Device Test Chat Actions ---
    fun sendLocalMockMessage(text: String) {
        if (text.isBlank()) return

        viewModelScope.launch {
            try {
                val userMsg = BotMessageEntity(
                    chatId = 999999L, // Special chat id for local test
                    senderId = 1L,
                    senderName = "Você (Teste)",
                    messageText = text,
                    isBotReply = false
                )
                repository.insertMessage(userMsg)
                addLog("Mock Teste: $text", LogType.INFO)

                _isAiThinkingLocal.value = true
                
                // Retrieve config details for local simulation
                val config = configState.value ?: BotConfigEntity(token = "")
                
                // Generate content
                val aiResponse = repository.generateAiContent(
                    userMessage = text,
                    systemPrompt = config.systemPrompt,
                    temperature = config.temperature,
                    chatId = 999999L
                )

                val aiMsg = BotMessageEntity(
                    chatId = 999999L,
                    senderId = 999L,
                    senderName = "IA Bot (Teste)",
                    messageText = aiResponse,
                    isBotReply = true
                )
                repository.insertMessage(aiMsg)
                try {
                    val previewText = if (aiResponse.length > 120) aiResponse.take(120) + "..." else aiResponse
                    sendPushNotification(
                        title = "💬 IA Bot respondeu",
                        message = previewText,
                        category = "messages"
                    )
                } catch (e: Exception) {}
            } catch (e: Exception) {
                addLog("Erro na execução do Chat de testes local: ${e.message}", LogType.ERROR)
                val errorMsg = BotMessageEntity(
                    chatId = 999999L,
                    senderId = 999L,
                    senderName = "Sistema",
                    messageText = "Desculpe, ocorreu um erro de conexão: ${e.message}",
                    isBotReply = true
                )
                try { repository.insertMessage(errorMsg) } catch(dbErr: Exception){}
            } finally {
                _isAiThinkingLocal.value = false
            }
        }
    }

    fun clearLocalHistory() {
        viewModelScope.launch {
            // Clean Special local emulator chats or everything
            repository.clearAllMessages()
            addLog("Histórico de mensagens e log limpos no banco de dados.", LogType.WARNING)
        }
    }

    private val _translatedText = MutableStateFlow("")
    val translatedText: kotlinx.coroutines.flow.StateFlow<String> = _translatedText.asStateFlow()
    
    private val _isTranslating = MutableStateFlow(false)
    val isTranslating: kotlinx.coroutines.flow.StateFlow<Boolean> = _isTranslating.asStateFlow()

    fun translateText(text: String, targetLanguage: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _isTranslating.value = true
            try {
                val prompt = "Você é um tradutor profissional de IA de alta precisão. Traduza o texto fornecido pelo usuário para o idioma: $targetLanguage. Retorne somente a tradução exata final, sem nenhuns comentários externos prefixos ou explicações adicionais."
                val response = repository.generateAiContent(
                    userMessage = text,
                    systemPrompt = prompt,
                    temperature = 0.2f,
                    chatId = 888888L
                )
                _translatedText.value = response.trim()
                addLog("Tradução Realizada para $targetLanguage", LogType.INFO)
            } catch (e: Exception) {
                _translatedText.value = "Erro ao executar tradução: ${e.localizedMessage}"
                addLog("Falha na Tradução: ${e.localizedMessage}", LogType.ERROR)
            } finally {
                _isTranslating.value = false
            }
        }
    }

    // --- SIMULADOR DE ENTREVISTAS IA ---
    val allInterviews: StateFlow<List<com.example.data.database.BotInterviewEntity>> by lazy {
        repository.allInterviewsFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    }

    val interviewCargo = MutableStateFlow("Desenvolvedor Mobile Android")
    val interviewArea = MutableStateFlow("Tecnologia")
    val interviewNivel = MutableStateFlow("Pleno")

    val isInterviewRunning = MutableStateFlow(false)
    val interviewHistory = MutableStateFlow<List<InterviewChatMessage>>(emptyList())
    val interviewProgress = MutableStateFlow(0) // total questions asked (0 to 5)
    val isInterviewEvaluating = MutableStateFlow(false)
    val interviewResultModel = MutableStateFlow<com.example.data.database.BotInterviewEntity?>(null)
    val isRecruiterThinking = MutableStateFlow(false)

    fun startInterviewMatch() {
        val cargo = interviewCargo.value
        val area = interviewArea.value
        val nivel = interviewNivel.value

        interviewHistory.value = emptyList()
        interviewProgress.value = 1
        isInterviewRunning.value = true
        isInterviewEvaluating.value = false
        interviewResultModel.value = null
        isRecruiterThinking.value = true

        viewModelScope.launch {
            val systemPrompt = "Você é um Recrutador Profissional de RH experiente de uma grande empresa de tecnologia. Você está conduzindo uma entrevista de emprego virtual para o cargo de '$cargo' na área de '$area' no nível de senioridade '$nivel'. Seu objetivo é fazer uma pergunta de cada vez para que o candidato possa responder. Limite a entrevista a no máximo 5 perguntas no total. Faça perguntas técnicas pertinentes adicionadas de questões situacionais de mercado. Inicie agora mesmo com uma breve e elegante saudação de boas-vindas ao candidato e faça a primeira pergunta."
            
            // Generate first question
            val firstQuestion = try {
                repository.generateAiContent(
                    userMessage = "Olá, estou pronto para iniciar a entrevista.",
                    systemPrompt = systemPrompt,
                    temperature = 0.7f,
                    chatId = 777777L
                )
            } catch (e: Exception) {
                getLocalMockFirstQuestion(cargo, area, nivel)
            }

            interviewHistory.value = listOf(
                InterviewChatMessage(sender = "RECRUTADOR", text = firstQuestion)
            )
            isRecruiterThinking.value = false
        }
    }

    fun submitInterviewAnswer(answerText: String) {
        if (answerText.isBlank()) return
        val currentHistory = interviewHistory.value.toMutableList()
        currentHistory.add(InterviewChatMessage(sender = "CANDIDATO", text = answerText))
        interviewHistory.value = currentHistory

        val progress = interviewProgress.value
        if (progress >= 5) {
            // Evaluates and completes!
            evaluateAndFinishInterview()
        } else {
            // Ask next question
            interviewProgress.value = progress + 1
            isRecruiterThinking.value = true

            viewModelScope.launch {
                val cargo = interviewCargo.value
                val area = interviewArea.value
                val nivel = interviewNivel.value
                val systemPrompt = "Você é um Recrutador de RH para o cargo '$cargo' na área de '$area' no nível '$nivel'. Você já fez $progress perguntas. Esta será a pergunta número ${progress + 1}. Avalie criticamente e adapte sua próxima pergunta à resposta anterior do usuário. Não faça mais de uma pergunta e não responda você mesmo. Faça apenas a pergunta."
                val promptForGenerative = "Histórico de mensagens:\n" + currentHistory.joinToString("\n") { "${it.sender}: ${it.text}" } + "\n\nCandidato acabou de responder: '$answerText'. Por favor faça a próxima pergunta relevante para a entrevista."

                val nextQuestion = try {
                    repository.generateAiContent(
                        userMessage = promptForGenerative,
                        systemPrompt = systemPrompt,
                        temperature = 0.7f,
                        chatId = 777777L
                    )
                } catch (e: Exception) {
                    getLocalMockNextQuestion(cargo, area, nivel, progress + 1)
                }

                val updatedHistory = interviewHistory.value.toMutableList()
                updatedHistory.add(InterviewChatMessage(sender = "RECRUTADOR", text = nextQuestion))
                interviewHistory.value = updatedHistory
                isRecruiterThinking.value = false
            }
        }
    }

    private fun evaluateAndFinishInterview() {
        isInterviewRunning.value = false
        isInterviewEvaluating.value = true
        val currentHistory = interviewHistory.value

        viewModelScope.launch {
            val cargo = interviewCargo.value
            val area = interviewArea.value
            val nivel = interviewNivel.value

            val transcript = currentHistory.joinToString("\n") { "${it.sender}: ${it.text}" }
            
            val systemPrompt = "Você é o Diretor de Tecnologia e RH da empresa. Avalie a entrevista de emprego fictícia em português para o cargo '$cargo', área '$area' e nível '$nivel' com base apenas na conversa abaixo.\n" +
                    "Entrevista:\n$transcript\n\n" +
                    "Você deve gerar uma análise detalhada e retornar OBRIGATORIAMENTE um JSON válido com os seguintes campos inteiros de pontuação (de 0 a 100) e campos de texto:\n" +
                    "{\n" +
                    "  \"scoreGeneral\": 85,\n" +
                    "  \"scoreCommunication\": 90,\n" +
                    "  \"scoreClarity\": 80,\n" +
                    "  \"scoreTechnical\": 85,\n" +
                    "  \"scoreConfidence\": 85,\n" +
                    "  \"strengths\": \"Excelente conhecimento de arquitetura MVVM, comunicação fluida, boas práticas\",\n" +
                    "  \"improvements\": \"Poderia detalhar melhor testes unitários e gerenciar melhor a ansiedade técnica\",\n" +
                    "  \"recommendations\": \"Estudar JUnit, praticar exercícios de live coding e detalhar transições\"\n" +
                    "}\n" +
                    "Atenção: Não insira nenhuma formatação extra Markdown fora do JSON, apenas o JSON puro."

            var result: com.example.data.database.BotInterviewEntity? = null
            try {
                val jsonResponse = repository.generateAiContent(
                    userMessage = "Por favor, avalie a entrevista.",
                    systemPrompt = systemPrompt,
                    temperature = 0.4f,
                    chatId = 777777L
                )

                // Try parsing JSON response manually or using regex for safety
                val cleanJson = extractJsonContent(jsonResponse)
                val moshi = com.squareup.moshi.Moshi.Builder()
                    .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
                    .build()
                val adapter = moshi.adapter(InterviewEvaluationJson::class.java)
                val parsed = adapter.fromJson(cleanJson)
                if (parsed != null) {
                    result = com.example.data.database.BotInterviewEntity(
                        cargo = cargo,
                        area = area,
                        nivel = nivel,
                        completed = true,
                        scoreGeneral = parsed.scoreGeneral,
                        scoreCommunication = parsed.scoreCommunication,
                        scoreClarity = parsed.scoreClarity,
                        scoreTechnical = parsed.scoreTechnical,
                        scoreConfidence = parsed.scoreConfidence,
                        strengths = parsed.strengths,
                        improvements = parsed.improvements,
                        recommendations = parsed.recommendations,
                        chatHistoryJson = moshi.adapter(List::class.java).toJson(currentHistory.map { mapOf("sender" to it.sender, "text" to it.text) })
                    )
                }
            } catch (e: Exception) {
                Log.e("BotViewModel", "Error evaluating interview, falling back", e)
            }

            if (result == null) {
                // Fallback simulation metrics if API fails or returned invalid JSON
                result = generateMockEvaluation(cargo, area, nivel, currentHistory)
            }

            // Save results to Room SQL representation
            val insertedId = repository.saveInterview(result)
            interviewResultModel.value = result.copy(id = insertedId)
            isInterviewEvaluating.value = false
            
            addLog("💼 [Sucesso] Simulador de Entrevistas IA concluiu a avaliação para o cargo de $cargo ($nivel).", LogType.SUCCESS)
        }
    }

    private fun extractJsonContent(raw: String): String {
        val start = raw.indexOf("{")
        val end = raw.lastIndexOf("}")
        return if (start != -1 && end != -1 && end > start) {
            raw.substring(start, end + 1)
        } else {
            raw
        }
    }

    fun deleteInterviewItem(id: Long) {
        viewModelScope.launch {
            repository.deleteInterview(id)
            addLog("Histórico de Entrevista apagado com sucesso.", LogType.WARNING)
        }
    }

    // Direct helper functions to simulate recruiters on local fallback
    private fun getLocalMockFirstQuestion(cargo: String, area: String, nivel: String): String {
        return "Olá, seja muito bem-vindo! Identifiquei aqui que você está aplicando para a posição de $cargo ($nivel) na área de $area. Para começarmos, você poderia me contar um pouco sobre sua trajetória profissional e quais motivos te levaram a se candidatar a esta vaga?"
    }

    private fun getLocalMockNextQuestion(cargo: String, area: String, nivel: String, index: Int): String {
        return when (index) {
            2 -> "Excelente relato. Entrando em uma parte mais analítica: você poderia descrever um desafio técnico ou de projeto recente enfrentado por você, de que modo lidou com as limitações técnicas e qual foi o resultado final?"
            3 -> "Ótima colocação estratégica. Como profissional de nível $nivel, como você avalia a colaboração entre equipes multidisciplinares (arquitetura, produto, QA)? Pode dar um exemplo prático de como facilitou isso no passado?"
            4 -> "Entendi perfeitamente. Em termos práticos de mercado: se surgisse uma demanda urgente em produção com prazo extremamente apertado e indefinições técnicas no escopo, de que forma você priorizaria suas tarefas e garantiria a qualidade das entregas?"
            5 -> "Muito esclarecedor. E por último, quais são suas metas profissionais a curto e médio prazo de aprendizado e crescimento técnico na área de $area?"
            else -> "Obrigado pelas respostas. Por favor, aguarde enquanto calculamos o resultado detalhado de sua entrevista."
        }
    }

    private fun generateMockEvaluation(
        cargo: String,
        area: String,
        nivel: String,
        history: List<InterviewChatMessage>
    ): com.example.data.database.BotInterviewEntity {
        // Calculate dynamic scores based on interaction
        val userResponses = history.filter { it.sender == "CANDIDATO" }
        val totalLength = userResponses.sumOf { it.text.length }
        val answersCount = userResponses.size

        val averageLength = if (answersCount > 0) totalLength / answersCount else 0
        
        // Base score dynamic calculations
        val generalScore = (70 + (averageLength / 12).coerceAtMost(30))
        val commScore = (68 + (averageLength / 10).coerceAtMost(32))
        val clarityScore = (75 + (if (averageLength in 100..400) 25 else 10))
        val techScore = (70 + (if (nivel == "Sênior") 15 else 25))
        val confidenceScore = (72 + (answersCount * 5).coerceAtMost(25))

        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val chatJson = try {
            moshi.adapter(List::class.java).toJson(history.map { mapOf("sender" to it.sender, "text" to it.text) })
        } catch (_: Exception) {
            "[]"
        }

        return com.example.data.database.BotInterviewEntity(
            cargo = cargo,
            area = area,
            nivel = nivel,
            completed = true,
            scoreGeneral = generalScore,
            scoreCommunication = commScore,
            scoreClarity = clarityScore,
            scoreTechnical = techScore,
            scoreConfidence = confidenceScore,
            strengths = "Boa fluidez comunicativa, estruturação coesa de respostas e proatividade profissional.",
            improvements = "Poderia expandir mais a contextualização técnica das suas soluções e detalhar metodologias de qualidade.",
            recommendations = "Focar no estudo aprofundado de padrões de design sólidos (SOLID) e praticar oratória para reuniões técnicas com lideranças.",
            chatHistoryJson = chatJson
        )
    }

    override fun onCleared() {
        super.onCleared()
        try {
            globalServerRunning.value = false
            globalPollingJob?.cancel()
            globalPollingJob = null
            globalScope.cancel()
        } catch (e: Exception) {
            Log.e("BotViewModel", "Error cancelling polling scope: ${e.message}")
        }
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (e: Exception) {
            Log.e("BotViewModel", "Error shutting down TTS: ${e.message}")
        }
        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) {
            Log.e("BotViewModel", "Error releasing ToneGenerator: ${e.message}")
        }
    }
}

data class InterviewChatMessage(
    val sender: String, // "RECRUTADOR" or "CANDIDATO"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class InterviewEvaluationJson(
    val scoreGeneral: Int,
    val scoreCommunication: Int,
    val scoreClarity: Int,
    val scoreTechnical: Int,
    val scoreConfidence: Int,
    val strengths: String,
    val improvements: String,
    val recommendations: String
)

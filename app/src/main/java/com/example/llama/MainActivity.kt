package com.example.llama

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.arm.aichat.gguf.GgufMetadata
import com.arm.aichat.gguf.GgufMetadataReader
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

class MainActivity : AppCompatActivity() {

    // Android views
    private lateinit var ggufTv: TextView
    private lateinit var messagesRv: RecyclerView
    private lateinit var userInputEt: EditText
    private lateinit var userActionFab: FloatingActionButton
    private lateinit var serverStatusTv: TextView
    private lateinit var btnSettings: ImageButton
    private lateinit var btnNewChat: ImageButton
    private lateinit var btnHistory: ImageButton
    private lateinit var btnModel: ImageButton

    // Arm AI Chat inference engine
    private var engine: InferenceEngine? = null
    private var generationJob: Job? = null

    // Conversation states
    private var isModelReady = false
    private val messages = mutableListOf<Message>()
    private val lastAssistantMsg = StringBuilder()
    private val messageAdapter = MessageAdapter(messages)

    // Session state
    private var activeSession: ChatSession? = null
    private var currentModelPath: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        onBackPressedDispatcher.addCallback { Log.w(TAG, "Ignore back press for simplicity") }

        // Find views
        ggufTv = findViewById(R.id.gguf)
        messagesRv = findViewById(R.id.messages)
        messagesRv.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        messagesRv.adapter = messageAdapter
        messageAdapter.attachMarkwon(MessageAdapter.buildMarkwon(applicationContext))
        userInputEt = findViewById(R.id.user_input)
        userActionFab = findViewById(R.id.fab)
        serverStatusTv = findViewById(R.id.server_status)
        btnSettings = findViewById(R.id.btn_settings)
        btnNewChat = findViewById(R.id.btn_new_chat)
        btnHistory = findViewById(R.id.btn_history)
        btnModel = findViewById(R.id.btn_model)

        btnSettings.setOnClickListener { showSettingsDialog() }
        btnNewChat.setOnClickListener { startNewSession() }
        btnHistory.setOnClickListener { showHistoryDialog() }
        btnModel.setOnClickListener { getContent.launch(arrayOf("*/*")) }

        // Engine + API server + auto-load
        lifecycleScope.launch(Dispatchers.Default) {
            engine = AiChat.getInferenceEngine(applicationContext)

            // Apply generation settings
            engine?.setTemperature(Prefs.temperature(applicationContext).first())
            engine?.setContextSize(Prefs.contextSize(applicationContext).first())

            val port = Prefs.port(applicationContext).first()
            LlmForegroundService.start(applicationContext, port)
            withContext(Dispatchers.Main) {
                serverStatusTv.text = "OpenAI API: http://localhost:$port/v1"
            }

            Prefs.lastModelPath(applicationContext).first()?.let { path ->
                val file = File(path)
                if (file.exists()) loadModelAndSession(file)
            }
        }

        userActionFab.setOnClickListener {
            if (isModelReady) handleUserInput() else getContent.launch(arrayOf("*/*"))
        }
    }

    // ---------- Model loading ----------

    private suspend fun loadModelAndSession(modelFile: File) {
        try {
            Log.i(TAG, "Loading model: ${modelFile.path}")
            withContext(Dispatchers.Main) { userInputEt.hint = "Loading model..." }
            engine?.loadModel(modelFile.path)
            currentModelPath = modelFile.absolutePath
            Prefs.setLastModelPath(applicationContext, modelFile.absolutePath)
            engine?.setTemperature(Prefs.temperature(applicationContext).first())

            // System prompt (must be right after load)
            Prefs.systemPrompt(applicationContext).first().let {
                if (it.isNotBlank()) engine?.setSystemPrompt(it)
            }

            // Restore active session if its model matches
            val sessionId = Prefs.activeSessionId(applicationContext).first()
            val session = sessionId?.let { SessionStore.load(applicationContext, it) }
            if (session != null && session.modelPath == modelFile.absolutePath) {
                for ((role, content) in session.messages) {
                    engine?.replayMessage(role, content)
                }
                activeSession = session
                withContext(Dispatchers.Main) {
                    messages.clear()
                    session.messages.forEach { (role, content) ->
                        messages.add(Message(UUID.randomUUID().toString(), content, role == "user"))
                    }
                    messageAdapter.notifyDataSetChanged()
                }
            } else {
                activeSession = null
                Prefs.setActiveSessionId(applicationContext, null)
            }

            withContext(Dispatchers.Main) {
                isModelReady = true
                ggufTv.text = "Loaded model: ${modelFile.name}\n(Ready for chat and API clients)"
                userInputEt.hint = "Type and send a message!"
                userInputEt.isEnabled = true
                userActionFab.setImageResource(R.drawable.outline_send_24)
                userActionFab.isEnabled = true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model", e)
            withContext(Dispatchers.Main) {
                isModelReady = false
                ggufTv.text = "❌ Failed to load model:\n${e.message}"
                userInputEt.hint = "Tap folder to pick GGUF"
                userActionFab.setImageResource(R.drawable.outline_folder_open_24)
                Toast.makeText(this@MainActivity, "Model load failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val getContent = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { handleSelectedModel(it) } }

    private fun handleSelectedModel(uri: Uri) {
        userActionFab.isEnabled = false
        userInputEt.hint = "Parsing GGUF..."
        ggufTv.text = "Parsing metadata..."

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val metadata = contentResolver.openInputStream(uri)?.use {
                    GgufMetadataReader.create().readStructuredMetadata(it)
                } ?: throw IllegalStateException("Could not open file.")
                withContext(Dispatchers.Main) { ggufTv.text = metadata.toString() }

                val modelName = metadata.filename() + FILE_EXTENSION_GGUF
                val modelFile = contentResolver.openInputStream(uri)?.use { input ->
                    ensureModelFile(modelName, input)
                } ?: throw IllegalStateException("Could not read file.")

                // Unload previous model if loaded, then load the new one
                if (isModelReady) {
                    runCatching { engine?.cleanUp() }
                }
                loadModelAndSession(modelFile)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Switched to ${modelFile.name}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Model switch failed", e)
                withContext(Dispatchers.Main) {
                    userActionFab.isEnabled = true
                    Toast.makeText(this@MainActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private suspend fun ensureModelFile(modelName: String, input: InputStream) =
        withContext(Dispatchers.IO) {
            File(ensureModelsDirectory(), modelName).also { file ->
                if (!file.exists()) {
                    withContext(Dispatchers.Main) { userInputEt.hint = "Copying file..." }
                    FileOutputStream(file).use { input.copyTo(it) }
                }
            }
        }

    // ---------- Sessions ----------

    private fun startNewSession() {
        if (currentModelPath == null) {
            Toast.makeText(this, "Load a model first", Toast.LENGTH_SHORT).show()
            return
        }
        val session = SessionStore.newSession(currentModelPath!!)
        lifecycleScope.launch {
            SessionStore.save(applicationContext, session)
            Prefs.setActiveSessionId(applicationContext, session.id)
            activeSession = session
            messages.clear()
            messageAdapter.notifyDataSetChanged()
            // Reset model context for the fresh session
            if (isModelReady) {
                runCatching { engine?.cleanUp() }
                loadModelAndSession(File(currentModelPath!!))
            }
            Toast.makeText(this@MainActivity, "New chat started", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showHistoryDialog() {
        lifecycleScope.launch {
            val sessions = SessionStore.list(applicationContext)
            withContext(Dispatchers.Main) {
                if (sessions.isEmpty()) {
                    Toast.makeText(this@MainActivity, "No saved chats yet", Toast.LENGTH_SHORT).show()
                    return@withContext
                }
                val titles = sessions.map { "${it.title}  (${it.messages.size / 2} turns)" }.toTypedArray()
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Chat history")
                    .setItems(titles) { _, which -> openSession(sessions[which]) }
                    .setNeutralButton("Close", null)
                    .show()
            }
        }
    }

    private fun openSession(session: ChatSession) {
        lifecycleScope.launch {
            Prefs.setActiveSessionId(applicationContext, session.id)
            activeSession = session
            if (isModelReady && currentModelPath == session.modelPath) {
                // Replay into fresh model context
                runCatching { engine?.cleanUp() }
                loadModelAndSession(File(session.modelPath))
            } else {
                messages.clear()
                session.messages.forEach { (role, content) ->
                    messages.add(Message(UUID.randomUUID().toString(), content, role == "user"))
                }
                messageAdapter.notifyDataSetChanged()
            }
        }
    }

    private suspend fun persistSession(userMsg: String, assistantMsg: String) {
        val model = currentModelPath ?: return
        val existing = activeSession ?: SessionStore.newSession(model).also {
            SessionStore.save(applicationContext, it)
            Prefs.setActiveSessionId(applicationContext, it.id)
        }
        val title = if (existing.title == "New chat" && existing.messages.isEmpty())
            userMsg.take(40) else existing.title
        val updated = existing.copy(
            title = title,
            messages = existing.messages + listOf("user" to userMsg, "assistant" to assistantMsg)
        )
        activeSession = updated
        SessionStore.save(applicationContext, updated)
    }

    // ---------- Settings ----------

    private fun showSettingsDialog() {
        lifecycleScope.launch {
            val port = Prefs.port(applicationContext).first()
            val autoStart = Prefs.autoStart(applicationContext).first()
            val temp = Prefs.temperature(applicationContext).first()
            val maxTokens = Prefs.maxTokens(applicationContext).first()
            val ctxSize = Prefs.contextSize(applicationContext).first()
            val sysPrompt = Prefs.systemPrompt(applicationContext).first()

            withContext(Dispatchers.Main) {
                val view = layoutInflater.inflate(R.layout.dialog_settings, null)
                val etPort = view.findViewById<EditText>(R.id.et_port)
                val cbAuto = view.findViewById<SwitchCompat>(R.id.cb_autostart)
                val etTemp = view.findViewById<EditText>(R.id.et_temperature)
                val etMaxTok = view.findViewById<EditText>(R.id.et_max_tokens)
                val etCtx = view.findViewById<EditText>(R.id.et_context_size)
                val etSys = view.findViewById<EditText>(R.id.et_system_prompt)

                etPort.setText(port.toString())
                cbAuto.isChecked = autoStart
                etTemp.setText(temp.toString())
                etMaxTok.setText(maxTokens.toString())
                etCtx.setText(ctxSize.toString())
                etSys.setText(sysPrompt)

                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Settings & OpenAI API")
                    .setView(view)
                    .setPositiveButton("Save") { _, _ ->
                        val newPort = etPort.text.toString().toIntOrNull() ?: 2345
                        val newTemp = etTemp.text.toString().toFloatOrNull() ?: 0.3f
                        val newMax = etMaxTok.text.toString().toIntOrNull() ?: 512
                        val newCtx = etCtx.text.toString().toIntOrNull() ?: 8192
                        lifecycleScope.launch {
                            Prefs.setPort(applicationContext, newPort)
                            Prefs.setAutoStart(applicationContext, cbAuto.isChecked)
                            Prefs.setTemperature(applicationContext, newTemp)
                            Prefs.setMaxTokens(applicationContext, newMax)
                            Prefs.setContextSize(applicationContext, newCtx)
                            Prefs.setSystemPrompt(applicationContext, etSys.text.toString())
                            engine?.setTemperature(newTemp)
                            engine?.setContextSize(newCtx)
                            LlmForegroundService.start(applicationContext, newPort)
                            serverStatusTv.text = "OpenAI API: http://localhost:$newPort/v1"
                            Toast.makeText(this@MainActivity, "Settings saved", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    // ---------- Chat ----------

    private fun handleUserInput() {
        userInputEt.text.toString().also { userMsg ->
            if (userMsg.isEmpty()) {
                Toast.makeText(this, "Input message is empty!", Toast.LENGTH_SHORT).show()
            } else {
                userInputEt.text = null
                userInputEt.isEnabled = false
                userActionFab.isEnabled = false

                messages.add(Message(UUID.randomUUID().toString(), userMsg, true))
                lastAssistantMsg.clear()
                messages.add(Message(UUID.randomUUID().toString(), "", false))

                generationJob = lifecycleScope.launch(Dispatchers.Default) {
                    val maxTokens = Prefs.maxTokens(applicationContext).first()
                    val eng = engine
                    if (eng == null) return@launch
                    eng.sendUserPrompt(userMsg, maxTokens)
                        .onCompletion {
                            withContext(Dispatchers.Main) {
                                persistSession(userMsg, lastAssistantMsg.toString())
                                userInputEt.isEnabled = true
                                userActionFab.isEnabled = true
                            }
                        }.collect { token ->
                            withContext(Dispatchers.Main) {
                                val messageCount = messages.size
                                check(messageCount > 0 && !messages[messageCount - 1].isUser)
                                messages.removeAt(messageCount - 1).copy(
                                    content = lastAssistantMsg.append(token).toString()
                                ).let { messages.add(it) }
                                messageAdapter.notifyItemChanged(messages.size - 1)
                            }
                        }
                }
            }
        }
    }

    private fun ensureModelsDirectory() =
        File(filesDir, DIRECTORY_MODELS).also {
            if (it.exists() && !it.isDirectory) { it.delete() }
            if (!it.exists()) { it.mkdir() }
        }

    override fun onStop() {
        generationJob?.cancel()
        super.onStop()
    }

    override fun onDestroy() {
        engine?.destroy()
        super.onDestroy()
    }

    companion object {
        private val TAG = MainActivity::class.java.simpleName
        private const val DIRECTORY_MODELS = "models"
        private const val FILE_EXTENSION_GGUF = ".gguf"
    }
}

fun GgufMetadata.filename() = when {
    basic.name != null -> basic.name + (basic.sizeLabel?.let { "-$it" } ?: "")
    architecture?.architecture != null -> "${architecture?.architecture}-${System.currentTimeMillis()}"
    else -> "model-${System.currentTimeMillis()}"
}

package com.example.llama

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class LlmForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: InferenceEngine? = null
    private var server: OpenAiServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val port = intent?.getIntExtra(EXTRA_PORT, 2345) ?: 2345

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Local LLM running")
            .setContentText("OpenAI API on port $port")
            .setSmallIcon(android.R.drawable.ic_menu_send)
            .setOngoing(true)
            .build()
        startForeground(NOTIF_ID, notification)

        scope.launch {
            try {
                engine = AiChat.getInferenceEngine(applicationContext)

                // Auto-load last model if available
                val lastPath = Prefs.lastModelPath(applicationContext).first()
                if (!lastPath.isNullOrEmpty() && File(lastPath).exists()) {
                    Log.i(TAG, "Auto-loading model: $lastPath")
                    engine!!.loadModel(lastPath)
                    server = OpenAiServer(applicationContext, { engine }, port).apply {
                        setModelName(File(lastPath).nameWithoutExtension)
                        start()
                    }
                    Log.i(TAG, "Server started on port $port with model ${File(lastPath).name}")
                } else {
                    server = OpenAiServer(applicationContext, { engine }, port).apply { start() }
                    Log.i(TAG, "Server started on port $port (no model loaded yet)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Service init failed", e)
            }
        }
        return START_STICKY
    }

    fun server(): OpenAiServer? = server
    fun engine(): InferenceEngine? = engine

    override fun onDestroy() {
        server?.shutdownServer()
        engine?.destroy()
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Local LLM", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "LlmForegroundService"
        private const val CHANNEL_ID = "llm_service"
        private const val NOTIF_ID = 1
        const val EXTRA_PORT = "port"

        fun start(context: Context, port: Int = 2345) {
            val intent = Intent(context, LlmForegroundService::class.java).putExtra(EXTRA_PORT, port)
            context.startForegroundService(intent)
        }
    }
}

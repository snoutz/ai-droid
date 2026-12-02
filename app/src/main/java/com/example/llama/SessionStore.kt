package com.example.llama

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ChatSession(
    val id: String,
    val title: String,
    val modelPath: String,
    val createdAt: Long,
    val messages: List<Pair<String, String>> // (role, content) role in system/user/assistant
)

object SessionStore {
    private fun dir(context: Context) = File(context.filesDir, "sessions").apply { mkdirs() }

    private fun file(context: Context, id: String) = File(dir(context), "$id.json")

    suspend fun save(context: Context, session: ChatSession) = withContext(Dispatchers.IO) {
        val obj = JSONObject()
            .put("id", session.id)
            .put("title", session.title)
            .put("modelPath", session.modelPath)
            .put("createdAt", session.createdAt)
            .put("messages", JSONArray().also { arr ->
                session.messages.forEach { (role, content) ->
                    arr.put(JSONObject().put("role", role).put("content", content))
                }
            })
        file(context, session.id).writeText(obj.toString())
    }

    suspend fun list(context: Context): List<ChatSession> = withContext(Dispatchers.IO) {
        dir(context).listFiles { f -> f.extension == "json" }
            ?.mapNotNull { runCatching { loadFile(it) }.getOrNull() }
            ?.sortedByDescending { it.createdAt }
            ?: emptyList()
    }

    suspend fun load(context: Context, id: String): ChatSession? = withContext(Dispatchers.IO) {
        val f = file(context, id)
        if (f.exists()) runCatching { loadFile(f) }.getOrNull() else null
    }

    suspend fun delete(context: Context, id: String) = withContext(Dispatchers.IO) {
        file(context, id).delete()
    }

    fun newSession(modelPath: String, title: String = "New chat"): ChatSession =
        ChatSession(UUID.randomUUID().toString(), title, modelPath, System.currentTimeMillis(), emptyList())

    private fun loadFile(f: File): ChatSession {
        val obj = JSONObject(f.readText())
        val msgs = mutableListOf<Pair<String, String>>()
        val arr = obj.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            msgs.add(m.getString("role") to m.getString("content"))
        }
        return ChatSession(
            obj.getString("id"),
            obj.getString("title"),
            obj.getString("modelPath"),
            obj.getLong("createdAt"),
            msgs
        )
    }
}

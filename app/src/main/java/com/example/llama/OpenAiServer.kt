package com.example.llama

import android.content.Context
import com.arm.aichat.InferenceEngine
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class OpenAiServer(
    private val context: Context,
    private val engineProvider: () -> InferenceEngine?,
    port: Int
) : NanoHTTPD("0.0.0.0", port) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var modelName = "local-model"

    fun setModelName(name: String) { modelName = name }

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri
        return try {
            when {
                path == "/v1/models" || path == "/v1/models/" -> jsonOk(
                    JSONObject().put("object", "list").put("data", JSONArray().put(
                        JSONObject()
                            .put("id", modelName)
                            .put("object", "model")
                            .put("created", System.currentTimeMillis() / 1000)
                            .put("owned_by", "local")
                    ))
                )
                path.endsWith("/chat/completions") && session.method == Method.POST -> handleChat(session)
                path == "/health" || path == "/" -> jsonOk(JSONObject().put("status", "ok"))
                else -> newJsonResponse(Response.Status.NOT_FOUND, JSONObject().put("error", "not found: $path"))
            }
        } catch (e: Exception) {
            newJsonResponse(Response.Status.INTERNAL_ERROR, JSONObject().put("error", e.message ?: "error"))
        }
    }

    private fun handleChat(session: IHTTPSession): Response {
        val engine = engineProvider()
            ?: return newJsonResponse(Response.Status.SERVICE_UNAVAILABLE,
                JSONObject().put("error", "model not loaded"))

        val bodyMap = HashMap<String, String>()
        session.parseBody(bodyMap)
        val body = JSONObject(bodyMap["postData"] ?: "{}")
        val stream = body.optBoolean("stream", false)
        val messages = body.optJSONArray("messages") ?: JSONArray()
        val maxTokens = body.optInt("max_tokens", 512)

        // Build prompt from messages (simple concat; last user message is the prompt)
        val sb = StringBuilder()
        var lastUser = ""
        for (i in 0 until messages.length()) {
            val m = messages.getJSONObject(i)
            val role = m.optString("role")
            val content = m.optString("content")
            when (role) {
                "system" -> sb.append("<|im_start|>system\n$content<|im_end|>\n")
                "user" -> { sb.append("<|im_start|>user\n$content<|im_end|>\n"); lastUser = content }
                "assistant" -> sb.append("<|im_start|>assistant\n$content<|im_end|>\n")
            }
        }
        sb.append("<|im_start|>assistant\n")

        if (stream) {
            val response = newChunkedResponse(Response.Status.OK, "text/event-stream", object : java.io.InputStream() {
                private val queue = java.util.concurrent.LinkedBlockingQueue<String?>()
                private var buf = ""
                init {
                    scope.launch {
                        try {
                            engine.sendUserPrompt(lastUser, maxTokens).collectLatest { token ->
                                val chunk = JSONObject()
                                    .put("id", "chatcmpl-local")
                                    .put("object", "chat.completion.chunk")
                                    .put("created", System.currentTimeMillis() / 1000)
                                    .put("model", modelName)
                                    .put("choices", JSONArray().put(JSONObject()
                                        .put("index", 0)
                                        .put("delta", JSONObject().put("content", token))
                                        .put("finish_reason", JSONObject.NULL)))
                                queue.put("data: $chunk\n\n")
                            }
                            queue.put("data: [DONE]\n\n")
                            queue.put(null)
                        } catch (e: Exception) {
                            queue.put(null)
                        }
                    }
                }
                override fun read(): Int {
                    if (buf.isEmpty()) {
                        val line = queue.take() ?: return -1
                        buf = line
                    }
                    val c = buf[0].code
                    buf = buf.substring(1)
                    return c
                }
            })
            response.addHeader("Cache-Control", "no-cache")
            return response
        }

        // Non-streaming: collect full response
        val full = StringBuilder()
        kotlinx.coroutines.runBlocking {
            engine.sendUserPrompt(lastUser, maxTokens).collectLatest { full.append(it) }
        }
        return jsonOk(JSONObject()
            .put("id", "chatcmpl-local")
            .put("object", "chat.completion")
            .put("created", System.currentTimeMillis() / 1000)
            .put("model", modelName)
            .put("choices", JSONArray().put(JSONObject()
                .put("index", 0)
                .put("message", JSONObject().put("role", "assistant").put("content", full.toString()))
                .put("finish_reason", "stop")))
            .put("usage", JSONObject()
                .put("prompt_tokens", 0)
                .put("completion_tokens", 0)
                .put("total_tokens", 0)))
    }

    private fun newJsonResponse(status: Response.Status, obj: JSONObject): Response =
        newFixedLengthResponse(status, "application/json", obj.toString())

    private fun jsonOk(obj: JSONObject) = newJsonResponse(Response.Status.OK, obj)

    fun shutdownServer() {
        scope.cancel()
        stop()
    }
}

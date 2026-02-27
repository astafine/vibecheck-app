package com.example.vibecheck // 1. This MUST be the first line

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo // 2. Needed for 'source'

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

private val client = OkHttpClient()

class MyAccessibilityService : AccessibilityService() {
    private val seenMessages = mutableSetOf<String>()
    private var currentTypingBuffer = ""

    // ADD THESE TWO LINES HERE:
    private var lastResponseText = ""
    private var lastResponseTime: Long = 0

    private fun sendToServer(app: String, type: String, content: String) {
        val url = "http://10.0.2.2:8000/log" // 10.0.2.2 is 'localhost' for emulators

        val json = """
        {
            "app": "$app",
            "type": "$type",
            "content": "${content.replace("\"", "\\\"")}",
            "timestamp": "${System.currentTimeMillis()}"
        }
    """.trimIndent()

        val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(url).post(body).build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                // Log.e("VibeCheck", "Server Error: ${e.message}")
            }
            override fun onResponse(call: Call, response: Response) {
                response.close()
            }
        })
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val currentApp = event.packageName?.toString() ?: ""

        val appsToWatch = listOf(
            "com.openai.chatgpt",
            "com.facebook.orca",
            "com.whatsapp",
            "com.android.chrome",
            "com.instagram.android",
            "com.google.android.apps.messaging"
        )

        if (appsToWatch.contains(currentApp)) {
            // 1. RELAX THE FILTER: Remove 'isImportantEvent' for ChatGPT
            // This ensures we catch the moment the AI finishes typing.
            val rootNode = try {
                rootInActiveWindow
            } catch (e: Exception) {
                null
            }

            if (rootNode != null) {
                scrapeAllText(rootNode)
                rootNode.recycle()
            }
        }
    }

    private fun scrapeAllText(node: AccessibilityNodeInfo) {
        val text = node.text?.toString() ?: ""
        val className = node.className?.toString() ?: ""
        val pkgName = node.packageName?.toString() ?: ""
        if (text.isNotEmpty()) {
            if (pkgName.contains("chatgpt")) {

                // 1. IS IT THE INPUT BOX? (Capture what you are typing)
                if (className.contains("EditText")) {
                    if (text != "Type a message") {
                        currentTypingBuffer = text
                    }
                    return
                }

                // 2. IS IT YOUR SENT MESSAGE? (Check against buffer)
                // If the text matches exactly what we just typed, it's a "SENT" message
                if (currentTypingBuffer.isNotEmpty() && text.equals(currentTypingBuffer, ignoreCase = true)) {
                    if (!seenMessages.contains("SENT_$text")) { // Unique key
                        Log.d("VibeCheck", "SENT (USER): $text")
                        sendToServer(pkgName, "SENT", text)
                        seenMessages.add("SENT_$text")
                    }
                    return // EXIT early so it doesn't get logged as RECEIVED
                }

                // 3. IS IT AI OUTPUT? (Everything else)
                val noise = listOf("Type a message", "ChatGPT", "2026", "PM", "AM", "•")
                if (!noise.any { text.contains(it, ignoreCase = true) }) {

                    // Stability Logic for streaming text
                    if (text != lastResponseText) {
                        lastResponseText = text
                        lastResponseTime = System.currentTimeMillis()
                    } else {
                        val silenceDuration = System.currentTimeMillis() - lastResponseTime

                        // If stable for 2 seconds and NOT the same as our SENT buffer
                        if (silenceDuration > 2000 && !text.equals(currentTypingBuffer, ignoreCase = true)) {
                            if (!seenMessages.contains("RECEIVED_$text")) {
                                Log.d("VibeCheck", "RECEIVED (AI FINAL): $text")
                                sendToServer(pkgName, "RECEIVED", text)
                                seenMessages.add("RECEIVED_$text")
                                // Optional: clear buffer once answer is received
                                // currentTypingBuffer = ""
                            }
                        }
                    }
                }
            }
            // 1. If it's the EditText, just update our buffer (Don't log yet!)
            if (className.contains("EditText")) {
                currentTypingBuffer = text
                return // Stop here
            }

            // 2. TRIGGER: Only log the buffer when we see "Sent" or "Delivered"
            if (text.equals("Sent", ignoreCase = true) || text.equals("Delivered", ignoreCase = true)) {
                if (currentTypingBuffer.isNotEmpty() && currentTypingBuffer != "Type a message…") {
                    Log.d("VibeCheck", "FINAL MESSAGE SENT: $currentTypingBuffer")
                    sendToServer(pkgName, "SENT", text)

                    // Clear the buffer so we don't log the same message twice
                    currentTypingBuffer = ""
                }
                return
            }

            // 3. (Optional) Still log incoming messages from the other person
            // We know it's incoming if it's NOT in our buffer and NOT a system word
            val noise = listOf("Type a message…", "Sent", "Delivered", "9:10 PM")
            if (!noise.contains(text) && text != currentTypingBuffer) {
                // Use your seenMessages logic here to prevent repeats of incoming chats
                if (!seenMessages.contains(text)) {
                    Log.d("VibeCheck", "RECEIVED: $text")
                    sendToServer(pkgName, "RECEIVED", text)
                    seenMessages.add(text)
                }
            }
        }

        // Recursion for children
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            child?.let {
                scrapeAllText(it)
                it.recycle()
            }
        }
    }

    override fun onInterrupt() {
        // Required, can stay empty
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d("VibeCheck", "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!")
        Log.d("VibeCheck", "THE SERVICE IS CONNECTED AND LIVE")
        Log.d("VibeCheck", "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!")
    }
}
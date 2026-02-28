package com.example.vibecheck // 1. This MUST be the first line

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo // 2. Needed for 'source'
import android.os.Handler
import android.os.Looper
import android.graphics.Rect

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

private val client = OkHttpClient()

class MyAccessibilityService : AccessibilityService() {
    private val seenMessages = mutableSetOf<String>()
    private var currentTypingBuffer = ""
    private val seenContentSignatures = HashSet<Int>()

    // ADD THESE TWO LINES HERE:
    private var lastResponseText = ""
    private var lastResponseTime: Long = 0

    private val handler = Handler(Looper.getMainLooper())
    private var runnable: Runnable? = null

    // A simple helper to generate a unique ID for a piece of text
    private fun getSignature(app: String, content: String): Int {
        return (app + content).hashCode()
    }

    private fun sendToServer(app: String, type: String, content: String) {
        val signature = getSignature(app, content)
        // If we've seen this exact text in this exact app before, skip it
        if (seenContentSignatures.contains(signature)) return
        // Otherwise, save it and send it
        seenContentSignatures.add(signature)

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
    private fun dfs(
        node: AccessibilityNodeInfo?,
        pkgName: String,
        searchTerms: MutableList<String>,
        receivedMessages: MutableList<String>,
        sentMessages: MutableList<String>
    ) {
        if (node == null) return

        val text = node.text?.toString()
        val resourceId = node.viewIdResourceName ?: ""
        val className = node.className?.toString() ?: ""

        if (!text.isNullOrBlank()) {
            // --- LOGIC FOR CHROME ---
            if (pkgName.contains("com.android.chrome")) {
                if (resourceId.contains("url_bar") || resourceId.contains("search_box")) {
                    searchTerms.add(text)
                } else {
                    receivedMessages.add(text)
                }
            }
            // --- LOGIC FOR MESSENGER (com.facebook.orca) ---
            else if (pkgName.contains("com.facebook.orca")) {
                val rect = android.graphics.Rect()
                node.getBoundsInScreen(rect)
                val screenWidth = resources.displayMetrics.widthPixels

                // 1. Is it the typing area? (Usually SENT)
                if (className.contains("EditText")) {
                    sentMessages.add(text)
                }
                // 2. Is it a message bubble? Check horizontal position
                else if (rect.left > screenWidth / 2) {
                    sentMessages.add(text) // Right side = Me
                } else {
                    receivedMessages.add(text) // Left side = Them
                }
            }
            // --- DEFAULT LOGIC FOR OTHER APPS ---
            else {
                receivedMessages.add(text)
            }
        }

        for (i in 0 until node.childCount) {
            dfs(node.getChild(i), pkgName, searchTerms, receivedMessages, sentMessages)
        }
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

        // Only proceed if it's an app we care about
        if (!appsToWatch.any { currentApp.contains(it) }) return

        // DEBOUNCE: Cancel the previous capture if a new event happens quickly
        runnable?.let { handler.removeCallbacks(it) }

        runnable = Runnable {
            val rootNode = try { rootInActiveWindow } catch (e: Exception) { null } ?: return@Runnable

            val searched = mutableListOf<String>()
            val received = mutableListOf<String>()
            val sent = mutableListOf<String>()

            // 1. Run the unified DFS (Pass the currentApp so it knows which logic to use)
            dfs(rootNode, currentApp, searched, received, sent)

            // 2. Handle SEARCHED (Mainly for Chrome)
            if (searched.isNotEmpty()) {
                val fullSearch = searched.distinct().joinToString(" ")
                sendToServer(currentApp, "SEARCHED", fullSearch)
            }

            // 3. Handle SENT (For Messenger/WhatsApp/ChatGPT)
            if (sent.isNotEmpty()) {
                val fullSent = sent.distinct().joinToString("\n").trim()
                if (fullSent.isNotEmpty()) {
                    sendToServer(currentApp, "SENT", fullSent)
                }
            }

            // 4. Handle RECEIVED (For everything else)
            if (received.isNotEmpty()) {
                val fullReceived = received.distinct().joinToString("\n").trim()
                // Filter out tiny fragments or system noise
                if (fullReceived.length > 5) {
                    sendToServer(currentApp, "RECEIVED", fullReceived)
                }
            }

            rootNode.recycle()
        }

        // Wait 1 second of "silence" before triggering the scrape
        // This allows the UI to settle (e.g., after scrolling or typing)
        handler.postDelayed(runnable!!, 1000)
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
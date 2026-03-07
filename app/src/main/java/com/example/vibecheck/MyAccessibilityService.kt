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

    private var lastSender = "Unknown"
    private var lastTime = "Unknown"
    private fun getSignature(app: String, type: String, content: String): Int {
        return (app + type + content).hashCode()
    }

    private fun sendToServer(
        app: String,
        type: String,
        content: String,
        sender: String = "N/A",  // Default value if not provided
        chatTime: String = "N/A" // Default value if not provided
    ) {
        // 1. Check for duplicates using the full context
        val signature = (app + type + content + sender).hashCode()
        if (seenContentSignatures.contains(signature)) return
        seenContentSignatures.add(signature)

        // 2. Build the JSON Object
        val jsonObject = org.json.JSONObject().apply {
            put("app", app)
            put("type", type)
            put("sender", sender)
            put("chat_time", chatTime)
            put("content", content)
            put("timestamp", System.currentTimeMillis())
        }

        val jsonString = jsonObject.toString()
        val body = jsonString.toRequestBody("application/json; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url("http://10.0.2.2:8000/log")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                android.util.Log.e("VIBE_DEBUG", "Network Error: ${e.message}")
            }
            override fun onResponse(call: Call, response: Response) {
                response.close()
            }
        })
    }
    private fun dfs(
        node: AccessibilityNodeInfo?,
        pkgName: String,
        searched: MutableList<String>,
        received: MutableList<String>,
        sent: MutableList<String>,
        messengerLogs: MutableList<Triple<String, String, String>>
    ) {
        if (node == null) return

        val text = node.text?.toString()?.trim() ?: ""
        val resourceId = node.viewIdResourceName ?: ""
        val className = node.className?.toString() ?: ""

        if (text.isNotEmpty()) {
            if (pkgName.contains("chrome")) {
                if (resourceId.contains("url_bar") || resourceId.contains("search_box")) {
                    searched.add(text)
                } else {
                    received.add(text)
                }
            }
            else if (pkgName.contains("orca") || pkgName.contains("facebook")) {
                val timeRegex = Regex(".*\\d{1,2}:\\d{2}\\s?(AM|PM).*|.*(MON|TUE|WED|THU|FRI|SAT|SUN).*")
                when {
                    // 1. Capture Time
                    timeRegex.matches(text) -> {
                        lastTime = text
                    }

                    // 2. Capture Name (Header)
                    resourceId.contains("message_sender_name") -> {
                        lastSender = text
                    }

                    // --- Inside your DFS Function ---
                    else -> {
                        val rect = android.graphics.Rect()
                        node.getBoundsInScreen(rect)
                        val screenWidth = resources.displayMetrics.widthPixels

                        // 1. Ghost Filter (Wide nodes are system noise)
                        val isWideNode = rect.width() > (screenWidth * 0.70)
                        val width = rect.width()
                        val left = rect.left
                        val right = rect.right
                        android.util.Log.d("VIBECHECK", "isWideNode:$width, $screenWidth, $text, left:$left, right:$right")

                        if (text.isNotEmpty() && !isWideNode) {
                            // 2. STICK TO PURE MATH
                            // Anything starting in the left 45% of the screen is THE PERSON WE ARE TALKING TO.
                            val isRightSide = rect.left > (screenWidth * 0.45)
                            val isLeftSide = rect.left < (screenWidth * 0.25)
                            // 3. LOG FOR TRUTH
                            val sideLabel = if (isRightSide) "RIGHT" else "LEFT"
                            android.util.Log.d("VIBECHECK", "[ACTUAL] $sideLabel | L:${rect.left} W:${rect.width()} | Text: $text")

                            // 4. Assign Sender
                            val actualSender = if (isRightSide) {
                                "Me"
                            } else {
                                // Use the last detected sender name for the left side
                                if (lastSender == "Me" || lastSender == "Unknown") "Them" else lastSender
                            }

                            // 5. Clean text for the database
                            val cleanText = text.replace(Regex("^[A-Z][a-z]+,\\s"), "").trim()

                            val noise = listOf("Active Now", "Delivered", "Sent", "Seen", "Type a message", "Message")
                            if (!noise.contains(cleanText) && !timeRegex.matches(cleanText) && cleanText != lastSender) {
                                messengerLogs.add(Triple(cleanText, actualSender, lastTime))
                            }
                        }
                    }

                }
            }
            else {
                received.add(text)
            }
        }

        for (i in 0 until node.childCount) {
            dfs(node.getChild(i), pkgName, searched, received, sent, messengerLogs)
        }
    }

    // Add these as class-level variables
    private var lastChatId = ""
    private var isFirstScanForChat = true

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // 1. Always check the current mode first
        val prefs = getSharedPreferences("VibeCheckPrefs", MODE_PRIVATE)
        val mode = prefs.getString("USER_MODE", "NONE")

        // 2. THE ULTIMATE BLOCKER:
        // If it's NOT a child, stop immediately.
        // This protects the parent even if they accidentally flip the toggle.
        if (mode != "CHILD") {
            return
        }


        val currentApp = event.packageName?.toString() ?: ""
        val appsToWatch = listOf("com.openai.chatgpt", "com.facebook.orca", "com.whatsapp", "com.android.chrome")

        if (!appsToWatch.any { currentApp.contains(it) }) return

        runnable?.let { handler.removeCallbacks(it) }

        runnable = Runnable {
            val rootNode = try { rootInActiveWindow } catch (e: Exception) { null } ?: return@Runnable

            // 1. IMPROVED CHAT DETECTION (Messenger specific)
            if (currentApp.contains("orca")) {
                val currentChatTitle = findChatTitle(rootNode)
                if (currentChatTitle != lastChatId && currentChatTitle != "HeaderNotFound") {
                    android.util.Log.d("VIBECHECK", "Chat switched to: $currentChatTitle. Muting backlog...")
                    lastChatId = currentChatTitle
                    isFirstScanForChat = true
                }
            } else {
                lastChatId = ""
                isFirstScanForChat = false
            }

            lastSender = "Unknown"
            lastTime = "Unknown"

            val searched = mutableListOf<String>()
            val received = mutableListOf<String>()
            val sent = mutableListOf<String>()
            val messengerLogs = mutableListOf<Triple<String, String, String>>()

            dfs(rootNode, currentApp, searched, received, sent, messengerLogs)

            // 2. CHROME LOGIC (Aggregated Fix)
            if (currentApp.contains("chrome")) {
                // Collect all meaningful text found in this scan into one block
                // We filter out short fragments like "Store" or "AirFiber" (length < 30)
                val aggregatedPageContent = received
                    .filter { it.length > 30 }
                    .distinct()
                    .joinToString("\n\n")

                if (aggregatedPageContent.isNotEmpty()) {
                    val signature = aggregatedPageContent.hashCode()
                    if (!seenContentSignatures.contains(signature)) {
                        sendToServer(currentApp, "PAGE_CONTENT", aggregatedPageContent)
                        seenContentSignatures.add(signature)
                    }
                }

                // Handle search queries separately if they exist
                if (searched.isNotEmpty()) {
                    val searchSignature = searched.distinct().joinToString(" ").hashCode()
                    if (!seenContentSignatures.contains(searchSignature)) {
                        sendToServer(currentApp, "SEARCHED", searched.distinct().joinToString(" "))
                        seenContentSignatures.add(searchSignature)
                    }
                }
            }

            // 3. MESSENGER LOGIC
            else if (currentApp.contains("orca")) {
                messengerLogs
                    .sortedBy { if (it.second == "Me") 0 else 1 }
                    .distinctBy { it.first }
                    .forEach { (content, sender, time) ->
                        val signature = (currentApp + content).hashCode()

                        if (isFirstScanForChat) {
                            seenContentSignatures.add(signature)
                        } else {
                            sendToServer(currentApp, "CHAT", content, sender, time)
                        }
                    }

                if (messengerLogs.isNotEmpty()) {
                    isFirstScanForChat = false
                }
            }

            // 4. GENERIC LOGIC (WhatsApp, ChatGPT, etc.)
            else {
                sent.distinct().forEach { msg ->
                    val signature = (currentApp + msg).hashCode()
                    if (!seenContentSignatures.contains(signature)) {
                        sendToServer(currentApp, "SENT", msg)
                        seenContentSignatures.add(signature)
                    }
                }
                received.distinct().forEach { msg ->
                    if (msg.length > 3) {
                        val signature = (currentApp + msg).hashCode()
                        if (!seenContentSignatures.contains(signature)) {
                            sendToServer(currentApp, "RECEIVED", msg)
                            seenContentSignatures.add(signature)
                        }
                    }
                }
            }

            try { rootNode.recycle() } catch (e: Exception) {}
        }

        handler.postDelayed(runnable!!, 1000)
    }

    // FIX: Find chat title by looking for the top-most text (the header)
    private fun findChatTitle(rootNode: AccessibilityNodeInfo): String {
        val rect = android.graphics.Rect()

        // We look for a node that is:
        // 1. Near the top of the screen (rect.top < 200)
        // 2. Centered or Left-aligned (the name)
        // 3. Has text

        fun findTitleRecursive(node: AccessibilityNodeInfo?): String? {
            if (node == null) return null
            node.getBoundsInScreen(rect)

            // Standard Android Status Bar is roughly 100px. Header is usually between 100-300.
            if (rect.top in 50..250 && !node.text.isNullOrBlank()) {
                val txt = node.text.toString()
                // Ignore common noise
                if (txt != "Active Now" && txt != "Messenger" && txt.length > 1) {
                    return txt
                }
            }

            for (i in 0 until node.childCount) {
                val result = findTitleRecursive(node.getChild(i))
                if (result != null) return result
            }
            return null
        }

        return findTitleRecursive(rootNode) ?: "HeaderNotFound"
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
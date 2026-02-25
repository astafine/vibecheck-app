package com.example.vibecheck // 1. This MUST be the first line

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo // 2. Needed for 'source'


class MyAccessibilityService : AccessibilityService() {
    private val seenMessages = mutableSetOf<String>()
    private var currentTypingBuffer = ""

    // ADD THESE TWO LINES HERE:
    private var lastResponseText = ""
    private var lastResponseTime: Long = 0



    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // 1. Get the name of the app the child is currently looking at
        val currentApp = event.packageName?.toString() ?: ""

        // 2. Define which apps are worth scraping (Messenger, Chrome, WhatsApp, etc.)
        // We EXCLUDE the launcher (com.google.android.apps.nexuslauncher) here
        val appsToWatch = listOf(
            "com.openai.chatgpt", // Add this!
            "com.facebook.orca",         // Messenger
            "com.whatsapp",              // WhatsApp
            "com.android.chrome",        // Chrome
            "com.instagram.android",     // Instagram
            "com.google.android.apps.messaging" // SMS/Messages
        )

        // 3. Only run the "God View" scraper if the user is in a target app
        if (appsToWatch.contains(currentApp)) {
            val rootNode = rootInActiveWindow

            if (rootNode != null) {
                scrapeAllText(rootNode)
                rootNode.recycle()
            } else {
                Log.w("VibeCheck", "Root node is null in $currentApp")
            }
        }
        // If the app is NOT in our list (like the Home Screen), we do nothing.
    }

    private fun scrapeAllText(node: AccessibilityNodeInfo) {
        val text = node.text?.toString() ?: ""
        val className = node.className?.toString() ?: ""

        if (text.isNotEmpty()) {
            if (pkgName.contains("chatgpt")) {
                // 1. Identify YOUR Prompt (The search/request)
                if (className.contains("EditText")) {
                    // If it's a new prompt we haven't logged yet
                    if (text != currentTypingBuffer && text != "Type a message") {
                        currentTypingBuffer = text
                        // We don't log "PROMPT" here yet because you're still typing.
                        // We will log it once it disappears from the EditText (Sent).
                    }
                    return
                }

                // 2. Identify AI Output (The result)
                // If text is NOT what we just typed and NOT the placeholder
                if (text != "Type a message" && text != currentTypingBuffer) {

                    // Stability check: Wait for the streaming to stop
                    if (text == lastResponseText) {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastResponseTime > 1500) { // 1.5s stability
                            if (!seenMessages.contains(text)) {

                                // Check if the "Prompt" was recently saved but not logged
                                if (currentTypingBuffer.isNotEmpty()) {
                                    Log.d("VibeCheck", "--- CHATGPT SESSION START ---")
                                    Log.d("VibeCheck", "USER PROMPT: $currentTypingBuffer")
                                    currentTypingBuffer = "" // Clear it so we don't log it again
                                }

                                Log.d("VibeCheck", "CHATGPT AI RESPONSE: $text")
                                Log.d("VibeCheck", "--- SESSION END ---")

                                seenMessages.add(text)
                            }
                        }
                    } else {
                        // Update trackers while it's still streaming
                        lastResponseText = text
                        lastResponseTime = System.currentTimeMillis()
                    }
                    return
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
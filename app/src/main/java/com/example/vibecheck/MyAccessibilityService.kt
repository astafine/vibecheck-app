package com.example.vibecheck // 1. This MUST be the first line

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo // 2. Needed for 'source'

class MyAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // 1. Get the "God View" of the entire screen
        val rootNode = rootInActiveWindow

        if (rootNode != null) {
            // 2. Scrape everything currently visible
            scrapeAllText(rootNode)

            // 3. Clean up to prevent the app from lagging
            rootNode.recycle()
        } else {
            // If you see this in Logcat, toggle the service OFF/ON in settings
            Log.w("VibeCheck", "Root node is null - cannot see screen content")
        }
    }

    // This function "walks" the entire screen tree
    private fun scrapeAllText(node: AccessibilityNodeInfo) {
        // 1. Check if THIS specific element has text
        val text = node.text?.toString()
        val className = node.className?.toString() ?: "UnknownClass"
        val idName = node.viewIdResourceName ?: "No ID"
        if (!text.isNullOrEmpty()) {
            Log.d("VibeCheck", "Class: $className | ID: $idName | Text: $text")
            // Your existing logic for typing vs viewing
            val className = node.className?.toString() ?: ""
            if (className.contains("EditText")) {
                Log.d("VibeCheck", "CHILD IS TYPING: $text")
            }
        }

        // 2. Now check all of this element's "children" (recursion)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                scrapeAllText(child)
                child.recycle()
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
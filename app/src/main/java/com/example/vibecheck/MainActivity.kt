package com.example.vibecheck

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.Button
import android.content.SharedPreferences
import android.content.Context
import android.content.Intent
import android.provider.Settings

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("VibeCheckPrefs", MODE_PRIVATE)
        // 1. Check if user already picked a role to skip the screen next time
        /*
        if (prefs.contains("USER_MODE")) {
            proceedToNextScreen(prefs.getString("USER_MODE", ""))
            return
        }
         */

        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.btnChild).setOnClickListener {
            android.widget.Toast.makeText(this, "Child button clicked!", android.widget.Toast.LENGTH_SHORT).show()
            saveAndProceed(prefs, "CHILD")
        }

        findViewById<Button>(R.id.btnParent).setOnClickListener {
            android.widget.Toast.makeText(this, "Parent button clicked!", android.widget.Toast.LENGTH_SHORT).show()
            saveAndProceed(prefs, "PARENT")
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun saveAndProceed(prefs: SharedPreferences, role: String) {
        prefs.edit().putString("USER_MODE", role).apply()
        proceedToNextScreen(role)
    }
    override fun onResume() {
        super.onResume()

        // Check if the service is actually running
        if (isAccessibilityServiceEnabled()) {
            // Save the state so we don't ask again!
            prefs.edit().putBoolean("HAS_ACCESSIBILITY_PERMISSION", true).apply()
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager

        // Use FEEDBACK_ALL_MASK to get all services, or iterate through the list
        val enabledServices = am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)

        for (service in enabledServices) {
            // This checks if your app's package name is in the list of enabled services
            if (service.resolveInfo.serviceInfo.packageName == packageName) {
                return true
            }
        }
        return false
    }

    private fun proceedToNextScreen(role: String?) {
        when (role) {
            "CHILD" -> {
                // ALWAYS check the real system status, not just your saved file
                if (isAccessibilityServiceEnabled()) {
                    startActivity(Intent(this, ChildMenuActivity::class.java))
                } else {
                    // If it's not actually running, go to settings
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
            "PARENT" -> {
                // For testing, just show a Log or a Toast instead of an empty block
                android.util.Log.d("VibeCheck", "Redirecting to Parent Dashboard")
                // Change this to actually launch the activity
                val intent = Intent(this, DashboardActivity::class.java)
                startActivity(intent)
            }
        }
        //finish()
    }
}
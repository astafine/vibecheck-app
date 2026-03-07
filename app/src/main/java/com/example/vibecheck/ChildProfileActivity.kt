package com.example.vibecheck

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity // This is the on

class ChildProfileActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_child_profile)

        // 1. Get the ID passed from the menu
        val childId = intent.getStringExtra("CHILD_UUID")

        if (childId != null) {
            // 2. Fetch the data for this ID
            loadDashboardData(childId)
        }
    }

    private fun loadDashboardData(id: String) {
        // Here is where you make your network call to your backend
        // to get the vibe, name, and status for this specific 'id'
    }
}
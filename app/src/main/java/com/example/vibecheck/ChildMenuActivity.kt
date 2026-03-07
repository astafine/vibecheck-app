package com.example.vibecheck

import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.google.zxing.BarcodeFormat
import java.util.UUID

class ChildMenuActivity : AppCompatActivity() {
    // ... inside ChildMenuActivity class
    private fun getChildId(): String {
        val prefs = getSharedPreferences("VibeCheckPrefs", MODE_PRIVATE)
        // Check if we already have an ID saved
        var childId = prefs.getString("CHILD_UNIQUE_ID", null)

        if (childId == null) {
            // Generate a new one if it doesn't exist
            childId = UUID.randomUUID().toString()
            prefs.edit().putString("CHILD_UNIQUE_ID", childId).apply()
        }
        return childId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_child_menu)

        findViewById<Button>(R.id.btnGenerateQr).setOnClickListener {
            val uniqueId = getChildId()

            val encoder = BarcodeEncoder()
            // The data inside the QR code is now the unique ID
            val bitmap = encoder.encodeBitmap(uniqueId, BarcodeFormat.QR_CODE, 400, 400)
            findViewById<ImageView>(R.id.imgQrCode).setImageBitmap(bitmap)

            android.widget.Toast.makeText(this, "ID: $uniqueId", android.widget.Toast.LENGTH_SHORT).show()        }
    }
}
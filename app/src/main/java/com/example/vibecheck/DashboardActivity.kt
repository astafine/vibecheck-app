package com.example.vibecheck

import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanIntentResult
import com.journeyapps.barcodescanner.ScanOptions

class DashboardActivity : AppCompatActivity() {
    private val barcodeLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            // This is where you handle the scanned data (e.g., the child's ID)
            android.widget.Toast.makeText(this, "Scanned: ${result.contents}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_dashboard)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }


        findViewById<Button>(R.id.btnConnect).setOnClickListener {
            Toast.makeText(this, "Connect clicked!", Toast.LENGTH_SHORT).show()
            val options = ScanOptions()
            options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            options.setPrompt("Scan your child's QR code")
            options.setCameraId(0) // Use rear camera
            options.setBeepEnabled(true)
            barcodeLauncher.launch(options)
        }

        findViewById<Button>(R.id.btnViewVibe).setOnClickListener {
            Toast.makeText(this, "Vibe clicked!", Toast.LENGTH_SHORT).show()
        }
    }
}
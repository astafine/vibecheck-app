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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

import android.content.Intent
import androidx.appcompat.app.AlertDialog
import com.example.vibecheck.ChildData // Import your data model

private val IS_TESTING_MODE = true

class DashboardActivity : AppCompatActivity() {
    private val barcodeLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            val scannedId = result.contents
            saveChildId(scannedId)
            // This is where you handle the scanned data (e.g., the child's ID)
            android.widget.Toast.makeText(this, "Scanned: ${result.contents}", android.widget.Toast.LENGTH_LONG).show()
        }
        else {
            Toast.makeText(this, "Scan cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // Change private fun scanFromBitmap(bitmap: Bitmap)
    // to: private fun scanFromBitmap(bitmap: Bitmap): String?
    private fun scanFromBitmap(bitmap: Bitmap): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))

            val reader = MultiFormatReader()
            val result = reader.decode(binaryBitmap)

            // Return the ID text instead of just showing it in a Toast
            result.text

        } catch (e: Exception) {
            // Return null if scanning fails
            null
        }
    }

    private fun saveChildId(childId: String) {
        val prefs = getSharedPreferences("VibeCheckPrefs", MODE_PRIVATE)
        prefs.edit().putString("LINKED_CHILD_UUID", childId).apply()
        Toast.makeText(this, "Child linked successfully!", Toast.LENGTH_SHORT).show()
    }

    private fun fetchChildDataFromBackend(childId: String) {
        // You would call your API here.
        // Example: GET /api/vibe/{childId}
        Toast.makeText(this, "Fetching vibe for: $childId", Toast.LENGTH_SHORT).show()

        // Once the data returns, navigate to a new screen to display it
    }
    private fun showChildSelectionMenu(childrenList: List<ChildData>) {
        val names = childrenList.map { it.name }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Select a Child")
            .setItems(names) { _, which ->
                val selectedChild = childrenList[which]
                // 3. Launch the Dashboard passing the specific ID
                val intent = Intent(this, ChildProfileActivity::class.java)
                intent.putExtra("CHILD_UUID", selectedChild.id)
                startActivity(intent)
            }
            .show()
    }
    private fun getLinkedChildrenFromPrefs(): List<ChildData> {
        val prefs = getSharedPreferences("VibeCheckPrefs", MODE_PRIVATE)
        val childId = prefs.getString("LINKED_CHILD_UUID", null) ?: return emptyList()

        // We create a list containing the linked child
        // In the future, you'll replace "My Child" with the real name fetched from your backend
        return listOf(ChildData(childId, "My Child"))
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_dashboard)

        // TEMPORARY: Hardcode the scan process
        // 1. Get the image from your drawable folder (add your screenshot to res/drawable/temp_qr.png)
        val bitmap = BitmapFactory.decodeResource(resources, R.drawable.childqr)

        // 2. Automatically trigger the scan function
        scanFromBitmap(bitmap)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }


        findViewById<Button>(R.id.btnConnect).setOnClickListener {
            if (IS_TESTING_MODE) {
                val bitmap = BitmapFactory.decodeResource(resources, R.drawable.childqr)

                // 1. Capture the returned String
                val scannedId: String? = scanFromBitmap(bitmap)

                // 2. Only call saveChildId if it's not null
                if (scannedId != null) {
                    saveChildId(scannedId)
                } else {
                    Toast.makeText(this, "Testing: Could not read QR from image", Toast.LENGTH_SHORT).show()
                }
            } else {
                // PRODUCTION: Use the real camera
                Toast.makeText(this, "Opening Camera...", Toast.LENGTH_SHORT).show()
                val options = ScanOptions()
                options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                options.setPrompt("Scan your child's QR code")
                options.setCameraId(0)
                options.setBeepEnabled(true)
                barcodeLauncher.launch(options)
            }
        }

        findViewById<Button>(R.id.btnViewVibe).setOnClickListener {
            Toast.makeText(this, "Vibe clicked!", Toast.LENGTH_SHORT).show()

            val linkedChildren = getLinkedChildrenFromPrefs()
            if (linkedChildren.isNotEmpty()) {
                // 2. Show the selection menu
                showChildSelectionMenu(linkedChildren)
            } else {
                Toast.makeText(this, "No children linked yet!", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
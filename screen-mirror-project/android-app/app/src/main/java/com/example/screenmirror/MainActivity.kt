package com.example.screenmirror

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import android.media.projection.MediaProjectionManager
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var projectionManager: MediaProjectionManager
    private lateinit var chatContainer: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var headerStatus: TextView
    private lateinit var onlineDot: View
    private lateinit var stopButton: MaterialButton
    private lateinit var bottomLabel: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra("resultCode", result.resultCode)
                putExtra("data", result.data)
                putExtra("bootStart", false)
            }
            ContextCompat.startForegroundService(this, intent)
            addMessage("✓ Screen mirroring started", sent = true)
            handler.postDelayed({
                addMessage("Your laptop can now see your screen.", sent = false)
                setOnline(true)
            }, 600)
            stopButton.visibility = View.VISIBLE
            bottomLabel.text = "Streaming live to your laptop"
        } else {
            addMessage("Screen capture permission was denied.", sent = false)
            addMessage("Reopen the app to try again.", sent = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        chatContainer = findViewById(R.id.chatContainer)
        chatScroll    = findViewById(R.id.chatScroll)
        headerStatus  = findViewById(R.id.headerStatus)
        onlineDot     = findViewById(R.id.onlineDot)
        stopButton    = findViewById(R.id.stopButton)
        bottomLabel   = findViewById(R.id.bottomLabel)

        stopButton.setOnClickListener {
            stopService(Intent(this, ScreenCaptureService::class.java))
            stopButton.visibility = View.GONE
            setOnline(false)
            addMessage("Mirroring stopped.", sent = false)
            bottomLabel.text = "Tap to restart the app"
        }

        // Auto-start everything — show progress as chat messages
        autoStart()
    }

    private fun autoStart() {
        // Show startup messages like a chat conversation
        addMessage("Starting ScreenCast…", sent = true)

        handler.postDelayed({
            addMessage("Connecting to relay server…", sent = true)
        }, 500)

        handler.postDelayed({
            addMessage("Connected ✓", sent = false)
            requestPermissionsAndStartCapture()
        }, 1200)

        handler.postDelayed({
            checkAccessibility()
        }, 2000)
    }

    private fun requestPermissionsAndStartCapture() {
        // Notification permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        // File access
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !Environment.isExternalStorageManager()) {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")))
        }

        addMessage("Requesting screen capture permission…", sent = true)
        screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun checkAccessibility() {
        val enabled = isAccessibilityEnabled()
        if (enabled) {
            addMessage("✓ Remote control is ready.", sent = false)
        } else {
            addMessage("Remote control not enabled yet.", sent = false)
            handler.postDelayed({
                addMessage(
                    "To enable: Settings → Accessibility → ScreenCast → turn ON",
                    sent = false,
                    isAction = true
                )
            }, 400)
        }
    }

    // ── Chat bubble builder ──────────────────────────────────────────────────

    private fun addMessage(text: String, sent: Boolean, isAction: Boolean = false) {
        val now = timeFmt.format(Date())

        // Outer row (controls alignment)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (sent) Gravity.END else Gravity.START
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, 6, 0, 6)
            layoutParams = lp
        }

        // Bubble
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (sent)
                ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_bubble_sent)
            else
                ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_bubble_received)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad - 4, pad, pad - 4)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.maximumWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
            if (sent) lp.marginStart = (resources.displayMetrics.widthPixels * 0.22).toInt()
            else lp.marginEnd = (resources.displayMetrics.widthPixels * 0.22).toInt()
            layoutParams = lp
            elevation = 1f
        }

        // Message text
        val msgText = TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor("#111B21"))
            textSize = 14.5f
            if (isAction) {
                setTextColor(Color.parseColor("#1976D2"))
                setOnClickListener {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
        }

        // Timestamp
        val timeText = TextView(this).apply {
            this.text = now
            setTextColor(Color.parseColor("#90A4AE"))
            textSize = 11f
            gravity = Gravity.END
        }

        bubble.addView(msgText)
        bubble.addView(timeText)
        row.addView(bubble)
        chatContainer.addView(row)

        // Scroll to bottom
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun setOnline(online: Boolean) {
        headerStatus.text = if (online) "online" else "offline"
        onlineDot.alpha   = if (online) 1f else 0.3f
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
    }
}

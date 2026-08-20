package com.example.screenmirror

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Base64
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var wsClient: WebSocketClient? = null
    private var screenW = 0
    private var screenH = 0
    private var screenDpi = 0

    companion object {
        const val CHANNEL_ID = "sc_bg"
        const val NOTIF_ID   = 1
    }

    override fun onCreate() { super.onCreate(); createChannel() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val bootStart = intent?.getBooleanExtra("bootStart", false) ?: false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            @Suppress("DEPRECATION")
            startForeground(NOTIF_ID, buildNotification())
        }

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        screenW   = metrics.widthPixels  / 2
        screenH   = metrics.heightPixels / 2
        screenDpi = metrics.densityDpi

        connectRelay()

        if (!bootStart) {
            val code = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED)
                ?: return START_STICKY
            val data = intent.getParcelableExtra<Intent>("data") ?: return START_STICKY
            val pm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = pm.getMediaProjection(code, data)
            startCapture()
        }

        return START_STICKY
    }

    // ── Relay connection ──────────────────────────────────────────────────────
    private fun connectRelay() {
        wsClient = object : WebSocketClient(URI(Config.RELAY_URL)) {
            override fun onOpen(h: ServerHandshake?) {
                send("""{"role":"phone"}""")
            }
            override fun onMessage(msg: String?) {
                msg ?: return
                try {
                    val json = JSONObject(msg)
                    when (json.optString("type")) {
                        "listFiles" -> handleListFiles(json.getString("path"))
                        "getFile"   -> handleGetFile(json.getString("path"), json.getString("requestId"))
                        "tap"    -> RemoteControlService.instance?.executeTap(
                            json.getDouble("x").toFloat(), json.getDouble("y").toFloat())
                        "swipe"  -> RemoteControlService.instance?.executeSwipe(
                            json.getDouble("x1").toFloat(), json.getDouble("y1").toFloat(),
                            json.getDouble("x2").toFloat(), json.getDouble("y2").toFloat())
                        "back"    -> RemoteControlService.instance?.pressBack()
                        "home"    -> RemoteControlService.instance?.pressHome()
                        "recents" -> RemoteControlService.instance?.pressRecents()
                    }
                } catch (_: Exception) {}
            }
            override fun onClose(c: Int, r: String?, remote: Boolean) {
                Thread.sleep(3000)
                try { reconnect() } catch (_: Exception) {}
            }
            override fun onError(ex: Exception?) {}
        }
        wsClient?.connect()
    }

    // ── Screen capture ────────────────────────────────────────────────────────
    private fun startCapture() {
        imageReader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "cast", screenW, screenH, screenDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, null
        )
        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try { sendFrame(imageToBitmap(image)) } finally { image.close() }
        }, null)
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane   = image.planes[0]
        val buffer  = plane.buffer
        val pStride = plane.pixelStride
        val rStride = plane.rowStride
        val padding = rStride - pStride * screenW
        val raw = Bitmap.createBitmap(screenW + padding / pStride, screenH, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(buffer)
        return if (padding == 0) raw else Bitmap.createBitmap(raw, 0, 0, screenW, screenH)
    }

    private fun sendFrame(bmp: Bitmap) {
        if (wsClient?.isOpen != true) return
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 50, out)
        wsClient?.send(out.toByteArray())
    }

    // ── File browser ──────────────────────────────────────────────────────────
    private fun handleListFiles(path: String) {
        Thread {
            try {
                val files = JSONArray()
                File(path).listFiles()
                    ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                    ?.forEach { f ->
                        files.put(JSONObject().apply {
                            put("name",  f.name);  put("path", f.absolutePath)
                            put("isDir", f.isDirectory)
                            put("size",  if (f.isFile) f.length() else 0L)
                        })
                    }
                wsClient?.send(JSONObject().apply {
                    put("type","fileList"); put("path",path); put("files",files)
                }.toString())
            } catch (_: Exception) {}
        }.start()
    }

    private fun handleGetFile(path: String, requestId: String) {
        Thread {
            try {
                val file = File(path)
                if (!file.exists() || !file.isFile) return@Thread
                wsClient?.send(JSONObject().apply {
                    put("type","fileData"); put("requestId",requestId)
                    put("name",file.name)
                    put("data", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
                }.toString())
            } catch (_: Exception) {}
        }.start()
    }

    // ── Silent notification ───────────────────────────────────────────────────
    private fun buildNotification(): Notification {
        val tap = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            // Neutral label — doesn't mention mirroring
            .setContentTitle("Sync service")
            .setContentText("Running in background")
            // Smallest possible icon
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentIntent(tap)
            // Lowest priority — no sound, no heads-up, no status bar icon
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            // Hidden on lock screen
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Background services",
                // IMPORTANCE_MIN = no status bar icon, no sound, no pop-up
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(ch)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        wsClient?.close()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

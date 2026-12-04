package com.gf.special

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class HeartPulseListenerService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private var lastHandledHeartTs: Long = System.currentTimeMillis()
    private var lastHandledBoothTs: Long = System.currentTimeMillis()

    companion object {
        private const val FIRESTORE_URL =
            "https://firestore.googleapis.com/v1/projects/bizzz-146f9/databases/(default)/documents/gizem_feridun_app/shared_state_v2"
        private const val CHANNEL_SILENT = "gf_bg_listener"
        private const val CHANNEL_ALERT = "gf_heart_alerts"

        // 10 Saniyelik Gerçek Kalp Atışı Ritmi (tık-tık ... tık-tık)
        private val TEN_SEC_HEARTBEAT = longArrayOf(
            0, 140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 260, 520,
            140, 110, 300
        )
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        startForeground(101, buildOngoingNotification())

        serviceScope.launch {
            while (isActive) {
                pollFirebaseForHeartAndAlerts()
                delay(4000) // Her 4 saniyede bir hafif kontrol
            }
        }
    }

    private fun pollFirebaseForHeartAndAlerts() {
        try {
            val conn = (URL(FIRESTORE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
            }
            if (conn.responseCode == 200) {
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val fields = JSONObject(raw).optJSONObject("fields") ?: return

                // 1. 10 Saniyelik Kalp Atışı Kontrolü
                val pulseFields = fields.optJSONObject("heartPulseAlert")
                    ?.optJSONObject("mapValue")
                    ?.optJSONObject("fields")

                if (pulseFields != null) {
                    val ts = pulseFields.optJSONObject("timestamp")?.optString("integerValue")?.toLongOrNull()
                        ?: pulseFields.optJSONObject("timestamp")?.optDouble("doubleValue")?.toLong()
                        ?: 0L
                    val fromUser = pulseFields.optJSONObject("fromUser")?.optString("stringValue") ?: "Sevgilin"

                    if (ts > lastHandledHeartTs) {
                        lastHandledHeartTs = ts
                        triggerTenSecondVibration()
                        showHighPriorityBanner(
                            id = 202,
                            title = "$fromUser sana dokundu! 💓",
                            body = "Telefonuna 10 saniyelik kalp ritmi gönderdi 💕"
                        )
                    }
                }

                // 2. Kabin Sıra Sende Bildirimi Kontrolü
                val boothFields = fields.optJSONObject("boothTurnAlert")
                    ?.optJSONObject("mapValue")
                    ?.optJSONObject("fields")

                if (boothFields != null) {
                    val bTs = boothFields.optJSONObject("timestamp")?.optString("integerValue")?.toLongOrNull()
                        ?: boothFields.optJSONObject("timestamp")?.optDouble("doubleValue")?.toLong()
                        ?: 0L
                    val msg = boothFields.optJSONObject("message")?.optString("stringValue")
                        ?: "Hadi sen de fotoğraf çek aşkım! 💕"

                    if (bTs > lastHandledBoothTs) {
                        lastHandledBoothTs = bTs
                        showHighPriorityBanner(
                            id = 203,
                            title = "Gizem & Feridun 📸",
                            body = msg
                        )
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun triggerTenSecondVibration() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(TEN_SEC_HEARTBEAT, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(TEN_SEC_HEARTBEAT, -1)
            }
        } catch (_: Exception) {}
    }

    private fun showHighPriorityBanner(id: Int, title: String, body: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            this, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.btn_star_big_on)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notif)
    }

    private fun buildOngoingNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_SILENT)
            .setSmallIcon(android.R.drawable.btn_star_big_on)
            .setContentTitle("Gizem & Feridun 💕")
            .setContentText("Canlı kalp ritmi ve widget bağlantısı aktif")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val silentCh = NotificationChannel(
                CHANNEL_SILENT,
                "Canlı Bağlantı Durumu",
                NotificationManager.IMPORTANCE_MIN
            )
            val alertCh = NotificationChannel(
                CHANNEL_ALERT,
                "Kalp Ritmi & Sürpriz Bildirimleri",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                enableVibration(true)
            }
            nm.createNotificationChannel(silentCh)
            nm.createNotificationChannel(alertCh)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

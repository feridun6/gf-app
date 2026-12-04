package com.gf.special

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class CoupleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidgetAsync(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.gf.special.ACTION_REFRESH_WIDGET") {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, CoupleWidgetProvider::class.java))
            onUpdate(context, mgr, ids)
        }
    }

    companion object {
        private const val FIRESTORE_URL =
            "https://firestore.googleapis.com/v1/projects/bizzz-146f9/databases/(default)/documents/gizem_feridun_app/shared_state_v2"

        fun updateWidgetAsync(context: Context, manager: AppWidgetManager, widgetId: Int) {
            CoroutineScope(Dispatchers.IO).launch {
                val state = fetchCoupleMoodFromFirebase()
                withContext(Dispatchers.Main) {
                    val views = RemoteViews(context.packageName, R.layout.couple_widget_layout)

                    views.setTextViewText(R.id.widgetBadge, if (state.isInactive) "Bekliyor" else "Canlı")
                    views.setTextViewText(R.id.widgetCaption, state.caption)
                    views.setTextViewText(R.id.widgetSubtext, state.subtext)

                    val bitmap = renderSilhouetteBitmap(state.pose)
                    views.setImageViewBitmap(R.id.widgetSilhouetteImg, bitmap)

                    // Widget'a tıklayınca Tam Ekran Uygulamayı Aç
                    val openAppIntent = Intent(context, MainActivity::class.java)
                    val openPending = PendingIntent.getActivity(
                        context, 0, openAppIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widgetRoot, openPending)

                    // Yenile ikonuna tıklayınca Firebase'den anında çek
                    val refreshIntent = Intent(context, CoupleWidgetProvider::class.java).apply {
                        action = "com.gf.special.ACTION_REFRESH_WIDGET"
                    }
                    val refreshPending = PendingIntent.getBroadcast(
                        context, 1, refreshIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widgetRefreshBtn, refreshPending)

                    manager.updateAppWidget(widgetId, views)
                }
            }
        }

        data class MoodState(
            val pose: String,
            val caption: String,
            val subtext: String,
            val isInactive: Boolean
        )

        private fun fetchCoupleMoodFromFirebase(): MoodState {
            return try {
                val conn = (URL(FIRESTORE_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                if (conn.responseCode == 200) {
                    val raw = conn.inputStream.bufferedReader().use { it.readText() }
                    val root = JSONObject(raw)
                    val fields = root.optJSONObject("fields")
                    val moodsMap = fields?.optJSONObject("moods")?.optJSONObject("mapValue")?.optJSONObject("fields")

                    val gFields = moodsMap?.optJSONObject("gizem")?.optJSONObject("mapValue")?.optJSONObject("fields")
                    val fFields = moodsMap?.optJSONObject("feridun")?.optJSONObject("mapValue")?.optJSONObject("fields")

                    val gText = gFields?.optJSONObject("text")?.optString("stringValue") ?: "Enerjik & Mutlu ✨"
                    val gPose = gFields?.optJSONObject("pose")?.optString("stringValue") ?: "energetic"
                    val gTime = gFields?.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull()
                        ?: gFields?.optJSONObject("updatedAt")?.optDouble("doubleValue")?.toLong()
                        ?: System.currentTimeMillis()

                    val fText = fFields?.optJSONObject("text")?.optString("stringValue") ?: "Seni Çok Özledim 💕"
                    val fPose = fFields?.optJSONObject("pose")?.optString("stringValue") ?: "miss"
                    val fTime = fFields?.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull()
                        ?: fFields?.optJSONObject("updatedAt")?.optDouble("doubleValue")?.toLong()
                        ?: System.currentTimeMillis()

                    val twelveHours = 12 * 60 * 60 * 1000L
                    val now = System.currentTimeMillis()
                    val isInactive = (now - gTime > twelveHours) || (now - fTime > twelveHours)

                    if (isInactive) {
                        MoodState("inactive", "Beni unuttun mu?...", "12 saattir güncellenmedi", true)
                    } else {
                        val activePose = if (gTime >= fTime) gPose else fPose
                        MoodState(activePose, "G: $gText  |  F: $fText", "Canlı silüet güncellendi 💕", false)
                    }
                } else {
                    MoodState("energetic", "Gizem & Feridun 💕", "Canlı bağlantı hazır", false)
                }
            } catch (e: Exception) {
                MoodState("energetic", "Gizem & Feridun 💕", "Güncellemek için dokun", false)
            }
        }

        // 16 Duruma Göre Dinamik Çift Silüeti Çizici (Canvas Vektör Motoru)
        fun renderSilhouetteBitmap(pose: String): Bitmap {
            val w = 440
            val h = 280
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val malePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F8FAFC")
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            val femalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FDA4AF")
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F43F5E")
                style = Paint.Style.FILL
            }
            val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FBBF24")
                style = Paint.Style.STROKE
                strokeWidth = 5f
                strokeCap = Paint.Cap.ROUND
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FDA4AF")
                textSize = 32f
                typeface = Typeface.DEFAULT_BOLD
            }

            when (pose) {
                "inactive" -> {
                    // Sırtını dönmüş bekleyen çift
                    textPaint.color = Color.parseColor("#94A3B8")
                    canvas.drawText("?", 105f, 65f, textPaint)
                    canvas.drawText("?", 315f, 65f, textPaint)
                    canvas.drawCircle(150f, 105f, 24f, malePaint)
                    canvas.drawArc(RectF(108f, 142f, 192f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(290f, 110f, 22f, femalePaint)
                    canvas.drawArc(RectF(250f, 146f, 330f, 275f), 180f, 180f, false, femalePaint)
                }
                "tired" -> {
                    // Omuz omuza yaslanmış uyuklayan çift
                    canvas.drawText("zZ", 300f, 75f, textPaint)
                    canvas.drawCircle(185f, 102f, 24f, malePaint)
                    canvas.drawArc(RectF(140f, 140f, 230f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(248f, 120f, 22f, femalePaint)
                    canvas.drawArc(RectF(208f, 154f, 288f, 275f), 180f, 180f, false, femalePaint)
                }
                "miss" -> {
                    // Sarılan ve kalpli çift
                    canvas.drawCircle(212f, 52f, 11f, accentPaint)
                    canvas.drawCircle(228f, 52f, 11f, accentPaint)
                    val heartPath = Path().apply {
                        moveTo(202f, 56f)
                        lineTo(220f, 78f)
                        lineTo(238f, 56f)
                    }
                    canvas.drawPath(heartPath, accentPaint)

                    canvas.drawCircle(194f, 105f, 24f, malePaint)
                    canvas.drawArc(RectF(150f, 142f, 238f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(246f, 112f, 22f, femalePaint)
                    canvas.drawArc(RectF(204f, 148f, 288f, 275f), 180f, 180f, false, femalePaint)
                    val hugArm = Path().apply {
                        moveTo(175f, 188f)
                        quadTo(220f, 205f, 262f, 184f)
                    }
                    canvas.drawPath(hugArm, accentPaint.apply { style = Paint.Style.STROKE; strokeWidth = 6f })
                }
                "coffee" -> {
                    // Kahve / Çalışma modu
                    canvas.drawCircle(160f, 102f, 24f, malePaint)
                    canvas.drawArc(RectF(116f, 140f, 204f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(280f, 108f, 22f, femalePaint)
                    canvas.drawArc(RectF(238f, 146f, 322f, 275f), 180f, 180f, false, femalePaint)
                    canvas.drawRoundRect(RectF(204f, 175f, 236f, 212f), 6f, 6f, goldPaint)
                    canvas.drawLine(213f, 165f, 213f, 152f, goldPaint)
                    canvas.drawLine(227f, 165f, 227f, 152f, goldPaint)
                }
                "movie" -> {
                    // Dizi/Film/Müzik yan yana keyif
                    canvas.drawRoundRect(RectF(192f, 48f, 248f, 84f), 8f, 8f, femalePaint)
                    canvas.drawCircle(168f, 108f, 24f, malePaint)
                    canvas.drawArc(RectF(124f, 146f, 212f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(272f, 112f, 22f, femalePaint)
                    canvas.drawArc(RectF(230f, 150f, 314f, 275f), 180f, 180f, false, femalePaint)
                }
                "date" -> {
                    // Buluşma / Yıldızlı çift
                    canvas.drawCircle(220f, 56f, 9f, goldPaint)
                    canvas.drawCircle(164f, 102f, 24f, malePaint)
                    canvas.drawArc(RectF(120f, 140f, 208f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(276f, 108f, 22f, femalePaint)
                    canvas.drawArc(RectF(234f, 146f, 318f, 275f), 180f, 180f, false, femalePaint)
                    val hands = Path().apply {
                        moveTo(192f, 192f)
                        quadTo(220f, 174f, 248f, 192f)
                    }
                    canvas.drawPath(hands, goldPaint)
                }
                else -> {
                    // Enerjik & Mutlu el ele çift
                    canvas.drawCircle(220f, 68f, 10f, accentPaint)
                    canvas.drawCircle(164f, 102f, 24f, malePaint)
                    canvas.drawArc(RectF(120f, 140f, 208f, 275f), 180f, 180f, false, malePaint)
                    canvas.drawCircle(276f, 108f, 22f, femalePaint)
                    canvas.drawArc(RectF(234f, 146f, 318f, 275f), 180f, 180f, false, femalePaint)
                    val smileLink = Path().apply {
                        moveTo(195f, 190f)
                        lineTo(220f, 204f)
                        lineTo(245f, 190f)
                    }
                    canvas.drawPath(smileLink, accentPaint.apply { style = Paint.Style.STROKE; strokeWidth = 6f })
                }
            }
            return bmp
        }
    }
}

class WidgetSyncWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val mgr = AppWidgetManager.getInstance(applicationContext)
        val ids = mgr.getAppWidgetIds(ComponentName(applicationContext, CoupleWidgetProvider::class.java))
        for (id in ids) {
            CoupleWidgetProvider.updateWidgetAsync(applicationContext, mgr, id)
        }
        return Result.success()
    }
}

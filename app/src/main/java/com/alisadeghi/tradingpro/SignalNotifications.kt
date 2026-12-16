package com.alisadeghi.tradingpro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object SignalNotifications {
    private const val CH_ID = "signals"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CH_ID, "سیگنال‌های معاملاتی", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "هشدار Buy/Sell اندیکاتور"
                enableVibration(true)
                setSound(
                    android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
            }
            manager.createNotificationChannel(ch)
        }
    }

    fun notifySignal(context: Context, symbol: String, timeframe: String, side: String, price: Double, digits: Int) {
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val title = if (side == "BUY") "▲ سیگنال خرید $symbol" else "▼ سیگنال فروش $symbol"
        val text = "$timeframe | قیمت: " + Formats.price(price, digits)
        val builder = if (android.os.Build.VERSION.SDK_INT >= 26)
            NotificationCompat.Builder(context, CH_ID)
        else
            NotificationCompat.Builder(context, "legacy")
        val notification: Notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify((symbol + timeframe + side).hashCode(), notification)
    }

    fun sendTelegram(token: String, chatId: String, text: String): Boolean {
        if (token.isBlank() || chatId.isBlank()) return false
        return runCatching {
            val u = URL("https://api.telegram.org/bot$token/sendMessage?chat_id=" +
                URLEncoder.encode(chatId, "UTF-8") + "&text=" + URLEncoder.encode(text, "UTF-8"))
            val conn = u.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        }.getOrElse { false }
    }
}

package br.com.cleardroid.work

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import br.com.cleardroid.R
import br.com.cleardroid.data.preferences.Notice
import br.com.cleardroid.data.preferences.Preferences
import br.com.cleardroid.ui.dashboard.DashboardActivity
import kotlinx.coroutines.flow.first

class Notifier(private val context: Context, private val preferences: Preferences) {
    @SuppressLint("MissingPermission") // areNotificationsEnabled cobre a permissão do Android 13+
    suspend fun show(type: Notice, title: String, text: String, target: Intent = Intent(context, DashboardActivity::class.java), gap: Long = 0) {
        val manager = NotificationManagerCompat.from(context)
        if (type !in preferences.settings.first().notices || !manager.areNotificationsEnabled()) return
        if (gap > 0 && !preferences.due(type.key, gap, System.currentTimeMillis())) return
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(type.key, type.label, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, type.ordinal, target, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(type.ordinal + 1, NotificationCompat.Builder(context, type.key).setSmallIcon(R.drawable.ic_notify).setContentTitle(title)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).build())
    }
}

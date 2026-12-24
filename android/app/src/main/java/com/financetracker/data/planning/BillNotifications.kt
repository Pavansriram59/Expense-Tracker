package com.financetracker.data.planning

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.financetracker.R
import com.financetracker.domain.planning.RecurringPayment
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Deliver generic reminders only after a foreground refresh and only with OS permission. */
@Singleton
internal class BillNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val system = context.getSystemService(NotificationManager::class.java)
    private val manager = NotificationManagerCompat.from(context)
    private val delivered = context.getSharedPreferences("bill-reminder-delivery", Context.MODE_PRIVATE)

    @Synchronized
    fun synchronize(items: List<RecurringPayment>) {
        val visible = items.filter { it.reminderVisible }
        val tags = visible.map { PREFIX + it.id }.toSet()
        system.activeNotifications.filter { it.tag?.startsWith(PREFIX) == true && it.tag !in tags }
            .forEach { system.cancel(it.tag, it.id) }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!manager.areNotificationsEnabled()) return
        system.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.bill_channel), NotificationManager.IMPORTANCE_DEFAULT))
        if (system.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        for (bill in visible) {
            val tag = PREFIX + bill.id
            if (delivered.getBoolean(tag, false)) continue
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(context.getString(R.string.bill_notification_title))
                .setContentText(context.getString(R.string.bill_notification_text))
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setOnlyAlertOnce(true).setAutoCancel(true).build()
            try {
                manager.notify(tag, ID, notification)
                delivered.edit().putBoolean(tag, true).commit()
            } catch (_: SecurityException) {
                // Permission can be revoked concurrently; the next permitted sync can retry.
                return
            }
        }
    }

    @Synchronized
    fun clearVisible() {
        system.activeNotifications.filter { it.tag?.startsWith(PREFIX) == true }
            .forEach { system.cancel(it.tag, it.id) }
    }

    private companion object {
        const val PREFIX = "recurring:"
        const val CHANNEL = "bill-reminders"
        const val ID = 81
    }
}

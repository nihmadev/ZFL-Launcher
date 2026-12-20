package com.zfl.launcher.update

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.zfl.launcher.R
import com.zfl.launcher.SettingsActivity

/**
 * The quiet `updates` channel: one notification per new version (tap → Software Update, no
 * action buttons) and a silent progress notification while a download runs off screen.
 */
object UpdateNotifications {
    const val CHANNEL_ID: String = "updates"
    private const val ID_AVAILABLE = 1001
    private const val ID_PROGRESS = 1002

    /** Whether notifications can be shown: the Android 13+ permission and the user's app/channel switches. */
    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return false
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Posts "ZFL Launcher <version> is available"; false when notifications are off. */
    fun showAvailable(context: Context, release: ReleaseInfo): Boolean {
        if (!canPost(context)) return false
        val notification = builder(context)
            .setContentTitle(context.getString(R.string.update_notification_title, release.version))
            .setContentText(context.getString(R.string.update_notification_text))
            .setAutoCancel(true)
            .setContentIntent(openScreen(context))
            .build()
        manager(context).notify(ID_AVAILABLE, notification)
        return true
    }

    fun showProgress(context: Context, state: UpdateState.Downloading) {
        if (!canPost(context)) return
        val percent = (state.progress * 100).toInt()
        val notification = builder(context)
            .setContentTitle(context.getString(R.string.update_downloading_title, state.release.version))
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openScreen(context))
            .build()
        manager(context).notify(ID_PROGRESS, notification)
    }

    fun cancelProgress(context: Context): Unit = manager(context).cancel(ID_PROGRESS)
    fun cancelAvailable(context: Context): Unit = manager(context).cancel(ID_AVAILABLE)

    private fun builder(context: Context): Notification.Builder {
        ensureChannel(context)
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setCategory(Notification.CATEGORY_STATUS)
            .setShowWhen(false)
    }

    private fun ensureChannel(context: Context) {
        val manager = manager(context)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.update_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.update_channel_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun openScreen(context: Context): PendingIntent {
        val intent = Intent(context, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_ROUTE, SettingsActivity.ROUTE_UPDATE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun manager(context: Context): NotificationManager = context.getSystemService(NotificationManager::class.java)
}

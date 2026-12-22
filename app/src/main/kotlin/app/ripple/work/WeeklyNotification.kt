package app.ripple.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.ripple.R

/** The one notification there is. It says that the weekly note is ready, and nothing of what is in it. */
class WeeklyNotification(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun show() {
        val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        // The note is in the conversation all the same.
        if (!isAllowed) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.weekly_note))
                .build()
        )
        val open = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
            .setAction(OPEN_COACH)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        manager.notify(
            ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_coach)
                .setContentTitle(context.getString(R.string.weekly_note_ready))
                .setContentText(context.getString(R.string.weekly_note_ready_detail))
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build()
        )
    }

    companion object {
        /** Opens the app at the coach. */
        const val OPEN_COACH = "app.ripple.OPEN_COACH"
        private const val CHANNEL = "weekly-note"
        private const val ID = 1
    }
}

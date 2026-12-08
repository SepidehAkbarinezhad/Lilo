package com.sepideh.lilo.task.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import com.sepideh.lilo.task.presentation.reminder.COMPLETE_TASK_ACTION
import com.sepideh.lilo.task.presentation.reminder.markDoneNotificationLabel
import com.sepideh.lilo.settings.domain.repo.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.sepideh.lilo.app.MainActivity
import com.sepideh.lilo.BuildConfig
import com.sepideh.lilo.R
import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.task.domain.model.ReminderSoundType
import com.sepideh.lilo.task.domain.usecase.TaskMutations
import kotlinx.coroutines.*
import org.koin.mp.KoinPlatform.getKoin

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra("taskId", -1)
        val triggerAt = intent.getLongExtra("triggerAt", -1)
        if (taskId < 0 || triggerAt < 0) return
        // Keeps the broadcast active after onReceive() returns
        // until asynchronous work finishes and pending.finish() is called.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val label =
                    markDoneNotificationLabel(getKoin().get<UserPreferencesRepository>().userPreferences.first().language)
                getKoin().get<TaskMutations>()
                    .deliverReminder(taskId, triggerAt) { showNotification(context, it, label) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e("LiloReminder", "Reminder delivery failed", e.takeIf { BuildConfig.DEBUG })
            } finally {
                pending.finish()
            }
        }
    }

    private fun showNotification(context: Context, task: Task, completeLabel: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val isLong = task.reminderSoundType == ReminderSoundType.LONG
        val channelId = if (isLong) "task_reminders_long" else "task_reminders"
        // Long is a temporary 22.4-second test asset; the system plays the file once.
        val soundResource = if (isLong) R.raw.lilo_reminder_long else R.raw.lilo_reminder
        // Persist a resource-name URI, since numeric resource IDs can change between builds.
        val sound = Uri.parse(
            "android.resource://${context.packageName}/raw/${
                context.resources.getResourceEntryName(soundResource)
            }"
        )
        val vibration = longArrayOf(0, 160, 100, 160)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelName =
                if (isLong) context.getString(R.string.task_reminders_long_channel) else "Task reminders"
            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(
                    sound,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                enableVibration(true)
                vibrationPattern = vibration
            }
            // Existing channel/user sound choices are retained by Android.
            manager.createNotificationChannel(channel)
            manager.getNotificationChannel(channelId)?.let { saved ->
                if (saved.sound == null || saved.importance < NotificationManager.IMPORTANCE_DEFAULT) {
                    Log.w(
                        "LiloReminder",
                        "Task reminder channel is silent or low importance; change its sound in notification settings"
                    )
                }
            }
        }
        val launch = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val complete = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderCompletionReceiver::class.java).apply {
                action = COMPLETE_TASK_ACTION
                data = Uri.parse("lilo://complete-task/${requireNotNull(task.id)}")
                putExtra("taskId", requireNotNull(task.id))
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(task.title)
            .setContentText(task.description).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(sound)
            .setVibrate(vibration)
            .addAction(android.R.drawable.checkbox_on_background, completeLabel, complete)
            .setAutoCancel(true).setContentIntent(launch).build()
        manager.notify("task:${task.id}", 0, notification)
    }
}

/** Exact alarms are removed at reboot; restore the next occurrence from Room. */
class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED,
                "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
            )
        ) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                getKoin().get<TaskMutations>().restoreReminders()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e("LiloReminder", "Could not restore reminders", e.takeIf { BuildConfig.DEBUG })
            } finally {
                pending.finish()
            }
        }
    }
}

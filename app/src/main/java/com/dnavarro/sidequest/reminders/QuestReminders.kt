package com.dnavarro.sidequest.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dnavarro.sidequest.MainActivity
import com.dnavarro.sidequest.R
import com.dnavarro.sidequest.SideQuestApp
import com.dnavarro.sidequest.model.AppState
import com.dnavarro.sidequest.model.Quest
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * "Expires today" reminders. One alarm is kept for the next day that has a quest due (and
 * wasn't set that same day); when it fires, a single notification lists that day's quests.
 * The alarm is inexact, so Android may deliver it a little after [REMIND_AT] to save battery.
 */
object QuestReminders {
    const val CHANNEL_ID = "quest_reminders"
    const val EXTRA_OPEN_QUESTS = "open_quests"
    val REMIND_AT: LocalTime = LocalTime.of(9, 0)
    private const val NOTIFICATION_ID = 2001

    /** Points the alarm at the next reminder for [state], or cancels it if none is needed. */
    fun schedule(context: Context, state: AppState, today: LocalDate = LocalDate.now()) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        val day = state.nextReminderDay(today)
        if (day == null) {
            alarms.cancel(pending)
            return
        }
        // A time already passed today (e.g. the phone was off at 9) fires right away.
        val at = day.atTime(REMIND_AT).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    /** Called when the alarm fires: expires overdue quests, then posts today's reminder. */
    fun deliver(context: Context) {
        val repository = (context.applicationContext as SideQuestApp).repository
        val today = LocalDate.now()
        repository.update { it.expireOverdue(today) }
        val state = repository.state.value
        val due = state.questsToRemindOn(today)
        if (due.isNotEmpty() && state.questReminderSentOn != today.toString()) {
            post(context, due)
            repository.update { it.markQuestReminderSent(today) }
        }
        // The process may stop as soon as the receiver returns, so don't wait for the batched save.
        repository.saveNow()
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun post(context: Context, quests: List<Quest>) {
        if (!canPost(context)) return
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_QUESTS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val single = quests.singleOrNull()
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_quest)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (single != null) {
            builder.setContentTitle("Quest expires today")
                .setContentText("“${single.name}” ends at midnight. Finish it for ${single.xp} XP!")
        } else {
            val style = NotificationCompat.InboxStyle()
            quests.take(6).forEach { style.addLine("${it.name} · ${it.xp} XP") }
            if (quests.size > 6) style.setSummaryText("+${quests.size - 6} more")
            builder.setContentTitle("${quests.size} quests expire today")
                .setContentText(quests.joinToString(", ") { it.name })
                .setStyle(style)
        }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permission was revoked between the check and posting; nothing to show.
        }
    }

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Quest reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A reminder on the day a quest expires"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, QuestReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class QuestReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = QuestReminders.deliver(context)
}

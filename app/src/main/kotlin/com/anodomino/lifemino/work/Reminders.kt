package com.anodomino.lifemino.work

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.anodomino.lifemino.*
import com.anodomino.lifemino.R
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.time.*
import kotlinx.coroutines.launch

object Notifications {
    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        for (channel in Reminder.Channel.entries)
            manager.createNotificationChannel(NotificationChannel(channel.id, channel.title, NotificationManager.IMPORTANCE_DEFAULT).apply {
                // Titles can be private, so the lock screen follows the user's own setting.
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
    }

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (android.os.Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    @android.annotation.SuppressLint("MissingPermission")
    fun show(context: Context, reminder: Reminder) {
        if (!allowed(context)) return
        val open = PendingIntent.getActivity(context, reminder.key.hashCode(), Links.intent(context, reminder.route), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val hidden = NotificationCompat.Builder(context, reminder.channel.id).setSmallIcon(R.drawable.ic_notification).setContentTitle("Lifemino").setContentText("A reminder").build()
        val builder = NotificationCompat.Builder(context, reminder.channel.id).setSmallIcon(R.drawable.ic_notification).setColor(0xFFC93A28.toInt())
            .setContentTitle(reminder.title).setContentText(reminder.text).setStyle(NotificationCompat.BigTextStyle().bigText(reminder.text))
            .setContentIntent(open).setAutoCancel(true).setPublicVersion(hidden)
        // The call to the morning prayer has no place on the screen in the evening. Today still shows what is open.
        if (reminder.channel == Reminder.Channel.REFLECT) builder.setTimeoutAfter(6 * 3600_000L)
        if (reminder.key.startsWith("task-")) {
            val done = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.DONE).putExtra("task", reminder.key.removePrefix("task-")).putExtra("key", reminder.key)
            builder.addAction(0, "Done", PendingIntent.getBroadcast(context, reminder.key.hashCode(), done, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else if (reminder.channel == Reminder.Channel.REFLECT) {
            // The key is "practice-", the id and the day. The day has ten characters.
            val done = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.DONE).putExtra("practice", reminder.key.removePrefix("practice-").dropLast(11)).putExtra("day", reminder.key.takeLast(10)).putExtra("key", reminder.key)
            builder.addAction(0, "Done", PendingIntent.getBroadcast(context, reminder.key.hashCode(), done, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        NotificationManagerCompat.from(context).notify(reminder.key, 1, builder.build())
    }
}

/** Opens a page of the app from a notification or widget. */
object Links {
    const val ROUTE = "route"
    fun intent(context: Context, route: String): Intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
        .setData(Uri.parse("lifemino:///$route")).putExtra(ROUTE, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/**
 * Only the next reminder is handed to Android. When it rings, everything due since the last time is
 * shown and the following one is planned, so nothing is lost when the phone was off.
 */
object Alarms {
    suspend fun all(core: Core, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<Reminder> = buildList {
        val db = core.db
        val settings = core.settings.now()
        // A reminder set for a moment that had already passed is not announced.
        fun add(reminder: Reminder, setAt: Instant) { if (reminder.at > setAt) add(reminder) }
        for (task in db.plan().allTasks()) if (!task.done && task.reminderAt != null)
            add(Reminder("task-${task.id}", task.reminderAt, task.title, task.notes.ifEmpty { "Task" }, "task/${task.id}", Reminder.Channel.PLAN), task.updatedAt)
        for (a in db.plan().allActivities()) if (a.reminderMinutes != null && a.completedAt == null) {
            val time = a.startAt.atZone(zone).toLocalTime().format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
            add(Reminder("activity-${a.id}", a.startAt.minusSeconds(a.reminderMinutes * 60L), a.title, "Starts at $time", "activity/${a.id}", Reminder.Channel.PLAN), a.updatedAt)
        }
        for (goal in db.plan().allGoals()) if (goal.remind && goal.targetDay != null && goal.completedAt == null)
            add(Reminder("goal-${goal.id}", ReminderPlan.at(goal.targetDay, ReminderPlan.MORNING, zone), goal.title, "Today is the day you chose for this goal", "goal/${goal.id}", Reminder.Channel.PLAN), goal.updatedAt)
        if (settings.showMoney) {
            for (p in db.money().allRepeating()) if (p.remind)
                add(Reminder("payment-${p.id}-${p.nextDay}", ReminderPlan.at(p.nextDay.minusDays(1), ReminderPlan.MORNING, zone), p.category.ifEmpty { "Payment" }, "Tomorrow: ${Amounts.show(p.amount, p.currency)}", "repeating", Reminder.Channel.MONEY), p.createdAt)
            for (loan in db.money().allLoans()) if (loan.settledDay == null) ReminderPlan.loan(loan.id, loan.person, loan.dueDay, loan.reminderDays, zone).forEach { add(it, loan.createdAt) }
        }
        fun time(minute: Int) = LocalTime.of(minute / 60, minute % 60)
        if (settings.showLearn) settings.reviewMinute?.let { minute ->
            addAll(ReminderPlan.reviews(db.learn().allCards().mapNotNull { it.dueDay }, time(minute), today, zone))
        }
        settings.eveningMinute?.let { minute ->
            for (day in listOf(today, today.plusDays(1))) if (db.diary().countOn(day) == 0)
                add(Reminder("diary-$day", ReminderPlan.at(day, time(minute), zone), "Your diary", DiaryQuestions.of(day, DayFacts()), "write", Reminder.Channel.DIARY))
        }
        if (settings.showReflect) {
            val done = db.reflect().allDays().groupBy({ it.practiceId }, { it.day })
            for (p in db.reflect().allPractices()) ReminderPlan.practice(p.id, p.title, p.weekdays, p.reminderMinute?.takeIf { p.remind }?.let(::time), done[p.id].orEmpty().toSet(), today, zone, p.firstDay, p.lastDay).forEach { add(it, p.createdAt) }
        }
    }

    suspend fun plan(core: Core) {
        val now = Instant.now()
        val since = core.local.remindersSince.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: now
        val (due, next) = ReminderPlan.split(all(core), since, now)
        for (reminder in due) {
            val text = if (reminder.channel == Reminder.Channel.DIARY) reminder.copy(text = DiaryQuestions.of(LocalDate.now(), core.store.factsOf(LocalDate.now()))) else reminder
            Notifications.show(core.context, text)
        }
        core.local.remindersSince = now.toEpochMilli()
        schedule(core.context, next)
    }

    fun canBeExact(context: Context) = android.os.Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun schedule(context: Context, at: Instant?) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.RING), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Without a reminder, wake up shortly after midnight for repeating payments, widgets and the next days.
        val midnight = LocalDate.now().plusDays(1).atTime(0, 5).atZone(ZoneId.systemDefault()).toInstant()
        val moment = (if (at != null && at < midnight) at else midnight).toEpochMilli()
        val second = PendingIntent.getBroadcast(context, 1, Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.RING), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (canBeExact(context)) { manager.cancel(second); manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, moment, intent) }
        else {
            // The first works even while the phone sleeps deeply but may be an hour late, the second comes within ten minutes.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, moment, intent)
            manager.setWindow(AlarmManager.RTC_WAKEUP, moment, 10 * 60_000L, second)
        }
    }
}

/** Rings, and plans again after a restart, an update or a change of the clock. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val core = App.of(context).core
        val pending = goAsync()
        core.scope.launch {
            try {
                if (intent.action == DONE) {
                    intent.getStringExtra("task")?.let { core.store.setDone(it, true) }
                    intent.getStringExtra("practice")?.let { id -> core.db.reflect().allPractices().firstOrNull { it.id == id }?.let { core.store.setDone(it, LocalDate.parse(intent.getStringExtra("day")), true) } }
                    NotificationManagerCompat.from(context).cancel(intent.getStringExtra("key"), 1)
                }
                core.store.bookRepeatingPayments(LocalDate.now())
                Alarms.plan(core)
                com.anodomino.lifemino.widget.Widgets.update(context)
            } finally { pending.finish() }
        }
    }
    companion object { const val RING = "com.anodomino.lifemino.RING"; const val DONE = "com.anodomino.lifemino.DONE" }
}

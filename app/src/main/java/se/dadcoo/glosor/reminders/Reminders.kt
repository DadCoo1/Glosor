package se.dadcoo.glosor.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import se.dadcoo.glosor.MainActivity
import se.dadcoo.glosor.R
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.learn.Kind
import se.dadcoo.glosor.learn.Planner
import se.dadcoo.glosor.learn.Scheduler
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Påminnelser – helt lokalt med WorkManager.
 *  • Dagliga påminnelser på valda tider, bara om det finns något att träna.
 *  • "Första minnestestet" 10 minuter efter att nya ord lärts in.
 */
object Reminders {
    const val CHANNEL = "traning"
    private const val DAILY = "daily-reminder"
    private const val TEN = "ten-minute-check"

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, "Träningspåminnelser", NotificationManager.IMPORTANCE_DEFAULT)
        ch.description = "Påminner när det är dags att träna glosor"
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun scheduleDaily(ctx: Context) {
        val s = Repository.get(ctx).state.value.settings
        val wm = WorkManager.getInstance(ctx)
        if (!s.remindersOn || s.reminderTimes.isEmpty()) { wm.cancelUniqueWork(DAILY); return }
        val now = LocalDateTime.now()
        val next = s.reminderTimes.sorted().flatMap { m ->
            listOf(0L, 1L).map { d -> now.toLocalDate().plusDays(d).atStartOfDay().plusMinutes(m.toLong()) }
        }.filter { it.isAfter(now.plusSeconds(30)) }.minOrNull() ?: return
        val delay = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()
        wm.enqueueUniqueWork(DAILY, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("type" to "daily"))
                .build())
    }

    fun scheduleTenMinuteCheck(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(TEN, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(10, TimeUnit.MINUTES)
                .setInputData(workDataOf("type" to "ten"))
                .build())
    }

    fun canNotify(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun notify(ctx: Context, id: Int, title: String, text: String) {
        if (!canNotify(ctx)) return
        val pi = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        val data = Repository.get(ctx).state.value
        when (inputData.getString("type")) {
            "ten" -> {
                val due = data.decks.sumOf { Scheduler.dueCount(it) }
                val now = System.currentTimeMillis()
                val geoDue = data.geo.reviews.values.count { it.step == 1 && it.dueAt <= now }
                if (due > 0) Reminders.notify(ctx, 2, "Dags för första minnestestet!",
                    "Det har gått 10 minuter. Testa $due kort nu – då fastnar de mycket bättre.")
                else if (geoDue > 0) Reminders.notify(ctx, 2, "Dags för första minnestestet!",
                    "Det har gått 10 minuter. Testa dina $geoDue länder igen – då fastnar de.")
            }
            else -> {
                val plans = Planner.today(data).filter { !it.done }
                val first = plans.firstOrNull()
                if (first != null) {
                    val text = when (first.kind) {
                        Kind.MOCK -> "Förhör i morgon! Kör generalrepetitionen – ca ${first.minutes} min."
                        Kind.QUICK -> "Förhör i dag! En snabb repetition på ${first.minutes} min gör susen."
                        Kind.LEARN -> "Nya glosor väntar: ${first.deck?.title ?: ""}. Lär in dem på ca ${first.minutes} min."
                        else -> "${first.title}: ${first.cards} kort, ca ${first.minutes} min."
                    }
                    Reminders.notify(ctx, 1, "Dags att träna glosor", text)
                } else {
                    val today = Scheduler.today()
                    val hw = data.geo.homework.firstOrNull { (it.testDay ?: Long.MAX_VALUE) >= today && today !in it.doneDays }
                    if (hw != null) {
                        val left = hw.testDay?.let { it - today }
                        val text = when (left) {
                            0L -> "Förhör i dag: ${hw.title}! En snabb repetition på kartan gör susen."
                            1L -> "Förhör i morgon: ${hw.title}. Kör en generalrepetition på kartan."
                            else -> "Öva ${hw.title} på kartan – 10 minuter räcker."
                        }
                        Reminders.notify(ctx, 1, "Dags att öva geografi", text)
                    }
                }
                Reminders.scheduleDaily(ctx)
            }
        }
        return Result.success()
    }
}

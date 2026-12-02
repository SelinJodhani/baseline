package app.baseline.notify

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
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.baseline.BaselineApp
import app.baseline.EXTRA_PAGE
import app.baseline.MainActivity
import app.baseline.PAGE_RECAP
import app.baseline.PAGE_REVIEW_TODAY
import app.baseline.R
import app.baseline.data.AppSettings
import app.baseline.insight.InsightEngine
import app.baseline.insight.Insights
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Intent extra: the notification type a launch came from, so opening it can be counted. */
const val EXTRA_NOTIFY = "baseline.notify"

/** Posting, scheduling and bookkeeping for the opt-in notifications. All decisions go through [NotifyPlanner]. */
object Notifier {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Mutex()

    private fun stateFile(ctx: Context) = File(ctx.filesDir, "notify/state.json")

    private fun load(ctx: Context): NotifyState =
        runCatching { json.decodeFromString(NotifyState.serializer(), stateFile(ctx).readText()) }.getOrDefault(NotifyState())

    private fun save(ctx: Context, st: NotifyState) {
        val f = stateFile(ctx)
        f.parentFile?.mkdirs()
        f.writeText(json.encodeToString(NotifyState.serializer(), st))
    }

    fun canPost(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        NotifyType.entries.forEach { t ->
            val importance = if (t == NotifyType.Signals) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW
            nm.createNotificationChannel(NotificationChannel(t.channel, t.channelName, importance).apply { description = t.channelText })
        }
    }

    /** Opening a notification resets that type's ignore streak. */
    suspend fun opened(ctx: Context, type: NotifyType) = lock.withLock { save(ctx, NotifyPlanner.opened(load(ctx), type)) }

    /** Post [note] if the planner allows it right now. Returns whether it went out. */
    suspend fun offer(ctx: Context, s: AppSettings, note: Note, now: ZonedDateTime = ZonedDateTime.now()): Boolean = lock.withLock {
        if (!canPost(ctx)) return false
        val (ok, st) = NotifyPlanner.decide(note.type, now, load(ctx), s)
        if (!ok) { save(ctx, st); return false }
        post(ctx, note)
        save(ctx, NotifyPlanner.sent(st, note.type, now))
        true
    }

    /** Builds and shows one notification. Private on the lock screen: only a generic line shows there. */
    fun post(ctx: Context, note: Note) {
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NOTIFY, note.type.id)
            when (note.type) {
                NotifyType.Recap -> putExtra(EXTRA_PAGE, PAGE_RECAP)
                NotifyType.Evening -> putExtra(EXTRA_PAGE, PAGE_REVIEW_TODAY)
                else -> Unit
            }
        }
        val pi = PendingIntent.getActivity(ctx, note.type.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val public = NotificationCompat.Builder(ctx, note.type.channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Baseline")
            .setContentText("Baseline has something for you")
            .build()
        val n = NotificationCompat.Builder(ctx, note.type.channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(note.title)
            .setContentText(note.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(note.text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        @Suppress("MissingPermission") // checked in canPost
        NotificationManagerCompat.from(ctx).notify(note.type.ordinal + 1, n)
    }

    private suspend fun insights(app: BaselineApp): Triple<AppSettings, InsightEngine, Insights>? {
        val s = app.store.settings.first()
        if (!s.onboarded) return null
        if (app.repository.state.value.summary == null) app.repository.loadInitial()
        val sum = app.repository.state.value.summary ?: return null
        val e = InsightEngine(sum, s, journal = app.journal.journal.first())
        return Triple(s, e, e.compute())
    }

    /** After a background refresh: signals off first (it would repeat in the brief), then the morning brief. */
    suspend fun afterRefresh(ctx: Context) {
        val app = ctx.applicationContext as BaselineApp
        val (s, e, i) = insights(app) ?: return
        if (s.notifySignals) NotifyPlanner.signals(i)?.let { if (offer(ctx, s, it)) return }
        if (s.notifyMorning) {
            val sleepIn = e.mainSleeps[i.today] != null
            NotifyPlanner.morning(i, s, sleepIn)?.let { offer(ctx, s, it) }
        }
        schedule(ctx, s, i)
    }

    /** (Re)plan the time-based ones: wind-down, evening tags, Sunday recap. Cancels the ones turned off. */
    fun schedule(ctx: Context, s: AppSettings, i: Insights?) {
        val wm = WorkManager.getInstance(ctx)
        val now = ZonedDateTime.now(i?.zone ?: java.time.ZoneId.systemDefault())
        fun at(type: NotifyType, whenAt: ZonedDateTime?) {
            val name = "baseline-notify-${type.id}"
            if (!type.enabled(s) || whenAt == null) { wm.cancelUniqueWork(name); return }
            val delay = Duration.between(now, whenAt).toMillis().coerceAtLeast(0)
            val req = OneTimeWorkRequestBuilder<NotifyWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(Data.Builder().putString(NotifyWorker.TYPE, type.id).build())
                .build()
            wm.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, req)
        }
        at(NotifyType.WindDown, i?.sleep?.suggestedBedtime?.let { NotifyPlanner.windDownAt(now, it) })
        at(NotifyType.Evening, NotifyPlanner.nextAt(now, s.eveningMinute))
        at(NotifyType.Recap, NotifyPlanner.nextRecapAt(now))
    }

    /** Called when settings change or the app starts: re-plan with what's known now. */
    suspend fun reschedule(ctx: Context) {
        val app = ctx.applicationContext as BaselineApp
        val s = app.store.settings.first()
        schedule(ctx, s, insights(app)?.third)
    }

    /** Runs one time-based notification, then plans the next one. */
    class NotifyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            val type = NotifyType.of(inputData.getString(TYPE)) ?: return Result.success()
            val app = applicationContext as BaselineApp
            val (s, _, i) = insights(app) ?: return Result.success()
            val journal = app.journal.journal.first()
            val note = when (type) {
                NotifyType.WindDown -> NotifyPlanner.windDown(i, s)
                NotifyType.Evening -> NotifyPlanner.evening(journal, i.today)
                NotifyType.Recap -> NotifyPlanner.recap()
                else -> null
            }
            note?.let { offer(applicationContext, s, it) }
            // Plan the next occurrence from a minute later, so this one isn't picked again.
            schedule(applicationContext, s, i)
            return Result.success()
        }

        companion object { const val TYPE = "type" }
    }
}

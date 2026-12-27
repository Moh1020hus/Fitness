package app.offlinefit

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import app.offlinefit.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

private fun Context.manager() = getSystemService(NotificationManager::class.java)
private fun Context.fit() = applicationContext as FitApplication
private const val FIXED = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

/** Where a notification or the widget leads. */
const val OPEN = "open"
private fun opens(c: Context, what: String): PendingIntent =
    PendingIntent.getActivity(c, what.hashCode(), Intent(c, MainActivity::class.java).setAction("app.offlinefit.$what").putExtra(OPEN, what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), FIXED)

internal fun useLanguage(d: AppData) { Lang.arabic = (d.language ?: Locale.getDefault().language) == "ar" }

/** Everything the app puts in the notification bar. */
object Notices {
    private const val REMIND = "reminders"
    private const val REST = "rest"
    private const val REST_OVER = "rest-over"

    fun channels(c: Context) {
        fun channel(id: String, name: String, importance: Int, change: NotificationChannel.() -> Unit = {}) = NotificationChannel(id, name, importance).apply(change)
        c.manager().createNotificationChannels(listOf(
            channel(REMIND, t("Reminders", "التذكيرات"), NotificationManager.IMPORTANCE_HIGH),
            channel(REST, t("Rest timer, running", "مؤقت الراحة، أثناء العد"), NotificationManager.IMPORTANCE_LOW) { setShowBadge(false) },
            channel(REST_OVER, t("Rest timer, finished", "مؤقت الراحة، عند الانتهاء"), NotificationManager.IMPORTANCE_HIGH) { enableVibration(true); vibrationPattern = longArrayOf(0, 350, 150, 350); setShowBadge(false) },
        ))
    }

    fun allowed(c: Context) = c.manager().areNotificationsEnabled()

    private fun show(c: Context, channel: String, id: Int, title: String, text: String?, open: String, change: Notification.Builder.() -> Unit = {}) {
        if (!allowed(c)) return
        c.manager().notify(id, Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_note).setColor(0xFF729CF0.toInt()).setContentTitle(title).setContentText(text)
            .setContentIntent(opens(c, open)).setAutoCancel(true).apply(change).build())
    }

    fun remind(c: Context, r: Reminder, d: AppData) {
        val day = LocalDate.now().toEpochDay()
        val fast = d.fastDay(day)
        val (title, text) = if (fast != null && r.kind == ReminderKind.BREAKFAST) t("Time for suhoor", "حان وقت السحور") to t("Dawn is at ${clockText(fast.dawn)}. Drink enough water.", "الفجر الساعة ${clockText(fast.dawn)}. اشرب ما يكفي من الماء.")
        else if (fast != null && r.kind == ReminderKind.DINNER) t("Time for iftar", "حان وقت الإفطار") to t("Start with water and something light.", "ابدأ بالماء وبشيء خفيف.")
        else when (r.kind) {
            ReminderKind.BREAKFAST, ReminderKind.LUNCH, ReminderKind.DINNER -> r.kind.label to t("Tap to log it or to see a suggestion.", "اضغط لتسجيل الوجبة أو لرؤية اقتراح.")
            ReminderKind.WATER -> t("Time for a glass of water", "حان وقت كوب ماء") to t("${d.water[day] ?: 0} of ${d.waterGoal} ml today", "${d.water[day] ?: 0} من ${d.waterGoal} مل اليوم")
            ReminderKind.TRAINING -> t("Time to train", "حان وقت التدريب") to (d.trainingPlan?.days?.getOrNull(d.nextTrainingDay())?.label ?: t("Tap to see workouts for today.", "اضغط لرؤية تمارين اليوم."))
            ReminderKind.WEIGH_IN -> t("Time to weigh in", "حان وقت قياس الوزن") to t("Best in the morning before breakfast.", "الأفضل صباحًا قبل الفطور.")
            ReminderKind.CHECK_IN -> t("Your weekly check-in", "مراجعتك الأسبوعية") to t("See how the week went and what comes next.", "اطّلع على نتائج الأسبوع وما يليه.")
        }
        show(c, REMIND, 100 + r.kind.ordinal, title, text, when (r.kind) { ReminderKind.TRAINING -> "train"; ReminderKind.WEIGH_IN -> "weight"; ReminderKind.CHECK_IN -> "check"; ReminderKind.WATER -> "home"; else -> "diary" })
    }

    fun resting(c: Context, until: Long) = show(c, REST, 1, t("Rest", "راحة"), null, "workout") {
        setOngoing(true).setOnlyAlertOnce(true).setWhen(until).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).setTimeoutAfter((until - System.currentTimeMillis()).coerceAtLeast(1)).setCategory(Notification.CATEGORY_STOPWATCH)
    }
    fun restOver(c: Context) { c.manager().cancel(1); show(c, REST_OVER, 2, t("Rest is over", "انتهت الراحة"), t("Time for the next set.", "حان وقت المجموعة التالية."), "workout") { setTimeoutAfter(20_000) } }
    fun restGone(c: Context) { c.manager().cancel(1); c.manager().cancel(2) }
}

/** The break between two sets. It keeps running when the screen is off, because an alarm ends it. */
object Rest {
    var until by mutableLongStateOf(0L); private set
    var all by mutableIntStateOf(1); private set

    fun start(c: Context, seconds: Int) { all = seconds.coerceAtLeast(1); set(c, System.currentTimeMillis() + seconds * 1000L) }
    fun add(c: Context, seconds: Int) { if (until > 0) { all = (all + seconds).coerceAtLeast(1); set(c, until + seconds * 1000L) } }
    fun stop(c: Context) { until = 0; Alarms.cancel(c, Alarms.REST); Notices.restGone(c) }
    fun over(c: Context) { until = 0; Notices.restOver(c) }

    private fun set(c: Context, end: Long) {
        if (end <= System.currentTimeMillis()) return stop(c)
        until = end; Alarms.at(c, Alarms.REST, end); Notices.resting(c, end)
    }
}

object Alarms {
    const val REST = "app.offlinefit.REST"
    const val REMIND = "app.offlinefit.REMIND"
    const val STEPS = "app.offlinefit.STEPS"

    private fun intent(c: Context, what: String) = PendingIntent.getBroadcast(c, what.hashCode(), Intent(c, AlarmReceiver::class.java).setAction(what), FIXED)

    fun at(c: Context, what: String, time: Long) {
        val m = c.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms()
        if (exact) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent(c, what)) else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent(c, what))
    }
    fun cancel(c: Context, what: String) = c.getSystemService(AlarmManager::class.java).cancel(intent(c, what))

    /** Sets the one next reminder, and the next reading of the step sensor. */
    fun plan(app: FitApplication) = CoroutineScope(Dispatchers.IO).launch {
        runCatching {
            val zone = ZoneId.systemDefault(); val now = LocalDateTime.now()
            val next = Reminders.next(app.store.load(), now)
            if (next == null) cancel(app, REMIND) else at(app, REMIND, next.atZone(zone).toInstant().toEpochMilli())
            // Every two hours, and just before midnight so that the steps land on the right day and the widget starts afresh.
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay()
            val read = listOf(now.plusHours(2), if (now < midnight.minusMinutes(3)) midnight.minusMinutes(2) else midnight.plusMinutes(1)).min()
            app.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, read.atZone(zone).toInstant().toEpochMilli(), intent(app, STEPS))
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.fit()
        val wait = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withTimeoutOrNull(8000) {
                    val d = app.store.load(); useLanguage(d)
                    when (i.action) {
                        Alarms.REST -> Rest.over(app)
                        Alarms.REMIND -> Reminders.due(d, LocalDateTime.now()).forEach { Notices.remind(app, it, d) }
                        else -> app.steps.read()
                    }
                    if (i.action != Alarms.REST) { Alarms.plan(app); FitWidget.refresh(app) }
                }
            } finally { wait.finish() }
        }
    }
}

/** Home screen widget: what can still be eaten today. */
class FitWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = refresh(c)

    companion object {
        fun refresh(c: Context) {
            runCatching {
                val m = AppWidgetManager.getInstance(c) ?: return
                val ids = m.getAppWidgetIds(ComponentName(c, FitWidget::class.java))
                if (ids.isNotEmpty()) m.updateAppWidget(ids, views(c))
            }
        }

        fun views(c: Context): RemoteViews {
            val app = c.fit(); val d = app.store.load(); useLanguage(d)
            val today = LocalDate.now().toEpochDay()
            val plan = d.currentProfile?.let { p -> DayPlans(d, LocalDate.now().year) { Burned.on(it, app.steps.log[it], d.workouts, p.weightKg) }.of(today) }
            val eaten = d.totals(today)
            val kcal = plan?.let { it.targetKcal - eaten.kcal.roundToInt() }
            val protein = plan?.let { it.proteinG - eaten.protein.roundToInt() }
            return RemoteViews(c.packageName, R.layout.widget).apply {
                setTextViewText(R.id.kcal, kcal?.let { kotlin.math.abs(it).grouped() } ?: "–")
                setTextViewText(R.id.kcal_label, if ((kcal ?: 0) >= 0) t("kcal left", "سعرة متبقية") else t("kcal over", "سعرة زائدة"))
                setTextViewText(R.id.protein, protein?.let { "${it.coerceAtLeast(0)} $gram" } ?: "–")
                setTextViewText(R.id.protein_label, t("protein left", "بروتين متبقٍ"))
                setInt(R.id.widget, "setLayoutDirection", if (Lang.arabic) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR)
                setImageViewBitmap(R.id.rings, rings(plan?.let { eaten.kcal / it.targetKcal } ?: 0.0, plan?.let { eaten.protein / it.proteinG } ?: 0.0))
                setOnClickPendingIntent(R.id.widget, opens(c, "diary"))
            }
        }

        private fun rings(outer: Double, inner: Double): Bitmap {
            val b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888); val canvas = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 15f; strokeCap = Paint.Cap.ROUND }
            fun ring(inset: Float, part: Double, color: Long, track: Long) {
                val r = RectF(inset, inset, 160 - inset, 160 - inset)
                p.color = track.toInt(); canvas.drawOval(r, p)
                p.color = color.toInt(); canvas.drawArc(r, -90f, (360 * part.coerceIn(0.0, 1.0)).toFloat().coerceAtLeast(0.1f), false, p)
            }
            ring(10f, outer, 0xFF65D9B2, 0xFF2C4240); ring(35f, inner, 0xFF729CF0, 0xFF343C49)
            return b
        }
    }
}

fun mayCount(c: Context) = Build.VERSION.SDK_INT < 29 || c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

package app.plainscan.pro

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.plainscan.MainActivity
import app.plainscan.R
import app.plainscan.container
import app.plainscan.ui.common.formatDate
import app.plainscan.ui.theme.Tint
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A free trial that hasn't ended: at [endsAt], [price] is charged for the first [period]. */
data class RunningTrial(val endsAt: Long, val price: String, val period: ProPeriod)

/**
 * Keeps the promise made where Pro is offered: a notice before a free trial turns into a
 * payment. It is set on this phone, by this phone; there is no server that could send it.
 */
class Trial(private val context: Context, private val pro: ProStore, private val now: () -> Long = System::currentTimeMillis) {
  private val prefs = context.getSharedPreferences("trial", Context.MODE_PRIVATE)

  /** The trial someone with Pro is in, as far as this phone knows. */
  val running: RunningTrial?
    get() = saved()?.takeIf { it.endsAt > now() && pro.state.value.active }

  /** Whether the phone would let the notice through. */
  val canNotify: Boolean
    get() =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

  /** [plan] has just been taken, and its trial starts now. */
  fun begin(plan: ProPlan) {
    if (plan.trialDays <= 0) return
    prefs.edit {
      clear()
      putLong(KEY_ENDS, now() + plan.trialDays * DAY)
      putLong(KEY_NOTICE, noticeAt(now(), plan.trialDays) ?: 0)
      putString(KEY_PRICE, plan.price)
      putString(KEY_PERIOD, plan.period.name)
    }
    schedule()
  }

  /** Sets the alarm for the notice, if there is one to come. Alarms don't outlive a restart of the phone. */
  fun schedule() {
    val trial = saved() ?: return
    val at = prefs.getLong(KEY_NOTICE, 0)
    if (at == 0L || trial.endsAt <= now()) return
    val alarm = Intent(context, TrialReceiver::class.java).setAction(ACTION_REMIND)
    val fire = PendingIntent.getBroadcast(context, 0, alarm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    // Within the hour is soon enough, so it needs no permission for exact alarms.
    ContextCompat.getSystemService(context, AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(at, now()), fire)
  }

  /** Gives the notice, unless it would be wrong: the trial was cancelled, or is over. Returns whether it was given. */
  suspend fun remind(): Boolean {
    val trial = saved() ?: return false
    if (prefs.getLong(KEY_NOTICE, 0) == 0L || trial.endsAt <= now()) return false
    withTimeoutOrNull(ASK_MS) { runCatching { pro.restore() } }
    prefs.edit { remove(KEY_NOTICE) }
    val state = pro.state.value
    if (!state.active || !state.renews || !canNotify) return false
    notify(trial)
    return true
  }

  // [canNotify] has just been checked, and a refusal in between only means no notice.
  @SuppressLint("MissingPermission")
  private fun notify(trial: RunningTrial) {
    val texts = context.container.localized(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(CHANNEL, texts.getString(R.string.trial_channel), NotificationManager.IMPORTANCE_DEFAULT)
      ContextCompat.getSystemService(context, NotificationManager::class.java)?.createNotificationChannel(channel)
    }
    val open = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_PRO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    val body = texts.getString(R.string.trial_notice_body, texts.priceOf(trial.price, trial.period))
    val notice =
      NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_scan)
        .setColor(Tint.Ink.toArgb())
        .setContentTitle(texts.getString(R.string.trial_notice_title, formatDate(trial.endsAt)))
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .setAutoCancel(true)
        .build()
    runCatching { NotificationManagerCompat.from(context).notify(NOTICE, notice) }
  }

  private fun saved(): RunningTrial? {
    val endsAt = prefs.getLong(KEY_ENDS, 0)
    val period = prefs.getString(KEY_PERIOD, null)?.let { runCatching { ProPeriod.valueOf(it) }.getOrNull() }
    return if (endsAt == 0L || period == null) null else RunningTrial(endsAt, prefs.getString(KEY_PRICE, null).orEmpty(), period)
  }

  companion object {
    const val ACTION_REMIND = "app.plainscan.action.TRIAL_NOTICE"
    private const val DAY = 86_400_000L
    /** How long before the end the notice comes: enough to decide, and to cancel. */
    private const val DAYS_BEFORE = 2
    private const val ASK_MS = 7_000L
    private const val CHANNEL = "trial"
    private const val NOTICE = 1
    private const val KEY_ENDS = "ends"
    private const val KEY_NOTICE = "notice"
    private const val KEY_PRICE = "price"
    private const val KEY_PERIOD = "period"

    /** When a trial of [days] from [start] is about to end; null if it is too short for a notice to mean anything. */
    fun noticeAt(start: Long, days: Int): Long? = if (days <= DAYS_BEFORE) null else start + (days - DAYS_BEFORE) * DAY
  }
}

/** "$99.99 al año". */
fun Context.priceOf(price: String, period: ProPeriod): String =
  getString(
    when (period) {
      ProPeriod.WEEK -> R.string.price_week
      ProPeriod.MONTH -> R.string.price_month
      ProPeriod.YEAR -> R.string.price_year
    },
    price,
  )

/**
 * Wakes the app for the notice. Also after the phone restarts or the app is updated, when all it
 * takes is that the app starts: that sets the alarm again (see PlainScanApp.onCreate).
 */
class TrialReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Trial.ACTION_REMIND) return
    val broadcast: PendingResult? = goAsync()
    val container = context.container
    container.appScope.launch {
      try {
        container.trial.remind()
      } finally {
        broadcast?.finish()
      }
    }
  }
}

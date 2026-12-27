package app.offlinefit

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import app.offlinefit.core.Lock
import app.offlinefit.core.t

/** Asks for the fingerprint, face or screen lock of the phone. It starts locked and locks again some time after the app was left. */
object Guard {
    var open by mutableStateOf(false)
    private var left = 0L
    private var asking = false
    /** The prompt of the phone can cover the app for a moment, which must not count as leaving it. */
    fun leave() { if (!asking) left = SystemClock.elapsedRealtime() }
    fun comeBack(afterMinutes: Int) { if (left > 0 && SystemClock.elapsedRealtime() - left >= afterMinutes * 60_000L) open = false; left = 0 }

    fun possible(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun unlock(a: Unlocking, done: (Boolean) -> Unit = {}) { asking = true; ask(a) { ok -> asking = false; if (ok) { left = 0; open = true }; done(ok) } }

    /** Can be replaced in tests, where nobody has a finger. */
    var ask: (Unlocking, (Boolean) -> Unit) -> Unit = { a, done -> a.confirm(done) }
}

/** The activity part: the system's own prompt, or before Android 11 its screen for confirming the screen lock. */
abstract class Unlocking : ComponentActivity() {
    private var waiting: ((Boolean) -> Unit)? = null
    private val confirm: ActivityResultLauncher<android.content.Intent> = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> waiting?.invoke(r.resultCode == Activity.RESULT_OK); waiting = null }

    fun confirm(done: (Boolean) -> Unit) {
        val title = t("Unlock Offline Fit", "افتح Offline Fit")
        if (Build.VERSION.SDK_INT >= 30) BiometricPrompt.Builder(this).setTitle(title).setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL).build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(true)
                override fun onAuthenticationError(code: Int, text: CharSequence) = done(false)
            })
        else {
            @Suppress("DEPRECATION") val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, null)
            if (i == null) done(false) else { waiting = done; confirm.launch(i) }
        }
    }
}

/** Pages with photos or body numbers, and the backup, which contains both. */
val Screen.isPrivate get() = when (this) {
    Screen.Body, Screen.BodyOverview, Screen.BodyFatPage, is Screen.SizePage, Screen.Photos, Screen.Compare, Screen.Weight, Screen.WeighDays, Screen.GoalPage, Screen.CheckIn, Screen.EditProfile, is Screen.Setup, Screen.BurnPage, Screen.BackupPage -> true
    else -> false
}

@Composable
fun shut(vm: FitViewModel, lock: Lock): Boolean {
    val activity = LocalActivity.current ?: return false
    // Without a screen lock on the phone there is nothing to ask for, and nobody should be locked out.
    return vm.data.lock != Lock.OFF && lock <= vm.data.lock && !Guard.open && remember(vm.data.lock) { Guard.possible(activity) }
}

/**
 * Shows [content] only while unlocked. Locked content is not even drawn, because sheets float above everything.
 * What was typed or open comes back after unlocking.
 */
@Composable
fun Gate(vm: FitViewModel, closed: Boolean, onBack: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    if (!closed) { holder.SaveableStateProvider("content") { content() }; return }
    val activity = LocalActivity.current as? Unlocking ?: return
    val owner = LocalLifecycleOwner.current
    fun ask() = Guard.unlock(activity)
    LaunchedEffect(Unit) { owner.lifecycle.withResumed { ask() } }
    val body = @Composable { Column(Modifier.fillMaxWidth().padding(top = 120.dp, start = 16.dp, end = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Badge(Icons.Rounded.Lock, pal.accent, 72.dp)
        Text(t("Locked", "مقفل"), style = Type.title)
        Soft(t("Use your fingerprint, face or screen lock.", "استخدم بصمتك أو وجهك أو قفل الشاشة."), align = TextAlign.Center)
        MainButton(t("Unlock", "فتح القفل"), Modifier.widthIn(max = 280.dp), icon = Icons.Rounded.Fingerprint) { ask() }
    } }
    if (onBack != null) Page("", onBack) { body() } else Box(Modifier.fillMaxSize().background(pal.page).systemBarsPadding()) { body() }
}

/** Stands in for a card with body numbers on a page that is otherwise open. */
@Composable
fun Private(vm: FitViewModel, what: String, content: @Composable () -> Unit) {
    if (!shut(vm, Lock.BODY)) return content()
    val activity = LocalActivity.current as? Unlocking ?: return
    Group { RowItem(what, sub = t("Locked. Tap to show.", "مقفل. اضغط للعرض."), lead = { Badge(Icons.Rounded.Lock, pal.accent) }, chevron = true) { Guard.unlock(activity) } }
}

@Composable
fun LockScreen(vm: FitViewModel) {
    val activity = LocalActivity.current as? Unlocking
    val able = activity != null && Guard.possible(activity)
    /** Every change needs the finger, so that nobody else can switch the lock off, and nobody switches on a lock that does not work. */
    fun change(l: Lock) { if (activity != null && l != vm.data.lock) Guard.unlock(activity) { ok -> if (ok) vm.update { it.copy(lock = l) } } }
    Page(t("App lock", "قفل التطبيق"), { vm.back() }) {
        if (!able) Card {
            Text(t("Your phone has no screen lock", "لا يوجد قفل شاشة على هاتفك"), style = Type.head)
            Soft(t("Set a fingerprint, PIN or pattern in the phone settings first. The app uses the same one.", "عيّن أولًا بصمة أو رمزًا أو نمطًا في إعدادات الهاتف، فالتطبيق يستخدم القفل نفسه."))
            CardLink(t("Open phone settings", "فتح إعدادات الهاتف")) { runCatching { activity?.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) } }
        } else {
            Picks(t("What to lock", "ما الذي يُقفل"), Lock.entries, vm.data.lock, { when (it) { Lock.OFF -> t("Nothing", "لا شيء"); Lock.BODY -> t("Photos and body data", "الصور وبيانات الجسم"); Lock.APP -> t("The whole app", "التطبيق كله") } },
                { when (it) { Lock.OFF -> null; Lock.BODY -> t("Progress photos, weight, measurements and backups", "صور التقدم والوزن والقياسات والنسخ الاحتياطية"); Lock.APP -> t("Reminders and the widget still show", "تبقى التذكيرات والأداة ظاهرة") } }) { change(it) }
            if (vm.data.lock != Lock.OFF) Group(t("Lock again", "إعادة القفل")) { Column(Modifier.padding(12.dp)) { Segments(listOf(0, 1, 5, 15), vm.data.lockAfter, { if (it == 0) t("At once", "فورًا") else t("$it min", "$it د") }) { m -> vm.update { it.copy(lockAfter = m) } } } }
            Soft(t("It opens with the fingerprint, face or screen lock of this phone. If the finger is not read, the PIN of the phone works too.", "يُفتح ببصمة هذا الهاتف أو وجهك أو قفل الشاشة. وإذا لم تُقرأ البصمة فرمز الهاتف يعمل أيضًا."), Modifier.padding(horizontal = 16.dp), Type.note)
        }
    }
}

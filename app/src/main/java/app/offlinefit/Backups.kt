package app.offlinefit

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.edit
import app.offlinefit.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Backups in a folder the user picked, written about once a day, and copies on request. The settings belong to this phone, so they are not part of the data.
 * The key made from the password is kept so that a backup can be written without asking. It is private to the app and in no backup.
 */
class Backups(private val app: FitApplication) {
    private val prefs = app.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val one = Mutex()
    var folder by mutableStateOf(prefs.getString("folder", null)?.let(Uri::parse)); private set
    /** Moments of the last automatic backup and the last copy, 0 if there was none. */
    var last by mutableLongStateOf(prefs.getLong("last", 0)); private set
    var copied by mutableLongStateOf(prefs.getLong("copied", 0)); private set
    var failed by mutableStateOf(prefs.getBoolean("failed", false)); private set
    var busy by mutableStateOf(false); private set
    var hasPassword by mutableStateOf(prefs.contains("key")); private set
    private val key get() = prefs.getString("key", null)?.let { k -> BackupKey(Base64.decode(prefs.getString("salt", ""), Base64.NO_WRAP), Base64.decode(k, Base64.NO_WRAP)) }
    val folderName get() = folder?.let { runCatching { DocumentsContract.getTreeDocumentId(it).substringAfterLast(':').ifEmpty { null } }.getOrNull() ?: t("Chosen folder", "المجلد المختار") }

    fun choose(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        app.contentResolver.takePersistableUriPermission(uri, flags)
        folder?.takeIf { it != uri }?.let { old -> runCatching { app.contentResolver.releasePersistableUriPermission(old, flags) } }
        // The names of files in another folder mean nothing here.
        if (uri != folder) prefs.edit { remove("mine") }
        prefs.edit { putString("folder", uri.toString()); remove("mark") }; folder = uri; plan()
    }
    fun stop() {
        folder?.let { runCatching { app.contentResolver.releasePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        prefs.edit { remove("folder"); remove("mine"); remove("failed"); remove("mark") }; folder = null; failed = false
        app.getSystemService(JobScheduler::class.java).cancel(JOB)
    }
    suspend fun password(text: String?) = withContext(Dispatchers.Default) {
        if (text == null) prefs.edit { remove("key"); remove("salt") }
        else BackupKey.make(text).let { k -> prefs.edit { putString("salt", Base64.encodeToString(k.salt, Base64.NO_WRAP)); putString("key", Base64.encodeToString(k.key, Base64.NO_WRAP)) } }
        prefs.edit { remove("mark") }; hasPassword = text != null
    }

    fun plan() {
        val jobs = app.getSystemService(JobScheduler::class.java) ?: return
        if (folder != null && jobs.getPendingJob(JOB) == null) jobs.schedule(JobInfo.Builder(JOB, ComponentName(app, BackupJob::class.java)).setPeriodic(12 * HOUR).setPersisted(true).setRequiresBatteryNotLow(true).build())
    }

    /** Writes a backup into the folder if the last one is a day old and something changed, or [now]. */
    suspend fun auto(now: Boolean = false): Boolean = one.withLock { withContext(Dispatchers.IO) {
        val tree = folder ?: return@withContext false
        val mark = listOf("data.json", "progress", "pictures").joinToString("-") { File(app.filesDir, it).lastModified().toString() }
        if (!now && (System.currentTimeMillis() - last < 22 * HOUR || prefs.getString("mark", null) == mark)) return@withContext true
        val data = app.store.load()
        if (data.profile == null) return@withContext true
        busy = true
        val cr = app.contentResolver
        val done = runCatching {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val name = fileName()
            val doc = DocumentsContract.createDocument(cr, parent, TYPE, "$name.part") ?: error("no file")
            val file = try {
                cr.openOutputStream(doc, "w")!!.buffered().use { Backup.write(it, data.toJson(), app.filesDir, key) }
                runCatching { DocumentsContract.renameDocument(cr, doc, name) }.getOrNull() ?: doc
            } catch (e: Exception) { runCatching { DocumentsContract.deleteDocument(cr, doc) }; throw e }
            // Only files this installation wrote are ever removed, and only once a newer one is complete.
            val mine = prefs.getString("mine", "")!!.lines().filter { it.isNotBlank() } + file.toString()
            mine.dropLast(KEEP).forEach { old -> runCatching { DocumentsContract.deleteDocument(cr, Uri.parse(old)) } }
            last = System.currentTimeMillis()
            prefs.edit { putString("mine", mine.takeLast(KEEP).joinToString("\n")); putLong("last", last); putString("mark", mark) }
        }
        failed = done.isFailure; prefs.edit { putBoolean("failed", failed) }; busy = false
        done.isSuccess
    } }

    /** Writes a copy to any place, for another device or a cloud storage. */
    suspend fun copyTo(data: AppData, uri: Uri) = withContext(Dispatchers.IO) { runCatching { app.contentResolver.openOutputStream(uri, "wt")!!.buffered().use { Backup.write(it, data.toJson(), app.filesDir, key) } }.onSuccess { made() } }
    /** Writes a copy into the cache, to be handed to another app. */
    suspend fun forSending(data: AppData): Result<File> = withContext(Dispatchers.IO) { runCatching {
        val dir = File(app.cacheDir, "backup").apply { deleteRecursively(); mkdirs() }
        File(dir, fileName()).also { f -> f.outputStream().buffered().use { Backup.write(it, data.toJson(), app.filesDir, key) } }
    }.onSuccess { made() } }
    private fun made() { copied = System.currentTimeMillis(); prefs.edit { putLong("copied", copied) } }

    /** Reads a backup. Pictures in it are added; pictures that are only on this phone stay. */
    suspend fun read(uri: Uri, password: String?): Result<AppData> = withContext(Dispatchers.IO) { runCatching {
        val dir = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            val data = app.contentResolver.openInputStream(uri)!!.use { Backup.read(it, password, dir) }
            listOf("progress", "pictures").forEach { d -> File(dir, d).listFiles().orEmpty().forEach { it.copyTo(File(app.filesDir, d).apply { mkdirs() }.resolve(it.name), overwrite = true) } }
            data
        } finally { dir.deleteRecursively() }
    } }

    companion object {
        const val TYPE = "application/octet-stream"
        private const val JOB = 7
        private const val KEEP = 3
        private const val HOUR = 3_600_000L
        fun fileName() = "offline-fit-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.US)) + ".backup"
    }
}

class BackupJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        val app = applicationContext as FitApplication
        CoroutineScope(Dispatchers.IO).launch { app.backups.auto(); jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters) = false
}

/** Where the folder picker opens. The top of the storage, its usual start, cannot be chosen. */
private val DOCUMENTS get() = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

private fun whenText(time: Long, today: Long) = if (time == 0L) t("Never", "لا يوجد") else Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).let { "${dayName(it.toLocalDate().toEpochDay(), today)} ${clockText(it.hour * 60 + it.minute)}" }

/** Chooses a file, warns, asks for the password if the file has one, and puts the data back. */
@Composable
fun restoring(vm: FitViewModel, warn: Boolean): () -> Unit {
    var ask by remember { mutableStateOf(false) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> vm.restore(u, null) } }
    fun pick() { runCatching { load.launch(arrayOf("*/*")) }.onFailure { vm.message = t("No app to choose files found", "لا يوجد تطبيق لاختيار الملفات") } }
    if (ask) Ask(t("Replace everything?", "استبدال كل شيء؟"), t("Restoring a backup replaces what is in the app now. Photos you have now are kept.", "استعادة النسخة تستبدل ما في التطبيق الآن، وتبقى صورك الحالية."), t("Choose file", "اختيار ملف"), { pick() }) { ask = false }
    vm.locked?.let { uri -> Sheet({ vm.locked = null }) {
        var word by rememberSaveable { mutableStateOf("") }
        Text(t("This backup has a password", "هذه النسخة محمية بكلمة مرور"), style = Type.title)
        Group { SecretRow(t("Password", "كلمة المرور"), word) { word = it } }
        if (vm.wrong) Text(t("That password is not right.", "كلمة المرور غير صحيحة."), style = Type.sub, color = pal.red)
        MainButton(if (vm.reading) t("Opening…", "جارٍ الفتح…") else t("Restore", "استعادة"), enabled = word.isNotEmpty() && !vm.reading) { vm.restore(uri, word) }
    } }
    return { if (warn) ask = true else pick() }
}

@Composable
fun BackupScreen(vm: FitViewModel) {
    val b = vm.backups; val context = LocalContext.current
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::backupInto) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backups.TYPE)) { it?.let(vm::copyTo) }
    var password by rememberSaveable { mutableStateOf(false) }
    var stop by remember { mutableStateOf(false) }
    val restore = restoring(vm, true)
    fun choose() { runCatching { folder.launch(b.folder ?: DOCUMENTS) }.onFailure { vm.message = t("No app to choose folders found", "لا يوجد تطبيق لاختيار المجلدات") } }
    Page(t("Backup", "النسخ الاحتياطي"), { vm.back() }) {
        if (b.folder == null) Card {
            Badge(Icons.Rounded.CloudOff, pal.orange, 48.dp)
            Text(t("Your data is only in this app", "بياناتك موجودة في هذا التطبيق فقط"), style = Type.title)
            Soft(t("Take the folder Documents or make a new one in it. The app then saves everything there about once a day: food, weight, workouts and progress photos.", "اختر مجلد المستندات أو أنشئ مجلدًا جديدًا داخله، وسيحفظ التطبيق كل شيء فيه مرة في اليوم تقريبًا: الطعام والوزن والتمارين وصور التقدم."))
            MainButton(t("Choose a folder", "اختر مجلدًا"), icon = Icons.Rounded.CreateNewFolder) { choose() }
        } else Group(t("Every day", "كل يوم"), t("The three newest backups are kept. This folder is on your phone, so also keep a copy somewhere else.", "تُحفظ أحدث ثلاث نسخ. هذا المجلد على هاتفك، فاحتفظ أيضًا بنسخة في مكان آخر.")) {
            RowItem(t("Folder", "المجلد"), sub = b.folderName, lead = { Badge(Icons.Rounded.Folder, pal.energy) }, chevron = true) { choose() }; Divider(64.dp)
            RowItem(t("Last backup", "آخر نسخة"), sub = if (b.failed) t("The last try did not work. Choose the folder again.", "لم تنجح المحاولة الأخيرة. اختر المجلد مجددًا.") else null, value = whenText(b.last, vm.today), lead = { Badge(if (b.failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, if (b.failed) pal.red else pal.energy) }); Divider(64.dp)
            RowItem(t("Back up now", "انسخ الآن"), color = pal.accent, lead = { Badge(Icons.Rounded.Backup, pal.accent) }, trail = { if (b.busy) CircularProgressIndicator(Modifier.size(22.dp), color = pal.accent, strokeWidth = 2.dp) }) { if (!b.busy) vm.backupNow() }; Divider(64.dp)
            RowItem(t("Stop daily backups", "إيقاف النسخ اليومي"), color = pal.red, lead = { Badge(Icons.Rounded.Block, pal.red) }) { stop = true }
        }
        Group(t("A copy for somewhere else", "نسخة لمكان آخر"), t("If the phone is lost, only a copy outside of it helps. This app has no internet access, so another app, such as your mail or cloud storage, has to carry it.", "إذا ضاع الهاتف فلن تفيد إلا نسخة خارجه. لا يملك هذا التطبيق اتصالًا بالإنترنت، لذلك ينقلها تطبيق آخر مثل البريد أو التخزين السحابي.")) {
            RowItem(t("Send a copy", "إرسال نسخة"), lead = { Badge(Icons.Rounded.Share, pal.steps) }, chevron = true) { vm.sendCopy { f ->
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
                val send = Intent(Intent.ACTION_SEND).setType(Backups.TYPE).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, uri) }
                context.startActivity(Intent.createChooser(send, null))
            } }; Divider(64.dp)
            RowItem(t("Save a copy as a file", "حفظ نسخة كملف"), lead = { Badge(Icons.Rounded.FileUpload, pal.steps) }, chevron = true) { runCatching { file.launch(Backups.fileName()) } }; Divider(64.dp)
            RowItem(t("Last copy", "آخر نسخة خارجية"), value = whenText(b.copied, vm.today), lead = { Badge(Icons.Rounded.Schedule, pal.soft) })
        }
        Group(t("Password", "كلمة المرور"), if (b.hasPassword) t("New backups can only be opened with your password. Nobody can recover it if you forget it.", "لا يمكن فتح النسخ الجديدة إلا بكلمة مرورك، ولا يستطيع أحد استعادتها إذا نسيتها.")
            else t("Without a password, anyone who gets a backup file can see your photos and body data.", "من دون كلمة مرور يستطيع أي شخص يحصل على الملف رؤية صورك وبيانات جسمك.")) {
            RowItem(if (b.hasPassword) t("Change the password", "تغيير كلمة المرور") else t("Set a password", "تعيين كلمة مرور"), lead = { Badge(Icons.Rounded.Password, pal.fat) }, chevron = true) { password = true }
            if (b.hasPassword) { Divider(64.dp); RowItem(t("Remove the password", "إزالة كلمة المرور"), color = pal.red, lead = { Badge(Icons.Rounded.LockOpen, pal.red) }) { vm.backupPassword(null) } }
        }
        Group { RowItem(t("Restore a backup", "استعادة نسخة احتياطية"), sub = t("Also reads backups of older versions", "يقرأ أيضًا نسخ الإصدارات السابقة"), lead = { Badge(Icons.Rounded.FileDownload, pal.carbs) }, chevron = true) { restore() } }
    }
    if (stop) Ask(t("Stop daily backups?", "إيقاف النسخ اليومي؟"), t("Backups that are already in the folder stay there.", "تبقى النسخ الموجودة في المجلد."), t("Stop", "إيقاف"), { b.stop() }) { stop = false }
    if (password) Sheet({ password = false }) {
        var a by remember { mutableStateOf("") }; var again by remember { mutableStateOf("") }
        Text(t("Password for backups", "كلمة مرور النسخ الاحتياطية"), style = Type.title)
        Group(note = if (a.isNotEmpty() && a.length < 8) t("Use at least 8 characters.", "استخدم 8 أحرف على الأقل.") else if (again.isNotEmpty() && again != a) t("The two are not the same yet.", "الكلمتان غير متطابقتين بعد.") else null) {
            SecretRow(t("Password", "كلمة المرور"), a) { a = it }; Divider(); SecretRow(t("Password again", "كلمة المرور مجددًا"), again) { again = it }
        }
        Soft(t("Write it down somewhere safe. Without it, the backups cannot be opened by anyone.", "اكتبها في مكان آمن. من دونها لا يستطيع أحد فتح النسخ."), Modifier.fillMaxWidth(), align = TextAlign.Center)
        MainButton(t("Save", "حفظ"), enabled = a.length >= 8 && a == again) { vm.backupPassword(a); password = false }
    }
}

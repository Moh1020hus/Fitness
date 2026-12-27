package app.offlinefit

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.util.AtomicFile
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.offlinefit.core.MoveLog
import app.offlinefit.core.t
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Steps from the phone's own sensor, and from Health Connect, where watches put theirs. */
class Steps(private val app: FitApplication) : SensorEventListener {
    private val file = AtomicFile(File(app.filesDir, "activity.json"))
    var log by mutableStateOf(runCatching { MoveLog.fromJson(file.readFully().decodeToString()) }.getOrDefault(MoveLog())); private set
    private val sensors = app.getSystemService(SensorManager::class.java)
    private val scope = CoroutineScope(Dispatchers.Main)
    private var listening = false
    private var saving: Job? = null
    private var waiting: CompletableDeferred<Unit>? = null

    val hasSensor get() = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Starts counting, if the person allowed it. The sensor counts on its own while the app is closed. */
    fun listen(): Boolean {
        val s = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return false
        if (!listening && mayCount(app)) listening = runCatching { sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL, 10_000_000) }.getOrDefault(false)
        return listening
    }

    /** Waits for one reading, for the background. */
    suspend fun read() {
        if (!listening && !listen()) return
        val w = CompletableDeferred<Unit>().also { waiting = it }
        sensors.flush(this)
        withTimeoutOrNull(4000) { w.await() }
        save(log)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val now = System.currentTimeMillis(); val day = LocalDate.now()
        log = log.counted(e.values[0].toLong(), now, day.toEpochDay(), day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        waiting?.complete(Unit)
        if (saving?.isActive != true) saving = scope.launch { delay(5000); save(log); withContext(Dispatchers.IO) { FitWidget.refresh(app) } }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private suspend fun save(l: MoveLog) = withContext(Dispatchers.IO) {
        synchronized(file) { val out = file.startWrite(); try { out.write(l.toJson().toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out) } }
    }

    // Health Connect

    val shares: Boolean get() = runCatching { HealthConnectClient.getSdkStatus(app) == HealthConnectClient.SDK_AVAILABLE }.getOrDefault(false)
    private val client by lazy { HealthConnectClient.getOrCreate(app) }
    suspend fun mayRead() = shares && runCatching { NEEDED.first() in client.permissionController.getGrantedPermissions() }.getOrDefault(false)

    /** Takes over the last [days] days. Only possible while the app is open. */
    suspend fun sync(days: Int = 30) {
        if (!mayRead()) return
        runCatching {
            val granted = client.permissionController.getGrantedPermissions()
            val zone = ZoneId.systemDefault(); val today = LocalDate.now()
            val wanted = buildSet { add(StepsRecord.COUNT_TOTAL); if (NEEDED[1] in granted) add(DistanceRecord.DISTANCE_TOTAL); if (NEEDED[2] in granted) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) }
            for (back in 0 until days) {
                val d = today.minusDays(back.toLong())
                val r = client.aggregate(AggregateRequest(wanted, TimeRangeFilter.between(d.atStartOfDay(zone).toInstant(), d.plusDays(1).atStartOfDay(zone).toInstant())))
                val steps = r[StepsRecord.COUNT_TOTAL]?.toInt() ?: 0
                val km = r[DistanceRecord.DISTANCE_TOTAL]?.inKilometers ?: 0.0
                val kcal = r[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt() ?: 0
                if (steps + kcal > 0) withContext(Dispatchers.Main) { log = log.shared(d.toEpochDay(), steps, km, kcal) }
            }
            save(log)
        }.onFailure { if (it is CancellationException) throw it }
    }

    /** For tests and for people without a sensor. */
    internal fun put(l: MoveLog) { log = l }

    companion object {
        val NEEDED = listOf(HealthPermission.getReadPermission(StepsRecord::class), HealthPermission.getReadPermission(DistanceRecord::class), HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class))
    }
}

/** Health Connect shows this when someone asks why the app wants the data. */
class HealthReasonActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { FitTheme(app.offlinefit.core.Lang.arabic) { Page(t("Your activity data", "بيانات نشاطك"), ::finish) {
            Text(t("Offline Fit reads steps, distance and active calories to adjust how much you can eat each day and to draw your charts. The data stays on this phone. The app has no internet access.",
                "يقرأ Offline Fit الخطوات والمسافة والسعرات النشطة ليضبط ما يمكنك أكله كل يوم ويرسم مخططاتك. تبقى البيانات على هذا الهاتف، ولا يملك التطبيق صلاحية الإنترنت."), style = Type.body)
        } } }
    }
}

package app.offlinefit

import android.app.Application
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.offlinefit.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

class FitApplication : Application() {
    val foods: FoodDatabase by lazy { assets.open("foods.tsv").bufferedReader().useLines { FoodDatabase.parseTsv(it) } }
}

/** Keeps all data in one private file. AtomicFile means a crash while saving leaves the old copy intact. */
class Store(dir: File) {
    private val file = File(dir, "data.json")
    private val atomic = AtomicFile(file)

    fun load(): AppData {
        if (!file.exists()) return AppData()
        return try {
            AppData.fromJson(atomic.readFully().decodeToString())
        } catch (e: Exception) {
            // Never overwrite data that could not be read.
            file.copyTo(File(file.parentFile, "data-unreadable-${System.currentTimeMillis()}.json"), overwrite = true)
            AppData()
        }
    }

    fun save(d: AppData) {
        val out = atomic.startWrite()
        try { out.write(d.toJson().toByteArray()); atomic.finishWrite(out) } catch (e: Exception) { atomic.failWrite(out); throw e }
    }
}

sealed interface Screen {
    data object Today : Screen
    data object Train : Screen
    data object Progress : Screen
    data object Plan : Screen
    data object EditProfile : Screen
    data object EditTraining : Screen
    data object WorkoutNow : Screen
    data class AddFood(val meal: Meal, val day: Long) : Screen
}

class FitViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app.filesDir)
    private val saving = Mutex()
    var data by mutableStateOf(store.load()); private set
    var message by mutableStateOf<String?>(null)
    val stack = mutableStateListOf<Screen>(Screen.Today)
    val screen get() = stack.last()
    val foods get() = getApplication<FitApplication>().foods

    val today get() = LocalDate.now().toEpochDay()
    val year get() = LocalDate.now().year
    val plan get() = data.currentProfile?.let { Planner.plan(it, year) }

    init { viewModelScope.launch(Dispatchers.IO) { runCatching { foods } } }

    fun update(change: (AppData) -> AppData) {
        data = change(data)
        viewModelScope.launch(Dispatchers.IO) {
            saving.withLock { runCatching { store.save(data) }.onFailure { message = "Could not save. Is the phone storage full?" } }
        }
    }

    fun open(s: Screen) { stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun tab(s: Screen) { stack.clear(); stack.add(s) }

    fun addEntry(meal: Meal, day: Long, name: String, amount: String, n: Nutrients, source: Source) {
        update { it.copy(entries = it.entries + FoodEntry(System.currentTimeMillis(), day, meal, name, amount, n, source)) }
        message = "Added $name"
    }

    fun export(uri: Uri) = viewModelScope.launch {
        val json = data.toJson()
        message = withContext(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }
        }.fold({ "Backup saved" }, { "Could not write the backup" })
    }

    fun import(uri: Uri) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            runCatching { AppData.fromJson(getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }) }
        }.fold({ restored -> update { restored }; message = "Backup restored" }, { message = "That file is not an Offline Fit backup" })
    }
}

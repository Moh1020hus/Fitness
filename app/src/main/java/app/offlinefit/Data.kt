package app.offlinefit

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import java.nio.channels.FileChannel
import java.time.LocalDate
import java.util.Locale

class FitApplication : Application() {
    /** Everyday foods with Arabic names. The photo model knows exactly these. */
    val catalogue: List<Food> by lazy { assets.open("catalogue.tsv").bufferedReader().useLines { FoodDatabase.parseCatalogue(it) } }
    val foods: FoodDatabase by lazy {
        FoodDatabase(catalogue + assets.open("foods.tsv").bufferedReader().useLines { FoodDatabase.parseTsv(it).foods })
    }
    val meals: MealPlanner by lazy { assets.open("meals.txt").bufferedReader().useLines { l -> MealPlanner.load(l, catalogue.associateBy { it.name }) } }
    val recognizer by lazy { FoodRecognizer(this, catalogue) }
    /** Packaged products by barcode. Read straight from the installed app, so it takes no memory worth mentioning. */
    val products: ProductList by lazy {
        ProductList(runCatching { assets.openFd("products.bin").use { f -> f.createInputStream().channel.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.length) } }
            .getOrElse { java.nio.ByteBuffer.wrap(assets.open("products.bin").use { it.readBytes() }) })
    }
    val store by lazy { Store(filesDir) }
    val steps by lazy { Steps(this) }

    override fun onCreate() {
        super.onCreate()
        useLanguage(store.load())
        Notices.channels(this)
        steps.listen()
        Alarms.plan(this)
    }
}

/** Keeps all data in one private file. AtomicFile means a crash while saving leaves the old copy intact. */
class Store(dir: File) {
    private val file = File(dir, "data.json")
    private val atomic = AtomicFile(file)

    @Synchronized fun load(): AppData {
        if (!file.exists()) return AppData()
        return try {
            AppData.fromJson(atomic.readFully().decodeToString())
        } catch (e: Exception) {
            // Never overwrite data that could not be read.
            file.copyTo(File(file.parentFile, "data-unreadable-${System.currentTimeMillis()}.json"), overwrite = true)
            AppData()
        }
    }

    @Synchronized fun save(d: AppData) {
        val out = atomic.startWrite()
        try { out.write(d.toJson().toByteArray()); atomic.finishWrite(out) } catch (e: Exception) { atomic.failWrite(out); throw e }
    }
}

enum class ScanMode { FOOD, PACK }

sealed interface Screen {
    // The four pages of the bottom bar
    data object Home : Screen
    data object Journal : Screen
    data object Train : Screen
    data object Me : Screen

    data object Diary : Screen
    data object Calories : Screen
    data object Weight : Screen
    data object StepsPage : Screen
    data object Workouts : Screen
    data object RemindersPage : Screen
    data object Meals : Screen
    data class EditMeal(val meal: SavedMeal) : Screen
    data object EditProfile : Screen
    data object History : Screen
    data class AddFood(val meal: Meal, val day: Long) : Screen
    data class Scan(val mode: ScanMode, val meal: Meal, val day: Long) : Screen
    data object BuildPlan : Screen
    data object Ideas : Screen
    data class EditPlan(val plan: TrainingPlan) : Screen
    data object WorkoutNow : Screen
}

class FitViewModel(app: Application) : AndroidViewModel(app) {
    private val fit get() = getApplication<FitApplication>()
    private val store = fit.store
    private val saving = Mutex()
    var data by mutableStateOf(store.load()); private set
    var message by mutableStateOf<String?>(null)
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen get() = stack.last()
    var day by mutableStateOf(LocalDate.now().toEpochDay())
    /** How often another suggestion was asked for, by day and meal. */
    val shuffles = mutableStateMapOf<Pair<Long, Meal>, Int>()

    val foods get() = fit.foods
    val recognizer get() = fit.recognizer
    val today get() = LocalDate.now().toEpochDay()
    val year get() = LocalDate.now().year
    val products get() = fit.products
    val steps get() = fit.steps
    val plan get() = planOn(today)
    /** With steps switched on, the target of a day follows what was burned on that day. */
    fun planOn(day: Long) = data.currentProfile?.let { Planner.plan(it, year, if (data.followActivity) burned(day) else null) }
    fun burned(day: Long) = data.currentProfile?.let { Burned.on(day, steps.log[day], data.workouts, it.weightKg) } ?: 0
    fun km(day: Long) = steps.log[day].let { m -> if (m.km > 0) m.km else Burned.km(m.steps, data.profile?.heightCm ?: 170.0) }
    val arabic get() = (data.language ?: Locale.getDefault().language) == "ar"

    init {
        Lang.arabic = arabic
        viewModelScope.launch(Dispatchers.IO) { runCatching { foods; fit.meals } }
    }

    fun update(change: (AppData) -> AppData) {
        val before = data
        data = change(data)
        Lang.arabic = arabic
        viewModelScope.launch(Dispatchers.IO) {
            saving.withLock { runCatching { store.save(data) }.onSuccess { if (before.reminders != data.reminders) Alarms.plan(fit); FitWidget.refresh(fit) }.onFailure { message = t("Could not save. Is the phone storage full?", "تعذر الحفظ. هل ذاكرة الهاتف ممتلئة؟") } }
        }
    }

    fun open(s: Screen) { stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun tab(s: Screen) { stack.clear(); stack.add(s) }
    /** The food page of [day], with the home page behind it. */
    fun diary(day: Long) { this.day = day; stack.clear(); stack.add(Screen.Home); stack.add(Screen.Diary) }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }

    /** The meal one would log at this hour. */
    fun mealNow(): Meal = when (java.time.LocalTime.now().hour) { in 4..10 -> Meal.BREAKFAST; in 11..15 -> Meal.LUNCH; in 17..22 -> Meal.DINNER; else -> Meal.SNACK }

    fun suggestions(day: Long): List<MealSuggestion> {
        val p = planOn(day) ?: return emptyList()
        val left = Meal.entries.filter { m -> data.on(day).none { it.meal == m } }
        return fit.meals.suggest(data, p, day, Meal.entries.associateWith { shuffles[day to it] ?: 0 }, left)
    }

    fun log(meal: Meal, day: Long, food: Food, grams: Double, source: Source) {
        update { it.withEntry(meal, day, food, grams, source, newId(it)) }
        message = t("Added ${food.label}", "تمت إضافة ${food.label}")
    }

    fun logIdea(meal: Meal, day: Long, idea: MealIdea) {
        update { d -> idea.items.fold(d) { a, i -> a.withEntry(meal, day, i.food, i.grams, Source.SEARCH, newId(a)) } }
        message = t("Added ${idea.name}", "تمت إضافة ${idea.name}")
    }

    /** A saved meal is one line in the diary, however many foods are in it. */
    fun logMeal(at: Meal, day: Long, m: SavedMeal, servings: Double = 1.0) {
        update { d -> d.copy(entries = d.entries + FoodEntry(newId(d), day, at, m.name, servings.short(), m.perServing * servings, Source.MEAL, foodId = "m-${m.id}"), savedMeals = listOf(m) + d.savedMeals.filter { it.id != m.id }) }
        message = t("Added ${m.name}", "تمت إضافة ${m.name}")
    }

    fun drink(ml: Int) = update { d -> d.copy(water = d.water.filterKeys { it > today - 400 } + (today to ((d.water[today] ?: 0) + ml).coerceIn(0, 15_000))) }

    fun hide(card: String) = update { it.copy(hidden = it.hidden + card) }

    fun remember(food: Food, source: Source, grams: Double) = update { it.remember(food, source, grams, System.currentTimeMillis(), eaten = false) }

    private fun newId(d: AppData) = maxOf(System.currentTimeMillis(), (d.entries.maxOfOrNull { it.id } ?: 0) + 1)

    private fun AppData.withEntry(meal: Meal, day: Long, food: Food, grams: Double, source: Source, id: Long): AppData {
        val e = FoodEntry(id, day, meal, food.name, "${grams.short()} g", food.forGrams(grams), source, food.nameAr, food.id, grams)
        return copy(entries = entries + e).remember(food, source, grams, System.currentTimeMillis())
    }

    // Small pictures for the history, one per food.
    private val pictures = File(app.filesDir, "pictures")
    fun picture(foodId: String) = File(pictures, foodId.replace(Regex("[^\\w-]"), "_") + ".jpg")
    fun keepPicture(foodId: String, photo: Bitmap) = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            pictures.mkdirs()
            val side = minOf(photo.width, photo.height)
            val square = Bitmap.createBitmap(photo, (photo.width - side) / 2, (photo.height - side) / 2, side, side)
            picture(foodId).outputStream().use { Bitmap.createScaledBitmap(square, 240, 240, true).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        }
    }

    fun startWorkout(day: PlannedDay) {
        if (data.draft == null) update { it.copy(draft = Workout(today, day.name, emptyList(), nowMinute()), draftDay = day) }
        open(Screen.WorkoutNow)
    }

    fun export(uri: Uri) = viewModelScope.launch {
        val json = data.toJson()
        message = withContext(Dispatchers.IO) {
            runCatching { fit.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }
        }.fold({ t("Backup saved", "تم حفظ النسخة الاحتياطية") }, { t("Could not write the backup", "تعذر حفظ النسخة الاحتياطية") })
    }

    fun import(uri: Uri) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            runCatching { AppData.fromJson(fit.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }) }
        }.fold({ restored -> update { restored }; message = t("Backup restored", "تمت استعادة النسخة الاحتياطية") },
            { message = t("That file is not an Offline Fit backup", "هذا الملف ليس نسخة احتياطية من Offline Fit") })
    }
}

/** While a workout runs, durationMin holds the minute it started. Finishing replaces it with the length. */
fun nowMinute() = (System.currentTimeMillis() / 60000).toInt()

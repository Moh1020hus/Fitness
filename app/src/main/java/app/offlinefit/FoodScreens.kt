package app.offlinefit

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.offlinefit.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private fun mealNow() = when (LocalTime.now().hour) { in 4..10 -> Meal.BREAKFAST; in 11..15 -> Meal.LUNCH; in 18..22 -> Meal.DINNER; else -> Meal.SNACK }

@Composable
fun TodayScreen(vm: FitViewModel) {
    var day by rememberSaveable { mutableLongStateOf(vm.today) }
    val plan = vm.plan ?: return
    val eaten = vm.data.totals(day)
    val title = when (day) { vm.today -> "Today"; vm.today - 1 -> "Yesterday"; else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE d MMM")) }
    Page(title) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconButton({ day-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Day before") }
            Button({ vm.open(Screen.AddFood(mealNow(), day)) }) { Icon(Icons.Default.Add, null); Text("Add food") }
            IconButton({ day++ }, enabled = day < vm.today) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Day after") }
        }
        Panel {
            val left = plan.targetKcal - eaten.kcal.roundToInt()
            Text(if (left >= 0) "${left.grouped()} kcal left" else "${(-left).grouped()} kcal over", style = MaterialTheme.typography.headlineSmall)
            Muted("${eaten.kcal.roundToInt().grouped()} eaten of ${plan.targetKcal.grouped()}")
            Meter(eaten.kcal, plan.targetKcal.toDouble())
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Macro("Protein", eaten.protein, plan.proteinG, Modifier.weight(1f))
                Macro("Carbs", eaten.carbs, plan.carbsG, Modifier.weight(1f))
                Macro("Fat", eaten.fat, plan.fatG, Modifier.weight(1f))
            }
        }
        val list = vm.data.on(day)
        if (list.isEmpty()) Muted("Nothing logged yet. Scan a label, take a photo of your plate, or search the food list.")
        Meal.entries.forEach { meal ->
            val items = list.filter { it.meal == meal }
            if (items.isNotEmpty()) Panel {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(meal.label, style = MaterialTheme.typography.titleMedium)
                    Text("${items.sumOf { it.nutrients.kcal }.roundToInt().grouped()} kcal", style = MaterialTheme.typography.titleMedium)
                }
                items.forEach { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name)
                            Muted("${e.amount}, ${e.nutrients.kcal.roundToInt()} kcal, ${e.nutrients.protein.short()} g protein" + if (e.source == Source.PHOTO) ", estimate" else "")
                        }
                        IconButton({ vm.update { d -> d.copy(entries = d.entries.filter { it.id != e.id }) } }) { Icon(Icons.Default.Delete, "Remove ${e.name}") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Meter(value: Double, target: Double) = LinearProgressIndicator(
    { if (target > 0) (value / target).coerceIn(0.0, 1.0).toFloat() else 0f }, Modifier.fillMaxWidth().height(8.dp),
    color = if (value > target * 1.05) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {},
)

@Composable
private fun Macro(name: String, value: Double, target: Int, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Muted(name)
    Text("${value.roundToInt()} / $target g")
    LinearProgressIndicator({ if (target > 0) (value / target).coerceIn(0.0, 1.0).toFloat() else 0f }, Modifier.fillMaxWidth(),
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {})
}

private enum class Way(val label: String) { LABEL("Scan label"), PHOTO("Food photo"), SEARCH("Search"), MANUAL("Type in") }

@Composable
fun AddFoodScreen(vm: FitViewModel, startMeal: Meal, day: Long) {
    var meal by rememberSaveable { mutableStateOf(startMeal) }
    var way by rememberSaveable { mutableStateOf(Way.LABEL) }
    val add = { name: String, amount: String, n: Nutrients, s: Source -> vm.addEntry(meal, day, name, amount, n, s) }
    Page("Add food", { vm.back() }) {
        Choices(Meal.entries, meal, { it.label }) { meal = it }
        SecondaryScrollableTabRow(way.ordinal, edgePadding = 0.dp) { Way.entries.forEach { w -> Tab(w == way, { way = w }, text = { Text(w.label) }) } }
        when (way) {
            Way.LABEL -> LabelTab(vm, add)
            Way.PHOTO -> PhotoTab(vm, add) { way = Way.SEARCH }
            Way.SEARCH -> SearchTab(vm, add)
            Way.MANUAL -> ManualTab(add)
        }
    }
}

private typealias Add = (String, String, Nutrients, Source) -> Unit

/** Camera and gallery buttons. The phone's own camera app takes the picture, so no camera permission is needed. */
@Composable
private fun PhotoButtons(vm: FitViewModel, onPhoto: (Uri) -> Unit) {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) pending?.let(onPhoto) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(onPhoto) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({
            val dir = File(context.cacheDir, "photos").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(dir, "${System.currentTimeMillis()}.jpg"))
            pending = uri
            try { camera.launch(uri) } catch (e: ActivityNotFoundException) { vm.message = "No camera app found" }
        }) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("Take photo") }
        OutlinedButton({ gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("From gallery") }
    }
}

@Composable
private fun LabelTab(vm: FitViewModel, add: Add) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LabelResult?>(null) }
    Muted("Fill the frame with the nutrition table and hold the phone straight. Works with labels in English.")
    PhotoButtons(vm) { uri ->
        busy = true; result = null
        scope.launch {
            result = runCatching { LabelReader.read(withContext(Dispatchers.IO) { loadPhoto(context, uri, 2400) }) }
                .getOrElse { LabelResult(null, null, null, emptyList(), emptyList()) }
            busy = false
        }
    }
    if (busy) CircularProgressIndicator()
    result?.let { r ->
        if (!r.found) Text("No nutrition table found. Try again closer, with more light and no glare.", color = MaterialTheme.colorScheme.error)
        else key(r) { LabelReview(vm, r, add) }
    }
}

@Composable
fun LabelReview(vm: FitViewModel, r: LabelResult, add: (String, String, Nutrients, Source) -> Unit) {
    val per100 = r.per100 != null
    val base = r.per100 ?: r.perServing!!
    fun show(v: Double?, name: String) = if (name in r.missing) "" else v?.short() ?: ""
    var name by rememberSaveable { mutableStateOf("") }
    var kcal by rememberSaveable { mutableStateOf(show(base.kcal, "calories")) }
    var protein by rememberSaveable { mutableStateOf(show(base.protein, "protein")) }
    var carbs by rememberSaveable { mutableStateOf(show(base.carbs, "carbs")) }
    var fat by rememberSaveable { mutableStateOf(show(base.fat, "fat")) }
    var amount by rememberSaveable { mutableStateOf(if (per100) (r.servingGrams ?: 100.0).short() else "1") }
    val n = if (listOf(kcal, protein, carbs, fat).all { it.num() != null })
        base.copy(kcal = kcal.num()!!, protein = protein.num()!!, carbs = carbs.num()!!, fat = fat.num()!!) else null
    val many = amount.num()
    Panel {
        Text(if (per100) "Read from label, per 100 g" else "Read from label, per serving" + (r.servingGrams?.let { " (${it.short()} g)" } ?: ""), style = MaterialTheme.typography.titleMedium)
        Muted("Check the numbers against the label before you add it.")
        if (r.missing.isNotEmpty()) Text("Could not read: ${r.missing.joinToString()}. Please fill in.", color = MaterialTheme.colorScheme.error)
        r.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        MacroFields(kcal, { kcal = it }, protein, { protein = it }, carbs, { carbs = it }, fat, { fat = it })
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Product name") }, singleLine = true)
        NumberField(if (per100) "How many grams did you have?" else "How many servings did you have?", amount, { amount = it }, Modifier.fillMaxWidth())
        if (n != null && many != null) {
            val total = n * (if (per100) many / 100 else many)
            Totals(total)
            Button({
                val title = name.ifBlank { "Scanned food" }
                val full = if (per100) n else r.servingGrams?.let { n * (100 / it) }
                if (name.isNotBlank() && full != null) {
                    val f = Food("my-${System.currentTimeMillis()}", title, full, listOfNotNull(r.servingGrams?.let { Portion("1 serving", it) }))
                    vm.update { d -> d.copy(myFoods = d.myFoods.filter { !it.name.equals(title, true) } + f) }
                }
                add(title, if (per100) "${many.short()} g" else if (many == 1.0) "1 serving" else "${many.short()} servings", total, Source.LABEL)
                vm.back()
            }, Modifier.fillMaxWidth(), enabled = many > 0) { Text("Add") }
            Muted("Give it a name and you can find it under Search next time.")
        }
    }
}

@Composable
private fun MacroFields(k: String, sk: (String) -> Unit, p: String, sp: (String) -> Unit, c: String, sc: (String) -> Unit, f: String, sf: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("Calories", k, sk, Modifier.weight(1f)); NumberField("Protein g", p, sp, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("Carbs g", c, sc, Modifier.weight(1f)); NumberField("Fat g", f, sf, Modifier.weight(1f))
    }
}

@Composable
private fun Totals(n: Nutrients) = Column {
    Text("${n.kcal.roundToInt().grouped()} kcal", style = MaterialTheme.typography.headlineSmall)
    Text("Protein ${n.protein.short()} g   Carbs ${n.carbs.short()} g   Fat ${n.fat.short()} g")
    val more = listOfNotNull(n.fiber?.let { "Fibre ${it.short()} g" }, n.sugar?.let { "Sugar ${it.short()} g" }, n.satFat?.let { "Saturated ${it.short()} g" }, n.sodiumMg?.let { "Sodium ${it.roundToInt()} mg" })
    if (more.isNotEmpty()) Muted(more.joinToString("   "))
}

@Composable
private fun PhotoTab(vm: FitViewModel, add: Add, search: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recogniser = remember { DishRecognizer(context.applicationContext) }
    var busy by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var guesses by remember { mutableStateOf<List<Guess>?>(null) }
    var failed by remember { mutableStateOf(false) }
    Muted("Best with one dish per photo, from above, filling the frame.")
    PhotoButtons(vm) { uri ->
        busy = true; guesses = null; failed = false
        scope.launch {
            runCatching {
                val b = withContext(Dispatchers.IO) { loadPhoto(context, uri, 1024) }
                photo = b
                guesses = recogniser.recognise(b)
            }.onFailure { failed = true }
            busy = false
        }
    }
    photo?.let { Image(it.asImageBitmap(), "Your photo", Modifier.fillMaxWidth().height(200.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop) }
    if (busy) CircularProgressIndicator()
    if (failed) Text("That photo could not be read. Try another one.", color = MaterialTheme.colorScheme.error)
    guesses?.let { key(it) { DishReview(vm, it, add, search) } }
}

@Composable
fun DishReview(vm: FitViewModel, guesses: List<Guess>, add: (String, String, Nutrients, Source) -> Unit, search: () -> Unit) {
    val known = guesses
    val sure = (known.firstOrNull()?.confidence ?: 0f) >= 0.5f
    var picked by remember { mutableStateOf(known.firstOrNull().takeIf { sure }) }
    if (known.isEmpty()) { Text("I do not recognise this food."); OutlinedButton(search) { Text("Search the food list") }; return }
    Panel {
        Text(if (sure) "Looks like" else "Not sure. Is it one of these?", style = MaterialTheme.typography.titleMedium)
        Choices(known, picked, { it.dish.name }) { picked = it }
        TextButton(search) { Text("None of these, search instead") }
    }
    picked?.let { g ->
        val food = g.dish.foodId?.let { vm.foods[it] }
        if (food == null) Panel {
            Text("${g.dish.name} has no nutrition data in the app.")
            Muted("Search for something similar, or for its main ingredients.")
            OutlinedButton(search) { Text("Search the food list") }
        } else key(g) { AmountPanel(food, g.dish.name, g.dish.grams, photo = true) { grams, n -> add(g.dish.name, "about ${grams.short()} g", n, Source.PHOTO) } }
    }
}

private fun round5(g: Double) = (g / 5).roundToInt() * 5.0

/** Choose how much of a food. For photos the weight is the main unknown, so it shows a range. */
@Composable
private fun AmountPanel(food: Food, title: String, typical: Double, photo: Boolean, onAdd: (Double, Nutrients) -> Unit) {
    var grams by rememberSaveable { mutableStateOf(typical.short()) }
    Panel {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (photo) {
            Muted("Values from: ${food.name}")
            Text("How big is the portion?")
            val sizes = listOf("Small" to round5(typical * 0.65), "Medium" to typical, "Large" to round5(typical * 1.5))
            Choices(sizes, sizes.firstOrNull { it.second.short() == grams }, { "${it.first}, ${it.second.short()} g" }) { grams = it.second.short() }
        } else if (food.portions.isNotEmpty()) {
            Choices(food.portions, food.portions.firstOrNull { it.grams.short() == grams }, { "${it.label}, ${it.grams.short()} g" }) { grams = it.grams.short() }
        }
        NumberField("Grams", grams, { grams = it }, Modifier.fillMaxWidth())
        val g = grams.num()
        if (g != null && g > 0) {
            val n = food.forGrams(g)
            Totals(n)
            if (photo) Muted("A photo cannot show weight, oil or sugar. Expect roughly ${(n.kcal * 0.7).roundToInt()} to ${(n.kcal * 1.3).roundToInt()} kcal. Weigh the food for a better number.")
            Button({ onAdd(g, n) }, Modifier.fillMaxWidth()) { Text("Add") }
        }
    }
}

@Composable
private fun SearchTab(vm: FitViewModel, add: Add) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Food>>(emptyList()) }
    var picked by remember { mutableStateOf<Food?>(null) }
    LaunchedEffect(query, vm.data.myFoods) {
        results = withContext(Dispatchers.Default) {
            val mine = if (query.isBlank()) vm.data.myFoods.reversed() else FoodDatabase(vm.data.myFoods).search(query)
            mine + vm.foods.search(query)
        }
    }
    OutlinedTextField(query, { query = it; picked = null }, Modifier.fillMaxWidth(), label = { Text("Food name") }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) })
    val p = picked
    if (p != null) key(p.id) {
        AmountPanel(p, p.name, p.portions.firstOrNull()?.grams ?: 100.0, photo = false) { g, n -> add(p.name, "${g.short()} g", n, Source.SEARCH); picked = null; query = "" }
    } else results.forEach { f ->
        Column(Modifier.fillMaxWidth().clickable { picked = f }.padding(vertical = 8.dp)) {
            Text(f.name); Muted("${f.per100.kcal.roundToInt()} kcal, ${f.per100.protein.short()} g protein per 100 g" + if (f.id.startsWith("my-")) ", scanned by you" else "")
        }
    }
    if (query.isNotBlank() && results.isEmpty()) Muted("Nothing found. Try a simpler word, or type the numbers in yourself.")
}

@Composable
private fun ManualTab(add: Add) {
    var name by rememberSaveable { mutableStateOf("") }
    var k by rememberSaveable { mutableStateOf("") }; var p by rememberSaveable { mutableStateOf("") }
    var c by rememberSaveable { mutableStateOf("") }; var f by rememberSaveable { mutableStateOf("") }
    Panel {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        MacroFields(k, { k = it }, p, { p = it }, c, { c = it }, f, { f = it })
        val n = Nutrients(k.num() ?: 0.0, p.num() ?: 0.0, c.num() ?: 0.0, f.num() ?: 0.0)
        Button({
            add(name.ifBlank { "Food" }, "1 portion", if (k.num() == null) n.copy(kcal = n.kcalFromMacros) else n, Source.MANUAL)
            name = ""; k = ""; p = ""; c = ""; f = ""
        }, Modifier.fillMaxWidth(), enabled = n.kcal > 0 || n.kcalFromMacros > 0) { Text("Add") }
        Muted("Leave calories empty to work them out from protein, carbs and fat.")
    }
}

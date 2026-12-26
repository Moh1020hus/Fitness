package app.offlinefit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { FitTheme { FitApp(viewModel()) } }
    }
}

private val Light = lightColorScheme(
    primary = Color(0xFF0B6B4F), onPrimary = Color.White, primaryContainer = Color(0xFFCDEBDD), onPrimaryContainer = Color(0xFF05382A),
    secondaryContainer = Color(0xFFDCEBE3), onSecondaryContainer = Color(0xFF14382B),
    background = Color(0xFFF7F8F6), surface = Color(0xFFF7F8F6), surfaceContainer = Color(0xFFECEFEB),
    surfaceContainerHighest = Color(0xFFE3E8E3), surfaceContainerLow = Color.White, onSurface = Color(0xFF191C1A), onSurfaceVariant = Color(0xFF55605A),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD6B3), onPrimary = Color(0xFF00382A), primaryContainer = Color(0xFF14513E), onPrimaryContainer = Color(0xFFCDEBDD),
    secondaryContainer = Color(0xFF26463A), onSecondaryContainer = Color(0xFFD3E8DD),
    background = Color(0xFF111412), surface = Color(0xFF111412), surfaceContainer = Color(0xFF1C211E),
    surfaceContainerHighest = Color(0xFF2A312D), surfaceContainerLow = Color(0xFF191E1B), onSurface = Color(0xFFE6EAE6), onSurfaceVariant = Color(0xFFA9B4AD),
)

@Composable
fun FitTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)

@Composable
fun FitApp(vm: FitViewModel) {
    if (vm.data.profile == null) { ProfileForm(vm, first = true); return }
    BackHandler(vm.stack.size > 1) { vm.back() }
    BackHandler(vm.stack.size == 1 && vm.screen != Screen.Today) { vm.tab(Screen.Today) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) { vm.message?.let { vm.message = null; snack.showSnackbar(it) } }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (vm.stack.size == 1) NavigationBar {
                listOf(
                    Triple(Screen.Today, "Food", Icons.Default.Restaurant), Triple(Screen.Train, "Training", Icons.Default.FitnessCenter),
                    Triple(Screen.Progress, "Progress", Icons.AutoMirrored.Filled.ShowChart), Triple(Screen.Plan, "My plan", Icons.Default.Person),
                ).forEach { (s, label, icon) ->
                    NavigationBarItem(vm.screen == s, { vm.tab(s) }, { Icon(icon, null) }, label = { Text(label) })
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).consumeWindowInsets(pad).imePadding()) {
            when (val s = vm.screen) {
                Screen.Today -> TodayScreen(vm)
                Screen.Train -> TrainScreen(vm)
                Screen.Progress -> ProgressScreen(vm)
                Screen.Plan -> PlanScreen(vm)
                Screen.EditProfile -> ProfileForm(vm, first = false)
                Screen.EditTraining -> TrainingForm(vm)
                Screen.WorkoutNow -> WorkoutScreen(vm)
                is Screen.AddFood -> AddFoodScreen(vm, s.meal, s.day)
            }
        }
    }
}

// Shared pieces

@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.headlineMedium)
        }
        content()
        Spacer(Modifier.height(16.dp))
    }

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: Boolean = false, hint: String? = null, unit: String? = null) =
    OutlinedTextField(
        value, { onChange(it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(7)) }, modifier, label = { Text(label, maxLines = 1) }, singleLine = true,
        suffix = unit?.let { { Text(it) } }, isError = error, supportingText = hint?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<T>, selected: T?, label: (T) -> String, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onPick(it) }, { Text(label(it)) }) }
    }

fun String.num(): Double? = replace(',', '.').toDoubleOrNull()
fun Double.short(): String = if (kotlin.math.abs(this - Math.rint(this)) < 0.05) "%.0f".format(Locale.US, this) else "%.1f".format(Locale.US, this)
fun Int.grouped(): String = "%,d".format(Locale.US, this)

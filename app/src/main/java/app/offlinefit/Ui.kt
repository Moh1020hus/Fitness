package app.offlinefit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.offlinefit.core.Lang
import app.offlinefit.core.plainArabic
import app.offlinefit.core.t
import java.util.Locale

// Look. Grey page, white rounded groups, one green accent, large titles. Values follow Apple's published system colours.

data class Palette(
    val page: Color, val card: Color, val fill: Color, val text: Color, val soft: Color, val line: Color, val accent: Color, val onAccent: Color,
    val energy: Color, val protein: Color, val carbs: Color, val fat: Color, val red: Color, val orange: Color, val bar: Color, val dark: Boolean,
)
private val LightPalette = Palette(
    page = Color(0xFFF2F2F7), card = Color.White, fill = Color(0xFFE9E9EE), text = Color(0xFF000000), soft = Color(0xFF6A6A70), line = Color(0xFFD9D9DE),
    accent = Color(0xFF0B8043), onAccent = Color.White, energy = Color(0xFF34C759), protein = Color(0xFFFF2D55), carbs = Color(0xFF007AFF), fat = Color(0xFFFF9500),
    red = Color(0xFFD70015), orange = Color(0xFFB25000), bar = Color(0xFFF9F9FB), dark = false,
)
private val DarkPalette = Palette(
    page = Color.Black, card = Color(0xFF1C1C1E), fill = Color(0xFF2C2C2E), text = Color.White, soft = Color(0xFF9A9AA1), line = Color(0xFF38383A),
    accent = Color(0xFF30D158), onAccent = Color(0xFF00290C), energy = Color(0xFF30D158), protein = Color(0xFFFF375F), carbs = Color(0xFF0A84FF), fat = Color(0xFFFF9F0A),
    red = Color(0xFFFF6961), orange = Color(0xFFFFB340), bar = Color(0xFF121214), dark = true,
)
val LocalPalette = staticCompositionLocalOf { LightPalette }
val pal @Composable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private val Inter = FontFamily(listOf(400, 500, 600, 700, 800).map { Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })

/** Has Arabic and Latin letters drawn to match. */
private val Plex = FontFamily(Font(R.font.plex_arabic_regular, FontWeight.Normal), Font(R.font.plex_arabic_medium, FontWeight.Medium), Font(R.font.plex_arabic_semibold, FontWeight.SemiBold), Font(R.font.plex_arabic_bold, FontWeight.Bold))

object Type {
    private fun s(size: Int, line: Int, w: FontWeight, track: Double = 0.0) = TextStyle(
        // Arabic letters join, so they must not be moved closer together.
        fontFamily = if (Lang.arabic) Plex else Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = if (Lang.arabic) 0.em else track.em,
    )
    val large get() = s(33, 41, FontWeight.Bold, -0.022)
    val title get() = s(22, 28, FontWeight.Bold, -0.018)
    val head get() = s(17, 23, FontWeight.SemiBold, -0.012)
    val body get() = s(17, 23, FontWeight.Normal, -0.012)
    val sub get() = s(15, 21, FontWeight.Normal, -0.008)
    val note get() = s(13, 18, FontWeight.Normal)
    val tiny get() = s(11, 14, FontWeight.Medium)
    val number get() = s(33, 39, FontWeight.Bold, -0.022).copy(fontFeatureSettings = "tnum")
}

@Composable
fun FitTheme(arabic: Boolean, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.onAccent, background = p.page, surface = p.page, onSurface = p.text, onBackground = p.text, onSurfaceVariant = p.soft,
        surfaceContainerLow = p.page, surfaceContainerHigh = p.card, surfaceContainer = p.card, error = p.red,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalPalette provides p, LocalTextStyle provides Type.body, LocalContentColor provides p.text,
            LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr, content = content,
        )
    }
}

@Composable
fun Soft(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.sub, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = pal.soft, style = style, textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Press feedback without a ripple: the thing dims and shrinks a little. */
@Composable
fun Modifier.press(enabled: Boolean = true, role: Role = Role.Button, shrink: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down && shrink) 0.97f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    return graphicsLayer { scaleX = s; scaleY = s; alpha = if (down) 0.7f else 1f }.clickable(source, null, enabled, role = role, onClick = onClick)
}

/**
 * A page with a large title that shrinks into the bar when scrolled.
 * [bottom] stays above the page, for a main button.
 */
@Composable
fun Page(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, bottom: (@Composable () -> Unit)? = null, above: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val limit = with(LocalDensity.current) { 44.dp.toPx() }
    val collapsed by remember { derivedStateOf { scroll.value > limit } }
    Box(Modifier.fillMaxSize().background(pal.page)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().padding(top = 52.dp, bottom = if (bottom == null) 24.dp else 110.dp).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                above?.let { Soft(it, style = Type.note.copy(fontWeight = FontWeight.SemiBold)) }
                Text(title, style = Type.large)
            }
            content()
        }
        val shade by animateColorAsState(if (collapsed) pal.bar else pal.page.copy(alpha = 0f), label = "bar")
        val line by animateColorAsState(if (collapsed) pal.line else Color.Transparent, label = "line")
        Box(Modifier.fillMaxWidth().background(shade).drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 1f) }.statusBarsPadding().height(48.dp).padding(horizontal = 8.dp)) {
            if (onBack != null) RoundButton(Icons.Rounded.ArrowBackIosNew, t("Back", "رجوع"), Modifier.align(Alignment.CenterStart), mirror = true, onClick = onBack)
            AnimatedVisibility(collapsed, Modifier.align(Alignment.Center).padding(horizontal = 96.dp), enter = fadeIn(), exit = fadeOut()) { Text(title, style = Type.head, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
        }
        if (bottom != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(pal.bar).padding(16.dp)) { bottom() }
    }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, mirror: Boolean = false, tint: Color = pal.accent, back: Color = pal.fill, size: Dp = 34.dp, onClick: () -> Unit) {
    val flip = mirror && LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier.size(44.dp).press(onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(size).clip(CircleShape).background(back), Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.56f).scale(if (flip) -1f else 1f, 1f), tint = tint) }
    }
}

@Composable
fun LinkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = pal.accent, onClick: () -> Unit) =
    Box(modifier.heightIn(min = 44.dp).press(enabled, onClick = onClick).padding(horizontal = 8.dp), Alignment.Center) { Text(text, style = Type.body, color = if (enabled) color else pal.soft, textAlign = TextAlign.Center) }

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, quiet: Boolean = false, color: Color = pal.accent, onClick: () -> Unit) {
    val back = if (!enabled) pal.fill else if (quiet) color.copy(alpha = if (pal.dark) 0.22f else 0.12f) else color
    val ink = if (!enabled) pal.soft else if (quiet) color else pal.onAccent
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).press(enabled, onClick = onClick).clip(RoundedCornerShape(26.dp)).background(back).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
        icon?.let { Icon(it, null, Modifier.size(20.dp), tint = ink); Spacer(Modifier.width(8.dp)) }
        Text(text, style = Type.head, color = ink, textAlign = TextAlign.Center)
    }
}

/** Small capsule button inside rows. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 44.dp).press(enabled, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(CircleShape).background(pal.accent.copy(alpha = if (pal.dark) 0.22f else 0.12f)).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, null, Modifier.size(16.dp), tint = pal.accent); Spacer(Modifier.width(5.dp)) }
            Text(text, style = Type.sub.copy(fontWeight = FontWeight.SemiBold), color = pal.accent, maxLines = 1)
        }
    }

/** A titled group of rows on a rounded card. */
@Composable
fun Group(title: String? = null, note: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth()) {
        if (title != null) Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = Type.title.copy(fontSize = 20.sp)); trailing?.invoke()
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(pal.card), content = content)
        if (note != null) Soft(note, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Type.note)
    }

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(pal.card).padding(18.dp), Arrangement.spacedBy(12.dp), content = content)

@Composable
fun Divider(inset: Dp = 16.dp) = Box(Modifier.fillMaxWidth().padding(start = inset).height(0.7.dp).background(pal.line))

@Composable
fun RowItem(
    title: String, modifier: Modifier = Modifier, sub: String? = null, value: String? = null, lead: (@Composable () -> Unit)? = null, chevron: Boolean = false, color: Color = pal.text,
    trail: (@Composable RowScope.() -> Unit)? = null, onClick: (() -> Unit)? = null,
) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.press(shrink = false, onClick = onClick) else Modifier).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    lead?.let { it(); Spacer(Modifier.width(12.dp)) }
    Column(Modifier.weight(1f)) { Text(title, color = color, maxLines = 3, overflow = TextOverflow.Ellipsis); sub?.let { Soft(it) } }
    value?.let { Soft(it, Modifier.padding(start = 10.dp), Type.body) }
    trail?.let { Spacer(Modifier.width(6.dp)); it() }
    if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = pal.soft.copy(alpha = 0.6f))
}

/** Rounded square icon, as in a settings list. */
@Composable
fun Badge(icon: ImageVector, color: Color, size: Dp = 32.dp) =
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(color), Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.62f), tint = Color.White) }

@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, back: Color = pal.fill, chosen: Color = if (pal.dark) Color(0xFF636366) else Color.White, ink: Color = pal.text, onPick: (T) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(12.dp)).background(back).padding(3.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 38.dp).then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(10.dp)) else Modifier).clip(RoundedCornerShape(10.dp)).background(if (on) chosen else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { if (!on) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPick(o) }
                    .semantics { this.selected = on }.padding(horizontal = 4.dp, vertical = 8.dp),
                Alignment.Center,
            ) { Text(label(o), style = Type.sub.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, lineHeight = 18.sp), color = ink, textAlign = TextAlign.Center, maxLines = 2) }
        }
    }
}

/** One choice out of a few, as rows with a check mark. */
@Composable
fun <T> Picks(title: String, options: List<T>, selected: T?, label: (T) -> String, sub: (T) -> String? = { null }, note: String? = null, onPick: (T) -> Unit) =
    Group(title, note) {
        options.forEachIndexed { i, o ->
            if (i > 0) Divider()
            RowItem(label(o), Modifier.semantics { this.selected = o == selected }, sub(o), trail = { if (o == selected) Icon(Icons.Rounded.Check, null, tint = pal.accent) }) { onPick(o) }
        }
    }

@Composable
fun Chips(options: List<String>, selected: Set<String>, modifier: Modifier = Modifier, onTap: (String) -> Unit) =
    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o in selected
            Box(Modifier.heightIn(min = 44.dp).press { onTap(o) }.semantics { this.selected = on }, Alignment.Center) {
                Text(o, Modifier.clip(CircleShape).background(if (on) pal.accent else pal.fill).padding(horizontal = 14.dp, vertical = 8.dp), style = Type.sub.copy(fontWeight = FontWeight.Medium), color = if (on) pal.onAccent else pal.text, maxLines = 1)
            }
        }
    }

/** A number typed straight into a row: name on one side, value and unit on the other. */
@Composable
fun NumberRow(label: String, value: String, unit: String = "", error: Boolean = false, whole: Boolean = false, onChange: (String) -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        BasicTextField(
            value, { v -> onChange(plainArabic(v).filter { it in '0'..'9' || (!whole && (it == '.' || it == ',')) }.take(7)) },
            Modifier.widthIn(min = 72.dp, max = 130.dp).heightIn(min = 44.dp).semantics { contentDescription = label },
            textStyle = Type.body.copy(color = if (error) pal.red else pal.text, textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold), singleLine = true, cursorBrush = SolidColor(pal.accent),
            keyboardOptions = KeyboardOptions(keyboardType = if (whole) KeyboardType.Number else KeyboardType.Decimal),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterEnd) { if (value.isEmpty()) Soft("0", style = Type.body); inner() } },
        )
        if (unit.isNotEmpty()) Soft(unit, Modifier.padding(start = 6.dp).widthIn(min = 26.dp), Type.body)
    }

@Composable
fun TextRow(hint: String, value: String, modifier: Modifier = Modifier, search: Boolean = false, onChange: (String) -> Unit) =
    Row(modifier.fillMaxWidth().then(if (search) Modifier.clip(RoundedCornerShape(14.dp)).background(pal.fill) else Modifier).heightIn(min = 48.dp).padding(horizontal = if (search) 12.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (search) { Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = pal.soft); Spacer(Modifier.width(8.dp)) }
        BasicTextField(
            value, onChange, Modifier.weight(1f).semantics { contentDescription = hint }, textStyle = Type.body.copy(color = pal.text), singleLine = true, cursorBrush = SolidColor(pal.accent),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Soft(hint, style = Type.body, maxLines = 1); inner() } },
        )
        if (value.isNotEmpty()) Box(Modifier.size(36.dp).press { onChange("") }.semantics { contentDescription = t("Clear", "مسح") }, Alignment.Center) { Icon(Icons.Rounded.Cancel, null, Modifier.size(18.dp), tint = pal.soft) }
    }

@Composable
fun Stepper(value: String, less: String, more: String, onLess: () -> Unit, onMore: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.Rounded.Remove, less, onClick = onLess)
        Text(value, Modifier.widthIn(min = 44.dp), style = Type.head, textAlign = TextAlign.Center, maxLines = 1)
        RoundButton(Icons.Rounded.Add, more, onClick = onMore)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp), containerColor = pal.page, contentColor = pal.text,
        dragHandle = { Box(Modifier.padding(top = 8.dp, bottom = 6.dp).size(38.dp, 5.dp).clip(CircleShape).background(pal.soft.copy(alpha = 0.4f))) },
    ) {
        CompositionLocalProvider(LocalTextStyle provides Type.body) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(18.dp), content = content)
        }
    }

@Composable
fun Ask(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) = AlertDialog(
    onNo, { TextButton({ onNo(); onYes() }) { Text(yes, style = Type.head, color = pal.red) } }, dismissButton = { TextButton(onNo) { Text(t("Cancel", "إلغاء"), style = Type.body, color = pal.accent) } },
    title = { Text(title, style = Type.head) }, text = { Text(text, style = Type.sub) }, shape = RoundedCornerShape(26.dp), containerColor = pal.card,
)

/** Activity-style ring. Going over the goal keeps turning on top of itself. */
@Composable
fun Ring(part: Float, color: Color, modifier: Modifier = Modifier, width: Dp = 14.dp, content: @Composable BoxScope.() -> Unit = {}) {
    val shown by animateFloatAsState(part.coerceIn(0f, 2f), spring(stiffness = Spring.StiffnessVeryLow), label = "ring")
    Box(modifier.drawBehind {
        val w = width.toPx(); val inset = Offset(w / 2, w / 2); val s = Size(size.width - w, size.height - w)
        drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, inset, s, style = Stroke(w))
        if (shown > 0.005f) drawArc(color, -90f, 360f * minOf(shown, 1f), false, inset, s, style = Stroke(w, cap = StrokeCap.Round))
        if (shown > 1f) {
            drawArc(Color.Black.copy(alpha = 0.22f), -90f + 360f * (shown - 1f), 9f, false, inset, s, style = Stroke(w, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * (shown - 1f), false, inset, s, style = Stroke(w, cap = StrokeCap.Round))
        }
    }, Alignment.Center, content = content)
}

@Composable
fun MacroBar(label: String, now: Double, goal: Int, color: Color, modifier: Modifier = Modifier) = Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp)); Soft(label, style = Type.note.copy(fontWeight = FontWeight.Medium), maxLines = 1) }
    Text(t("${now.short()} / $goal g", "${now.short()} / $goal غ"), style = Type.sub.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    Spacer(Modifier.height(5.dp))
    val part by animateFloatAsState((now / goal.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f), label = "macro")
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(color.copy(alpha = 0.18f))) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).background(color)) }
}

@Composable
fun Empty(icon: ImageVector, title: String, text: String) = Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    Icon(icon, null, Modifier.size(44.dp).alpha(0.7f), tint = pal.soft)
    Text(title, style = Type.head, textAlign = TextAlign.Center); Soft(text, align = TextAlign.Center)
}

fun String.num(): Double? = replace(',', '.').toDoubleOrNull()
fun Double.short(): String = "%.1f".format(Locale.US, this).removeSuffix(".0")
fun Int.grouped(): String = "%,d".format(Locale.US, this)
val gram get() = t("g", "غ")
val kcalUnit get() = t("kcal", "سعرة")

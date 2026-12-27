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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.semantics.toggleableState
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

// Look: dark page, slightly lighter cards, two rings in teal and blue, large thin numbers.

data class Palette(
    val page: Color, val card: Color, val fill: Color, val text: Color, val soft: Color, val line: Color, val accent: Color, val onAccent: Color,
    val energy: Color, val steps: Color, val protein: Color, val carbs: Color, val fat: Color, val red: Color, val orange: Color, val bar: Color,
    val energyTrack: Color, val stepsTrack: Color, val dark: Boolean,
)
private val DarkPalette = Palette(
    page = Color(0xFF202125), card = Color(0xFF2A2B2F), fill = Color(0xFF35363A), text = Color(0xFFE9EAEE), soft = Color(0xFF9BA0A4), line = Color(0xFF3C4043),
    accent = Color(0xFF94B3F3), onAccent = Color(0xFF202125), energy = Color(0xFF65D9B2), steps = Color(0xFF729CF0), protein = Color(0xFFF6AEA9), carbs = Color(0xFF94B3F3), fat = Color(0xFFFDD663),
    red = Color(0xFFF28B82), orange = Color(0xFFFDD663), bar = Color(0xFF2F3034), energyTrack = Color(0xFF233937), stepsTrack = Color(0xFF2C3240), dark = true,
)
private val LightPalette = Palette(
    page = Color(0xFFF8F9FA), card = Color.White, fill = Color(0xFFE8EAED), text = Color(0xFF202124), soft = Color(0xFF5F6368), line = Color(0xFFDADCE0),
    accent = Color(0xFF1A66D6), onAccent = Color.White, energy = Color(0xFF00856F), steps = Color(0xFF3B78E7), protein = Color(0xFFC5221F), carbs = Color(0xFF1A73E8), fat = Color(0xFFB06000),
    red = Color(0xFFC5221F), orange = Color(0xFFB06000), bar = Color.White, energyTrack = Color(0xFFD5EFE9), stepsTrack = Color(0xFFDDE7FB), dark = false,
)
val LocalPalette = staticCompositionLocalOf { DarkPalette }
val pal @Composable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private fun variable(file: Int, vararg weights: Int) = FontFamily(weights.map { Font(file, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
/** Rounded letters for titles and numbers, plain ones for text. */
private val Heading = variable(R.font.title, 400, 500, 600, 700)
private val Body = variable(R.font.text, 400, 500, 600, 700)

/** Has Arabic and Latin letters drawn to match. */
private val Plex = FontFamily(Font(R.font.plex_arabic_regular, FontWeight.Normal), Font(R.font.plex_arabic_medium, FontWeight.Medium), Font(R.font.plex_arabic_semibold, FontWeight.SemiBold), Font(R.font.plex_arabic_bold, FontWeight.Bold))

object Type {
    private fun s(size: Int, line: Int, w: FontWeight, title: Boolean, track: Double = 0.0) = TextStyle(
        // Arabic letters join, so they must not be moved apart or together.
        fontFamily = if (Lang.arabic) Plex else if (title) Heading else Body, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = if (Lang.arabic) 0.em else track.em,
    )
    val huge get() = s(54, 58, FontWeight.Normal, true, -0.03)
    val large get() = s(36, 44, FontWeight.Medium, true, -0.02)
    val title get() = s(22, 28, FontWeight.Medium, true, -0.01)
    val head get() = s(18, 24, FontWeight.Medium, true, -0.005)
    val body get() = s(16, 23, FontWeight.Medium, false, 0.01)
    val sub get() = s(15, 22, FontWeight.Medium, false, 0.015)
    val note get() = s(13, 18, FontWeight.SemiBold, false, 0.025)
    val tiny get() = s(12, 15, FontWeight.Medium, false, 0.01)
    val section get() = s(16, 22, FontWeight.Medium, true, 0.0)
    val number get() = s(27, 32, FontWeight.Normal, true, -0.02).copy(fontFeatureSettings = "tnum")
}

@Composable
fun FitTheme(arabic: Boolean, dark: Boolean = true, content: @Composable () -> Unit) {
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
 * A page. Main pages have a large title that scrolls away; pages opened from them have a back arrow and a small title that stays.
 * [bottom] stays above the page, for a main button. [end] is free space under the last card, for the round plus button.
 */
@Composable
fun Page(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, bottom: (@Composable () -> Unit)? = null, above: String? = null, end: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(pal.page)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                PlainButton(Icons.AutoMirrored.Rounded.ArrowBack, t("Back", "رجوع"), onClick = onBack)
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) { Text(title, style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis); above?.let { Soft(it, style = Type.note, maxLines = 1) } }
            } else Spacer(Modifier.weight(1f))
            actions()
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = end), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (onBack == null && title.isNotEmpty()) Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp)) { above?.let { Soft(it, style = Type.note) }; Text(title, style = Type.large) }
            content()
        }
        if (bottom != null) Box(Modifier.fillMaxWidth().background(pal.bar).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) { bottom() }
        else if (onBack != null) Spacer(Modifier.navigationBarsPadding())
    }
}

/** An icon without a background, as in the top bar. */
@Composable
fun PlainButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = pal.text, size: Dp = 24.dp, onClick: () -> Unit) =
    Box(modifier.size(48.dp).press(onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(icon, null, Modifier.size(size), tint = tint) }

/** Small heading between cards. */
@Composable fun Section(text: String, modifier: Modifier = Modifier) = Text(text.uppercase(Locale.ROOT), modifier.padding(horizontal = 8.dp).padding(top = 4.dp), style = Type.section)

/** The card of the home page: title, line below it, and small buttons in the corner. */
@Composable
fun FitCard(title: String, sub: String? = null, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null, onAdd: (() -> Unit)? = null, addLabel: String = "", onHide: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().then(if (onOpen != null) Modifier.press(shrink = false, onClick = onOpen) else Modifier).clip(CardShape).background(pal.card).padding(bottom = 18.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
            Column(Modifier.weight(1f).padding(top = 10.dp)) { Text(title, style = Type.head.copy(fontSize = 19.sp)); sub?.let { Soft(it, Modifier.padding(top = 4.dp), Type.note.copy(fontSize = 14.sp)) } }
            onAdd?.let { PlainButton(Icons.Rounded.Add, addLabel, onClick = it) }
            if (onOpen != null) Box(Modifier.size(44.dp, 48.dp), Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(26.dp), tint = pal.text) }
            onHide?.let { PlainButton(Icons.Rounded.Close, t("Hide: $title", "إخفاء: $title"), size = 20.dp, onClick = it) }
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp), Arrangement.spacedBy(14.dp), content = content)
    }
val CardShape = RoundedCornerShape(12.dp)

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
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).press(enabled, onClick = onClick).clip(RoundedCornerShape(24.dp)).background(back).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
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

/** A titled group of rows on a card. */
@Composable
fun Group(title: String? = null, note: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth()) {
        if (title != null) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Section(title, Modifier.weight(1f)); trailing?.invoke()
        }
        Column(Modifier.fillMaxWidth().clip(CardShape).background(pal.card), content = content)
        if (note != null) Soft(note, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Type.note)
    }

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(CardShape).background(pal.card).padding(16.dp), Arrangement.spacedBy(12.dp), content = content)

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

/** Round icon in a tint of its colour. */
@Composable
fun Badge(icon: ImageVector, color: Color, size: Dp = 36.dp) =
    Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.16f)), Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.56f), tint = color) }

/** A switch in a row. */
@Composable
fun SwitchRow(title: String, sub: String?, on: Boolean, lead: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) = RowItem(
    title, Modifier.semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) }, sub, lead = lead,
    trail = { Switch(on, null, colors = SwitchDefaults.colors(checkedThumbColor = pal.onAccent, checkedTrackColor = pal.accent, uncheckedThumbColor = pal.soft, uncheckedTrackColor = pal.fill, uncheckedBorderColor = pal.soft)) },
) { onChange(!on) }

@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, back: Color = pal.fill, chosen: Color = if (pal.dark) Color(0xFF4A4D55) else Color.White, ink: Color = pal.text, onPick: (T) -> Unit) {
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

/** A password, shown as dots with an eye to look at it. */
@Composable
fun SecretRow(hint: String, value: String, onChange: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value, { onChange(it.take(100)) }, Modifier.weight(1f).semantics { contentDescription = hint }, textStyle = Type.body.copy(color = pal.text), singleLine = true, cursorBrush = SolidColor(pal.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Soft(hint, style = Type.body, maxLines = 1); inner() } },
        )
        PlainButton(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (show) t("Hide", "إخفاء") else t("Show", "إظهار"), tint = pal.soft, size = 22.dp) { show = !show }
    }
}

@Composable
fun Stepper(value: String, less: String, more: String, onLess: () -> Unit, onMore: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.Rounded.Remove, less, onClick = onLess)
        if (value.isNotEmpty()) Text(value, Modifier.widthIn(min = 44.dp), style = Type.head, textAlign = TextAlign.Center, maxLines = 1)
        RoundButton(Icons.Rounded.Add, more, onClick = onMore)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), containerColor = pal.page, contentColor = pal.text,
        dragHandle = { Box(Modifier.padding(top = 8.dp, bottom = 6.dp).size(38.dp, 5.dp).clip(CircleShape).background(pal.soft.copy(alpha = 0.4f))) },
    ) {
        CompositionLocalProvider(LocalTextStyle provides Type.body) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(18.dp), content = content)
        }
    }

@Composable
fun Ask(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) = AlertDialog(
    onNo, { TextButton({ onNo(); onYes() }) { Text(yes, style = Type.head, color = pal.red) } }, dismissButton = { TextButton(onNo) { Text(t("Cancel", "إلغاء"), style = Type.body, color = pal.accent) } },
    title = { Text(title, style = Type.head) }, text = { Text(text, style = Type.sub) }, shape = RoundedCornerShape(16.dp), containerColor = pal.card,
)

/** A progress ring with a round start, even at zero. Going over the goal keeps turning on top of itself. */
@Composable
fun Ring(part: Float, color: Color, modifier: Modifier = Modifier, width: Dp = 8.dp, track: Color = color.copy(alpha = 0.18f), content: @Composable BoxScope.() -> Unit = {}) {
    val shown by animateFloatAsState(part.coerceIn(0f, 2f), spring(stiffness = Spring.StiffnessVeryLow), label = "ring")
    Box(modifier.drawBehind { ring(shown, color, track, width.toPx(), 0f) }, Alignment.Center, content = content)
}

/** The two rings of the home page: food outside, steps inside. */
@Composable
fun TwoRings(outer: Float, inner: Float, size: Dp, width: Dp, gap: Dp, content: @Composable BoxScope.() -> Unit = {}) {
    val a by animateFloatAsState(outer.coerceIn(0f, 2f), spring(stiffness = Spring.StiffnessVeryLow), label = "outer")
    val b by animateFloatAsState(inner.coerceIn(0f, 2f), spring(stiffness = Spring.StiffnessVeryLow), label = "inner")
    val p = pal
    Box(Modifier.size(size).drawBehind { ring(a, p.energy, p.energyTrack, width.toPx(), 0f); ring(b, p.steps, p.stepsTrack, width.toPx(), (width + gap).toPx()) }, Alignment.Center, content = content)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.ring(part: Float, color: Color, track: Color, w: Float, inset: Float) {
    val at = Offset(inset + w / 2, inset + w / 2); val s = Size(size.width - 2 * inset - w, size.height - 2 * inset - w)
    drawArc(track, 0f, 360f, false, at, s, style = Stroke(w))
    drawArc(color, -90f, (360f * minOf(part, 1f)).coerceAtLeast(0.1f), false, at, s, style = Stroke(w, cap = StrokeCap.Round))
    if (part > 1f) {
        drawArc(Color.Black.copy(alpha = 0.25f), -90f + 360f * (part - 1f), 7f, false, at, s, style = Stroke(w, cap = StrokeCap.Round))
        drawArc(color, -90f, 360f * (part - 1f), false, at, s, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Seven thin bars with the letters of the days, today in white. */
@Composable
fun WeekBars(values: List<Double>, days: List<Long>, color: Color, modifier: Modifier = Modifier) = WeekRow(days, modifier) { i ->
    val top = values.max().coerceAtLeast(1.0)
    val h = if (values[i] <= 0) 0.dp else (54 * values[i] / top).dp.coerceAtLeast(5.dp)
    Box(Modifier.height(54.dp), Alignment.BottomCenter) { Box(Modifier.size(12.dp, h).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(color)) }
}
@Composable
fun WeekRow(days: List<Long>, modifier: Modifier = Modifier, cell: @Composable (Int) -> Unit) = Row(modifier, Arrangement.SpaceBetween) {
    days.forEachIndexed { i, d -> Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) { cell(i); Text(dayLetter(d), style = Type.note.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = if (i == days.lastIndex) pal.text else pal.soft) } }
}
private fun dayLetter(day: Long) = letter(java.time.LocalDate.ofEpochDay(day).dayOfWeek.value)
/** One letter for a weekday, Monday = 1. */
fun letter(d: Int) = t("MTWTFSS"[d - 1].toString(), listOf("ن", "ث", "ر", "خ", "ج", "س", "ح")[d - 1])

/** Two cards side by side, equally high. */
@Composable
fun Halves(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp), content = content)

/** Half as wide as a normal card: title, a small picture, and the value in the last line. */
@Composable
fun RowScope.HalfCard(title: String, sub: String?, value: String, unit: String, onOpen: () -> Unit, picture: @Composable BoxScope.() -> Unit) =
    Column(Modifier.weight(1f).fillMaxHeight().press(onClick = onOpen).clip(CardShape).background(pal.card).padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 10.dp)) {
        Text(title, style = Type.head.copy(fontSize = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis); sub?.let { Soft(it, style = Type.note, maxLines = 1) }
        Box(Modifier.fillMaxWidth().padding(end = 4.dp).padding(vertical = 10.dp).weight(1f).heightIn(min = 54.dp), Alignment.Center, content = picture)
        Divider(0.dp)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BigNumber(value, unit, modifier = Modifier.weight(1f)); Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = pal.soft)
        }
    }

/** How full a target is, with a mark where the target is, so that going over it shows too. */
@Composable
fun TargetBar(now: Double, target: Double, color: Color, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(5.dp)).background(color.copy(alpha = 0.16f))) {
    val part = (now / (target.coerceAtLeast(1.0) * 1.25)).toFloat().coerceIn(0f, 1f)
    if (now > 0) Box(Modifier.fillMaxWidth(part.coerceAtLeast(0.02f)).fillMaxHeight().background(color))
    Row(Modifier.fillMaxSize()) { Spacer(Modifier.weight(0.8f)); Box(Modifier.width(3.dp).fillMaxHeight().padding(vertical = 4.dp).background(pal.text)); Spacer(Modifier.weight(0.2f)) }
}

/** A number with a smaller unit after it. */
@Composable
fun BigNumber(value: String, unit: String, color: Color = pal.accent, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.Bottom) {
    Text(value, Modifier.alignByBaseline(), style = Type.number.copy(fontSize = 25.sp), color = color, maxLines = 1); Text(" $unit", Modifier.alignByBaseline(), style = Type.section.copy(fontSize = 15.sp), color = color, maxLines = 1)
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
fun setsText(n: Int) = if (n == 1) "1 set" else "$n sets"

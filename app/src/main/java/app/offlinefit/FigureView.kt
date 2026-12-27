package app.offlinefit

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import kotlinx.coroutines.isActive
import kotlin.math.*

object Moves {
    private var all: Map<String, Move>? = null
    fun of(context: Context, id: String): Move? = (all ?: context.assets.open("moves.txt").bufferedReader().useLines { Move.load(it) }.also { all = it })[id]
}

private class Ink(val body: Color, val far: Color, val work: Color, val farWork: Color, val thing: Color, val soft: Color, val floor: Color, val cut: Color)
/** The colour of the muscles that work. */
fun muscleColor(p: Palette) = if (p.dark) Color(0xFFFF8A5C) else Color(0xFFF4511E)
private fun ink(p: Palette, back: Color) =
    if (p.dark) Ink(Color(0xFFA9AFBA), Color(0xFF6B717C), Color(0xFFFF8A5C), Color(0xFFB0603F), Color(0xFFDADCE0), Color(0xFF5F6368), Color(0xFF5F6368), back)
    else Ink(Color(0xFF9AA3B2), Color(0xFFC6CCD6), Color(0xFFF4511E), Color(0xFFF7A488), Color(0xFF3C4043), Color(0xFFDADCE0), Color(0xFFBDC1C6), back)

/** The moving figure on a tinted panel. Tapping it pauses. */
@Composable
fun MoveView(e: Exercise, modifier: Modifier = Modifier, back: Color = pal.fill, playing: Boolean = true) {
    val context = LocalContext.current
    val move = remember(e.id) { Moves.of(context, e.id) } ?: return
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var on by remember(e.id) { mutableStateOf(playing && !still && move.poses.size > 1) }
    var time by remember(e.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(on, e.id) {
        if (!on) return@LaunchedEffect
        val begin = withFrameNanos { it } - (time * paceNanos(move, e)).toLong()
        while (isActive) withFrameNanos { time = ((it - begin) / paceNanos(move, e)).toFloat() }
    }
    val c = ink(pal, back)
    val parts = remember(e.id) { e.parts() }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(back).press(enabled = move.poses.size > 1, shrink = false) { on = !on }.semantics { contentDescription = t("Moving picture: ${e.name}", "صورة متحركة: ${e.name}") }) {
        Canvas(Modifier.fillMaxSize().padding(12.dp)) { figure(move, eased(time, move.cycle), parts, c) }
        if (move.poses.size > 1 && !on) Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).size(32.dp).clip(CircleShape).background(pal.card), Alignment.Center) { androidx.compose.material3.Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp), tint = pal.text) }
    }
}

/** One moment of an exercise, as a small picture. The first pose, or the one with the most effort. */
@Composable
fun MoveStill(e: Exercise, pose: Int, modifier: Modifier = Modifier, back: Color = pal.fill) {
    val context = LocalContext.current
    val move = remember(e.id) { Moves.of(context, e.id) }
    val c = ink(pal, back)
    val parts = remember(e.id) { e.parts() }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(back)) { if (move != null) Canvas(Modifier.fillMaxSize().padding(5.dp)) { figure(move, pose.coerceAtMost(move.poses.lastIndex).toDouble(), parts, c) } }
}
@Composable fun MoveBadge(e: Exercise, size: Dp = 52.dp) = MoveStill(e, 1, Modifier.size(size))
fun poseCount(context: Context, e: Exercise) = Moves.of(context, e.id)?.let { if (it.cycle && it.poses.size == 4) 2 else it.poses.size } ?: 0

/** Seconds from one pose to the next. */
private fun paceNanos(m: Move, e: Exercise): Double = 1e9 * when {
    e.id.contains("run") || e.id == "jog_intervals" -> 0.2
    e.id == "brisk_walk" || e.id == "bike" -> 0.32
    e.id == "home_circuit" || e.id == "mountain_climber" -> 0.4
    e.id == "burpee" || e.id == "jump_squat" -> 0.5
    e.id in setOf("tempo_squat", "nordic") || e.measure == Measure.SECONDS -> 1.9
    else -> 1.25
}

/** Slows down near each pose, as a controlled repetition does. Cycles such as walking keep moving. */
private fun eased(time: Float, cycle: Boolean): Double {
    if (cycle) return time.toDouble()
    val i = floor(time); val f = time - i
    val g = ((f - 0.08f) / 0.84f).coerceIn(0f, 1f)
    return (i + g * g * (3 - 2 * g)).toDouble()
}

private fun bounds(m: Move): Rect {
    var l = 1e9; var r = -1e9; var top = 0.0; var low = if (m.view == View.TOP) 1e9 else -3.0
    fun add(p: P, pad: Double) { l = min(l, p.x - pad); r = max(r, p.x + pad); top = max(top, p.y + pad); low = min(low, p.y - pad) }
    for (i in 0..m.span * 4) m.at(i / 4.0).let { b ->
        add(b.head, 11.5); add(b.shoulder, 11.0); add(b.hip, 11.0); add(b.waist, 9.0)
        (b.elbows + b.knees).forEach { add(it, 6.0) }; (b.hands + b.ankles + b.toes).forEach { add(it, 4.5) }
        if (m.props.any { it in setOf("bb", "bbback") }) add(if ("bb" in m.props) b.hands[0] else b.shoulder, 21.0)
        if ("plate" in m.props) add(b.ankles[0], 25.0)
        if ("bbhip" in m.props) add(b.hip + P(0.0, 12.0), 21.0)
    }
    m.props.forEach { x ->
        val n = x.substringAfter(':', "").split(',').mapNotNull { it.toDoubleOrNull() }
        when (x.substringBefore(':')) {
            "rect" -> { add(P(n[0], n[1]), 1.0); add(P(n[0] + n[2], n[1] + n[3]), 1.0) }
            "chair" -> { add(P(n[0], 0.0), 1.0); add(P(n[0], n[2] + 34), 1.0) }
            "bench" -> { add(P(n[0], 0.0), 2.0); add(P(n[1], n[2]), 2.0) }
            "bar", "cable" -> add(P(n[0], n[1]), 6.0)
            "wall", "door" -> add(P(n[0], 100.0), 3.0)
            "table" -> add(P(n[1] + 4, n[2]), 3.0)
            "bike" -> { add(P(78.0, 20.0), 3.0); add(P(-40.0, 20.0), 3.0) }
            "rower" -> add(P(118.0, 30.0), 12.0)
        }
    }
    return Rect(l.toFloat(), -top.toFloat(), r.toFloat(), -low.toFloat())
}

private fun DrawScope.figure(m: Move, time: Double, parts: Set<Part>, c: Ink) {
    val box = bounds(m)
    val k = min(size.width / box.width, size.height / box.height).toDouble()
    // Everything stands on the same floor, in the middle of the picture.
    val ox = size.width / 2 - (box.left + box.right) / 2 * k
    val oy = if (m.view == View.TOP) size.height / 2 - (box.top + box.bottom) / 2 * k else (size.height + box.height * k) / 2 - box.bottom * k
    fun at(p: P) = Offset((ox + p.x * k).toFloat(), (oy - p.y * k).toFloat())
    fun line(a: P, b: P, w: Double, color: Color) = drawLine(color, at(a), at(b), (w * k).toFloat(), StrokeCap.Round)
    fun dot(p: P, r: Double, color: Color) = drawCircle(color, (r * k).toFloat(), at(p))
    fun rect(x: Double, y: Double, w: Double, h: Double, color: Color, round: Double = 2.0) = drawRoundRect(color, at(P(x, y + h)), Size((w * k).toFloat(), (h * k).toFloat()), CornerRadius((round * k).toFloat()))

    /** A limb that gets thinner towards its end. [side] shifts it to the left or right of its direction. */
    fun limb(a: P, b: P, ra: Double, rb: Double, color: Color, side: Double = 0.0) {
        val d = b - a; val n = if (d.length < 0.01) P(0.0, 0.0) else P(-d.y / d.length, d.x / d.length)
        val p = a + n * side; val q = b + n * side
        dot(p, ra, color); dot(q, rb, color)
        val path = Path().apply { listOf(p + n * ra, q + n * rb, q - n * rb, p - n * ra).map(::at).forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
        drawPath(path, color)
    }

    val b = m.at(time)
    val first = m.at(0.0)
    val side = m.view == View.SIDE
    if (m.view != View.TOP) line(P(box.left.toDouble(), -1.0), P(box.right.toDouble(), -1.0), 1.4, c.floor)
    val up = (b.shoulder - b.hip).let { it * (1 / max(it.length, 0.1)) }
    val ahead = P(up.y, -up.x)

    // Things behind the person
    for (x in m.props) {
        val n = x.substringAfter(':', "").split(',').mapNotNull { it.toDoubleOrNull() }
        when (x.substringBefore(':')) {
            "mat" -> if (side || m.view == View.FRONT) rect(box.left.toDouble(), -1.5, box.width.toDouble(), 2.6, c.soft, 1.0) else rect(-34.0, box.let { -it.bottom.toDouble() }, 68.0, box.height.toDouble(), c.soft, 5.0)
            "rect" -> rect(n[0], n[1], n[2], n[3], c.soft)
            "bench" -> { rect(n[0], n[2] - 7, n[1] - n[0], 7.0, c.soft, 3.0); line(P(n[0] + 12, 0.0), P(n[0] + 12, n[2] - 8), 4.0, c.soft); line(P(n[1] - 12, 0.0), P(n[1] - 12, n[2] - 8), 4.0, c.soft) }
            "chair" -> { rect(n[0], n[2] - 5, n[1], 5.0, c.soft); line(P(n[0] + 2, 1.0), P(n[0] + 2, n[2] + 32), 3.5, c.soft); line(P(n[0] + n[1] - 3, 1.0), P(n[0] + n[1] - 3, n[2] - 4), 3.5, c.soft) }
            "wall" -> rect(n[0] - 4, 0.0, 4.0, min(-box.top.toDouble(), 200.0), c.soft, 0.0)
            "door" -> rect(n[0], 0.0, 5.0, 178.0, c.soft, 0.0)
            "line" -> line(P(n[0], n[1]), P(n[2], n[3]), 4.0, c.soft)
            "table" -> { rect(n[0], n[2], n[1] - n[0], 5.0, c.soft); line(P(n[1] - 4, 1.0), P(n[1] - 4, n[2]), 4.0, c.soft) }
            "bar" -> {}
            "pad" -> { val v = (first.shoulder - first.hip) * (1 / 50.0); val q = P(v.y, -v.x) * -13.0; line(first.hip + q + v * 2.0, first.shoulder + q + v * 10.0, 7.0, c.soft); if ("seat" !in m.props) rect(first.hip.x - 14, 4.0, 26.0, max(first.hip.y - 20, 4.0), c.soft) }
            "seat" -> { val y = first.hip.y - 12; rect(first.hip.x - 18, y - 6, 42.0, 6.0, c.soft, 3.0); rect(first.hip.x - 4, 0.0, 8.0, y - 6, c.soft, 0.0) }
            "cable" -> { line(P(n[0], 0.0), P(n[0], max(n[1], 20.0)), 5.0, c.soft); line(P(n[0], n[1]), b.hands[0], 1.0, c.thing); dot(P(n[0], n[1]), 3.5, c.thing) }
            "bike" -> { listOf(-16.0, 62.0).forEach { drawCircle(c.soft, (15 * k).toFloat(), at(P(it, 15.0)), style = Stroke((3.4 * k).toFloat())) }
                line(P(20.0, 31.0), P(-2.0, 78.0), 4.0, c.soft); line(P(20.0, 31.0), P(56.0, 72.0), 4.0, c.soft); line(P(62.0, 15.0), P(54.0, 104.0), 4.0, c.soft); line(P(-16.0, 15.0), P(20.0, 31.0), 4.0, c.soft); line(P(-10.0, 80.0), P(8.0, 80.0), 6.0, c.thing); line(P(54.0, 104.0), P(64.0, 104.0), 3.5, c.thing)
                line(P(20.0, 31.0), b.ankles[1] - P(0.0, 5.0), 2.6, c.soft) }
            "rower" -> { line(P(-30.0, 9.0), P(112.0, 9.0), 4.0, c.soft); line(P(-24.0, 0.0), P(-24.0, 9.0), 4.0, c.soft); drawCircle(c.soft, (15 * k).toFloat(), at(P(114.0, 24.0))); rect(b.hip.x - 11, 12.0, 24.0, 6.0, c.thing, 3.0); line(P(82.0, 12.0), P(90.0, 38.0), 4.0, c.soft) }
            "band" -> line(P(4.0, 212.0), (b.ankles[0] + b.knees[0]) * 0.5, 2.2, c.soft)
        }
    }

    fun foot(i: Int, color: Color) { limb(b.ankles[i], b.toes[i], 4.3, 2.8, color); if (side) { val d = b.toes[i] - b.ankles[i]; limb(b.ankles[i], b.ankles[i] - d * 0.24, 4.2, 3.2, color) } }
    // The knee side of a leg and the front of an arm are left or right of the bone, depending on the side it is seen from.
    fun leg(i: Int, base: Color, work: Color) {
        val s = if (side) 1.0 else if (i == 0) 1.0 else -1.0
        limb(b.knees[i], b.ankles[i], 6.2, 4.0, base); limb(b.hips[i], b.knees[i], 9.6, 6.2, base); foot(i, base)
        if (Part.THIGH_FRONT in parts) limb(b.hips[i] + (b.knees[i] - b.hips[i]) * 0.14, b.hips[i] + (b.knees[i] - b.hips[i]) * 0.86, 5.2, 3.4, work, if (side) 2.9 * s else 0.0)
        if (Part.THIGH_BACK in parts) limb(b.hips[i] + (b.knees[i] - b.hips[i]) * 0.16, b.hips[i] + (b.knees[i] - b.hips[i]) * 0.88, 4.6, 3.2, work, if (side) -3.6 * s else 0.0)
        if (Part.CALF in parts) limb(b.knees[i] + (b.ankles[i] - b.knees[i]) * 0.16, b.knees[i] + (b.ankles[i] - b.knees[i]) * 0.6, 4.2, 2.8, work, if (side) -2.0 * s else 0.0)
    }
    fun arm(i: Int, base: Color, work: Color) {
        limb(b.elbows[i], b.hands[i], 4.5, 3.3, base); limb(b.shoulders[i], b.elbows[i], 6.2, 4.6, base); dot(b.hands[i], 4.4, base)
        val v = b.elbows[i] - b.shoulders[i]
        if (Part.BICEPS in parts) limb(b.shoulders[i] + v * 0.28, b.shoulders[i] + v * 0.86, 3.4, 2.7, work, if (side) 1.9 else 0.0)
        if (Part.TRICEPS in parts) limb(b.shoulders[i] + v * 0.25, b.shoulders[i] + v * 0.88, 3.3, 2.5, work, if (side) -2.1 else 0.0)
        if (Part.FOREARM in parts) limb(b.elbows[i], b.elbows[i] + (b.hands[i] - b.elbows[i]) * 0.7, 3.3, 2.3, work)
        if (Part.SHOULDER in parts) dot(b.shoulders[i], 5.6, work)
    }
    fun weight(i: Int) {
        val h = b.hands[i]; val grip = b.hands[i] - b.elbows[i]
        // Seen from the side a dumbbell points at the viewer; from the front it lies across.
        if (side) { drawCircle(c.thing, (6.6 * k).toFloat(), at(h)); drawCircle(c.soft, (2.2 * k).toFloat(), at(h)) }
        else { line(h - P(7.0, 0.0), h + P(7.0, 0.0), 2.4, c.thing); listOf(-7.0, 7.0).forEach { line(h + P(it, -3.5), h + P(it, 3.5), 5.0, c.thing) } }
        if (grip.length < 0) return
    }

    // The body, from the far side to the near side
    if (side) { arm(1, c.far, c.farWork); if ("db" in m.props) weight(1); leg(1, c.far, c.farWork) } else { leg(1, c.body, c.work); leg(0, c.body, c.work) }
    val chest = b.shoulder - up * 8.0
    val bend = (0..12).map { i -> val f = i / 12.0; val g = 1 - f; b.hip * (g * g) + (b.waist * 2.0 - (b.hip + b.shoulder) * 0.5) * (2 * f * g) + b.shoulder * (f * f) }
    if (side) {
        line(b.shoulder, b.head, 7.6, c.body)
        bend.forEachIndexed { i, p -> val f = i / 12.0; dot(p, 9.8 - 1.4 * sin(f * PI) + 0.7 * f - (if (i == 12) 2.0 else 0.0), c.body) }
        for (i in 0 until 12) line(bend[i], bend[i + 1], 17.0, c.body)
        fun strip(from: Int, to: Int, shift: Double, r: Double) = (from..to).forEach { i -> val a = bend[(i - 1).coerceAtLeast(0)]; val z = bend[(i + 1).coerceAtMost(12)]; val d = (z - a) * (1 / max((z - a).length, 0.01)); dot(bend[i] + P(d.y, -d.x) * shift, r, c.work); if (i < to) line(bend[i] + P(d.y, -d.x) * shift, bend[i + 1] + P(d.y, -d.x) * shift, r * 2, c.work) }
        if (Part.CHEST in parts) strip(8, 11, 4.6, 4.2)
        if (Part.ABS in parts) strip(2, 7, 4.4, 3.6)
        if (Part.BACK in parts) strip(6, 11, -4.8, 4.0)
        if (Part.LOW_BACK in parts) strip(1, 5, -4.8, 3.4)
    } else {
        val s = b.shoulders; val h = b.hips
        line(b.shoulder, b.head, 8.0, c.body)
        val outline = Path().apply { listOf(s[0] + ahead * 1.0, h[0] + ahead * 1.5, h[1] - ahead * 1.5, s[1] - ahead * 1.0).map(::at).forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
        drawPath(outline, c.body); drawPath(outline, c.body, style = Stroke((9 * k).toFloat(), join = StrokeJoin.Round))
        if (Part.CHEST in parts || Part.BACK in parts) listOf(1, -1).forEach { limb(chest + ahead * (3.0 * it), chest + ahead * (10.0 * it) , 6.4, 5.4, c.work) }
        if (Part.ABS in parts) limb(b.hip + up * 6.0, b.hip + up * 26.0, 6.0, 7.0, c.work)
        if (Part.LOW_BACK in parts) limb(b.hip + up * 6.0, b.hip + up * 20.0, 5.0, 5.0, c.work)
    }
    dot(b.head, 10.8, c.body)
    if (side) {
        // A nose shows which way the person looks.
        val look = b.head - b.shoulder; val f = look * (1 / max(look.length, 0.1)); dot(b.head + P(f.y, -f.x) * 10.0 - f * 1.0, 2.3, c.body)
        leg(0, c.body, c.work)
    }
    if (Part.GLUTES in parts) if (side) dot(b.hip - ahead * 3.6 - up * 1.0, 6.6, c.work) else b.hips.forEach { dot(it, 6.5, c.work) }

    // Things in front of the body or held by it
    val hand = b.hands[0]
    fun plates(p: P) { drawCircle(c.thing.copy(alpha = 0.9f), (19 * k).toFloat(), at(p), style = Stroke((5 * k).toFloat())); dot(p, 3.6, c.thing); drawCircle(c.thing.copy(alpha = 0.16f), (17 * k).toFloat(), at(p)) }
    if ("bbback" in m.props) plates(b.shoulder - ahead * 7.0 + up * 2.0)
    if ("bbhip" in m.props) plates(b.hip + ahead * 13.0)
    if ("dbhip" in m.props) { val p = b.hip + ahead * 14.0; dot(p, 7.0, c.thing); dot(p, 2.4, c.soft) }
    if ("yoke" in m.props) line(b.shoulder + up * 10.0 - ahead * 9.0, b.shoulder + up * 10.0 + ahead * 14.0, 6.0, c.thing)
    if ("bb" in m.props) plates(hand)
    if (side) { val dim = "db" in m.props || "db1" in m.props; if (dim) weight(0); if ("dbv" in m.props) { line(hand + up * 7.0, hand - up * 7.0, 3.0, c.thing); line(hand + up * 8.0 - ahead * 4.0, hand + up * 8.0 + ahead * 4.0, 6.0, c.thing); line(hand - up * 8.0 - ahead * 4.0, hand - up * 8.0 + ahead * 4.0, 6.0, c.thing) } }
    if ("grip" in m.props) dot(hand, 5.6, c.thing)
    if ("plate" in m.props) { val d = b.toes[0] - b.ankles[0]; val v = d * (1 / max(d.length, 0.1)); val o = (b.ankles[0] - b.knees[0]).let { it * (1 / it.length) } * 6.0; line(b.ankles[0] + o - v * 12.0, b.ankles[0] + o + v * 24.0, 5.0, c.thing) }
    if ("roller" in m.props) { val d = (b.ankles[0] - b.knees[0]).let { it * (1 / it.length) }; val s = if (m.id == "leg_curl") -1.0 else 1.0; dot(b.ankles[0] - d * 6.0 + P(-d.y, d.x) * (8.0 * s), 5.4, c.thing) }
    if ("towel" in m.props) line(hand, b.ankles[0] + P(9.0, -4.0), 3.0, c.thing)
    arm(0, c.body, c.work)
    m.props.filter { it.startsWith("bar:") }.forEach { x -> val n = x.substringAfter(':').split(',').map { it.toDouble() }; dot(P(n[0], n[1]), 3.4, c.thing) }
    if (!side) { arm(1, c.body, c.work); if ("db" in m.props) { weight(0); weight(1) } }
}

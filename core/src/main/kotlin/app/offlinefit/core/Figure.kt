package app.offlinefit.core

import kotlin.math.*

/** A point in centimetres. x grows in the direction the person faces, y grows upwards from the floor. */
data class P(val x: Double, val y: Double) {
    operator fun plus(o: P) = P(x + o.x, y + o.y)
    operator fun minus(o: P) = P(x - o.x, y - o.y)
    operator fun times(f: Double) = P(x * f, y * f)
    val length get() = hypot(x, y)
}

/** Angles of limbs count from straight down: 90 points ahead, 180 up, -90 behind. */
private fun dir(deg: Double) = Math.toRadians(deg).let { P(sin(it), -cos(it)) }
private fun angle(v: P) = Math.toDegrees(atan2(v.x, -v.y))
private fun mix(a: Double, b: Double, f: Double) = a + (b - a) * f
private fun mix(a: P, b: P, f: Double) = P(mix(a.x, b.x, f), mix(a.y, b.y, f))

enum class View { SIDE, FRONT, TOP }

/** Where a hand or foot is: at a fixed place, at an offset from the shoulder, or given by the angles of its two bones. */
sealed interface Reach {
    data class At(val p: P, val flip: Boolean = false) : Reach
    data class From(val p: P, val flip: Boolean = false) : Reach
    data class Bend(val upper: Double, val lower: Double) : Reach
}

data class Pose(val hip: P, val torso: Double, val curve: Double, val head: Double, val short: Double, val arm: Reach, val farArm: Reach, val leg: Reach, val farLeg: Reach, val toe: Double?, val farToe: Double?)

/** Everything needed to draw one moment. "Far" limbs are behind the body in a side view and on the other side in a front view. */
class Body(
    val hip: P, val shoulder: P, val waist: P, val head: P,
    val shoulders: List<P>, val hips: List<P>, val elbows: List<P>, val hands: List<P>, val knees: List<P>, val ankles: List<P>, val toes: List<P>,
)

class Move(val id: String, val view: View, val props: List<String>, val poses: List<Pose>, val cycle: Boolean) {
    /** [time] counts poses: 0.5 is halfway between the first two. A repetition goes there and back; a cycle starts over. */
    fun at(time: Double): Body {
        val n = poses.size
        if (n == 1) return body(poses[0], poses[0], 0.0)
        val span = if (cycle) n else 2 * (n - 1)
        val x = time.mod(span.toDouble())
        val i = x.toInt()
        fun k(j: Int) = if (cycle) j % n else (j % span).let { if (it < n) it else span - it }
        return body(poses[k(i)], poses[k(i + 1)], x - i)
    }
    /** How long one round takes, in poses. */
    val span get() = if (poses.size == 1) 1 else if (cycle) poses.size else 2 * (poses.size - 1)

    private fun body(a: Pose, b: Pose, f: Double): Body {
        fun trunk(p: Pose) = p.hip + dir(180 - p.torso) * (TORSO * p.short)
        val hip = mix(a.hip, b.hip, f)
        val torso = mix(a.torso, b.torso, f)
        val short = mix(a.short, b.short, f)
        val up = dir(180 - torso)
        val ahead = P(up.y, -up.x)
        val shoulder = hip + up * (TORSO * short)
        val curve = mix(a.curve, b.curve, f)
        val waist = (hip + shoulder) * 0.5 - ahead * curve
        val neck = torso + mix(a.head, b.head, f) - curve * -1.2 * (if (view == View.SIDE) 1 else 0)
        val head = shoulder + dir(180 - neck) * (HEAD * if (short < 0.9) 0.4 else 1.0)
        val front = view != View.SIDE
        val wide = if (front) listOf(15.0, -15.0) else listOf(0.0, 0.0)
        val narrow = if (front) listOf(8.0, -8.0) else listOf(0.0, 0.0)
        val shoulders = wide.map { shoulder + ahead * it }
        val hips = narrow.map { hip + ahead * it }

        fun limb(from: P, root: (Pose) -> P, x: Reach, y: Reach, one: Double, two: Double, side: Double, mirror: Boolean): Pair<P, P> {
            fun bones(r: Reach, at: P): Pair<Double, Double> = when (r) {
                is Reach.Bend -> if (mirror) -r.upper to -r.lower else r.upper to r.lower
                is Reach.At -> solve(at, r.p, one, two, if (r.flip) -side else side)
                is Reach.From -> solve(at, at + r.p, one, two, if (r.flip) -side else side)
            }
            fun joints(q: Pair<Double, Double>) = (from + dir(q.first) * one).let { it to it + dir(q.second) * two }
            if (x is Reach.At && y is Reach.At && x.flip == y.flip) return joints(solve(from, mix(x.p, y.p, f), one, two, if (x.flip) -side else side))
            if (x is Reach.From && y is Reach.From && x.flip == y.flip) return joints(solve(from, from + mix(x.p, y.p, f), one, two, if (x.flip) -side else side))
            val p = bones(x, root(a)); val q = bones(y, root(b))
            // Written angles are followed as they stand; worked out ones take the short way round.
            fun near(g: Double, h: Double) = if (x is Reach.Bend && y is Reach.Bend) h else h - 360 * ((h - g) / 360).roundToInt()
            return joints(mix(p.first, near(p.first, q.first), f) to mix(p.second, near(p.second, q.second), f))
        }
        fun ahead(p: Pose) = dir(180 - p.torso).let { P(it.y, -it.x) }
        val arms = listOf(limb(shoulders[0], { trunk(it) + ahead(it) * wide[0] }, a.arm, b.arm, UPPER_ARM, FOREARM, if (front) 1.0 else -1.0, false), limb(shoulders[1], { trunk(it) + ahead(it) * wide[1] }, a.farArm, b.farArm, UPPER_ARM, FOREARM, -1.0, front))
        val legs = listOf(limb(hips[0], { it.hip + ahead(it) * narrow[0] }, a.leg, b.leg, THIGH, SHIN, 1.0, false), limb(hips[1], { it.hip + ahead(it) * narrow[1] }, a.farLeg, b.farLeg, THIGH, SHIN, if (front) -1.0 else 1.0, front))
        val toes = legs.mapIndexed { i, (knee, ankle) ->
            fun own(p: Pose) = if (i == 0) p.toe else p.farToe
            val shin = angle(ankle - knee)
            val flat = ankle.y < 11 && abs(shin) < 55
            val auto = if (front) (if (i == 0) 1 else -1) * (if (view == View.TOP) 20.0 else 62.0) else if (flat) 84.0 else shin + 90
            val g = own(a) ?: auto; val h = own(b) ?: auto
            ankle + dir(mix(g, h, f)) * if (front) 11.0 else FOOT
        }
        return Body(hip, shoulder, waist, head, shoulders, hips, arms.map { it.first }, arms.map { it.second }, legs.map { it.first }, legs.map { it.second }, toes)
    }

    /** Angles of the two bones that reach from [a] to [b]. [side] says to which side the joint between them points. */
    private fun solve(a: P, b: P, one: Double, two: Double, side: Double): Pair<Double, Double> {
        val d = (b - a).length.coerceIn(abs(one - two) + 1, one + two - 0.01)
        val line = angle(b - a)
        val bend = Math.toDegrees(acos(((one * one + d * d - two * two) / (2 * one * d)).coerceIn(-1.0, 1.0)))
        val joint = dir(line + side * bend) * one
        return line + side * bend to angle(dir(line) * d - joint)
    }

    companion object {
        const val THIGH = 42.0; const val SHIN = 42.0; const val TORSO = 50.0; const val UPPER_ARM = 28.0; const val FOREARM = 26.0; const val HEAD = 23.0; const val FOOT = 17.0

        /**
         * One line of moves.txt: id | view | props | pose / pose / ...
         * A pose has: h hip x,y or s shoulder x,y; t lean of the torso; c rounding of the back; n nod of the head; z torso length seen from the front;
         * a and A the near and far hand, f and F the near and far ankle; p and P where the toes point.
         * Hands and ankles: "a10,20" a place, "a+10,20" from the shoulder, "a^10,20" from the shoulder in line with the torso, "a@10,20" two bone angles.
         * "!" after it bends the joint the other way. What a pose leaves out stays as in the pose before. The far limb copies the near one until it is given.
         */
        fun parse(line: String): Move {
            val (id, view, props, poses) = line.split('|').map { it.trim() }
            val v = when (view.trimEnd('*')) { "F" -> View.FRONT; "T" -> View.TOP; else -> View.SIDE }
            var last: Pose? = null
            var ownArm = false; var ownLeg = false; var ownToe = false
            val list = poses.split('/').map { text ->
                val w = text.trim().split(Regex("\\s+")).associate { it[0] to it.drop(1) }
                fun num(k: Char) = w[k]?.toDouble()
                fun pt(s: String) = s.split(',').let { P(it[0].toDouble(), it[1].toDouble()) }
                val torso = num('t') ?: last?.torso ?: 0.0
                val short = num('z') ?: last?.short ?: 1.0
                val up = dir(180 - torso)
                val hip = w['h']?.let(::pt) ?: w['s']?.let { pt(it) - up * (TORSO * short) } ?: last?.hip ?: P(0.0, 92.0)
                fun reach(k: Char): Reach? = w[k]?.let { raw ->
                    val flip = raw.endsWith('!'); val s = raw.trimEnd('!')
                    when (s[0]) {
                        '@' -> s.drop(1).split(',').map { it.toDouble() }.let { Reach.Bend(it[0], it.getOrElse(1) { _ -> it[0] }) }
                        '+' -> Reach.From(pt(s.drop(1)), flip)
                        '^' -> pt(s.drop(1)).let { q -> Reach.From(P(up.y, -up.x) * q.x + up * q.y, flip) }
                        else -> Reach.At(pt(s), flip)
                    }
                }
                fun other(r: Reach): Reach = if (v == View.SIDE) r else when (r) { is Reach.At -> r.copy(P(-r.p.x, r.p.y)); is Reach.From -> r.copy(P(-r.p.x, r.p.y)); is Reach.Bend -> r }
                val arm = reach('a') ?: last?.arm ?: Reach.Bend(if (v == View.SIDE) 3.0 else 9.0, if (v == View.SIDE) 8.0 else 6.0)
                val leg = reach('f') ?: last?.leg ?: Reach.At(if (v == View.SIDE) P(0.0, 8.0) else P(10.0, 8.0))
                if ('A' in w) ownArm = true
                if ('F' in w) ownLeg = true
                if ('P' in w) ownToe = true
                // "p-" gives the toes back to the automatic rule.
                fun toe(k: Char, before: Double?) = w[k].let { if (it == null) before else it.toDoubleOrNull() }
                val near = toe('p', last?.toe)
                Pose(hip, torso, num('c') ?: last?.curve ?: 0.0, num('n') ?: last?.head ?: 0.0, short, arm, reach('A') ?: if (ownArm) last?.farArm ?: other(arm) else other(arm), leg, reach('F') ?: if (ownLeg) last?.farLeg ?: other(leg) else other(leg), near, if (ownToe) toe('P', last?.farToe) else near)
                    .also { last = it }
            }
            return Move(id, v, props.split(' ').filter { it.isNotBlank() && it != "-" }, list, view.endsWith('*'))
        }
        fun load(lines: Sequence<String>) = lines.filter { it.isNotBlank() && it[0] != '#' }.map(::parse).associateBy { it.id }
    }
}

/** Parts of the figure that light up for the muscles an exercise trains. */
enum class Part { THIGH_FRONT, THIGH_BACK, GLUTES, CHEST, BACK, LOW_BACK, ABS, SHOULDER, BICEPS, TRICEPS, FOREARM, CALF }

fun Exercise.parts(): Set<Part> = muscleKeys.flatMap { m ->
    when (m) {
        "Thighs", "Inner thighs", "Front of hips" -> listOf(Part.THIGH_FRONT)
        "Hamstrings", "Back of thighs" -> listOf(Part.THIGH_BACK)
        "Glutes", "Hips" -> listOf(Part.GLUTES)
        "Whole back side" -> listOf(Part.THIGH_BACK, Part.GLUTES, Part.LOW_BACK, Part.BACK)
        "Chest", "Upper chest" -> listOf(Part.CHEST)
        "Back" -> listOf(Part.BACK)
        "Upper back" -> listOf(Part.BACK)
        "Lower back" -> listOf(Part.LOW_BACK)
        "Spine" -> listOf(Part.BACK, Part.LOW_BACK)
        "Core", "Side core", "Deep core", "Abs", "Lower abs" -> listOf(Part.ABS)
        "Shoulders", "Side shoulders", "Rear shoulders" -> listOf(Part.SHOULDER)
        "Biceps" -> listOf(Part.BICEPS)
        "Triceps" -> listOf(Part.TRICEPS)
        "Forearms" -> listOf(Part.FOREARM)
        "Calves", "Ankles" -> listOf(Part.CALF)
        "Whole body" -> listOf(Part.THIGH_FRONT, Part.GLUTES, Part.ABS, Part.SHOULDER)
        "Heart and lungs" -> listOf(Part.CHEST)
        else -> emptyList()
    }
}.toSet()

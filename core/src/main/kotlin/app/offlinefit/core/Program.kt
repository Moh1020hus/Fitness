package app.offlinefit.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Serializable
enum class Diet(private val en: String, private val ar: String, private val enDetail: String, private val arDetail: String) {
    BALANCED("Balanced", "متوازن", "A bit of everything, a third of the energy from fat", "القليل من كل شيء، وثلث الطاقة من الدهون"),
    LOW_FAT("Low in fat", "قليل الدهون", "Less fat leaves more room for carbs", "دهون أقل تترك مجالًا أكبر للكربوهيدرات"),
    LOW_CARB("Low in carbs", "قليل الكربوهيدرات", "Fewer carbs leave more room for fat", "كربوهيدرات أقل تترك مجالًا أكبر للدهون"),
    KETO("Keto", "كيتو", "At most 30 g of carbs a day", "30 غ من الكربوهيدرات يوميًا كحد أقصى");

    val label get() = t(en, ar)
    val detail get() = t(enDetail, arDetail)
}

@Serializable
enum class TrainingKind(private val en: String, private val ar: String, val lifts: Boolean) {
    NONE("Little or no training", "تدريب قليل أو معدوم", false), LIFTING("Strength", "تمارين قوة", true), CARDIO("Cardio", "كارديو", false), BOTH("Strength and cardio", "قوة وكارديو", true);

    val label get() = t(en, ar)
}

@Serializable
enum class ProteinLevel(private val en: String, private val ar: String, val lifting: Double, val resting: Double) {
    LOW("Lower", "منخفض", 1.6, 1.2), MODERATE("Medium", "متوسط", 1.8, 1.4), HIGH("High", "عالٍ", 2.0, 1.6), EXTRA("Very high", "عالٍ جدًا", 2.4, 1.8);

    val label get() = t(en, ar)
    fun perKg(k: TrainingKind) = if (k.lifts) lifting else resting
}

/** What was set on one day and holds until the next one: average calories a day, and what they were based on. */
@Serializable
data class Target(val from: Long, val kcal: Int, val burn: Int, val kg: Double)

/** The choices of the program setup. [highDays] are weekdays (Monday = 1) with more to eat; empty means the same every day. */
@Serializable
data class FoodProgram(
    val start: Long, val diet: Diet = Diet.BALANCED, val lowFloor: Boolean = false, val training: TrainingKind = TrainingKind.LIFTING, val highDays: Set<Int> = emptySet(),
    val protein: ProteinLevel = ProteinLevel.MODERATE, val targets: List<Target> = emptyList(), val lastCheck: Long = start,
) {
    fun on(day: Long) = targets.lastOrNull { it.from <= day } ?: targets.first()

    /** Mondays, but never in the first days of a program or right after the last check-in. */
    fun nextCheck(): Long = (lastCheck + 4..lastCheck + 11).first { LocalDate.ofEpochDay(it).dayOfWeek.value == 1 }
}

@Serializable
data class GoalRecord(val start: Long, val startKg: Double, val goal: Goal, val targetKg: Double? = null, val end: Long? = null, val endKg: Double? = null)

@Serializable
data class BodyFat(val epochDay: Long, val percent: Double)

object Programs {
    fun floor(sex: Sex, low: Boolean) = if (sex == Sex.MALE) (if (low) 1200 else 1500) else if (low) 1000 else 1200

    /** Average calories a day for the goal, and never less than the chosen floor or more than a third under what is burned. */
    fun weekly(p: Profile, goal: Goal, burn: Int, lowFloor: Boolean): Int {
        val wanted = burn + when (goal) { Goal.LOSE -> -1; Goal.MAINTAIN -> 0; Goal.GAIN -> 1 } * p.weeklyRateKg * Planner.KCAL_PER_KG / 7
        val lowest = min(burn.toDouble(), max(floor(p.sex, lowFloor).toDouble(), burn * if (lowFloor) 0.65 else 0.75))
        return ((if (goal == Goal.LOSE) max(wanted, lowest) else wanted) / 10).roundToInt() * 10
    }

    /** 15% more on the chosen days, taken evenly from the others. The other days stay above the floor. */
    fun shifted(average: Int, weekday: Int, highDays: Set<Int>, floor: Int): Int {
        val n = highDays.size
        if (n == 0 || n >= 7) return average
        val others = max(min(average, floor).toDouble(), average * (1 - 0.15 * n / (7 - n)))
        val high = average + (average - others) * (7 - n) / n
        return ((if (weekday in highDays) high else others) / 10).roundToInt() * 10
    }

    /** [base] is the plan without a program; it brings the safety rules and what the body is like. [moved] is how much more than usual was burned on this day. */
    fun plan(base: WeightPlan, p: Profile, g: FoodProgram, day: Long, moved: Int = 0): WeightPlan {
        // If weight loss stopped being safe since the last check-in, eat what is burned.
        val now = g.on(day).let { if (base.goal != Goal.LOSE && p.goal == Goal.LOSE) it.copy(kcal = max(it.kcal, it.burn)) else it }
        val floor = floor(p.sex, g.lowFloor)
        val kcal = max(min(now.kcal, floor), shifted(now.kcal, LocalDate.ofEpochDay(day).dayOfWeek.value, g.highDays, floor) + (moved / 10.0).roundToInt() * 10)
        val m2 = (p.heightCm / 100).let { it * it }
        val body = if (now.kg / m2 > 30) 25 * m2 + 0.25 * (now.kg - 25 * m2) else now.kg
        val protein = min(body * g.protein.perKg(g.training), now.kcal * 0.4 / 4)
        val rest = kcal - protein * 4
        val fat: Double; val carbs: Double
        when (g.diet) {
            Diet.BALANCED, Diet.LOW_FAT -> { fat = min(rest / 9, max(kcal * (if (g.diet == Diet.BALANCED) 0.3 else 0.2) / 9, 0.4 * body)); carbs = max(0.0, (rest - fat * 9) / 4) }
            Diet.LOW_CARB, Diet.KETO -> { carbs = min(rest / 4, if (g.diet == Diet.KETO) 30.0 else kcal * 0.2 / 4); fat = max(0.0, (rest - carbs * 4) / 9) }
        }
        val change = (now.kcal - now.burn) * 7 / Planner.KCAL_PER_KG
        val away = p.targetWeightKg?.let { it - p.weightKg }
        return base.copy(
            maintenanceKcal = now.burn, targetKcal = kcal, proteinG = protein.roundToInt(), carbsG = carbs.roundToInt(), fatG = fat.roundToInt(), weeklyChangeKg = change,
            weeksToTarget = away?.takeIf { abs(change) > 0.05 && it * change > 0 }?.let { ceil(it / change).toInt() },
        )
    }

    /** Sets new calories from [day] on. */
    fun retarget(g: FoodProgram, p: Profile, goal: Goal, burn: Int, day: Long, kg: Double, limit: Int? = null): FoodProgram {
        val new = weekly(p, goal, burn, g.lowFloor)
        val old = g.targets.lastOrNull()?.kcal
        val kcal = if (limit != null && old != null) new.coerceIn(old - limit, old + limit) else new
        return g.copy(targets = g.targets.filter { it.from < day } + Target(day, kcal, burn, kg), lastCheck = day)
    }
}

/** What someone really burns, worked out from what they ate and how their weight moved. */
object Expenditure {
    private const val WINDOW = 28
    /** How far a formula is usually off, and how much a scale jumps from day to day. */
    private const val FORMULA_SD = 300.0
    private const val SCALE_SD = 0.6

    data class Estimate(val kcal: Int, val foodDays: Int, val weighIns: Int, /** 0 = formula only, 1 = all from own data */ val trust: Double)

    /**
     * Looks at the four weeks before [day]. Eaten energy minus what went into body weight is what was burned.
     * The formula [prior] counts for less the more the own data can say, so a few days change little and a month changes a lot.
     */
    fun on(day: Long, d: AppData, prior: Int, since: Long = Long.MIN_VALUE): Estimate {
        val from = max(day - WINDOW, since)
        // A day with half of it missing would look like a fast, so only days that seem complete count.
        val food = d.entries.asSequence().filter { it.epochDay in from until day }.groupBy { it.epochDay }.values.map { l -> l.sumOf { it.nutrients.kcal } }.filter { it >= prior * 0.5 }
        val w = d.weighIns.filter { it.epochDay in from..day }
        val none = Estimate(prior, food.size, w.size, 0.0)
        if (food.size < 3 || w.size < 3) return none
        val mid = w.map { it.epochDay.toDouble() }.average(); val kg = w.map { it.kg }.average()
        val spread = w.sumOf { (it.epochDay - mid) * (it.epochDay - mid) }
        if (spread < 2) return none
        val slope = w.sumOf { (it.epochDay - mid) * (it.kg - kg) } / spread
        val seen = food.average() - slope * Planner.KCAL_PER_KG
        val weightSd = Planner.KCAL_PER_KG * SCALE_SD / sqrt(spread)
        val foodSd = 500 / sqrt(food.size.toDouble()) + 250.0 * (1 - food.size / (w.last().epochDay - w.first().epochDay + 1.0).coerceAtLeast(food.size.toDouble()))
        val trust = FORMULA_SD * FORMULA_SD / (FORMULA_SD * FORMULA_SD + weightSd * weightSd + foodSd * foodSd)
        val kcal = (prior + trust * (seen - prior)).coerceIn(prior * 0.6, prior * 1.6)
        return Estimate((kcal / 10).roundToInt() * 10, food.size, w.size, trust)
    }
}

object Habits {
    /** Days in a row up to today. Today may still be open. */
    fun streak(days: Set<Long>, today: Long): Int {
        val last = if (today in days) today else today - 1
        return generateSequence(last) { it - 1 }.takeWhile { it in days }.count()
    }
}

/** The plan of a day out of everything that is saved. The app and the widget both ask here. */
class DayPlans(private val d: AppData, private val year: Int, private val burned: (Long) -> Int) {
    private val p = d.currentProfile

    fun of(day: Long): WeightPlan? {
        if (p == null) return null
        val base = Planner.plan(p, year, if (d.followActivity) burned(day) else null)
        val g = d.program?.takeIf { it.targets.isNotEmpty() && day >= it.start } ?: return base
        // A program knows the usual day, so only what was moved more or less than usual counts.
        return Programs.plan(base, p, g, day, if (d.followActivity) burned(day) - usual(day) else 0)
    }

    private val usuals = HashMap<Long, Int>()
    private fun usual(day: Long) = usuals.getOrPut(day) { (day - 14 until day).map(burned).filter { it > 0 }.let { if (it.size < 3) burned(day) else it.average().roundToInt() } }

    /** What the formula says about a normal day. */
    val formula: Int by lazy {
        val moves = if (d.followActivity) (d.lastDay - 14 until d.lastDay).map(burned).filter { it > 0 } else emptyList()
        p?.let { Planner.plan(it, year, if (moves.size >= 7) moves.average().roundToInt() else null).maintenanceKcal } ?: 0
    }
    fun burn(day: Long) = Expenditure.on(day, d, formula)
    /** The goal that is safe to follow, which can differ from the one that was chosen. */
    val goal get() = p?.let { Planner.plan(it, year).goal } ?: Goal.MAINTAIN
}
private val AppData.lastDay get() = maxOf(entries.maxOfOrNull { it.epochDay } ?: 0, weighIns.maxOfOrNull { it.epochDay } ?: 0)

@Serializable
enum class BodyPart(private val en: String, private val ar: String) {
    NECK("Neck", "الرقبة"), SHOULDERS("Shoulders", "الكتفان"), CHEST("Chest", "الصدر"), WAIST("Waist", "الخصر"), HIPS("Hips", "الورك"),
    LEFT_BICEP("Left upper arm", "أعلى الذراع الأيسر"), RIGHT_BICEP("Right upper arm", "أعلى الذراع الأيمن"), LEFT_WRIST("Left wrist", "المعصم الأيسر"), RIGHT_WRIST("Right wrist", "المعصم الأيمن"),
    LEFT_THIGH("Left thigh", "الفخذ الأيسر"), RIGHT_THIGH("Right thigh", "الفخذ الأيمن"), LEFT_CALF("Left calf", "الساق اليسرى"), RIGHT_CALF("Right calf", "الساق اليمنى");

    val label get() = t(en, ar)
}

@Serializable
data class BodySize(val epochDay: Long, val part: BodyPart, val cm: Double)

object BodyFatEstimate {
    /** Tape measure method of the US Navy, from neck, waist and, for women, hips. Usually right to within 3 to 4 points. */
    fun fromTape(p: Profile, sizes: List<BodySize>): Double? {
        fun last(part: BodyPart) = sizes.filter { it.part == part }.maxByOrNull { it.epochDay }?.cm
        val neck = last(BodyPart.NECK) ?: return null; val waist = last(BodyPart.WAIST) ?: return null
        val h = Math.log10(p.heightCm)
        val density = if (p.sex == Sex.MALE) { if (waist <= neck) return null; 1.0324 - 0.19077 * Math.log10(waist - neck) + 0.15456 * h }
        else { val hips = last(BodyPart.HIPS) ?: return null; if (waist + hips <= neck) return null; 1.29579 - 0.35004 * Math.log10(waist + hips - neck) + 0.22100 * h }
        return (495 / density - 450).takeIf { it in 3.0..65.0 }?.let { (it * 10).roundToInt() / 10.0 }
    }
}

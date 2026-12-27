package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable enum class Sex { MALE, FEMALE }

@Serializable
enum class Activity(val factor: Double, private val en: String, private val ar: String, private val enDetail: String, private val arDetail: String) {
    SEDENTARY(1.2, "Mostly sitting", "جلوس معظم الوقت", "Desk work, little exercise", "عمل مكتبي وحركة قليلة"),
    LIGHT(1.375, "Lightly active", "نشاط خفيف", "Light exercise 1 to 3 days a week", "تمارين خفيفة من يوم إلى 3 أيام في الأسبوع"),
    MODERATE(1.55, "Moderately active", "نشاط متوسط", "Exercise 3 to 5 days a week", "تمارين من 3 إلى 5 أيام في الأسبوع"),
    ACTIVE(1.725, "Very active", "نشاط عالٍ", "Hard exercise 6 to 7 days a week", "تمارين قوية من 6 إلى 7 أيام في الأسبوع"),
    ATHLETE(1.9, "Extremely active", "نشاط شديد جدًا", "Physical job plus hard training", "عمل بدني مع تدريب قوي");

    val label get() = t(en, ar)
    val detail get() = t(enDetail, arDetail)
}

@Serializable
enum class Goal(private val en: String, private val ar: String) {
    LOSE("Lose weight", "إنقاص الوزن"), MAINTAIN("Maintain weight", "الحفاظ على الوزن"), GAIN("Gain weight", "زيادة الوزن");

    val label get() = t(en, ar)
}

@Serializable
data class Profile(
    val sex: Sex,
    val birthYear: Int,
    val heightCm: Double,
    val weightKg: Double,
    val activity: Activity,
    val goal: Goal,
    /** Size of the wanted weekly change, always positive. Ignored for MAINTAIN. */
    val weeklyRateKg: Double = 0.5,
    val targetWeightKg: Double? = null,
    /** Correction learned from the real weight trend. */
    val kcalAdjustment: Int = 0,
)

data class WeightPlan(
    val bmi: Double,
    val bmr: Int,
    val maintenanceKcal: Int,
    val targetKcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    /** The goal the numbers are for. It differs from the profile when the chosen goal is not safe. */
    val goal: Goal,
    val weeklyChangeKg: Double,
    val weeksToTarget: Int?,
    val notes: List<String>,
)

object Planner {
    const val KCAL_PER_KG = 7700.0

    fun bmi(weightKg: Double, heightCm: Double) = weightKg / (heightCm / 100).let { it * it }

    /** Mifflin-St Jeor resting energy use. */
    fun bmr(sex: Sex, age: Int, heightCm: Double, weightKg: Double) =
        10 * weightKg + 6.25 * heightCm - 5 * age + if (sex == Sex.MALE) 5 else -161

    /** [moved] is what steps and workouts of the day burned, when that should replace the general activity level. */
    fun plan(p: Profile, currentYear: Int, moved: Int? = null): WeightPlan {
        val age = currentYear - p.birthYear
        val bmi = bmi(p.weightKg, p.heightCm)
        val bmr = bmr(p.sex, age, p.heightCm, p.weightKg)
        val maintenance = (if (moved != null) bmr * Activity.SEDENTARY.factor + moved else bmr * p.activity.factor) + p.kcalAdjustment
        val notes = mutableListOf<String>()

        var goal = p.goal
        if (age < 18 && goal != Goal.MAINTAIN) {
            goal = Goal.MAINTAIN
            notes += t("Under 18, weight change should be guided by a doctor, so this shows maintenance.", "تحت سن 18 يجب أن يكون تغيير الوزن بإشراف طبيب، لذلك تُعرض سعرات الحفاظ على الوزن.")
        } else if (goal == Goal.LOSE && bmi < 18.5) {
            goal = Goal.MAINTAIN
            notes += t("Your weight is already below the healthy range for your height, so this shows maintenance.", "وزنك أقل من النطاق الصحي لطولك، لذلك تُعرض سعرات الحفاظ على الوزن.")
        }

        val wanted = when (goal) {
            Goal.LOSE -> -p.weeklyRateKg * KCAL_PER_KG / 7
            Goal.MAINTAIN -> 0.0
            Goal.GAIN -> p.weeklyRateKg * KCAL_PER_KG / 7
        }
        val floor = if (p.sex == Sex.MALE) 1500.0 else 1200.0
        var target = maintenance + wanted
        if (goal == Goal.LOSE) {
            // At most a 25% cut, and never under the usual unsupervised minimum.
            val lowest = max(maintenance * 0.75, floor)
            if (target < lowest) {
                target = min(lowest, maintenance)
                notes += t("The pace you picked needs too few calories to be safe, so it was slowed down.", "السرعة التي اخترتها تحتاج إلى سعرات قليلة جدًا وغير آمنة، لذلك تم إبطاؤها.")
            }
        }
        val change = (target - maintenance) * 7 / KCAL_PER_KG

        // Protein by body weight, using a BMI 25 weight for people well above it.
        val refWeight = if (bmi > 30) 25 * (p.heightCm / 100).let { it * it } else p.weightKg
        val protein = min(refWeight * (if (goal == Goal.MAINTAIN) 1.4 else 1.8), target * 0.35 / 4)
        val fat = target * 0.28 / 9
        val carbs = max(0.0, (target - protein * 4 - fat * 9) / 4)

        var weeks: Int? = null
        p.targetWeightKg?.let { wantedWeight ->
            val healthyMin = 18.5 * (p.heightCm / 100).let { it * it }
            val t = if (goal == Goal.LOSE && wantedWeight < healthyMin) {
                notes += t("Your target is below the healthy range. The timeline stops at %.1f kg.", "هدفك أقل من النطاق الصحي. يتوقف الجدول عند %.1f كغ.").format(java.util.Locale.US, healthyMin)
                healthyMin
            } else wantedWeight
            val diff = t - p.weightKg
            if (abs(change) > 0.05 && diff * change > 0) weeks = kotlin.math.ceil(diff / change).toInt()
        }

        return WeightPlan(
            bmi, bmr.roundToInt(), maintenance.roundToInt(), (target / 10).roundToInt() * 10,
            protein.roundToInt(), carbs.roundToInt(), fat.roundToInt(), goal, change, weeks, notes,
        )
    }
}

@Serializable
data class WeighIn(val epochDay: Long, val kg: Double)

object WeightTrend {
    /** Slope in kg per week over the last 28 days, or null when there is too little data to trust. */
    fun kgPerWeek(weighIns: List<WeighIn>, today: Long): Double? {
        val w = weighIns.filter { it.epochDay in (today - 28)..today }
        if (w.size < 4 || w.maxOf { it.epochDay } - w.minOf { it.epochDay } < 14) return null
        val mx = w.map { it.epochDay.toDouble() }.average()
        val my = w.map { it.kg }.average()
        return w.sumOf { (it.epochDay - mx) * (it.kg - my) } / w.sumOf { (it.epochDay - mx) * (it.epochDay - mx) } * 7
    }

    /** Smoothed line that hides daily water swings. Near weigh-ins count most, on both sides of each day. */
    fun smooth(weighIns: List<WeighIn>): List<WeighIn> = weighIns.sortedBy { it.epochDay }.map { day ->
        val weights = weighIns.map { Math.pow(0.85, abs(it.epochDay - day.epochDay).toDouble()) }
        WeighIn(day.epochDay, weighIns.indices.sumOf { weights[it] * weighIns[it].kg } / weights.sum())
    }

    /** Calories to add (or remove) so the real trend meets the plan. Null when on track or unknown. */
    fun suggestedAdjustment(actualPerWeek: Double?, plannedPerWeek: Double): Int? {
        if (actualPerWeek == null || abs(plannedPerWeek - actualPerWeek) < 0.15) return null
        val kcal = (plannedPerWeek - actualPerWeek) * Planner.KCAL_PER_KG / 7
        return ((kcal.coerceIn(-250.0, 250.0)) / 50).roundToInt() * 50
    }
}

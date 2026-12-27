package app.offlinefit.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.*

@Serializable
data class Place(val name: String, val nameAr: String, val lat: Double, val lon: Double) { val label get() = t(name, nameAr) }

/** Fasting from dawn to sunset. Times come from the position of the sun; the shifts match them to a local timetable. */
@Serializable
data class Fasting(
    val on: Boolean = true, val start: Long, val end: Long, val place: Place, val angle: Double = 18.0, val dawnShift: Int = 0, val sunsetShift: Int = 0,
    val remind: Boolean = true, /** Minutes before dawn at which the suhoor reminder rings */ val wake: Int = 60, val trainAfter: Boolean = true,
) {
    fun covers(day: Long) = on && day in start..end
}

/** Minutes of the local day. */
data class FastDay(val dawn: Int, val sunset: Int) {
    fun usual(m: Meal) = when (m) { Meal.BREAKFAST -> (dawn - 40).coerceAtLeast(0); Meal.DINNER -> sunset; Meal.SNACK -> (sunset + 90).coerceAtMost(1439); Meal.LUNCH -> (sunset + 180).coerceAtMost(1435) }
    fun at(minute: Int) = when { minute < dawn -> Meal.BREAKFAST; minute < sunset + 75 -> Meal.DINNER; minute < sunset + 135 -> Meal.SNACK; else -> Meal.LUNCH }
    fun fasting(minute: Int) = minute in dawn until sunset
    fun train(after: Boolean) = if (after) (sunset + 90).coerceAtMost(1380) else (sunset - 60)
}

object Sun {
    private fun rad(d: Double) = Math.toRadians(d)

    /** Dawn at [angle] degrees below the horizon, and sunset. NOAA's short formulas, right to about a minute. */
    fun day(day: Long, p: Place, zone: ZoneId, angle: Double): FastDay {
        val date = LocalDate.ofEpochDay(day)
        val noonUtc = 720 - 4 * p.lon
        // Days since the start of 2000, at local noon
        val n = day - 10957.0 - 0.5 + noonUtc / 1440
        val g = rad((357.529 + 0.98560028 * n).mod(360.0)); val q = (280.459 + 0.98564736 * n).mod(360.0)
        val l = rad(q + 1.915 * sin(g) + 0.020 * sin(2 * g)); val e = rad(23.439 - 0.00000036 * n)
        val declination = asin(sin(e) * sin(l))
        val right = Math.toDegrees(atan2(cos(e) * sin(l), cos(l))).mod(360.0)
        val equation = ((q - right + 180).mod(360.0) - 180) * 4 // minutes
        fun half(below: Double): Double? { val c = (sin(rad(-below)) - sin(rad(p.lat)) * sin(declination)) / (cos(rad(p.lat)) * cos(declination)); return if (c in -1.0..1.0) Math.toDegrees(acos(c)) * 4 else null }
        val noon = noonUtc - equation
        val set = half(0.833) ?: 360.0
        val night = 1440 - 2 * set
        // In northern summers it never gets fully dark. Then dawn is the share of the night that the angle stands for.
        val limit = set + night * angle / 60
        val dawn = half(angle)?.let { minOf(it, limit) } ?: limit
        val offset = zone.rules.getOffset(date.atTime(12, 0).atZone(zone).toInstant()).totalSeconds / 60
        return FastDay((noon - dawn + offset).roundToInt().coerceIn(0, 1439), (noon + set + offset).roundToInt().coerceIn(0, 1439))
    }
}

object Ramadan {
    /** First and last day of the running or next Ramadan by the Umm al-Qura calendar. Sightings can differ by a day. */
    fun next(today: Long): LongRange {
        val now = LocalDate.ofEpochDay(today)
        val year = HijrahDate.from(now).get(ChronoField.YEAR)
        return listOf(year, year + 1).map { y -> val first = HijrahDate.of(y, 9, 1); first.toEpochDay()..first.toEpochDay() + first.lengthOfMonth() - 1 }.first { it.last >= today }
    }

    val places = listOf(
        Place("Berlin", "برلين", 52.52, 13.405), Place("Hamburg", "هامبورغ", 53.55, 9.993), Place("Munich", "ميونخ", 48.137, 11.575), Place("Cologne", "كولونيا", 50.938, 6.96), Place("Frankfurt", "فرانكفورت", 50.11, 8.682),
        Place("Stuttgart", "شتوتغارت", 48.776, 9.183), Place("Düsseldorf", "دوسلدورف", 51.227, 6.773), Place("Dortmund", "دورتموند", 51.514, 7.465), Place("Essen", "إيسن", 51.456, 7.012), Place("Leipzig", "لايبزيغ", 51.34, 12.373),
        Place("Bremen", "بريمن", 53.079, 8.801), Place("Dresden", "دريسدن", 51.05, 13.737), Place("Hanover", "هانوفر", 52.376, 9.732), Place("Nuremberg", "نورمبرغ", 49.452, 11.077), Place("Mannheim", "مانهايم", 49.487, 8.466),
        Place("Kassel", "كاسل", 51.312, 9.48), Place("Saarbrücken", "زاربروكن", 49.24, 6.997), Place("Freiburg", "فرايبورغ", 47.999, 7.842), Place("Kiel", "كيل", 54.323, 10.123), Place("Erfurt", "إرفورت", 50.985, 11.03),
        Place("Magdeburg", "ماغديبورغ", 52.121, 11.628), Place("Rostock", "روستوك", 54.092, 12.099), Place("Ulm", "أولم", 48.401, 9.988), Place("Vienna", "فيينا", 48.208, 16.373), Place("Zurich", "زيورخ", 47.377, 8.541),
        Place("Istanbul", "إسطنبول", 41.008, 28.978), Place("Cairo", "القاهرة", 30.044, 31.236), Place("Amman", "عمّان", 31.954, 35.911), Place("Beirut", "بيروت", 33.894, 35.502), Place("Damascus", "دمشق", 33.513, 36.277),
        Place("Baghdad", "بغداد", 33.315, 44.366), Place("Mecca", "مكة المكرمة", 21.389, 39.858), Place("Riyadh", "الرياض", 24.714, 46.675), Place("Dubai", "دبي", 25.205, 55.271), Place("Casablanca", "الدار البيضاء", 33.573, -7.59), Place("Tunis", "تونس", 36.806, 10.181),
    )
}

/** The fasting times of [day], or null on a normal day. */
fun AppData.fastDay(day: Long, zone: ZoneId = ZoneId.systemDefault()): FastDay? = fasting?.takeIf { it.covers(day) }?.let { f -> Sun.day(day, f.place, zone, f.angle).let { FastDay(it.dawn + f.dawnShift, it.sunset + f.sunsetShift) } }
/** Suhoor and iftar instead of breakfast and dinner while fasting. */
fun AppData.mealName(m: Meal, day: Long) = if (fasting?.covers(day) != true) m.label else when (m) { Meal.BREAKFAST -> t("Suhoor", "السحور"); Meal.DINNER -> t("Iftar", "الإفطار"); Meal.LUNCH -> t("Evening meal", "وجبة المساء"); Meal.SNACK -> m.label }

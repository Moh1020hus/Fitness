package app.offlinefit

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

private fun span(min: Int) = if (min >= 60) t("${min / 60} h ${min % 60} min", "${min / 60} س ${min % 60} د") else t("$min min", "$min د")

/** Minutes of the day, moving on by itself. */
@Composable
private fun minuteNow() = produceState(LocalTime.now().let { it.hour * 60 + it.minute }) { while (true) { delay(10_000); value = LocalTime.now().let { it.hour * 60 + it.minute } } }.value

/** Time until iftar during the day, until suhoor ends in the night. */
@Composable
fun FastingCard(vm: FitViewModel) {
    val today = vm.data.fastDay(vm.today) ?: return
    val now = minuteNow()
    val fasting = today.fasting(now)
    val next = if (now < today.dawn) today.dawn else if (fasting) today.sunset else null
    val tomorrow = vm.data.fastDay(vm.today + 1)
    FitCard(if (fasting) t("Fasting", "صائم") else t("Ramadan", "رمضان"), t("Dawn ${clockText(today.dawn)}, sunset ${clockText(today.sunset)}", "الفجر ${clockText(today.dawn)}، المغرب ${clockText(today.sunset)}"), onOpen = { vm.open(Screen.FastingPage) }) {
        val part = when { now < today.dawn -> 0f; fasting -> (now - today.dawn) / (today.sunset - today.dawn).toFloat(); else -> 1f }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Ring(part, pal.energy, Modifier.size(76.dp), 7.dp, pal.energyTrack) { Icon(if (fasting) Icons.Rounded.WbSunny else Icons.Rounded.DarkMode, null, Modifier.size(26.dp), tint = pal.energy) }
            Column(Modifier.weight(1f)) {
                if (next != null) { Text(span(next - now), style = Type.number); Soft(if (fasting) t("until iftar", "حتى الإفطار") else t("until dawn, time for suhoor", "حتى الفجر، وقت السحور")) }
                else { Text(t("Eat and drink well", "كل واشرب جيدًا"), style = Type.head); Soft(t("${litres(vm.data.water[vm.today] ?: 0)} of ${litres(vm.data.waterGoal)} water.", "${litres(vm.data.water[vm.today] ?: 0)} من ${litres(vm.data.waterGoal)} ماء.") + (tomorrow?.let { t(" Dawn tomorrow at ${clockText(it.dawn)}.", " الفجر غدًا ${clockText(it.dawn)}.") } ?: "")) }
            }
        }
    }
}

@Composable
fun FastingScreen(vm: FitViewModel) {
    val saved = vm.data.fasting?.takeIf { it.on && it.end >= vm.today }
    val dates = remember(vm.today) { Ramadan.next(vm.today) }
    val context = LocalContext.current
    var place by remember { mutableStateOf(vm.data.fasting?.place) }
    var cities by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun set(f: Fasting) = vm.update { it.copy(fasting = f) }
    fun pick(p: Place) { place = p; saved?.let { set(it.copy(place = p)) } }
    Page(t("Ramadan", "رمضان"), { vm.back() }) {
        if (saved == null) {
            Card {
                Badge(Icons.Rounded.DarkMode, pal.energy, 48.dp)
                Text(if (vm.today in dates) t("Ramadan is now", "نحن في رمضان") else t("Ramadan begins around ${longDate(dates.first)}", "يبدأ رمضان في حوالي ${longDate(dates.first)}"), style = Type.title)
                Soft(t("Meals become suhoor, iftar and an evening meal. Reminders for water come only between iftar and suhoor, and training moves after iftar.", "تصبح الوجبات سحورًا وإفطارًا ووجبة مسائية. تأتي تذكيرات الماء بين الإفطار والسحور فقط، وينتقل التدريب إلى ما بعد الإفطار."))
            }
            Group { RowItem(t("Your city", "مدينتك"), value = place?.label ?: t("Choose", "اختر"), sub = t("To work out dawn and sunset", "لحساب الفجر والمغرب"), lead = { Badge(Icons.Rounded.LocationCity, pal.steps) }, chevron = true) { cities = true } }
            MainButton(t("Turn on for this Ramadan", "تفعيل لرمضان هذا"), enabled = place != null) {
                set(vm.data.fasting?.copy(on = true, start = dates.first, end = dates.last, place = place!!) ?: Fasting(start = dates.first, end = dates.last, place = place!!))
                if (!Notices.allowed(context) && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            if (saved.covers(vm.today)) FastingCard(vm) else Card { Text(t("Begins in ${saved.start - vm.today} days", "يبدأ بعد ${saved.start - vm.today} يومًا"), style = Type.title); Soft(t("Until then nothing changes.", "حتى ذلك الحين لا يتغير شيء.")) }
            val zone = ZoneId.systemDefault()
            val away = abs(saved.place.lon * 4 - zone.rules.getOffset(java.time.Instant.now()).totalSeconds / 60) > 150
            if (away) Card { Text(t("The clock of this phone is set for another part of the world than ${saved.place.label}, so the times do not fit.", "ساعة هذا الهاتف مضبوطة على منطقة بعيدة عن ${saved.place.label}، لذلك الأوقات غير مناسبة."), style = Type.sub, color = pal.orange) }
            Group(t("Days", "الأيام"), t("From the Umm al-Qura calendar. Move a day if your community begins on another one.", "حسب تقويم أم القرى. عدّل اليوم إذا بدأ مجتمعك في يوم آخر.")) {
                RowItem(t("First day", "أول يوم"), sub = longDate(saved.start), trail = { Stepper("", t("One day earlier", "قبل يوم"), t("One day later", "بعد يوم"), { set(saved.copy(start = saved.start - 1)) }, { set(saved.copy(start = minOf(saved.start + 1, saved.end))) }) }); Divider()
                RowItem(t("Last day", "آخر يوم"), sub = longDate(saved.end), trail = { Stepper("", t("End one day earlier", "ينتهي قبل يوم"), t("End one day later", "ينتهي بعد يوم"), { set(saved.copy(end = maxOf(saved.end - 1, saved.start))) }, { set(saved.copy(end = saved.end + 1)) }) })
            }
            Group(t("Times", "الأوقات"), t("Worked out from the position of the sun. Compare them once with the timetable of your mosque and correct the minutes, because timetables differ.", "محسوبة من موضع الشمس. قارنها مرة بجدول مسجدك وصحح الدقائق لأن الجداول تختلف.")) {
                RowItem(t("City", "المدينة"), value = saved.place.label, chevron = true) { cities = true }; Divider()
                val first = maxOf(vm.today, saved.start)
                (first..minOf(first + 2, saved.end)).forEach { d -> vm.data.fastDay(d)?.let { x -> RowItem(if (d <= vm.today + 1) dayName(d, vm.today) else shortDate(d), value = "${clockText(x.dawn)}  –  ${clockText(x.sunset)}"); Divider() } }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { Text(t("Dawn when the sun is this far below the horizon", "الفجر عندما تكون الشمس تحت الأفق بمقدار")); Segments(listOf(12.0, 15.0, 18.0), saved.angle, { "${it.toInt()}°" }) { set(saved.copy(angle = it)) } }; Divider()
                RowItem(t("Correct dawn", "تصحيح الفجر"), trail = { Stepper(minutes(saved.dawnShift), t("Dawn earlier", "فجر أبكر"), t("Dawn later", "فجر متأخر"), { set(saved.copy(dawnShift = (saved.dawnShift - 1).coerceAtLeast(-60))) }, { set(saved.copy(dawnShift = (saved.dawnShift + 1).coerceAtMost(60))) }) }); Divider()
                RowItem(t("Correct sunset", "تصحيح المغرب"), trail = { Stepper(minutes(saved.sunsetShift), t("Sunset earlier", "مغرب أبكر"), t("Sunset later", "مغرب متأخر"), { set(saved.copy(sunsetShift = (saved.sunsetShift - 1).coerceAtLeast(-30))) }, { set(saved.copy(sunsetShift = (saved.sunsetShift + 1).coerceAtMost(30))) }) })
            }
            Group(t("Reminders and training", "التذكيرات والتدريب"), t("Water reminders follow the switch on the Reminders page.", "تتبع تذكيرات الماء المفتاح في صفحة التذكيرات.")) {
                SwitchRow(t("Remind me of suhoor and iftar", "ذكّرني بالسحور والإفطار"), null, saved.remind) { set(saved.copy(remind = it)) }; Divider()
                if (saved.remind) { RowItem(t("Suhoor before dawn", "السحور قبل الفجر"), trail = { Stepper(t("${saved.wake} min", "${saved.wake} د"), t("Suhoor later", "سحور متأخر"), t("Suhoor earlier", "سحور أبكر"), { set(saved.copy(wake = (saved.wake - 15).coerceAtLeast(15))) }, { set(saved.copy(wake = (saved.wake + 15).coerceAtMost(150))) }) }); Divider() }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { Text(t("Training", "التدريب")); Segments(listOf(true, false), saved.trainAfter, { if (it) t("After iftar", "بعد الإفطار") else t("Just before iftar", "قبل الإفطار") }) { set(saved.copy(trainAfter = it)) }
                    Soft(if (saved.trainAfter) t("About 90 minutes after iftar, when you can drink.", "بعد الإفطار بنحو 90 دقيقة، حين تستطيع الشرب.") else t("Keep it light, because you cannot drink until sunset.", "اجعله خفيفًا لأنك لا تستطيع الشرب حتى المغرب."), style = Type.note) }
            }
            LinkButton(t("Turn off", "إيقاف"), Modifier.fillMaxWidth(), color = pal.red) { set(saved.copy(on = false)) }
        }
        Soft(t("Ask a doctor before fasting if you have diabetes or another illness, take medicine, or are pregnant or breastfeeding. Stop if you feel dizzy or faint.", "استشر الطبيب قبل الصيام إذا كنت مصابًا بالسكري أو مرض آخر أو تتناول أدوية أو في حالة حمل أو رضاعة. توقف إذا شعرت بدوار أو إغماء."), Modifier.padding(horizontal = 16.dp), Type.note)
    }
    if (cities) Sheet({ cities = false }) {
        var query by remember { mutableStateOf("") }
        Text(t("Your city", "مدينتك"), style = Type.title)
        Soft(t("Not listed? Take the nearest one, 100 km change the times by a few minutes.", "غير موجودة؟ اختر الأقرب، فمسافة 100 كم تغيّر الأوقات بضع دقائق."), style = Type.note)
        TextRow(t("Search", "بحث"), query, search = true) { query = it }
        Group { Ramadan.places.filter { p -> query.isBlank() || plainArabic("${p.name} ${p.nameAr}".lowercase()).contains(plainArabic(query.trim().lowercase())) }.forEachIndexed { i, p -> if (i > 0) Divider(); RowItem(p.label, trail = { if (p == place) Icon(Icons.Rounded.Check, null, tint = pal.accent) }) { pick(p); cities = false } } }
    }
}
private fun minutes(m: Int) = (if (Lang.arabic) "\u200E" else "") + (if (m > 0) "+$m" else "$m")

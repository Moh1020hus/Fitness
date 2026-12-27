package app.offlinefit.core

enum class IdeaGroup(private val en: String, private val ar: String) {
    CALISTHENICS("Calisthenics", "كاليسثنكس"), LEGS("Leg day", "يوم الأرجل"), PUSH_PULL("Upper body", "الجزء العلوي"), CORE("Core", "البطن والجذع"),
    CARDIO("Cardio and fat burn", "كارديو وحرق الدهون"), MOBILITY("Mobility", "المرونة");

    val label get() = t(en, ar)
}

/** A ready-made session. It can be done once or put into the user's own plan. */
data class WorkoutIdea(
    val id: String, val en: String, val ar: String, val group: IdeaGroup, val level: Level, val equipment: Equipment, val minutes: Int,
    val exercises: List<PlannedExercise>,
) {
    val name get() = t(en, ar)
    fun toDay(name: String = en) = PlannedDay(name, exercises)
}

/** Several sessions that make a week. */
data class Program(val id: String, val en: String, val ar: String, private val enDetail: String, private val arDetail: String, val level: Level, val equipment: Equipment, val sessions: List<String>) {
    val name get() = t(en, ar)
    val detail get() = t(enDetail, arDetail)
    fun toPlan(id: Long) = TrainingPlan(TrainingGoal.CUSTOM, level, equipment, sessions.maxOf { WorkoutIdeas[it].minutes }, sessions.map { WorkoutIdeas[it].toDay() }, id, name)
}

object WorkoutIdeas {
    /** "exercise sets x low-high rest", separated by commas */
    private fun i(id: String, en: String, ar: String, g: IdeaGroup, l: Level, e: Equipment, minutes: Int, list: String) =
        WorkoutIdea(id, en, ar, g, l, e, minutes, list.split(',').map { part ->
            val (ex, sets, low, high, rest) = Regex("(\\w+) (\\d+)x(\\d+)-(\\d+) (\\d+)").matchEntire(part.trim())!!.destructured
            PlannedExercise(ex, sets.toInt(), low.toInt(), high.toInt(), rest.toInt())
        })

    val all: List<WorkoutIdea> = listOf(
        i("cali_start", "Calisthenics: first steps", "كاليسثنكس: الخطوات الأولى", IdeaGroup.CALISTHENICS, Level.BEGINNER, Equipment.NONE, 30,
            "bw_squat 3x10-15 60, knee_pushup 3x8-12 60, prone_row 3x10-15 45, reverse_lunge 3x8-10 60, hollow_hold 3x15-30 45, glute_bridge 3x12-15 45"),
        i("cali_push", "Calisthenics push", "كاليسثنكس دفع", IdeaGroup.CALISTHENICS, Level.INTERMEDIATE, Equipment.BAR, 45,
            "wall_handstand 3x20-40 90, bar_dip 4x6-10 90, decline_pushup 3x8-12 75, elevated_pike 3x6-10 90, diamond_pushup 3x8-12 60, l_sit 3x10-20 60"),
        i("cali_pull", "Calisthenics pull", "كاليسثنكس سحب", IdeaGroup.CALISTHENICS, Level.INTERMEDIATE, Equipment.BAR, 45,
            "pullup 4x4-8 120, chinup 3x5-8 90, inverted_row 3x8-12 75, neg_pullup 2x3-5 90, hanging_leg_raise 3x6-10 60, dead_hang 2x30-60 60"),
        i("cali_pull_easy", "Way to your first pull-up", "طريقك إلى أول عقلة", IdeaGroup.CALISTHENICS, Level.BEGINNER, Equipment.BAR, 30,
            "dead_hang 3x20-40 60, neg_pullup 4x3-5 90, inverted_row 4x6-12 75, knee_raise 3x8-12 60, towel_curl 2x10-15 45"),
        i("cali_legs", "Calisthenics legs", "كاليسثنكس أرجل", IdeaGroup.CALISTHENICS, Level.INTERMEDIATE, Equipment.NONE, 40,
            "assisted_pistol 3x5-8 90, jump_squat 3x8-12 75, cossack 3x6-10 75, sl_bridge 3x8-12 60, sl_calf 3x10-15 45, wall_sit 2x30-60 60"),
        i("cali_skills", "Calisthenics skills", "مهارات الكاليسثنكس", IdeaGroup.CALISTHENICS, Level.ADVANCED, Equipment.BAR, 60,
            "muscle_up 5x1-3 150, explosive_pullup 4x3-5 120, hspu 4x3-6 120, pseudo_planche 3x6-10 90, archer_pushup 3x5-8 90, pistol 3x5-8 90, l_sit 4x15-30 60"),
        i("legs_home", "Leg day at home", "يوم الأرجل في المنزل", IdeaGroup.LEGS, Level.BEGINNER, Equipment.NONE, 35,
            "tempo_squat 4x10-15 60, reverse_lunge 3x10-12 60, step_up 3x10-12 60, glute_bridge 3x12-20 45, wall_sit 3x30-45 45, calf_raise 3x15-20 30"),
        i("legs_db", "Leg day with dumbbells", "يوم الأرجل بالدمبلز", IdeaGroup.LEGS, Level.BEGINNER, Equipment.DUMBBELLS, 45,
            "goblet_squat 4x8-12 90, db_rdl 4x8-12 90, bulgarian 3x8-10 75, db_hip_thrust 3x10-15 60, db_calf 4x12-15 45"),
        i("legs_gym", "Leg day in the gym", "يوم الأرجل في النادي", IdeaGroup.LEGS, Level.INTERMEDIATE, Equipment.GYM, 60,
            "back_squat 4x5-8 150, bb_rdl 3x8-10 120, leg_press 3x10-12 90, leg_curl 3x10-15 60, leg_extension 3x12-15 60, machine_calf 4x10-15 45"),
        i("legs_glutes", "Glutes and hamstrings", "الأرداف وخلفية الفخذ", IdeaGroup.LEGS, Level.INTERMEDIATE, Equipment.GYM, 50,
            "hip_thrust 4x8-12 120, bb_rdl 3x8-12 90, bulgarian 3x8-12 75, cable_pullthrough 3x12-15 60, leg_curl 3x10-15 60"),
        i("legs_strong", "Heavy squat and deadlift", "سكوات ورفعة ثقيلة", IdeaGroup.LEGS, Level.ADVANCED, Equipment.GYM, 70,
            "back_squat 5x3-5 180, deadlift 3x3-5 180, walking_lunge 3x8-10 90, leg_curl 3x8-12 75, machine_calf 4x8-12 60, hanging_leg_raise 3x8-12 60"),
        i("upper_home", "Upper body at home", "الجزء العلوي في المنزل", IdeaGroup.PUSH_PULL, Level.BEGINNER, Equipment.NONE, 30,
            "pushup 4x6-12 75, table_row 3x6-12 75, pike_pushup 3x6-10 75, superman_pull 3x10-15 45, chair_dip 3x8-12 60, towel_curl 2x10-15 45"),
        i("upper_db", "Upper body with dumbbells", "الجزء العلوي بالدمبلز", IdeaGroup.PUSH_PULL, Level.BEGINNER, Equipment.DUMBBELLS, 45,
            "db_floor_press 3x8-12 90, db_row 3x8-12 75, db_press 3x8-12 90, chest_sup_row 3x10-12 75, lateral_raise 3x12-15 45, db_curl 2x10-15 45, db_tri_ext 2x10-15 45"),
        i("push_gym", "Push day in the gym", "يوم الدفع في النادي", IdeaGroup.PUSH_PULL, Level.INTERMEDIATE, Equipment.GYM, 55,
            "bench 4x6-10 120, ohp 3x6-10 120, incline_db 3x8-12 90, lateral_raise 3x12-15 45, pushdown 3x10-15 60"),
        i("pull_gym", "Pull day in the gym", "يوم السحب في النادي", IdeaGroup.PUSH_PULL, Level.INTERMEDIATE, Equipment.GYM, 55,
            "pullup 4x5-8 120, bb_row 3x8-10 90, cable_row 3x10-12 75, face_pull 3x12-15 45, cable_curl 3x10-15 60"),
        i("core_short", "Core in 15 minutes", "البطن في 15 دقيقة", IdeaGroup.CORE, Level.BEGINNER, Equipment.NONE, 15,
            "dead_bug 3x8-12 30, plank 3x30-60 30, side_plank 2x20-40 30, bicycle 3x12-20 30, hollow_hold 2x15-30 30"),
        i("core_bar", "Hanging core", "بطن على العارضة", IdeaGroup.CORE, Level.INTERMEDIATE, Equipment.BAR, 20,
            "hanging_leg_raise 4x6-10 60, knee_raise 3x10-15 45, l_sit 3x10-20 60, side_plank 2x30-45 30"),
        i("hiit", "Fat burn circuit", "دائرة حرق الدهون", IdeaGroup.CARDIO, Level.INTERMEDIATE, Equipment.NONE, 25,
            "burpee 4x8-12 30, jump_squat 4x10-15 30, mountain_climber 4x30-40 30, pushup 4x8-12 30, reverse_lunge 3x10-12 30"),
        i("cardio_easy", "Easy cardio", "كارديو خفيف", IdeaGroup.CARDIO, Level.BEGINNER, Equipment.NONE, 30, "brisk_walk 1x25-35 0"),
        i("cardio_run", "Run intervals", "جري متقطع", IdeaGroup.CARDIO, Level.BEGINNER, Equipment.NONE, 25, "jog_intervals 1x20-25 0"),
        i("mobility_day", "Loosen up", "إرخاء الجسم", IdeaGroup.MOBILITY, Level.BEGINNER, Equipment.NONE, 15,
            "cat_cow 2x30-45 10, hip_flexor 2x30-45 10, worlds_greatest 2x30-45 10, thoracic_rot 2x30-45 10, deep_squat_hold 2x30-45 10, childs_pose 1x45-60 0"),
    )
    private val byId = all.associateBy { it.id }
    operator fun get(id: String) = byId.getValue(id)

    val programs = listOf(
        Program("p_cali1", "Calisthenics for beginners", "كاليسثنكس للمبتدئين", "Three days: basics, your first pull-up, legs", "ثلاثة أيام: الأساسيات، أول عقلة، الأرجل", Level.BEGINNER, Equipment.BAR, listOf("cali_start", "cali_pull_easy", "legs_home")),
        Program("p_cali2", "Calisthenics push, pull, legs", "كاليسثنكس دفع وسحب وأرجل", "Four days with a pull-up bar", "أربعة أيام مع عارضة", Level.INTERMEDIATE, Equipment.BAR, listOf("cali_push", "cali_pull", "cali_legs", "core_bar")),
        Program("p_legs", "Leg focus", "تركيز على الأرجل", "Two leg days, push and pull in the gym", "يومان للأرجل مع دفع وسحب في النادي", Level.INTERMEDIATE, Equipment.GYM, listOf("legs_gym", "push_gym", "legs_glutes", "pull_gym")),
        Program("p_home", "Fit at home", "لياقة في المنزل", "Four short days without equipment", "أربعة أيام قصيرة بدون معدات", Level.BEGINNER, Equipment.NONE, listOf("upper_home", "legs_home", "core_short", "cardio_run")),
    )

    /**
     * What to train today, judged by what has rested longest. Skips sessions that need equipment the user lacks
     * and says why it picked the first one.
     */
    fun suggest(workouts: List<Workout>, equipment: Equipment, level: Level, today: Long, limit: Int = 4): List<Pair<WorkoutIdea, String>> {
        val lastTrained = HashMap<Area, Long>()
        for (w in workouts) for (x in w.exercises) ExerciseLibrary[x.exerciseId]?.let { area(it.pattern) }?.let { a -> lastTrained.merge(a, w.epochDay, ::maxOf) }
        return all.filter { equipment.covers(it.equipment) && it.level <= level }.map { idea ->
            val areas = idea.exercises.mapNotNull { area(ExerciseLibrary[it.exerciseId]!!.pattern) }.groupingBy { it }.eachCount()
            val main = areas.maxBy { it.value }.key
            val rest = (today - (lastTrained[main] ?: (today - 8))).coerceIn(0, 8)
            // Recently trained muscles rest; harder sessions first among those the user can do; today's order varies.
            val score = (if (rest < 2) -20 else rest.toInt() * 2) + idea.level.ordinal * 2 + (if (idea.group == IdeaGroup.CALISTHENICS || idea.group == IdeaGroup.LEGS) 4 else 0) + (idea.id.hashCode() * 31 + today * 7919).mod(4)
            Triple(idea, score.toInt(), main to (lastTrained[main]?.let { today - it }))
        }.sortedByDescending { it.second }.distinctBy { it.third.first }.take(limit).map { (idea, _, why) ->
            val (area, days) = why
            idea to if (days == null) t("${area.en} not trained yet", "${area.ar}: لم تتدرب عليها بعد")
            else if (days < 2) t("${area.en} trained recently, so go easy", "${area.ar}: تدربت عليها مؤخرًا، خفف الجهد")
            else t("${area.en} rested for $days days", "${area.ar}: راحة منذ $days أيام")
        }
    }

    private enum class Area(val en: String, val ar: String) { LEGS("Legs", "الأرجل"), PUSH("Chest and shoulders", "الصدر والأكتاف"), PULL("Back", "الظهر"), CORE("Core", "الجذع"), CARDIO("Cardio", "الكارديو"), MOBILITY("Mobility", "المرونة") }

    private fun area(p: Pattern): Area? = when (p) {
        Pattern.SQUAT, Pattern.HINGE, Pattern.LUNGE, Pattern.CALVES -> Area.LEGS
        Pattern.H_PUSH, Pattern.V_PUSH, Pattern.SHOULDERS, Pattern.TRICEPS -> Area.PUSH
        Pattern.H_PULL, Pattern.V_PULL, Pattern.BICEPS -> Area.PULL
        Pattern.CORE -> Area.CORE
        Pattern.CARDIO -> Area.CARDIO
        Pattern.MOBILITY -> Area.MOBILITY
    }
}

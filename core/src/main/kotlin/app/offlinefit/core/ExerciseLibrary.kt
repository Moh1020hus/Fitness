package app.offlinefit.core

import app.offlinefit.core.Equipment.*
import app.offlinefit.core.Level.*
import app.offlinefit.core.Measure.*
import app.offlinefit.core.Pattern.*

object ExerciseLibrary {
    private fun e(id: String, name: String, p: Pattern, eq: Equipment, l: Level, muscles: String, how: String, m: Measure = REPS, auto: Boolean = true) =
        Exercise(id, name, p, eq, l, m, muscles, how, auto)

    val all: List<Exercise> = listOf(
        e("bw_squat", "Bodyweight squat", SQUAT, NONE, BEGINNER, "Thighs, glutes", "Feet shoulder-width. Sit back and down, knees over toes, chest up."),
        e("tempo_squat", "Slow squat with pause", SQUAT, NONE, BEGINNER, "Thighs, glutes", "Three seconds down, two seconds pause at the bottom, then stand."),
        e("goblet_squat", "Goblet squat", SQUAT, DUMBBELLS, BEGINNER, "Thighs, glutes, core", "Hold one dumbbell at your chest. Squat between your knees, back straight."),
        e("db_front_squat", "Dumbbell front squat", SQUAT, DUMBBELLS, INTERMEDIATE, "Thighs, core", "Rest a dumbbell on each shoulder, elbows forward, and squat."),
        e("leg_press", "Leg press", SQUAT, GYM, BEGINNER, "Thighs, glutes", "Lower until knees are near 90 degrees. Keep your lower back on the pad."),
        e("back_squat", "Barbell back squat", SQUAT, GYM, INTERMEDIATE, "Thighs, glutes, core", "Bar on the upper back. Brace, sit down between your hips, drive up. Use safety bars."),

        e("glute_bridge", "Glute bridge", HINGE, NONE, BEGINNER, "Glutes, hamstrings", "Lie on your back, feet flat. Push hips up and squeeze for one second."),
        e("sl_bridge", "Single-leg glute bridge", HINGE, NONE, INTERMEDIATE, "Glutes, hamstrings", "Bridge with one foot raised. Keep hips level. Count reps per side."),
        e("good_morning_bw", "Hip hinge, hands on head", HINGE, NONE, BEGINNER, "Hamstrings, lower back", "Soft knees. Push hips back with a flat back until you feel the stretch."),
        e("db_rdl", "Dumbbell Romanian deadlift", HINGE, DUMBBELLS, BEGINNER, "Hamstrings, glutes", "Slide dumbbells down your thighs as hips go back. Flat back throughout."),
        e("db_hip_thrust", "Dumbbell hip thrust", HINGE, DUMBBELLS, BEGINNER, "Glutes", "Upper back on a sofa or bench, dumbbell on hips. Drive hips up."),
        e("cable_pullthrough", "Cable pull-through", HINGE, GYM, BEGINNER, "Glutes, hamstrings", "Face away from a low cable, rope between legs. Hinge, then stand tall."),
        e("bb_rdl", "Barbell Romanian deadlift", HINGE, GYM, BEGINNER, "Hamstrings, glutes", "Bar close to your legs, hips back, flat back, stop at mid-shin."),
        e("deadlift", "Barbell deadlift", HINGE, GYM, INTERMEDIATE, "Whole back side", "Bar over mid-foot. Brace, flat back, push the floor away."),

        e("reverse_lunge", "Reverse lunge", LUNGE, NONE, BEGINNER, "Thighs, glutes", "Step back, lower the back knee close to the floor, push up. Count reps per side."),
        e("step_up", "Step-up", LUNGE, NONE, BEGINNER, "Thighs, glutes", "Step onto a stable step or chair and stand tall. Count reps per side."),
        e("db_lunge", "Dumbbell lunge", LUNGE, DUMBBELLS, BEGINNER, "Thighs, glutes", "Dumbbells at your sides. Keep your body upright. Count reps per side."),
        e("bulgarian", "Bulgarian split squat", LUNGE, DUMBBELLS, INTERMEDIATE, "Thighs, glutes", "Back foot on a bench or chair. Lower straight down. Count reps per side."),
        e("leg_curl", "Leg curl machine", LUNGE, GYM, BEGINNER, "Hamstrings", "Curl smoothly, pause, and take three seconds on the way back."),
        e("walking_lunge", "Walking lunge with dumbbells", LUNGE, GYM, INTERMEDIATE, "Thighs, glutes", "Long steps, body upright. Count reps per side."),

        e("knee_pushup", "Knee push-up", H_PUSH, NONE, BEGINNER, "Chest, triceps", "Straight line from knees to head. Lower your chest to the floor."),
        e("pushup", "Push-up", H_PUSH, NONE, BEGINNER, "Chest, triceps, core", "Hands under shoulders, body straight, elbows about 45 degrees out."),
        e("decline_pushup", "Feet-raised push-up", H_PUSH, NONE, INTERMEDIATE, "Upper chest, shoulders", "Feet on a chair. Keep your hips from sagging."),
        e("db_floor_press", "Dumbbell floor press", H_PUSH, DUMBBELLS, BEGINNER, "Chest, triceps", "Lie on the floor, lower until upper arms touch, press up."),
        e("db_bench", "Dumbbell bench press", H_PUSH, DUMBBELLS, INTERMEDIATE, "Chest, triceps", "Shoulder blades back. Lower to chest height, press together."),
        e("chest_press", "Chest press machine", H_PUSH, GYM, BEGINNER, "Chest, triceps", "Handles at mid-chest. Press without locking hard."),
        e("bench", "Barbell bench press", H_PUSH, GYM, BEGINNER, "Chest, triceps", "Feet flat, shoulder blades back. Touch mid-chest, press up. Use a spotter or safeties."),
        e("incline_db", "Incline dumbbell press", H_PUSH, GYM, BEGINNER, "Upper chest, shoulders", "Bench at about 30 degrees. Lower slowly to chest height."),

        e("pike_pushup", "Pike push-up", V_PUSH, NONE, BEGINNER, "Shoulders, triceps", "Hips high, lower the top of your head toward the floor."),
        e("elevated_pike", "Feet-raised pike push-up", V_PUSH, NONE, INTERMEDIATE, "Shoulders, triceps", "Feet on a chair, hips high, lower with control."),
        e("db_press", "Dumbbell shoulder press", V_PUSH, DUMBBELLS, BEGINNER, "Shoulders, triceps", "Start at ear height. Press up without arching your back."),
        e("arnold", "Arnold press", V_PUSH, DUMBBELLS, INTERMEDIATE, "Shoulders", "Start with palms facing you and turn them out as you press."),
        e("machine_press", "Shoulder press machine", V_PUSH, GYM, BEGINNER, "Shoulders, triceps", "Back flat on the pad. Press smoothly."),
        e("ohp", "Barbell overhead press", V_PUSH, GYM, INTERMEDIATE, "Shoulders, triceps, core", "Squeeze glutes, press the bar past your face and overhead."),

        e("prone_row", "Lying W raise", H_PULL, NONE, BEGINNER, "Upper back", "Face down. Lift arms in a W and squeeze your shoulder blades."),
        e("table_row", "Row under a sturdy table", H_PULL, NONE, INTERMEDIATE, "Back, biceps", "Lie under a heavy, stable table, hold the edge, pull your chest up."),
        e("db_row", "One-arm dumbbell row", H_PULL, DUMBBELLS, BEGINNER, "Back, biceps", "Hand on a bench or chair. Pull the elbow to your hip. Count reps per side."),
        e("chest_sup_row", "Bent-over dumbbell row", H_PULL, DUMBBELLS, BEGINNER, "Back, biceps", "Hinge forward, flat back, pull both dumbbells to your ribs."),
        e("cable_row", "Seated cable row", H_PULL, GYM, BEGINNER, "Back, biceps", "Sit tall. Pull to your stomach and squeeze."),
        e("bb_row", "Barbell row", H_PULL, GYM, INTERMEDIATE, "Back, biceps", "Hinge to about 45 degrees and pull to your lower ribs."),

        e("superman_pull", "Superman pull-down", V_PULL, NONE, BEGINNER, "Upper back, lower back", "Face down, chest lifted. Pull elbows to your sides, reach out again."),
        e("snow_angel", "Reverse snow angel", V_PULL, NONE, BEGINNER, "Upper back, shoulders", "Face down. Sweep straight arms from hips to overhead and back."),
        e("db_pullover", "Dumbbell pullover", V_PULL, DUMBBELLS, BEGINNER, "Back, chest", "Lie down, one dumbbell over your chest. Lower it behind your head with soft elbows."),
        e("pulldown", "Lat pulldown", V_PULL, GYM, BEGINNER, "Back, biceps", "Pull the bar to your upper chest, elbows down."),
        e("assist_pullup", "Assisted pull-up", V_PULL, GYM, BEGINNER, "Back, biceps", "Full hang to chin over the bar, slow on the way down."),
        e("pullup", "Pull-up", V_PULL, BAR, INTERMEDIATE, "Back, biceps", "Start from a full hang. Pull your chest to the bar."),

        e("plank", "Plank", CORE, NONE, BEGINNER, "Core", "Elbows under shoulders, body straight, squeeze glutes.", SECONDS),
        e("side_plank", "Side plank", CORE, NONE, BEGINNER, "Side core", "Hips high, straight line. Hold each side.", SECONDS),
        e("dead_bug", "Dead bug", CORE, NONE, BEGINNER, "Deep core", "Lower opposite arm and leg while your lower back stays on the floor."),
        e("bicycle", "Bicycle crunch", CORE, NONE, BEGINNER, "Abs, side core", "Slow twist, opposite elbow and knee."),
        e("leg_raise", "Lying leg raise", CORE, NONE, INTERMEDIATE, "Lower abs", "Lower straight legs slowly. Stop before your back arches."),
        e("cable_crunch", "Cable crunch", CORE, GYM, BEGINNER, "Abs", "Kneel, rope by your ears, curl your ribs to your hips."),

        e("calf_raise", "Standing calf raise", CALVES, NONE, BEGINNER, "Calves", "On a step, full stretch down, pause at the top."),
        e("db_calf", "Dumbbell calf raise", CALVES, DUMBBELLS, BEGINNER, "Calves", "Same as standing calf raise, holding dumbbells."),
        e("machine_calf", "Calf raise machine", CALVES, GYM, BEGINNER, "Calves", "Slow stretch, pause at the top."),

        e("towel_curl", "Towel curl against your foot", BICEPS, NONE, BEGINNER, "Biceps", "Loop a towel under your foot, curl up while your leg resists."),
        e("db_curl", "Dumbbell curl", BICEPS, DUMBBELLS, BEGINNER, "Biceps", "Elbows still at your sides. Lower slowly."),
        e("hammer_curl", "Hammer curl", BICEPS, DUMBBELLS, BEGINNER, "Biceps, forearms", "Palms face each other the whole way."),
        e("cable_curl", "Cable curl", BICEPS, GYM, BEGINNER, "Biceps", "Elbows pinned, constant tension."),

        e("diamond_pushup", "Close-hands push-up", TRICEPS, NONE, BEGINNER, "Triceps, chest", "Hands close together. Drop to your knees if needed."),
        e("chair_dip", "Chair dip", TRICEPS, NONE, BEGINNER, "Triceps", "Hands on a stable chair. Lower to about 90 degrees at the elbow."),
        e("db_tri_ext", "Overhead dumbbell extension", TRICEPS, DUMBBELLS, BEGINNER, "Triceps", "One dumbbell in both hands, lower behind your head."),
        e("pushdown", "Cable pushdown", TRICEPS, GYM, BEGINNER, "Triceps", "Elbows at your sides, push fully down."),

        e("arm_circles", "Slow arm circles, thumbs up", SHOULDERS, NONE, BEGINNER, "Shoulders", "Arms straight out, small slow circles both ways."),
        e("shoulder_tap", "Plank shoulder tap", SHOULDERS, NONE, BEGINNER, "Shoulders, core", "In a push-up position, tap opposite shoulders with still hips."),
        e("lateral_raise", "Dumbbell lateral raise", SHOULDERS, DUMBBELLS, BEGINNER, "Side shoulders", "Lift to shoulder height with soft elbows."),
        e("rear_fly", "Bent-over reverse fly", SHOULDERS, DUMBBELLS, BEGINNER, "Rear shoulders", "Hinge forward and open your arms wide."),
        e("face_pull", "Cable face pull", SHOULDERS, GYM, BEGINNER, "Rear shoulders, upper back", "Pull the rope to your forehead, elbows high."),

        e("brisk_walk", "Brisk walk", CARDIO, NONE, BEGINNER, "Heart and lungs", "A pace where you can talk but not sing.", MINUTES),
        e("jog_intervals", "Run and walk intervals", CARDIO, NONE, BEGINNER, "Heart and lungs", "One minute quick, two minutes easy, repeat.", MINUTES),
        e("easy_run", "Easy run", CARDIO, NONE, INTERMEDIATE, "Heart and lungs", "Comfortable pace. Slow down if you cannot talk.", MINUTES),
        e("home_circuit", "Jumping jacks and high knees", CARDIO, NONE, BEGINNER, "Whole body", "40 seconds on, 20 seconds rest, switch each round.", MINUTES),
        e("bike", "Exercise bike", CARDIO, GYM, BEGINNER, "Heart and lungs, thighs", "Steady effort you could hold a short talk at.", MINUTES),
        e("rower", "Rowing machine", CARDIO, GYM, BEGINNER, "Whole body", "Push with your legs first, then lean, then pull.", MINUTES),

        e("cat_cow", "Cat-cow", MOBILITY, NONE, BEGINNER, "Spine", "On hands and knees, slowly round and arch your back.", SECONDS),
        e("hip_flexor", "Kneeling hip flexor stretch", MOBILITY, NONE, BEGINNER, "Front of hips", "One knee down, tuck your hips under, lean forward. Do each side.", SECONDS),
        e("hamstring_stretch", "Hamstring stretch", MOBILITY, NONE, BEGINNER, "Back of thighs", "Heel forward, hips back, flat back. Do each side.", SECONDS),
        e("worlds_greatest", "Lunge with rotation", MOBILITY, NONE, BEGINNER, "Hips, upper back", "Long lunge, elbow to the floor, then open your arm up. Do each side.", SECONDS),
        e("childs_pose", "Child's pose", MOBILITY, NONE, BEGINNER, "Back, shoulders", "Sit back on your heels, arms long, breathe slowly.", SECONDS),
        e("ninety_ninety", "90/90 hip switch", MOBILITY, NONE, BEGINNER, "Hips", "Sit with both knees bent at 90 degrees. Rotate side to side.", SECONDS),
        e("chest_doorway", "Doorway chest stretch", MOBILITY, NONE, BEGINNER, "Chest, shoulders", "Forearm on the door frame, turn away gently. Do each side.", SECONDS),
        e("ankle_rock", "Ankle rock", MOBILITY, NONE, BEGINNER, "Ankles, calves", "Half kneeling, push your knee past your toes, heel down. Do each side.", SECONDS),
        e("thoracic_rot", "Open book rotation", MOBILITY, NONE, BEGINNER, "Upper back", "Lie on your side, knees bent, open the top arm behind you. Do each side.", SECONDS),
        e("deep_squat_hold", "Deep squat hold", MOBILITY, NONE, BEGINNER, "Hips, ankles", "Sink into a deep squat, hold a door frame if needed.", SECONDS),
        e("figure_four", "Figure-four stretch", MOBILITY, NONE, BEGINNER, "Glutes", "On your back, ankle over the other knee, pull the leg in. Do each side.", SECONDS),
        e("cobra", "Cobra stretch", MOBILITY, NONE, BEGINNER, "Abs, spine", "Face down, press your chest up, hips stay low.", SECONDS),

        // Calisthenics
        e("neg_pullup", "Slow negative pull-up", V_PULL, BAR, BEGINNER, "Back, biceps", "Step or jump up to the top, then lower yourself for five seconds."),
        e("chinup", "Chin-up", V_PULL, BAR, INTERMEDIATE, "Back, biceps", "Palms face you. Pull until your chin clears the bar."),
        e("dead_hang", "Dead hang", V_PULL, BAR, BEGINNER, "Forearms, shoulders", "Hang with straight arms, shoulders pulled slightly down.", SECONDS, auto = false),
        e("explosive_pullup", "Explosive pull-up", V_PULL, BAR, ADVANCED, "Back, biceps", "Pull as fast and as high as you can, chest to the bar.", auto = false),
        e("muscle_up", "Muscle-up", V_PULL, BAR, ADVANCED, "Back, chest, triceps", "Explosive high pull, lean over the bar, then press out.", auto = false),
        e("inverted_row", "Inverted row", H_PULL, BAR, BEGINNER, "Back, biceps", "Body straight under a low bar. Pull your chest to it."),
        e("bar_dip", "Parallel bar dip", H_PUSH, BAR, INTERMEDIATE, "Chest, triceps", "Lower until your elbows reach 90 degrees, lean slightly forward, press up."),
        e("archer_pushup", "Archer push-up", H_PUSH, NONE, ADVANCED, "Chest, triceps", "Hands wide. Shift over one arm while the other stays straight. Count reps per side.", auto = false),
        e("pseudo_planche", "Pseudo planche push-up", H_PUSH, NONE, ADVANCED, "Chest, shoulders, core", "Hands by your waist, lean forward and keep the lean.", auto = false),
        e("wall_handstand", "Handstand against the wall", V_PUSH, NONE, INTERMEDIATE, "Shoulders, core", "Belly to the wall, arms locked, push the floor away.", SECONDS, auto = false),
        e("hspu", "Handstand push-up on the wall", V_PUSH, NONE, ADVANCED, "Shoulders, triceps", "Lower your head to a cushion with control, then press up.", auto = false),
        e("hollow_hold", "Hollow body hold", CORE, NONE, BEGINNER, "Core", "Lower back on the floor, shoulders and legs raised, arms long.", SECONDS),
        e("l_sit", "L-sit", CORE, NONE, INTERMEDIATE, "Core, triceps", "Hands on the floor or two blocks, push up and hold your legs straight ahead.", SECONDS, auto = false),
        e("knee_raise", "Hanging knee raise", CORE, BAR, BEGINNER, "Lower abs", "Hang still and lift your knees to your chest without swinging."),
        e("hanging_leg_raise", "Hanging leg raise", CORE, BAR, INTERMEDIATE, "Lower abs", "Straight legs to hip height or higher, slow on the way down."),
        e("mountain_climber", "Mountain climbers", CORE, NONE, BEGINNER, "Core, heart and lungs", "Push-up position, drive your knees forward in turn, hips low.", SECONDS, auto = false),
        e("burpee", "Burpee", CARDIO, NONE, INTERMEDIATE, "Whole body", "Hands down, jump back, chest to the floor, jump up.", auto = false),

        // Legs
        e("wall_sit", "Wall sit", SQUAT, NONE, BEGINNER, "Thighs", "Back on the wall, knees at 90 degrees, hold.", SECONDS, auto = false),
        e("jump_squat", "Jump squat", SQUAT, NONE, INTERMEDIATE, "Thighs, glutes", "Squat, jump, land softly and go straight into the next one.", auto = false),
        e("assisted_pistol", "Assisted pistol squat", LUNGE, NONE, INTERMEDIATE, "Thighs, glutes", "Hold a door frame, one leg forward, sit down on the other. Count reps per side.", auto = false),
        e("pistol", "Pistol squat", LUNGE, NONE, ADVANCED, "Thighs, glutes, core", "One leg straight ahead, squat all the way down on the other. Count reps per side.", auto = false),
        e("cossack", "Cossack squat", LUNGE, NONE, INTERMEDIATE, "Thighs, inner thighs", "Wide stance. Sit over one leg, keep the other straight. Count reps per side."),
        e("nordic", "Nordic curl", HINGE, NONE, ADVANCED, "Hamstrings", "Knees on a cushion, feet held down. Lower forward as slowly as you can.", auto = false),
        e("leg_extension", "Leg extension machine", SQUAT, GYM, BEGINNER, "Thighs", "Straighten your knees, pause at the top, lower slowly."),
        e("hip_thrust", "Barbell hip thrust", HINGE, GYM, INTERMEDIATE, "Glutes", "Upper back on a bench, padded bar on your hips. Drive up and squeeze."),
        e("sl_calf", "Single-leg calf raise", CALVES, NONE, INTERMEDIATE, "Calves", "One foot on a step, full stretch, pause at the top. Count reps per side."),
    )
    private val byId = all.associateBy { it.id }
    operator fun get(id: String): Exercise? = byId[id]
}

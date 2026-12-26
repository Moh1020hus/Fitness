# Offline Fit

An Android app for food, weight and training that works entirely on the phone. It has no internet permission.

- **Scan a food label**: reads calories, protein, carbs and fat from the nutrition table (English labels, US and UK/EU layouts).
- **Photo of a dish**: names the dish, then you pick the portion size and get an estimate.
- **Search**: about 12,900 foods from USDA data.
- **Weight plan**: lose, maintain or gain, from height, weight, age, sex and activity, with safety limits. Weigh-ins correct the target over time.
- **Training plans**: six goals, three equipment levels, 2 to 6 days a week, with advice on when to add weight or reps.
- **Progress**: weight trend, calories per day, workouts, best lifts. Backup to a file.

## Build

Needs JDK 17 or newer and the Android SDK (platform 36). Set `sdk.dir` in `local.properties` or `ANDROID_HOME`.

```
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug
./gradlew :core:test :app:testDebugUnitTest   # tests, no phone needed
./gradlew :app:connectedDebugAndroidTest      # label and photo tests on a phone or emulator
```

A release build is signed when `fitKeystore` and `fitKeystorePassword` are set in `~/.gradle/gradle.properties`. Keep that key: Android only installs an update signed with the same one. It is not in this repository.

## Code

- `core/`: plain Kotlin with no Android code. Label parsing, calorie plan, training plans, saved data.
- `app/`: the screens, camera flow, text recognition and photo model.
- `tools/`: builds `foods.tsv` and `dishes.tsv` from the public downloads. `dish_map.txt` links the dishes the photo model knows to USDA foods.

## Limits

- The photo model only names dishes. It cannot see weight, oil or sugar, so its calories are a rough estimate. On 600 test photos of 10 dishes, the right food was the first guess about 6 times in 10 and among the six choices about 8 times in 10. It does not know plain foods such as grilled salmon.
- The numbers are estimates and not medical advice.

## Data and models

- USDA FoodData Central, survey foods (October 2024) and SR Legacy (public domain).
- Google AIY Vision Classifier `food_V1`.
- Google ML Kit text recognition, bundled.

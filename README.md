# Offline Fit

An Android app for food, weight and training that works entirely on the phone. It has no internet permission. English and Arabic.

- **Scan a food label**: the camera reads the nutrition table by itself. German and English first, also French, Italian, Spanish, Dutch, Polish and Turkish. Arabic labels are read from a photo.
- **Photo of food**: recognises about 320 everyday foods and dishes. You confirm the food and pick the portion.
- **Food history**: everything scanned, photographed or logged can be added again with one tap.
- **Meal suggestions**: meals for the rest of the day that fit the calories and protein left in the plan and prefer foods from the history.
- **Weight plan**: lose, maintain or gain, from height, weight, age, sex and activity, with safety limits. Weigh-ins correct the target over time.
- **Training**: build your own plan, let the app build one for a goal, or use ready workouts such as calisthenics and leg day. Suggestions follow what has rested longest.
- **Progress**: weight trend, calories per day, workouts, records. Backup to a file.

## Build

Needs JDK 17 or newer and the Android SDK (platform 36). Set `sdk.dir` in `local.properties` or `ANDROID_HOME`.

```
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug
./gradlew :core:test :app:testDebugUnitTest   # tests, no phone needed; screenshots go to app/build/screens
./gradlew :app:connectedDebugAndroidTest      # label and photo tests on a phone or emulator
```

A release build is signed when `fitKeystore` and `fitKeystorePassword` are set in `~/.gradle/gradle.properties`. Keep that key: Android only installs an update signed with the same one. It is not in this repository.

## Code

- `core/`: plain Kotlin with no Android code. Label parsing, calorie plan, meal planner, training plans, saved data. Texts are written as English and Arabic pairs, `t("Save", "حفظ")`.
- `app/`: the screens, camera, text readers and photo model.
- `tools/`: `build_food_data.py` makes the food lists from the public USDA downloads and `catalogue.txt`. `build_food_model.py` turns the catalogue names into vectors for the photo model. To teach the app a new food, add a line to `catalogue.txt` and run both.

## Limits

- The photo model sees which food it is, not how much. Portions, oil and sugar are guesses, so its calories are rough.
- On 382 test photos the first guess was right for 96% of plain foods and 85% of dishes, and the right food was among the first five for 98 to 99%.
- Arabic labels: names read well. Arabic digits (٠ to ٩) are less reliable than 0 to 9, so check the numbers.
- The numbers are estimates and not medical advice.

## Data and models

- USDA FoodData Central, survey foods (October 2024) and SR Legacy (public domain).
- Photo model: SigLIP 2 base patch16-224 by Google (Apache-2.0), 4-bit ONNX export from onnx-community.
- Arabic text: PaddleOCR PP-OCRv5 mobile detection and Arabic recognition (Apache-2.0).
- Latin text: Google ML Kit text recognition, bundled. ONNX Runtime (MIT).
- Fonts: Inter and IBM Plex Sans Arabic (SIL Open Font License 1.1).

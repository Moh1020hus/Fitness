# Offline Fit

An Android app for food, weight and training that works entirely on the phone. It has no internet permission. English and Arabic.

- **Scan a food label**: the camera reads the nutrition table by itself. German and English first, also French, Italian, Spanish, Dutch, Polish and Turkish. Arabic labels are read from a photo.
- **Scan a barcode**: about 284,000 packaged products, most of them sold in Germany, are stored in the app. A package that is not on the list is learned from its nutrition table.
- **Photo of food**: recognises about 320 everyday foods and dishes. You confirm the food and pick the portion.
- **Food history**: everything scanned, photographed or logged can be added again with one tap.
- **Saved meals and recipes**: several foods put together once, logged with one tap, also as one of several servings.
- **Meal suggestions**: meals for the rest of the day that fit the calories and protein left in the plan and prefer foods from the history.
- **Weight plan**: lose, maintain or gain, from height, weight, age, sex and activity, with safety limits. Weigh-ins correct the target over time.
- **Program and weekly check-in**: choose diet, lowest calories, protein and days with more food. The app works out what you really burn from the food log and weigh-ins, and proposes new targets every Monday.
- **Home page**: swipe through rings, the week, energy balance and today. Every page and card can be moved or hidden.
- **Food log by the hour** with a week strip, or sorted by meals. **Nutrition page** with fiber, net carbs, sugar, saturated fat and salt.
- **Body**: weight, body fat (typed in or estimated from a tape measure), 13 measurements in cm, progress photos, and calendars for weigh-ins and logged days.
- **Training**: build your own plan, let the app build one for a goal, or use ready workouts such as calisthenics and leg day. Suggestions follow what has rested longest.
- **Exercise pictures**: all 112 exercises have a moving figure, its key positions, and the working muscles in colour.
- **Rest timer**: starts after each set, keeps running in the notification bar and rings when the screen is off.
- **Steps and activity**: from the phone's step sensor or a watch through Health Connect. The daily calories can follow them.
- **Reminders and widget**: meals, water, training and weigh-ins. The home screen widget shows calories and protein left.
- **Progress**: weight trend, calories per day, workouts, records. Two progress photos side by side or under a slider, with the weight on each date.
- **Usual portions**: every food starts with the amount you usually have of it at that meal.
- **Week of meals**: seven days that fit the plan and share ingredients, and a shopping list in raw and dry weights (`shopping.txt`).
- **Training coach**: says when to add weight or reps, notices exercises that are stuck, and plans an easier week after about six hard ones.
- **Ramadan**: suhoor and iftar instead of breakfast and dinner, with dawn and sunset worked out on the phone. Meals, water and training reminders follow them.
- **Backup**: once a day into a folder you choose, with progress photos, and copies to send elsewhere. A password encrypts them.
- **App lock**: fingerprint, face or screen lock for the whole app or only for photos and body data.

## Build

Needs JDK 17 or newer and the Android SDK (platform 36). Set `sdk.dir` in `local.properties` or `ANDROID_HOME`.

```
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug
./gradlew :core:test :app:testDebugUnitTest   # tests, no phone needed; screenshots go to app/build/screens
./gradlew :app:connectedDebugAndroidTest      # label, barcode and photo tests on a phone or emulator
```

A release build is signed when `fitKeystore` and `fitKeystorePassword` are set in `~/.gradle/gradle.properties`. Keep that key: Android only installs an update signed with the same one. It is not in this repository.

## Code

- `core/`: plain Kotlin with no Android code. Label parsing, calorie plan, meal planner, training plans, saved data. Texts are written as English and Arabic pairs, `t("Save", "حفظ")`.
- `app/src/main/assets/moves.txt`: the poses of every exercise. `core/.../Figure.kt` explains the format and `FigureView.kt` draws them.
- `app/`: the screens, camera, text readers and photo model.
- `tools/`: `build_food_data.py` makes the food lists from the public USDA downloads and `catalogue.txt`. `build_food_model.py` turns the catalogue names into vectors for the photo model. `build_products.py` makes the product list from the Open Food Facts download. To teach the app a new food, add a line to `catalogue.txt` and run both.

## Limits

- The photo model sees which food it is, not how much. Portions, oil and sugar are guesses, so its calories are rough.
- On 382 test photos the first guess was right for 96% of plain foods and 85% of dishes, and the right food was among the first five for 98 to 99%.
- Product data comes from volunteers. The app marks values that do not add up, but compare with the package when it matters.
- The estimate of what you burn needs 3 full days of food and 3 weigh-ins to start and about a month to become reliable. `Expenditure` in `core/.../Program.kt` explains it.
- The daily backup goes to a folder on the phone. If the phone is lost, only a copy that was sent somewhere else helps.
- The app lock keeps other people who hold the unlocked phone out of the app. It does not encrypt the data on the phone, and a forgotten backup password cannot be recovered.
- Dawn and sunset are calculated and can differ from a printed timetable by some minutes, so they can be corrected. The first day of Ramadan comes from the Umm al-Qura calendar.
- Calories burned by steps and workouts are estimates.
- Some phones stop alarms to save power. On Xiaomi, switch on Autostart and set Battery saver to No restrictions for the app.
- Arabic labels: names read well. Arabic digits (٠ to ٩) are less reliable than 0 to 9, so check the numbers.
- The numbers are estimates and not medical advice.

## Data and models

- Packaged products: Open Food Facts, https://openfoodfacts.org, under the Open Database License (ODbL) 1.0. `products.bin` is an extract of it and is under the same license.
- Exercise figures: drawn for this app.
- USDA FoodData Central, survey foods (October 2024) and SR Legacy (public domain).
- Photo model: SigLIP 2 base patch16-224 by Google (Apache-2.0), 4-bit ONNX export from onnx-community.
- Arabic text: PaddleOCR PP-OCRv5 mobile detection and Arabic recognition (Apache-2.0).
- Latin text: Google ML Kit text recognition and barcode scanning, bundled. ONNX Runtime (MIT).
- Fonts: Google Sans, Roboto and IBM Plex Sans Arabic (SIL Open Font License 1.1).

# ChromaSort

A native Android color-sorting puzzle game in which players pour matching colors between tubes until every tube contains a single color.

## Features

- 120 solvable levels across four difficulty tiers, with one to three stars per level.
- Daily challenges and streak tracking.
- Undo, restart, hints, and an optional extra tube.
- Animated pouring effects, procedural sounds, and configurable haptics.
- Offline gameplay with English and Arabic interfaces.

## Tech stack

- Kotlin
- Android SDK (API 24–36)
- AndroidX and Material Components
- Google Mobile Ads and User Messaging Platform
- JUnit

## Screenshots

![ChromaSort — Gameplay](docs/screenshots/screenshot-1-gameplay.png)

![ChromaSort — Levels](docs/screenshots/screenshot-2-levels.png)

![ChromaSort — Daily](docs/screenshots/screenshot-3-daily.png)

![ChromaSort — Arabic](docs/screenshots/screenshot-4-arabic.png)

## How to run

```bash
git clone https://github.com/Alaaodaoud/chromasort.git
cd chromasort
```

Open the project in Android Studio, install Android SDK 36, and use JDK 17. Build and run the debug version on an Android device or emulator:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

On Windows, use `gradlew.bat` instead. The debug APK is generated in `app/build/outputs/apk/debug/`.

Debug builds and this public copy use Google test ad units. To configure your own ad units, create an untracked `admob.properties` file with `releaseAdmobAppId`, `releaseBannerId`, `releaseInterstitialId`, `releaseRewardedId`.

For a signed release build, create an untracked `keystore.properties` file in the project root containing `storeFile`, `storePassword`, `keyAlias`, `keyPassword`. Then run:

```bash
./gradlew assembleRelease
```

Without signing configuration, the release build is unsigned.

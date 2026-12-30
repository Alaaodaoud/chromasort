import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ---------------------------------------------------------------------------
// AdMob IDs - single place to change them.
//   debug build   -> Google's official TEST ids (safe for testing, never policy-violating)
//   release build -> defaults to Google's official TEST ids UNTIL Alaa creates the AdMob
//                    app entry for com.alaacodes.chromasort under publisher pub-8128326445290666.
//
// To go live without editing this file, either:
//   a) create admob.properties in the project root (git-ignored) with:
//        releaseAdmobAppId=ca-app-pub-8128326445290666~XXXXXXXXXX
//        releaseBannerId=ca-app-pub-8128326445290666/XXXXXXXXXX
//        releaseInterstitialId=ca-app-pub-8128326445290666/XXXXXXXXXX
//        releaseRewardedId=ca-app-pub-8128326445290666/XXXXXXXXXX
//   b) or pass -PreleaseAdmobAppId=... -PreleaseBannerId=... -PreleaseInterstitialId=... -PreleaseRewardedId=...
//   (debug ids can be overridden the same way with debugAdmobAppId, debugBannerId,
//    debugInterstitialId, debugRewardedId)
// Do NOT reuse PulseGrid's live ad unit ids: every AdMob app needs its own ad units.
// ---------------------------------------------------------------------------
val admobProps = Properties().apply {
    val file = rootProject.file("admob.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun admob(key: String, default: String): String =
    (project.findProperty(key) as String?) ?: admobProps.getProperty(key) ?: default

// Google official test IDs
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testBannerId = "ca-app-pub-3940256099942544/6300978111"
val testInterstitialId = "ca-app-pub-3940256099942544/1033173712"
val testRewardedId = "ca-app-pub-3940256099942544/5224354917"

// Release defaults: test IDs until the ChromaSort AdMob entry exists (see above).
val releaseDefaultAdmobAppId = testAdmobAppId
val releaseDefaultBannerId = testBannerId
val releaseDefaultInterstitialId = testInterstitialId
val releaseDefaultRewardedId = testRewardedId

val releaseIds = mapOf(
    "admobAppId" to admob("releaseAdmobAppId", releaseDefaultAdmobAppId),
    "bannerId" to admob("releaseBannerId", releaseDefaultBannerId),
    "interstitialId" to admob("releaseInterstitialId", releaseDefaultInterstitialId),
    "rewardedId" to admob("releaseRewardedId", releaseDefaultRewardedId),
)
val debugIds = mapOf(
    "admobAppId" to admob("debugAdmobAppId", testAdmobAppId),
    "bannerId" to admob("debugBannerId", testBannerId),
    "interstitialId" to admob("debugInterstitialId", testInterstitialId),
    "rewardedId" to admob("debugRewardedId", testRewardedId),
)

// Release signing from the durable keystore properties outside the project.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.alaacodes.chromasort"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.alaacodes.chromasort"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            manifestPlaceholders["admobAppId"] = releaseIds.getValue("admobAppId")
            buildConfigField("String", "ADMOB_APP_ID", "\"" + releaseIds.getValue("admobAppId") + "\"")
            buildConfigField("String", "ADMOB_BANNER_ID", "\"" + releaseIds.getValue("bannerId") + "\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"" + releaseIds.getValue("interstitialId") + "\"")
            buildConfigField("String", "ADMOB_REWARDED_ID", "\"" + releaseIds.getValue("rewardedId") + "\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            manifestPlaceholders["admobAppId"] = debugIds.getValue("admobAppId")
            buildConfigField("String", "ADMOB_APP_ID", "\"" + debugIds.getValue("admobAppId") + "\"")
            buildConfigField("String", "ADMOB_BANNER_ID", "\"" + debugIds.getValue("bannerId") + "\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"" + debugIds.getValue("interstitialId") + "\"")
            buildConfigField("String", "ADMOB_REWARDED_ID", "\"" + debugIds.getValue("rewardedId") + "\"")
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.google.android.gms:play-services-ads:23.6.0")
    implementation("com.google.android.ump:user-messaging-platform:3.1.0")
    testImplementation("junit:junit:4.13.2")
}

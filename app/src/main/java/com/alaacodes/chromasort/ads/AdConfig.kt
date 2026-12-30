package com.alaacodes.chromasort.ads

import com.alaacodes.chromasort.BuildConfig

/**
 * Single source of truth for AdMob IDs.
 *
 * Values come from BuildConfig, filled by app/build.gradle.kts:
 *   - debug builds: Google's official TEST ids.
 *   - release builds: Google's official TEST ids by default, UNTIL the AdMob app entry for
 *     com.alaacodes.chromasort is created under publisher pub-8128326445290666.
 *     Then put the live ids in admob.properties (releaseAdmobAppId, releaseBannerId,
 *     releaseInterstitialId, releaseRewardedId) or pass them with -P, and rebuild.
 *
 * Never reuse another app's (e.g. PulseGrid's) live ad units for ChromaSort.
 */
object AdConfig {
    const val TEST_PUBLISHER = "ca-app-pub-3940256099942544"
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"

    /** Publisher account that will own the live ChromaSort ad units. */
    const val LIVE_PUBLISHER = "ca-app-pub-8128326445290666"

    /** AdMob App ID (also injected into AndroidManifest via manifestPlaceholders). */
    val APP_ID: String = BuildConfig.ADMOB_APP_ID

    /** Anchored adaptive banner at the bottom of the screen. */
    val BANNER_ID: String = BuildConfig.ADMOB_BANNER_ID

    /** Interstitial after every 3rd completed level (only after the level-complete modal). */
    val INTERSTITIAL_ID: String = BuildConfig.ADMOB_INTERSTITIAL_ID

    /** Rewarded: watch to get a Hint or +1 Extra Tube. */
    val REWARDED_ID: String = BuildConfig.ADMOB_REWARDED_ID

    const val INTERSTITIAL_EVERY_N_SESSIONS = 3

    /** True when running with Google test ids. */
    val USING_TEST_ADS: Boolean = isTestId(APP_ID)

    fun isTestId(id: String?): Boolean = id?.startsWith(TEST_PUBLISHER) == true

    private val APP_ID_REGEX = Regex("^ca-app-pub-\\d{16}~\\d{10}$")
    private val UNIT_ID_REGEX = Regex("^ca-app-pub-\\d{16}/\\d{10}$")

    fun isValidAppId(id: String?): Boolean = id != null && APP_ID_REGEX.matches(id.trim())
    fun isValidAdUnitId(id: String?): Boolean = id != null && UNIT_ID_REGEX.matches(id.trim())

    /** Publisher part of an id ("ca-app-pub-XXXX"), or null if malformed. */
    fun publisherOf(id: String?): String? {
        if (id == null) return null
        val t = id.trim()
        if (!isValidAppId(t) && !isValidAdUnitId(t)) return null
        return t.substringBefore('~').substringBefore('/')
    }

    /**
     * Interstitial policy: show after every [INTERSTITIAL_EVERY_N_SESSIONS] completed levels,
     * and never mid-move.
     */
    fun shouldShowInterstitial(completedLevels: Int, midMove: Boolean): Boolean =
        !midMove && completedLevels > 0 &&
            completedLevels % INTERSTITIAL_EVERY_N_SESSIONS == 0
}

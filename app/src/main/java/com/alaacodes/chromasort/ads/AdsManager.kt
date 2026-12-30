package com.alaacodes.chromasort.ads

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import android.view.View
import android.view.ViewGroup
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns all AdMob objects: UMP consent, SDK init, adaptive banner, interstitial and rewarded.
 * Every SDK call is wrapped so missing network / Play Services never crashes the app.
 */
class AdsManager(private val activity: Activity) {

    companion object {
        private const val TAG = "ChromaSortAds"
    }

    private val consentInformation: ConsentInformation =
        UserMessagingPlatform.getConsentInformation(activity)
    private val sdkInitialized = AtomicBoolean(false)
    private val gathering = AtomicBoolean(false)

    private var bannerView: AdView? = null
    private var bannerContainer: ViewGroup? = null
    private var interstitial: InterstitialAd? = null
    private var interstitialLoading = false
    private var rewarded: RewardedAd? = null
    private var rewardedLoading = false
    private var destroyed = false
    private var pendingInterstitialCheck: (() -> Boolean)? = null

    val isRewardedReady: Boolean get() = rewarded != null

    val isPrivacyOptionsRequired: Boolean
        get() = try {
            consentInformation.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        } catch (t: Throwable) {
            false
        }

    fun showPrivacyOptions(onDone: () -> Unit = {}) {
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { onDone() }
        } catch (t: Throwable) {
            Log.w(TAG, "privacy options failed", t); onDone()
        }
    }

    /** Runs the UMP consent flow, then initializes the SDK if ads may be requested. */
    fun start() {
        if (destroyed || !gathering.compareAndSet(false, true)) return
        try {
            val params = ConsentRequestParameters.Builder().build()
            consentInformation.requestConsentInfoUpdate(activity, params, {
                try {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                        if (formError != null) Log.i(TAG, "consent form: " + formError.message)
                        gathering.set(false)
                        initializeIfAllowed()
                    }
                } catch (t: Throwable) {
                    gathering.set(false); initializeIfAllowed()
                }
            }, { error ->
                Log.i(TAG, "consent update failed: " + error.message)
                gathering.set(false)
                initializeIfAllowed()
            })
        } catch (t: Throwable) {
            gathering.set(false)
            Log.w(TAG, "consent flow error", t)
        }
    }

    private fun initializeIfAllowed() {
        val allowed = try { consentInformation.canRequestAds() } catch (t: Throwable) { false }
        if (!allowed || destroyed) return
        if (sdkInitialized.get()) { preloadAll(); return }
        try {
            Thread {
                try {
                    MobileAds.initialize(activity.applicationContext) {
                        sdkInitialized.set(true)
                        activity.runOnUiThread { if (!destroyed) preloadAll() }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "MobileAds init failed", t)
                }
            }.start()
        } catch (t: Throwable) {
            Log.w(TAG, "init thread failed", t)
        }
    }

    private fun preloadAll() {
        loadInterstitial()
        loadRewarded()
        bannerContainer?.let { loadBanner(it) }
    }

    private fun isOnline(): Boolean = try {
        val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (t: Throwable) {
        true
    }

    // ---------------------------------------------------------------- banner

    fun attachBanner(container: ViewGroup) {
        bannerContainer = container
        if (sdkInitialized.get()) loadBanner(container)
    }

    private fun loadBanner(container: ViewGroup) {
        if (bannerView != null || destroyed) return
        try {
            val adView = AdView(activity)
            adView.adUnitId = AdConfig.BANNER_ID
            val widthPx = if (container.width > 0) container.width else activity.resources.displayMetrics.widthPixels
            val widthDp = (widthPx / activity.resources.displayMetrics.density).toInt().coerceAtLeast(320)
            adView.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp))
            container.removeAllViews()
            container.addView(adView)
            bannerView = adView
            adView.loadAd(AdRequest.Builder().build())
        } catch (t: Throwable) {
            Log.w(TAG, "banner failed", t)
        }
    }

    // ---------------------------------------------------------- interstitial

    private fun loadInterstitial() {
        if (interstitial != null || interstitialLoading || destroyed || !isOnline()) return
        interstitialLoading = true
        try {
            InterstitialAd.load(activity, AdConfig.INTERSTITIAL_ID, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialLoading = false
                        interstitial = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialLoading = false
                        interstitial = null
                    }
                })
        } catch (t: Throwable) {
            interstitialLoading = false
        }
    }

    /**
     * Shows a preloaded interstitial if the policy allows it and no move is in progress.
     * [midMove] is re-evaluated right before showing, so an ad never covers an active move.
     * Returns true if an ad was shown.
     */
    fun maybeShowInterstitial(completedLevels: Int, midMove: () -> Boolean): Boolean {
        if (!AdConfig.shouldShowInterstitial(completedLevels, midMove())) {
            if (sdkInitialized.get()) loadInterstitial()
            return false
        }
        val ad = interstitial
        if (ad == null || destroyed) {
            if (sdkInitialized.get()) loadInterstitial()
            return false
        }
        interstitial = null
        return try {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() { loadInterstitial() }
                override fun onAdFailedToShowFullScreenContent(adError: AdError) { loadInterstitial() }
            }
            ad.show(activity)
            true
        } catch (t: Throwable) {
            false
        }
    }

    // -------------------------------------------------------------- rewarded

    fun loadRewarded() {
        if (rewarded != null || rewardedLoading || destroyed || !sdkInitialized.get() || !isOnline()) return
        rewardedLoading = true
        try {
            RewardedAd.load(activity, AdConfig.REWARDED_ID, AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedLoading = false
                        rewarded = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedLoading = false
                        rewarded = null
                    }
                })
        } catch (t: Throwable) {
            rewardedLoading = false
        }
    }

    /**
     * Shows the rewarded ad. [onReward] only if the user earned the reward;
     * [onUnavailable] if no ad could be shown (offline, not loaded, countdown active...).
     */
    fun showRewarded(onReward: () -> Unit, onUnavailable: () -> Unit) {
        val ad = rewarded
        if (ad == null || destroyed) {
            loadRewarded()
            onUnavailable()
            return
        }
        rewarded = null
        var earned = false
        try {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    loadRewarded()
                    if (earned) onReward()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    loadRewarded()
                    onUnavailable()
                }
            }
            ad.show(activity) { earned = true }
        } catch (t: Throwable) {
            onUnavailable()
        }
    }

    // ------------------------------------------------------------- lifecycle

    fun onResume() { try { bannerView?.resume() } catch (_: Throwable) {} }
    fun onPause() { try { bannerView?.pause() } catch (_: Throwable) {} }
    fun onDestroy() {
        destroyed = true
        try { bannerView?.destroy() } catch (_: Throwable) {}
        bannerView = null
    }
}

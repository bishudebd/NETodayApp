package com.example.ads

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Optional Google AdMob integration contract.
 *
 * Production AdMob unit IDs should be supplied via build configuration or remote config
 * before publishing. Test unit IDs are intentionally excluded from production code.
 * Ads remain inactive (rendering zero intrusive UI) until valid production IDs are provided.
 */
data class AdMobConfig(
    val bannerUnitId: String = "",
    val nativeFeedUnitId: String = "",
    val interstitialUnitId: String = "",
    val interstitialMinIntervalMillis: Long = 180_000L, // Max 1 interstitial per 3 minutes
    val interstitialArticleClickInterval: Int = 5       // Show at most every 5 article opens
) {
    val isBannerConfigured: Boolean get() = bannerUnitId.startsWith("ca-app-pub-")
    val isNativeConfigured: Boolean get() = nativeFeedUnitId.startsWith("ca-app-pub-")
    val isInterstitialConfigured: Boolean get() = interstitialUnitId.startsWith("ca-app-pub-")
}

enum class AdPlacement {
    HOME_BANNER,
    FEED_NATIVE,
    ARTICLE_BOTTOM_BANNER,
    INTERSTITIAL_ARTICLE_OPEN
}

class AdSlotManager(
    val config: AdMobConfig = AdMobConfig()
) {
    private val articleOpenCounter = AtomicInteger(0)
    private val lastInterstitialShownAt = AtomicLong(0L)

    fun isPlacementEnabled(placement: AdPlacement): Boolean {
        return when (placement) {
            AdPlacement.HOME_BANNER, AdPlacement.ARTICLE_BOTTOM_BANNER -> config.isBannerConfigured
            AdPlacement.FEED_NATIVE -> config.isNativeConfigured
            AdPlacement.INTERSTITIAL_ARTICLE_OPEN -> config.isInterstitialConfigured
        }
    }

    /**
     * Enforces frequency capping so interstitial ads never disrupt rapid article browsing.
     */
    fun shouldShowInterstitialOnArticleOpen(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!config.isInterstitialConfigured) return false
        val opens = articleOpenCounter.incrementAndGet()
        if (opens % config.interstitialArticleClickInterval != 0) return false

        val elapsed = nowMillis - lastInterstitialShownAt.get()
        if (elapsed < config.interstitialMinIntervalMillis) return false

        lastInterstitialShownAt.set(nowMillis)
        return true
    }
}

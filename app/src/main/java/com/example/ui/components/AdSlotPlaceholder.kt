package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.ads.AdPlacement
import com.example.ads.AdSlotManager

/**
 * Non-intrusive Google AdMob integration anchor.
 * Renders nothing unless a valid production AdMob unit ID is configured in AdSlotManager.
 */
@Composable
fun OptionalAdSlot(
    placement: AdPlacement,
    adSlotManager: AdSlotManager,
    modifier: Modifier = Modifier
) {
    if (!adSlotManager.isPlacementEnabled(placement)) {
        return
    }
    // Ready to attach Google Mobile Ads AndroidView (AdView / NativeAdView) once
    // production AdMob App ID & Ad Unit IDs are configured in AndroidManifest & AdMobConfig.
}

package com.hyder.tudu.tactile.compose

import androidx.compose.ui.unit.dp
import com.hyder.tudu.tactile.compose.motion.resolveBodyMorphTransform
import com.hyder.tudu.tactile.compose.motion.resolveBottomAnchoredMorphMetrics
import com.hyder.tudu.tactile.compose.motion.resolveDockFooterLayout
import com.hyder.tudu.tactile.compose.motion.resolveFabCircleChromeAlpha
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BottomAnchoredMorphTest {

    @Test
    fun footerBottomStaysMathematicallyLockedAcrossAllMorphProgresses() {
        val footerH = 168
        for (openH in listOf(footerH, 620, 1480)) {
            var prevContainerH = -1
            for (step in -10..115) {
                val rawP = step / 100f
                val m = resolveBottomAnchoredMorphMetrics(
                    rawProgress = rawP,
                    footerHeightPx = footerH,
                    openHeightPx = openH,
                    closedCornerRadiusDp = 28.dp,
                    openCornerRadiusDp = 36.dp,
                    maxPackTranslationPx = 42f,
                )
                // Core anti-jump invariant: footer bottom == container bottom on EVERY frame
                assertEquals(
                    m.containerHeightPx,
                    m.footerOffsetYPx + footerH,
                    "Footer drifted at rawP=$rawP, openH=$openH",
                )
                assertTrue(m.containerHeightPx >= footerH)
                assertTrue(m.containerHeightPx <= openH)
                if (step in 0..100 && prevContainerH >= 0) {
                    assertTrue(
                        m.containerHeightPx >= prevContainerH,
                        "Container height must be monotonic with progress",
                    )
                }
                if (step in 0..100) {
                    prevContainerH = m.containerHeightPx
                }
            }
        }
    }

    @Test
    fun shellChromeStaysSolidDuringCompressionAndDissolvesIntoNavBarAtMerge() {
        val atOpen = resolveBottomAnchoredMorphMetrics(
            rawProgress = 1f,
            footerHeightPx = 168,
            openHeightPx = 900,
            closedCornerRadiusDp = 28.dp,
            openCornerRadiusDp = 36.dp,
            maxPackTranslationPx = 42f,
        )
        assertEquals(1f, atOpen.shellChromeAlpha)
        assertEquals(1f, atOpen.bodyAlpha)
        assertEquals(1f, atOpen.bodyScaleX)
        assertEquals(1f, atOpen.bodyScaleY)
        assertEquals(0f, atOpen.bodyTranslationYPx)
        assertEquals(36.dp, atOpen.cornerRadiusDp)

        val atMid = resolveBottomAnchoredMorphMetrics(
            rawProgress = 0.5f,
            footerHeightPx = 168,
            openHeightPx = 900,
            closedCornerRadiusDp = 28.dp,
            openCornerRadiusDp = 36.dp,
            maxPackTranslationPx = 42f,
        )
        // Shell must remain fully opaque during mid-compression so nav never floats in void
        assertEquals(1f, atMid.shellChromeAlpha)
        assertTrue(atMid.bodyAlpha in 0.4f..0.7f)
        assertTrue(atMid.bodyScaleY < 1f && atMid.bodyScaleX < 1f)
        assertTrue(atMid.bodyTranslationYPx > 0f)

        val atClosed = resolveBottomAnchoredMorphMetrics(
            rawProgress = 0f,
            footerHeightPx = 168,
            openHeightPx = 900,
            closedCornerRadiusDp = 28.dp,
            openCornerRadiusDp = 36.dp,
            maxPackTranslationPx = 42f,
        )
        assertEquals(0f, atClosed.shellChromeAlpha)
        assertEquals(0f, atClosed.bodyAlpha)
        assertEquals(168, atClosed.containerHeightPx)
        assertEquals(0, atClosed.footerOffsetYPx)
        assertEquals(28.dp, atClosed.cornerRadiusDp)
    }

    @Test
    fun unifiedFooterLayoutTransitionsSmoothlyWithoutNavFabOverlap() {
        for (totalW in listOf(1020, 1080, 1140)) {
            for (step in 0..10) {
                val p = step / 10f
                val navW = (804 - 186 * p).toInt()
                val fabW = 168
                val m = resolveDockFooterLayout(
                    totalWidthPx = totalW,
                    navWidthPx = navW,
                    actionWidthPx = 180,
                    submitWidthPx = 0,
                    fabWidthPx = fabW,
                    hasAction = true,
                    hasSubmit = false,
                    showRestingFab = true,
                    morphProgress = p,
                    openHorizontalInsetPx = 24,
                    openBottomInsetPx = 24,
                    restingGapPx = 30,
                    openGapPx = 24,
                    actionTuckOffsetPx = 36,
                )
                assertTrue(m.navX >= 0)
                assertTrue(m.fabX + fabW <= totalW)
                assertTrue(
                    m.navX + navW < m.fabX,
                    "Nav and FAB overlapped at totalW=$totalW, p=$p: navEnd=${m.navX + navW}, fabX=${m.fabX}",
                )
                assertEquals(1f, m.fabAlpha)
            }
        }

        // Focus/Menu resting state (no FAB): nav centered cleanly, FAB faded out at p=0
        val focusRest = resolveDockFooterLayout(
            totalWidthPx = 1080,
            navWidthPx = 800,
            actionWidthPx = 0,
            submitWidthPx = 0,
            fabWidthPx = 168,
            hasAction = false,
            hasSubmit = false,
            showRestingFab = false,
            morphProgress = 0f,
            openHorizontalInsetPx = 24,
            openBottomInsetPx = 24,
            restingGapPx = 30,
            openGapPx = 24,
            actionTuckOffsetPx = 36,
        )
        assertEquals(140, focusRest.navX)
        assertEquals(0f, focusRest.fabAlpha)
        assertEquals(0, focusRest.bottomPaddingPx)
    }

    @Test
    fun bodyTransformAndFabCircleChromeResolveCleanlyAcrossOpenAndClose() {
        val bodyClosed = resolveBodyMorphTransform(rawProgress = 0f, maxPackTranslationPx = 42f)
        assertEquals(0f, bodyClosed.alpha)
        assertEquals(42f, bodyClosed.translationYPx)

        val bodyOpen = resolveBodyMorphTransform(rawProgress = 1f, maxPackTranslationPx = 42f)
        assertEquals(1f, bodyOpen.alpha)
        assertEquals(1f, bodyOpen.scaleX)
        assertEquals(1f, bodyOpen.scaleY)
        assertEquals(0f, bodyOpen.translationYPx)

        // FAB circle is 100% visible at rest, fades smoothly mid-morph, and is 0% (circle-free X) when open
        assertEquals(1f, resolveFabCircleChromeAlpha(0f))
        assertTrue(resolveFabCircleChromeAlpha(0.25f) in 0.1f..0.9f)
        assertEquals(0f, resolveFabCircleChromeAlpha(0.5f))
        assertEquals(0f, resolveFabCircleChromeAlpha(1f))
    }

    @Test
    fun restingFabPresenceInterpolatesNavAndFabSmoothlyBetweenTasksAndFocus() {
        val totalW = 1080
        val navW = 800
        val fabW = 168
        val restGap = 30

        val samples = (0..10).map { step ->
            val presence = step / 10f
            resolveDockFooterLayout(
                totalWidthPx = totalW,
                navWidthPx = navW,
                actionWidthPx = 0,
                submitWidthPx = 0,
                fabWidthPx = fabW,
                hasAction = false,
                hasSubmit = false,
                showRestingFab = presence >= 0.5f,
                morphProgress = 0f,
                openHorizontalInsetPx = 24,
                openBottomInsetPx = 24,
                restingGapPx = restGap,
                openGapPx = 24,
                actionTuckOffsetPx = 36,
                restingFabPresence = presence,
            )
        }

        // At 0f (Focus/Menu), nav is centered (140px) and FAB is invisible
        assertEquals(140, samples.first().navX)
        assertEquals(0f, samples.first().fabAlpha)

        // At 1f (Tasks/Spend), nav + gap + FAB cluster is centered and FAB is fully opaque
        assertEquals(41, samples.last().navX)
        assertEquals(1f, samples.last().fabAlpha)
        assertEquals(1f, samples.last().fabScale)

        // Strictly monotonic nav shift and FAB alpha/scale across intermediate steps, staying within viewport bounds
        for (i in 1 until samples.size) {
            assertTrue(samples[i].navX <= samples[i - 1].navX)
            assertTrue(samples[i].fabAlpha > samples[i - 1].fabAlpha)
            assertTrue(samples[i].fabScale > samples[i - 1].fabScale)
            assertTrue(samples[i].fabX + fabW <= totalW)
        }
        assertTrue(samples.last().navX + navW < samples.last().fabX)
    }
}

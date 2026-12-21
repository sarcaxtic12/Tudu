package com.hyder.tudu.tactile.haptics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

class AndroidTactileHapticsEngine(
    context: Context,
    private val viewProvider: () -> View?,
    private val enabledProvider: () -> Boolean = { true },
) : TactileHapticsEngine {

    private val vibrator: Vibrator?
    private val hasVibrator: Boolean
    private val hasVibratePermission: Boolean
    private val hasAmplitudeControl: Boolean
    private val supportedPrimitives: Set<Int>
    private val envelopeEffectsSupported: Boolean

    private val debounceGate = HapticDebounceGate(
        clockMs = { SystemClock.elapsedRealtime() },
    )

    override val activeTier: HapticTier

    init {
        val appContext = context.applicationContext ?: context
        val resolvedVibrator = resolveVibrator(appContext)
        vibrator = resolvedVibrator
        hasVibratePermission =
            appContext.checkSelfPermission(Manifest.permission.VIBRATE) == PackageManager.PERMISSION_GRANTED
        if (resolvedVibrator != null && resolvedVibrator.hasVibrator()) {
            hasVibrator = true
            hasAmplitudeControl = resolvedVibrator.hasAmplitudeControl()
            supportedPrimitives = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                probeSupportedPrimitives(resolvedVibrator)
            } else {
                emptySet()
            }
            envelopeEffectsSupported = Build.VERSION.SDK_INT >= API_36 &&
                Api36EnvelopeHelper.areEnvelopeEffectsSupported(resolvedVibrator)
        } else {
            hasVibrator = false
            hasAmplitudeControl = false
            supportedPrimitives = emptySet()
            envelopeEffectsSupported = false
        }

        activeTier = resolveTier()
    }

    override fun perform(token: HapticToken) {
        if (!enabledProvider()) return
        if (!debounceGate.shouldEmit(token)) return

        when (activeTier) {
            HapticTier.TIER_1_PWLE_ENVELOPE -> performTier1(token)
            HapticTier.TIER_2_PRIMITIVES -> performTier2(token)
            HapticTier.TIER_3_SEMANTIC_HAL -> performTier3(token)
            HapticTier.TIER_4_LOW_FIDELITY -> performTier4(token)
        }
    }

    private fun resolveTier(): HapticTier {
        if (!hasVibrator || vibrator == null) {
            return HapticTier.TIER_4_LOW_FIDELITY
        }
        if (hasVibratePermission) {
            if (Build.VERSION.SDK_INT >= API_36 && envelopeEffectsSupported) {
                return HapticTier.TIER_1_PWLE_ENVELOPE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportedPrimitives.isNotEmpty()) {
                return HapticTier.TIER_2_PRIMITIVES
            }
        }
        return if (hasAmplitudeControl || supportedPrimitives.isNotEmpty()) {
            HapticTier.TIER_3_SEMANTIC_HAL
        } else {
            HapticTier.TIER_4_LOW_FIDELITY
        }
    }

    private fun performTier1(token: HapticToken) {
        if (Build.VERSION.SDK_INT >= API_36) {
            val effect = when (token) {
                HapticToken.TIMER_ZERO -> Api36EnvelopeHelper.buildTimerZeroEnvelope()
                HapticToken.BOUNDARY_SOFT -> Api36EnvelopeHelper.buildBoundarySoftEnvelope()
                HapticToken.PRESS_GLASS,
                HapticToken.DETENT_TICK,
                HapticToken.SCRUB_MICRO,
                HapticToken.THRESHOLD_ARM,
                HapticToken.CONFIRM_CALM,
                HapticToken.REJECT_ERROR,
                -> null
            }
            if (effect != null) {
                vibrateWithAttributes(effect, usageFor(token), fallbackToken = token)
                return
            }
        }
        performTier2(token)
    }

    private fun performTier2(token: HapticToken) {
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            buildPrimitiveEffectIfSupported(token) ?: buildPredefinedEffect(token)
        } else {
            buildPredefinedEffect(token)
        }
        vibrateWithAttributes(effect, usageFor(token), fallbackToken = token)
    }

    private fun performTier3(token: HapticToken) {
        val view = viewProvider() ?: return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34FeedbackHelper.constantFor(token)
        } else {
            legacyFeedbackConstantFor(token)
        }
        view.performHapticFeedback(constant)
    }

    private fun performTier4(token: HapticToken) {
        // Suppress low-stakes UI touch/scrub/boundary haptics on legacy ERM motors
        // to avoid muddy spin-up buzzes; retain only high-stakes alerts.
        when (token) {
            HapticToken.TIMER_ZERO,
            HapticToken.REJECT_ERROR,
            -> {
                if (hasVibrator && hasVibratePermission) {
                    val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                    vibrateWithAttributes(effect, usageFor(token), fallbackToken = token)
                } else {
                    performTier3(token)
                }
            }

            HapticToken.PRESS_GLASS,
            HapticToken.DETENT_TICK,
            HapticToken.SCRUB_MICRO,
            HapticToken.THRESHOLD_ARM,
            HapticToken.CONFIRM_CALM,
            HapticToken.BOUNDARY_SOFT,
            -> Unit
        }
    }

    private fun buildPrimitiveEffectIfSupported(token: HapticToken): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val intensity = token.spec().intensity.coerceIn(0.0f, 1.0f)
        return when (token) {
            HapticToken.PRESS_GLASS -> composeIfSupported(
                PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, intensity, 0),
            )

            HapticToken.DETENT_TICK -> composeIfSupported(
                PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 0),
            )

            HapticToken.SCRUB_MICRO -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    composeIfSupported(
                        PrimitiveStep(Api31PrimitiveConstants.PRIMITIVE_LOW_TICK, intensity, 0),
                    )
                } else {
                    null
                } ?: composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, intensity, 0),
                )
            }

            HapticToken.THRESHOLD_ARM -> {
                composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, (intensity * 0.85f).coerceIn(0f, 1f), 0),
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 15),
                ) ?: composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 0),
                )
            }

            HapticToken.CONFIRM_CALM -> {
                composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, (intensity * 0.6f).coerceIn(0f, 1f), 0),
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 40),
                ) ?: composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 0),
                )
            }

            HapticToken.TIMER_ZERO -> {
                val rich = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    composeIfSupported(
                        PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f, 0),
                        PrimitiveStep(Api31PrimitiveConstants.PRIMITIVE_THUD, intensity, 50),
                        PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f, 70),
                    )
                } else {
                    null
                }
                rich ?: composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 0),
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 90),
                )
            }

            HapticToken.BOUNDARY_SOFT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    composeIfSupported(
                        PrimitiveStep(Api31PrimitiveConstants.PRIMITIVE_THUD, intensity, 0),
                    ) ?: composeIfSupported(
                        PrimitiveStep(Api31PrimitiveConstants.PRIMITIVE_LOW_TICK, intensity, 0),
                    )
                } else {
                    null
                }
            }

            HapticToken.REJECT_ERROR -> {
                val thudPair = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    composeIfSupported(
                        PrimitiveStep(Api31PrimitiveConstants.PRIMITIVE_THUD, intensity, 0),
                        PrimitiveStep(Api31PrimitiveConstants.PRIMITIVE_THUD, (intensity * 0.75f).coerceIn(0f, 1f), 60),
                    )
                } else {
                    null
                }
                thudPair ?: composeIfSupported(
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 0),
                    PrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, (intensity * 0.75f).coerceIn(0f, 1f), 60),
                )
            }
        }
    }

    private fun composeIfSupported(vararg steps: PrimitiveStep): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        if (steps.isEmpty()) return null
        if (!steps.all { it.primitiveId in supportedPrimitives }) return null
        return Api30CompositionHelper.compose(steps)
    }

    private fun buildPredefinedEffect(token: HapticToken): VibrationEffect {
        val effectId = when (token) {
            HapticToken.PRESS_GLASS,
            HapticToken.SCRUB_MICRO,
            HapticToken.BOUNDARY_SOFT,
            -> VibrationEffect.EFFECT_TICK

            HapticToken.DETENT_TICK,
            HapticToken.THRESHOLD_ARM,
            HapticToken.CONFIRM_CALM,
            -> VibrationEffect.EFFECT_CLICK

            HapticToken.TIMER_ZERO,
            HapticToken.REJECT_ERROR,
            -> VibrationEffect.EFFECT_HEAVY_CLICK
        }
        return VibrationEffect.createPredefined(effectId)
    }

    private fun vibrateWithAttributes(
        effect: VibrationEffect,
        usage: Int,
        fallbackToken: HapticToken,
    ) {
        val vib = vibrator ?: run {
            performTier3(fallbackToken)
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Api33VibrateHelper.vibrate(vib, effect, usage)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(effect)
            }
        } catch (_: SecurityException) {
            performTier3(fallbackToken)
        }
    }

    private fun usageFor(token: HapticToken): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        return if (token == HapticToken.TIMER_ZERO) {
            Api30UsageConstants.USAGE_ALARM
        } else {
            Api30UsageConstants.USAGE_TOUCH
        }
    }

    private fun legacyFeedbackConstantFor(token: HapticToken): Int = when (token) {
        HapticToken.PRESS_GLASS,
        HapticToken.DETENT_TICK,
        HapticToken.SCRUB_MICRO,
        HapticToken.BOUNDARY_SOFT,
        -> HapticFeedbackConstants.CLOCK_TICK

        HapticToken.THRESHOLD_ARM,
        HapticToken.CONFIRM_CALM,
        -> HapticFeedbackConstants.CONTEXT_CLICK

        HapticToken.TIMER_ZERO,
        HapticToken.REJECT_ERROR,
        -> HapticFeedbackConstants.LONG_PRESS
    }

    private data class PrimitiveStep(
        val primitiveId: Int,
        val scale: Float,
        val delayMs: Int,
    )

    private object Api30UsageConstants {
        val USAGE_TOUCH: Int
            get() = VibrationAttributes.USAGE_TOUCH

        val USAGE_ALARM: Int
            get() = VibrationAttributes.USAGE_ALARM
    }

    private object Api31PrimitiveConstants {
        val PRIMITIVE_LOW_TICK: Int
            get() = VibrationEffect.Composition.PRIMITIVE_LOW_TICK

        val PRIMITIVE_THUD: Int
            get() = VibrationEffect.Composition.PRIMITIVE_THUD
    }

    private object Api30CompositionHelper {
        fun arePrimitivesSupported(vibrator: Vibrator, primitives: IntArray): BooleanArray =
            vibrator.arePrimitivesSupported(*primitives)

        fun compose(steps: Array<out PrimitiveStep>): VibrationEffect {
            val composition = VibrationEffect.startComposition()
            for (step in steps) {
                composition.addPrimitive(step.primitiveId, step.scale, step.delayMs)
            }
            return composition.compose()
        }
    }

    private object Api31VibratorHelper {
        fun defaultVibrator(context: Context): Vibrator? {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            return manager?.defaultVibrator
        }
    }

    private object Api33VibrateHelper {
        fun vibrate(vibrator: Vibrator, effect: VibrationEffect, usage: Int) {
            val attributes = VibrationAttributes.Builder()
                .setUsage(usage)
                .build()
            vibrator.vibrate(effect, attributes)
        }
    }

    private object Api34FeedbackHelper {
        fun constantFor(token: HapticToken): Int = when (token) {
            HapticToken.PRESS_GLASS,
            HapticToken.DETENT_TICK,
            -> HapticFeedbackConstants.SEGMENT_TICK

            HapticToken.SCRUB_MICRO -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            HapticToken.THRESHOLD_ARM -> HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            HapticToken.CONFIRM_CALM,
            HapticToken.TIMER_ZERO,
            -> HapticFeedbackConstants.CONFIRM

            HapticToken.BOUNDARY_SOFT -> HapticFeedbackConstants.GESTURE_END
            HapticToken.REJECT_ERROR -> HapticFeedbackConstants.REJECT
        }
    }

    private object Api36EnvelopeHelper {
        fun areEnvelopeEffectsSupported(vibrator: Vibrator): Boolean = try {
            vibrator.areEnvelopeEffectsSupported()
        } catch (_: Throwable) {
            false
        }

        fun buildTimerZeroEnvelope(): VibrationEffect? = try {
            VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(0.35f)
                .addControlPoint(0.75f, 0.45f, 45L)
                .addControlPoint(1.0f, 0.55f, 60L)
                .addControlPoint(0.45f, 0.35f, 80L)
                .addControlPoint(0.0f, 0.25f, 40L)
                .build()
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }

        fun buildBoundarySoftEnvelope(): VibrationEffect? = try {
            VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(0.15f)
                .addControlPoint(0.35f, 0.15f, 25L)
                .addControlPoint(0.0f, 0.10f, 25L)
                .build()
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    companion object {
        private const val API_36 = 36

        private fun resolveVibrator(context: Context): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Api31VibratorHelper.defaultVibrator(context)
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

        private fun probeSupportedPrimitives(vibrator: Vibrator): Set<Int> {
            val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    Api31PrimitiveConstants.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    Api31PrimitiveConstants.PRIMITIVE_THUD,
                )
            } else {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                )
            }

            val flags = Api30CompositionHelper.arePrimitivesSupported(vibrator, candidates)
            val supported = mutableSetOf<Int>()
            for (index in candidates.indices) {
                if (index < flags.size && flags[index]) {
                    supported += candidates[index]
                }
            }
            return supported
        }
    }
}

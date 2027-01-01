package com.glassprint.scanner.app.presentation.splash

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Unified choreography timeline of the splash screen, in milliseconds.
 * The canvas scene, typography, hairline dividers, wireless badge, feature chips and progress
 * shimmer all read from this single clock so every visual stays locked in rhythm.
 * The final frame of [LOOP] seamlessly matches frame 0.
 */
internal object SplashTimeline {
    const val LOOP = 4400f

    const val PRINT_START = 220f
    const val PRINT_END = 1240f
    const val SCAN_START = 1360f
    const val BEAM_START = 1520f
    const val PDF_START = 2480f
    const val BADGE_SETTLED = 2940f
    const val RESET_START = 3600f
    const val RELOAD_START = 3980f
    const val PAGE_GONE = 4080f

    /** Shown when animations are turned off: finished page, PDF badge, PDF Tools chip lit. */
    const val STILL_FRAME = 3180f

    private const val CHIP_FADE = 220f
    private const val PRINTER_IN = 520f
    private const val TEXT_DELAY = 150f
    private const val TEXT_STAGGER = 65f
    private const val TEXT_IN = 440f
    private const val SHIMMER_PERIOD = 3200f
    private const val SHIMMER_DURATION = 900f
    private const val SHIMMER_FIRST_AT = 900f
    private const val PROGRESS_SHIMMER_PERIOD = 1650f

    /** Moments where a step has just finished, so leaving the splash there looks intended. */
    private val restPoints = floatArrayOf(PRINT_END, PDF_START, BADGE_SETTLED)

    /** Progress 0..1 of [time] between [from] and [to]. */
    fun part(time: Float, from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f)

    fun easeOut(p: Float): Float {
        val q = 1f - p
        return 1f - q * q * q
    }

    fun easeInOut(p: Float) = p * p * (3f - 2f * p)

    /** Smooth ease-out with subtle overshoot. */
    fun easeOutBack(p: Float): Float {
        val t = p - 1f
        return 1f + 2.5f * t * t * t + 1.5f * t * t
    }

    /** Damped spring from 0 to 1 that overshoots a little before settling. */
    fun spring(p: Float) = when {
        p <= 0f -> 0f
        p >= 1f -> 1f
        else -> 1f - exp(-6.2f * p) * cos(2.6f * PI.toFloat() * p)
    }

    /** The page moves line by line like a real paper feed, never stopping or going backwards. */
    fun paperFeed(time: Float): Float {
        val p = part(time, PRINT_START, PRINT_END)
        val lines = 2f * PI.toFloat() * 9f
        return p - 0.55f * sin(lines * p) / lines
    }

    fun printerScale(elapsed: Float): Float {
        val p = part(elapsed, 0f, PRINTER_IN)
        return 0.78f + 0.22f * easeOutBack(p)
    }

    fun printerAlpha(elapsed: Float) = part(elapsed, 0f, PRINTER_IN * 0.65f)

    /** Subtle upward lift (1 -> 0) as the printer stage enters. */
    fun printerRise(elapsed: Float) = 1f - easeOut(part(elapsed, 0f, PRINTER_IN))

    /** Top glassmorphic wireless pill glides down into place. */
    fun topBadgeIn(elapsed: Float) = easeOut(part(elapsed, 60f, 480f))

    /** Flanking cyan gradient hairlines around the subtitle expand outward symmetrically. */
    fun dividerExpand(elapsed: Float) = easeOut(part(elapsed, 260f, 720f))

    /** Entrance of the [index]-th element below the printer stage. */
    fun textIn(elapsed: Float, index: Int): Float {
        val start = TEXT_DELAY + index * TEXT_STAGGER
        return easeOut(part(elapsed, start, start + TEXT_IN))
    }

    /** How lit chip [index] (Print, Scan, PDF Tools) is, 0..1. */
    fun chip(loopTime: Float, index: Int): Float {
        val toPrint = part(loopTime, 0f, CHIP_FADE)
        val toScan = part(loopTime, SCAN_START, SCAN_START + CHIP_FADE)
        val toPdf = part(loopTime, PDF_START, PDF_START + CHIP_FADE)
        return when (index) {
            0 -> toPrint - toScan
            1 -> toScan - toPdf
            else -> 1f - toPrint + toPdf
        }
    }

    /**
     * Intensity (0..1) of wireless arc [arcIndex] (0 = inner, 1 = middle, 2 = outer) cascading
     * upward right as a wireless print job arrives.
     */
    fun wifiWave(loopTime: Float, arcIndex: Int): Float {
        val start = 40f + arcIndex * 115f
        val peak = start + 210f
        val end = PRINT_END + 100f - (2 - arcIndex) * 80f
        val fadeIn = easeOut(part(loopTime, start, peak))
        val fadeOut = 1f - part(loopTime, end - 240f, end)
        return (fadeIn * fadeOut).coerceIn(0f, 1f)
    }

    /** Progress (0..1) of the diagonal glossy sheen across the page on PDF conversion. */
    fun pdfSheen(loopTime: Float) = part(loopTime, PDF_START - 40f, PDF_START + 460f)

    /** Progress (0..1) of the celebratory micro-sparkle burst around the PDF badge. */
    fun pdfBurst(loopTime: Float) = part(loopTime, PDF_START + 50f, PDF_START + 660f)

    /**
     * Periodic metallic shimmer across the app title.
     * Returns 0..1 while sweeping, or -1f when resting between sweeps.
     */
    fun titleShimmer(elapsed: Float): Float {
        if (elapsed < SHIMMER_FIRST_AT) return -1f
        val phase = (elapsed - SHIMMER_FIRST_AT) % SHIMMER_PERIOD
        if (phase > SHIMMER_DURATION) return -1f
        return easeInOut(phase / SHIMMER_DURATION)
    }

    /** Continuous 0..1 sweep for the light gleam gliding along the progress bar. */
    fun progressShimmer(elapsed: Float) = (elapsed % PROGRESS_SHIMMER_PERIOD) / PROGRESS_SHIMMER_PERIOD

    /** Gentle 0..1 breathing pulse for the live wireless status dot. */
    fun liveDotPulse(elapsed: Float) = 0.5f + 0.5f * sin(elapsed * 0.0042f)

    /** Time until the current step is finished, or 0 when that is more than [limit] away. */
    fun untilRest(loopTime: Float, limit: Float): Float {
        for (point in restPoints) if (point >= loopTime) return (point - loopTime).takeIf { it <= limit } ?: 0f
        return 0f
    }
}

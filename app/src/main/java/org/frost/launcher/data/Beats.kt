package org.frost.launcher.data

import android.media.audiofx.Visualizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Live beat bars from the phone's output mix (Android's Visualizer on session 0),
 * the mobile stand-in for Frost's cava helper. Values are 0..100 per bar.
 * If the phone refuses (no microphone permission, or the vendor blocks it),
 * [available] is false and the bars stay flat.
 */
class Beats(private val count: Int = 28) {
    var bars by mutableStateOf(FloatArray(count))
        private set
    var available by mutableStateOf(true)
        private set
    private var viz: Visualizer? = null
    private val smooth = FloatArray(count)

    fun start() {
        if (viz != null) return
        try {
            viz = Visualizer(0).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, w: ByteArray?, rate: Int) {}
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) {
                        if (fft != null) bars = toBars(fft)
                    }
                }, Visualizer.getMaxCaptureRate(), false, true)
                enabled = true
            }
            available = true
        } catch (e: Throwable) {
            viz = null
            available = false
        }
    }

    fun stop() {
        viz?.runCatching { enabled = false; release() }
        viz = null
        smooth.fill(0f)
        bars = FloatArray(count)
    }

    /** FFT bins -> bars on a log frequency scale (about 40 Hz to 11 kHz), in dB, smoothed. */
    private fun toBars(fft: ByteArray): FloatArray {
        val bins = fft.size / 2
        val lo = 1.0
        val hi = bins / 2.0
        val out = FloatArray(count)
        for (i in 0 until count) {
            val a = (lo * (hi / lo).pow(i / count.toDouble())).toInt().coerceAtLeast(1)
            val b = (lo * (hi / lo).pow((i + 1) / count.toDouble())).toInt().coerceAtLeast(a + 1)
            var peak = 0.0
            for (k in a until minOf(b, bins)) {
                peak = max(peak, hypot(fft[2 * k].toDouble(), fft[2 * k + 1].toDouble()))
            }
            val db = if (peak > 0) 20 * log10(peak) else 0.0          // about 0..45
            val v = ((db - 8) / 34 * 100).coerceIn(0.0, 100.0).toFloat()
            smooth[i] = if (v > smooth[i]) v else smooth[i] * 0.78f + v * 0.22f
            out[i] = smooth[i]
        }
        return out
    }
}

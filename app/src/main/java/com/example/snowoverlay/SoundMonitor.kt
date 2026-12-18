package com.example.snowoverlay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Слушает громкость звука и кладёт её в OverlayState.soundLevel (0..1).
 * Источник 0 — всё, что играет в телефоне (через Visualizer на общем выходе), источник 1 — микрофон.
 * Звук нигде не сохраняется и не отправляется: считается только громкость.
 */
class SoundMonitor(private val ctx: Context) {

    private var visualizer: Visualizer? = null
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private var lp = 0f // состояние фильтра низких частот

    @Volatile
    private var running = false

    /** Возвращает, что слушаем («звук телефона» / «микрофон…»), или null, если не получилось. */
    fun start(source: Int): String? {
        stop()
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        if (source == 0 && startVisualizer()) return "звук телефона"
        if (startMic()) return if (source == 0) "микрофон (звук телефона недоступен)" else "микрофон"
        return null
    }

    private fun startVisualizer(): Boolean {
        var v: Visualizer? = null
        try {
            v = Visualizer(0) // 0 — общий выход: музыка, видео, уведомления
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[1] // длиннее окно — лучше видны низкие частоты
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, rate: Int) {
                    if (waveform == null || waveform.isEmpty()) return
                    var sum = 0.0
                    var bsum = 0.0
                    for (b in waveform) {
                        val s = ((b.toInt() and 0xFF) - 128) / 128f
                        lp += 0.02f * (s - lp) // ~150 Гц при 44,1 кГц
                        sum += s * s
                        bsum += lp * lp
                    }
                    OverlayState.soundLevel = sqrt(sum / waveform.size).toFloat()
                    OverlayState.soundBass = sqrt(bsum / waveform.size).toFloat()
                }

                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, rate: Int) {}
            }, Visualizer.getMaxCaptureRate(), true, false)
            v.enabled = true
            visualizer = v
            return true
        } catch (e: Throwable) {
            try {
                v?.release()
            } catch (_: Throwable) {
            }
            return false
        }
    }

    private fun startMic(): Boolean {
        var rec: AudioRecord? = null
        try {
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(
                rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (min <= 0) return false
            rec = AudioRecord(
                MediaRecorder.AudioSource.MIC, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, 2048) * 2
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }
            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                rec.release()
                return false
            }
            record = rec
            running = true
            val r = rec
            thread = Thread {
                val buf = ShortArray(512)
                while (running) {
                    val n = r.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n == 0) continue
                    var sum = 0.0
                    var bsum = 0.0
                    for (i in 0 until n) {
                        val s = buf[i] / 32768f
                        lp += 0.06f * (s - lp) // ~150 Гц при 16 кГц
                        sum += s * s
                        bsum += lp * lp
                    }
                    OverlayState.soundLevel = sqrt(sum / n).toFloat()
                    OverlayState.soundBass = sqrt(bsum / n).toFloat()
                }
            }.apply {
                isDaemon = true
                start()
            }
            return true
        } catch (e: Throwable) {
            try {
                rec?.release()
            } catch (_: Throwable) {
            }
            record = null
            running = false
            return false
        }
    }

    fun stop() {
        running = false
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        val rec = record
        record = null
        if (rec != null) {
            try {
                rec.stop()
            } catch (_: Throwable) {
            }
            try {
                thread?.join(500)
            } catch (_: Throwable) {
            }
            try {
                rec.release()
            } catch (_: Throwable) {
            }
        }
        thread = null
        lp = 0f
        OverlayState.soundLevel = 0f
        OverlayState.soundBass = 0f
    }
}

package app.jianpao.service

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import app.jianpao.track.BeatClock
import app.jianpao.track.ClickSynth
import kotlin.math.max

/**
 * Clicks on the media stream and never calls AudioManager.requestAudioFocus.
 * Music, podcasts, and games keep playing; the tick mixes on top at media volume.
 * One thread, one AudioTrack, released when the beat stops.
 */
class MetronomePlayer {
    @Volatile var spm: Int = 180
    @Volatile var volume: Float = 1f

    private val lock = Any()
    private var token = Token()
    private var thread: Thread? = null

    private class Token {
        @Volatile var on: Boolean = true
    }

    fun start() {
        synchronized(lock) {
            if (thread?.isAlive == true && token.on) return
            val next = Token()
            token = next
            val worker = Thread({ runLoop(next) }, "jianpao-beat")
            worker.priority = Thread.NORM_PRIORITY + 1
            thread = worker
            worker.start()
        }
    }

    fun stop() {
        synchronized(lock) {
            token.on = false
            thread?.interrupt()
        }
    }

    private fun runLoop(token: Token) {
        var track: AudioTrack? = null
        try {
            var current = buildTrack()
            track = current
            var scheduled = System.nanoTime() - BeatClock.intervalNs(spm)
            while (token.on) {
                current = writeClick(current)
                track = current
                if (!token.on) break
                val interval = BeatClock.intervalNs(spm)
                scheduled = BeatClock.nextShot(scheduled, interval, System.nanoTime())
                val sleepMs = (scheduled - System.nanoTime()) / 1_000_000L
                if (sleepMs > 0) {
                    try {
                        Thread.sleep(sleepMs)
                    } catch (_: InterruptedException) {
                        if (!token.on) break
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "metronome failed", e)
        } finally {
            release(track)
        }
    }

    private fun writeClick(track: AudioTrack): AudioTrack {
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            Log.e(TAG, "AudioTrack uninitialized state=${track.state}, recreating")
            release(track)
            return buildTrack()
        }
        return try {
            track.setVolume(volume.coerceIn(0f, 1f))
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    Log.e(TAG, "AudioTrack.play did not start playState=${track.playState}")
                }
            }
            val pcm = ClickSynth.pcm
            val wrote = track.write(pcm, 0, pcm.size)
            if (wrote != pcm.size) {
                Log.e(TAG, "AudioTrack write failed wrote=$wrote playState=${track.playState}")
                release(track)
                val fresh = buildTrack()
                val retry = fresh.write(pcm, 0, pcm.size)
                if (retry != pcm.size) {
                    Log.e(TAG, "AudioTrack rewrite failed wrote=$retry playState=${fresh.playState}")
                }
                fresh
            } else {
                track
            }
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack click failed playState=${track.playState}", e)
            release(track)
            buildTrack()
        }
    }

    private fun buildTrack(): AudioTrack {
        val pcm = ClickSynth.pcm
        val minBytes = AudioTrack.getMinBufferSize(
            ClickSynth.SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBytes <= 0) {
            Log.e(TAG, "AudioTrack.getMinBufferSize failed: $minBytes")
        }
        val bufferBytes = max(pcm.size * 2, minBytes.coerceAtLeast(pcm.size * 2))
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(ClickSynth.SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            val state = track.state
            track.release()
            Log.e(TAG, "AudioTrack init failed state=$state")
            error("AudioTrack failed to initialize")
        }
        track.setVolume(volume.coerceIn(0f, 1f))
        try {
            track.play()
        } catch (e: IllegalStateException) {
            Log.e(TAG, "AudioTrack.play failed state=${track.state} playState=${track.playState}", e)
            track.release()
            throw e
        }
        return track
    }

    private fun release(track: AudioTrack?) {
        if (track == null) return
        try {
            track.pause()
            track.flush()
            track.release()
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack release failed", e)
        }
    }

    companion object {
        private const val TAG = "JianPao"
    }
}

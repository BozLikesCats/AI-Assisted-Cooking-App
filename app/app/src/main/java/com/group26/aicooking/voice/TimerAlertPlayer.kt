package com.group26.aicooking.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.group26.aicooking.R

interface TimerAlertPlayer {
    fun play()
    fun stop()
    fun close()
}

class AndroidTimerAlertPlayer(private val context: Context) : TimerAlertPlayer {
    private var player: MediaPlayer? = null

    override fun play() {
        stop()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val created = MediaPlayer.create(context, R.raw.timer_alert, attributes, 0) ?: return
        player = created
        created.isLooping = false
        created.setOnCompletionListener { finished ->
            if (player === finished) player = null
            finished.release()
        }
        runCatching { created.start() }.onFailure { stop() }
    }

    override fun stop() {
        player?.let {
            player = null
            runCatching { it.stop() }
            it.release()
        }
    }

    override fun close() = stop()
}

class FixedTimerAlertPlayer : TimerAlertPlayer {
    override fun play() = Unit
    override fun stop() = Unit
    override fun close() = Unit
}

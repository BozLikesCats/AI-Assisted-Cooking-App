package com.group26.aicooking.data.local.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.group26.aicooking.R

class TimerAlertPlayer(private val context: Context) {
    private var player: MediaPlayer? = null

    fun play() {
        close()
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val created = MediaPlayer.create(context, R.raw.timer_alert, attributes, 0) ?: return
        player = created
        created.isLooping = false
        created.setOnCompletionListener { finished ->
            if (player === finished) player = null
            finished.release()
        }
        runCatching { created.start() }.onFailure { close() }
    }

    fun close() {
        player?.let {
            player = null
            runCatching { it.stop() }
            it.release()
        }
    }
}

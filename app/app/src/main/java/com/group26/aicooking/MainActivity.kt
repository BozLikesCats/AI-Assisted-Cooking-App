package com.group26.aicooking

import android.os.Bundle
import android.media.AudioManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import android.graphics.Color
import com.group26.aicooking.account.AccountApp
import com.group26.aicooking.ui.startup.CookingLaunch
import com.group26.aicooking.ui.theme.CookingTheme

class MainActivity : AppCompatActivity() {
    private companion object {
        var launchAnimationStarted = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // TTS uses media audio; volume keys must also adjust it between spoken instructions.
        volumeControlStream = AudioManager.STREAM_MUSIC
        // The prototype intentionally uses a light palette even when the system is in dark mode.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        val dependencies = AppDependencyProvider.current()
        val playLaunchAnimation = !launchAnimationStarted && savedInstanceState == null
        launchAnimationStarted = true
        setContent {
            CookingTheme {
                CookingLaunch(playLaunchAnimation) { launching ->
                    AccountApp(dependencies, launching = launching)
                }
            }
        }
    }
}

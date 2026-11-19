package com.group26.aicooking

import android.os.Bundle
import android.media.AudioManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import android.graphics.Color
import com.group26.aicooking.account.AccountApp
import com.group26.aicooking.ui.theme.CookingTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // TTS uses media audio; volume keys must also adjust it between spoken instructions.
        volumeControlStream = AudioManager.STREAM_MUSIC
        // The prototype intentionally uses a light palette even when the system is in dark mode.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        val dependencies = AppDependencyProvider.current()
        setContent { CookingTheme { AccountApp(dependencies) } }
    }
}

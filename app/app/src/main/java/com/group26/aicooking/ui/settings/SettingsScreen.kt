package com.group26.aicooking.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.group26.aicooking.ui.components.*

@Composable
fun SettingsScreen(onPrototypeStates: () -> Unit) {
    ScreenList("settings-screen") {
        item { DemoBanner() }
        item { PageHeading("About this preview", "Settings", "P06 · UI sample v1") }
        item { Notice("Settings persistence and device permissions are not connected. These descriptions do not report your device's actual permission status.") }
        item { Text("Camera: future visual observations. If unavailable, continue with manual steps.") }
        item { Text("Microphone: future voice input. Text and buttons remain available.") }
        item { Text("Notifications: future background reminders. Notification permission does not grant exact alarm access.") }
        item { Text("Exact alarms: separate authorization for precise background timing. Without it, punctual background reminders cannot be promised. The future restore/settings entry needs review with the timer owner.") }
        item { PrimaryAction("Prototype states", onPrototypeStates) }
        item { Notice("Original team sample recipes and Compose artwork. No camera images, recordings or personal data are uploaded by this prototype.") }
    }
}

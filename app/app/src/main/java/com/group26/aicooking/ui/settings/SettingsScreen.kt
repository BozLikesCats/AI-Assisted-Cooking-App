package com.group26.aicooking.ui.settings

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.data.remote.themealdb.MealDetailResponseDto
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.serialization.json.Json
import com.group26.aicooking.ui.components.*

@Composable
fun SettingsScreen(dependencies: AppDependencies? = null, onRegisterSource: ((RecipeSourceInput) -> Unit)? = null,
    onPrototypeStates: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var credential by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var detailJson by remember { mutableStateOf("") }
    var version by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    val detailDecoder = remember { Json { ignoreUnknownKeys = true } }
    val config = dependencies?.gatewaySettings?.state?.collectAsStateWithLifecycle()?.value
    ScreenList("settings-screen") {
        item { DemoBanner() }
        item { PageHeading("About this preview", "Settings", "P06 · UI sample v1") }
        item { Notice("Development settings stay in process memory and are cleared when the process ends. Device access starts only from explicit page controls.") }
        item { Text("Camera: manual preview and one in-memory frame; no visual analysis. Microphone: en-US transcription; text and buttons remain available.") }
        if (dependencies != null) {
            item { Text("AI: ${dependencies.ai.label}. Gateway ${if (config?.baseUrl.isNullOrBlank()) "not configured" else "configured"}.") }
            item { OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Own HTTPS gateway base URL") }) }
            item { OutlinedTextField(credential, { credential = it }, Modifier.fillMaxWidth(), label = { Text("Revocable gateway access credential") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true) }
            item { PrimaryAction("Use gateway for this process", {
                try { dependencies.gatewaySettings.configure(url, credential); credential = ""; message = "Configured in memory. Budget and usage must be agreed before real requests." }
                catch (e: IllegalArgumentException) { message = e.message }
            }) }
            item { SecondaryAction("Clear gateway access", { dependencies.gatewaySettings.clear(); credential = ""; url = ""; message = "Gateway access cleared." }) }
        }
        if (onRegisterSource != null) {
            item { Text("Register one handed-off detail snapshot · no remote search") }
            item { OutlinedTextField(sourceUrl, { sourceUrl = it }, Modifier.fillMaxWidth().testTag("source-url"), label = { Text("Detail request source URL") }) }
            item { OutlinedTextField(version, { version = it }, Modifier.fillMaxWidth().testTag("source-version"), label = { Text("Source version supplied with snapshot") }) }
            item { OutlinedTextField(detailJson, { detailJson = it }, Modifier.fillMaxWidth().testTag("source-json"), label = { Text("TheMealDB detail response JSON") }, minLines = 2, maxLines = 5) }
            item { SecondaryAction("Register detail in Browse", {
                try {
                    require(sourceUrl.startsWith("https://") && version.isNotBlank() && detailJson.length <= 262144)
                    val meal = detailDecoder.decodeFromString<MealDetailResponseDto>(detailJson).meals?.singleOrNull()
                        ?: throw IllegalArgumentException("Provide exactly one full detail response.")
                    onRegisterSource(RecipeSourceInput.fromMeal(meal, version.trim(), sourceUrl.trim()))
                    detailJson = ""; message = "Detail snapshot registered in Browse. Its total time is unknown; no remote fetch was performed."
                } catch (_: Exception) { message = "Detail was not registered. Check the full JSON, HTTPS source URL and unchanged source version." }
            }, Modifier.testTag("register-source")) }
        }
        message?.let { item { Notice(it) } }
        item { Text("Notifications: future background reminders. Notification permission does not grant exact alarm access.") }
        item { Text("Exact alarms: separate authorization for precise background timing. Without it, punctual background reminders cannot be promised. The future restore/settings entry needs review with the timer owner.") }
        item { PrimaryAction("Prototype states", onPrototypeStates) }
        item { Notice("AI sends only submitted recipe/question/ingredient text to the configured gateway. Camera frames are never uploaded by W6. The Android speech service may use its own network connection.") }
    }
}

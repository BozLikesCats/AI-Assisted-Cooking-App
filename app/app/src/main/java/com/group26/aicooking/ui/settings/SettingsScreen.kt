package com.group26.aicooking.ui.settings

import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.data.remote.themealdb.MealDetailResponseDto
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.serialization.json.Json

@Composable
fun SettingsScreen(dependencies: AppDependencies? = null, onRegisterSource: ((RecipeSourceInput) -> Unit)? = null,
    onPrototypeStates: () -> Unit) {
    val config = dependencies?.gatewaySettings?.state?.collectAsStateWithLifecycle()?.value
    val configured = !config?.baseUrl.isNullOrBlank()
    var url by remember { mutableStateOf(config?.baseUrl.orEmpty()) }
    // Keep credentials only in memory, including the masked editor; never rememberSaveable.
    var credential by remember { mutableStateOf(config?.credential.orEmpty()) }
    var message by remember { mutableStateOf<String?>(null) }
    var hasError by remember { mutableStateOf(false) }
    var toolsMenu by remember { mutableStateOf(false) }
    var developerTools by remember { mutableStateOf(false) }
    val debuggable = LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val focus = LocalFocusManager.current

    if (debuggable && developerTools) {
        DeveloperToolsScreen(onRegisterSource, onPrototypeStates) { developerTools = false }
        return
    }

    ScreenList("settings-screen") {
        item {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("AI service", style = MaterialTheme.typography.titleLarge)
                            Surface(shape = RoundedCornerShape(8.dp),
                                color = if (configured) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                                Text(if (configured) "Configured" else "Not set up", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                                    color = if (configured) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (debuggable) {
                            Box {
                                IconButton({ toolsMenu = true }, Modifier.testTag("settings-more")) {
                                    Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(toolsMenu, { toolsMenu = false }) {
                                    DropdownMenuItem(text = { Text("Developer tools") }, onClick = {
                                        toolsMenu = false; developerTools = true
                                    })
                                }
                            }
                        }
                    }
                    if (dependencies != null) {
                        OutlinedTextField(url, { url = it; message = null; hasError = false },
                            Modifier.fillMaxWidth().testTag("ai-server-url"), label = { Text("Server address") },
                            placeholder = { Text("https://your-server.com") }, singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
                        OutlinedTextField(credential, { credential = it; message = null; hasError = false },
                            Modifier.fillMaxWidth().testTag("ai-access-code"), label = { Text("Access code (optional)") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Text("For this app session only.", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PrimaryAction("Save settings", {
                            try {
                                dependencies.gatewaySettings.configure(url, credential)
                                url = dependencies.gatewaySettings.state.value.baseUrl
                                credential = dependencies.gatewaySettings.state.value.credential
                                hasError = false; message = "Settings saved."
                                focus.clearFocus()
                            } catch (_: IllegalArgumentException) {
                                hasError = true; message = "Check the HTTPS address and access code."
                            }
                        }, enabled = url.isNotBlank())
                        TextButton({
                            dependencies.gatewaySettings.clear()
                            credential = ""; url = ""; hasError = false; message = "Settings cleared."
                            focus.clearFocus()
                        }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = configured || url.isNotEmpty() || credential.isNotEmpty()) {
                            Text("Clear settings")
                        }
                        message?.let {
                            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        }
                        Text("Only text you submit is sent to this service.",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("AI service is unavailable in this preview.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Debug-only tools stay outside the user settings form. */
@Composable
private fun DeveloperToolsScreen(onRegisterSource: ((RecipeSourceInput) -> Unit)?, onPrototypeStates: () -> Unit, onBack: () -> Unit) {
    var detailJson by remember { mutableStateOf("") }
    var version by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val detailDecoder = remember { Json { ignoreUnknownKeys = true } }
    BackHandler(onBack = onBack)
    ScreenList("developer-settings-screen") {
        item { Text("Developer tools", style = MaterialTheme.typography.titleLarge) }
        item { SecondaryAction("Back to settings", onBack) }
        item { PrimaryAction("Prototype states", onPrototypeStates) }
        if (onRegisterSource != null) {
            item { OutlinedTextField(sourceUrl, { sourceUrl = it }, Modifier.fillMaxWidth().testTag("source-url"), label = { Text("Detail request source URL") }) }
            item { OutlinedTextField(version, { version = it }, Modifier.fillMaxWidth().testTag("source-version"), label = { Text("Source version supplied with snapshot") }) }
            item { OutlinedTextField(detailJson, { detailJson = it }, Modifier.fillMaxWidth().testTag("source-json"), label = { Text("TheMealDB detail response JSON") }, minLines = 2, maxLines = 5) }
            item { SecondaryAction("Register detail in Browse", {
                try {
                    require(sourceUrl.startsWith("https://") && version.isNotBlank() && detailJson.length <= 262144)
                    val meal = detailDecoder.decodeFromString<MealDetailResponseDto>(detailJson).meals?.singleOrNull()
                        ?: throw IllegalArgumentException("Provide exactly one full detail response.")
                    onRegisterSource(RecipeSourceInput.fromMeal(meal, version.trim(), sourceUrl.trim()))
                    detailJson = ""; message = "Detail registered in Browse."
                } catch (_: Exception) { message = "Check the JSON, HTTPS source URL and source version." }
            }, Modifier.testTag("register-source")) }
        }
        message?.let { item { Notice(it) } }
    }
}

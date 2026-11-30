package com.group26.aicooking.ui.settings

import com.group26.aicooking.R
import android.content.pm.ApplicationInfo
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.group26.aicooking.account.AI_PROVIDER_AUTH_REJECTED
import com.group26.aicooking.account.AccountAiConfiguration
import com.group26.aicooking.account.AccountAiStatus
import com.group26.aicooking.account.AccountFailure
import com.group26.aicooking.ai.DEFAULT_MODEL_BASE_URL
import com.group26.aicooking.ai.DEFAULT_MODEL_NAME
import com.group26.aicooking.data.remote.themealdb.MealDetailResponseDto
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(dependencies: AppDependencies? = null, onRegisterSource: ((RecipeSourceInput) -> Unit)? = null,
    onAccount: (() -> Unit)? = null, loadAiStatus: (suspend () -> AccountAiStatus)? = null,
    onPrototypeStates: () -> Unit) {
    var developerTools by remember { mutableStateOf(false) }
    val debuggable = LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    if (debuggable && developerTools) {
        DeveloperToolsScreen(onRegisterSource, onPrototypeStates) { developerTools = false }
        return
    }
    if (onAccount != null) {
        ScreenList("settings-screen") {
            item { LanguageSelector() }
            if (loadAiStatus != null) item { AccountAiStatusCard(loadAiStatus) }
            item { TonalToolButton(stringResource(R.string.account_title), onAccount,
                { Icon(Icons.Default.Person, null, Modifier.size(20.dp)) },
                Modifier.fillMaxWidth().testTag("settings-account")) }
            if (debuggable) item {
                TonalToolButton(stringResource(R.string.settings_developer_tools), { developerTools = true },
                    { Icon(Icons.Default.Settings, null, Modifier.size(20.dp)) },
                    Modifier.fillMaxWidth().testTag("settings-more"))
            }
        }
        return
    }
    val config = dependencies?.modelSettings?.state?.collectAsStateWithLifecycle()?.value
    val configured = config?.configured == true
    var nowSeconds by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(config) {
        while (true) { nowSeconds = System.currentTimeMillis() / 1000; delay(1000) }
    }
    val expired = config?.expired(nowSeconds) == true
    var url by remember { mutableStateOf(config?.baseUrl ?: DEFAULT_MODEL_BASE_URL) }
    var model by remember { mutableStateOf(config?.model ?: DEFAULT_MODEL_NAME) }
    // Keep credentials only in memory, including the masked editor; never rememberSaveable.
    var credential by remember { mutableStateOf(config?.apiKey.orEmpty()) }
    var expiry by remember { mutableStateOf(config?.expiresAtSeconds?.takeIf { it > 0 }?.toString().orEmpty()) }
    var message by remember { mutableStateOf<String?>(null) }
    var hasError by remember { mutableStateOf(false) }
    var toolsMenu by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    ScreenList("settings-screen") {
        item { LanguageSelector() }
        item {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.ui_ai_preparation_settings), style = MaterialTheme.typography.titleLarge)
                            Surface(shape = RoundedCornerShape(8.dp),
                                color = if (configured && !expired) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                                Text(stringResource(when { expired -> R.string.settings_key_expired; configured -> R.string.settings_ready; else -> R.string.settings_not_set_up }), Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                                    color = if (configured && !expired) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (debuggable) {
                            Box {
                                IconButton({ toolsMenu = true }, Modifier.testTag("settings-more")) {
                                    Icon(Icons.Default.MoreVert, stringResource(R.string.settings_more_options), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(toolsMenu, { toolsMenu = false }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.settings_developer_tools)) }, onClick = {
                                        toolsMenu = false; developerTools = true
                                    })
                                }
                            }
                        }
                    }
                    if (dependencies != null) {
                        OutlinedTextField(url, { url = it; message = null; hasError = false },
                            Modifier.fillMaxWidth().testTag("ai-api-base-url"), label = { Text(stringResource(R.string.settings_base_url_label)) },
                            placeholder = { Text(DEFAULT_MODEL_BASE_URL) }, singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
                        OutlinedTextField(model, { model = it; message = null; hasError = false },
                            Modifier.fillMaxWidth().testTag("ai-model"), label = { Text(stringResource(R.string.settings_model_label)) }, singleLine = true,
                            shape = RoundedCornerShape(12.dp))
                        OutlinedTextField(credential, { credential = it; message = null; hasError = false },
                            Modifier.fillMaxWidth().testTag("ai-temporary-key"), label = { Text(stringResource(R.string.settings_temporary_key_label)) },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        OutlinedTextField(expiry, { expiry = it; message = null; hasError = false },
                            Modifier.fillMaxWidth().testTag("ai-key-expiry"), label = { Text(stringResource(R.string.settings_key_expiry_label)) },
                            supportingText = { Text(stringResource(R.string.settings_key_expiry_help)) }, singleLine = true,
                            shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Text(stringResource(R.string.settings_temporary_key_help), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PrimaryAction(stringResource(R.string.settings_save), {
                            try {
                                dependencies.modelSettings.configure(url, model, credential, expiry.trim().toLongOrNull() ?: 0)
                                val saved = dependencies.modelSettings.state.value
                                url = saved.baseUrl; model = saved.model; credential = saved.apiKey; expiry = saved.expiresAtSeconds.toString()
                                hasError = false; message = "Settings saved. No connection test was made."
                                focus.clearFocus()
                            } catch (_: IllegalArgumentException) {
                                hasError = true; message = "Check the official Beijing Base URL, model, temporary key and future expiry (up to 30 minutes)."
                            }
                        }, enabled = url.isNotBlank() && model.isNotBlank() && credential.isNotBlank() && expiry.isNotBlank())
                        TextButton({
                            dependencies.modelSettings.clear()
                            credential = ""; expiry = ""; url = DEFAULT_MODEL_BASE_URL; model = DEFAULT_MODEL_NAME
                            hasError = false; message = "Settings cleared."
                            focus.clearFocus()
                        }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = configured || credential.isNotEmpty() || expiry.isNotEmpty()) {
                            Text(stringResource(R.string.settings_clear))
                        }
                        message?.let {
                            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        }
                        Text(stringResource(R.string.ui_temporary_settings_for_isolated_ai_testing),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(stringResource(R.string.settings_service_unavailable), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountAiStatusCard(loadAiStatus: suspend () -> AccountAiStatus) {
    var refresh by remember { mutableIntStateOf(0) }
    val result by produceState<Result<AccountAiStatus>?>(null, loadAiStatus, refresh) {
        value = null
        value = try {
            Result.success(loadAiStatus())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    OutlinedCard(Modifier.fillMaxWidth().testTag("account-ai-status")) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.settings_account_ai_title), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val status = result?.getOrNull()
                when {
                    result == null -> Text(stringResource(R.string.settings_account_ai_loading))
                    status == null -> {
                        val error = result?.exceptionOrNull() as? AccountFailure
                        val message = if (error?.status == 404) R.string.settings_account_ai_unsupported
                            else R.string.settings_account_ai_load_error
                        Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                    }
                    else -> {
                        val configuration = when (status.configuration) {
                            AccountAiConfiguration.CONFIGURED -> R.string.settings_account_ai_configured
                            AccountAiConfiguration.EXPIRED -> R.string.settings_account_ai_expired
                            AccountAiConfiguration.UNAVAILABLE -> R.string.settings_account_ai_unavailable
                        }
                        Text(stringResource(R.string.settings_account_ai_configuration, stringResource(configuration)))
                        val verification = status.verification
                        val outcome = when (verification?.succeeded) {
                            true -> R.string.settings_account_ai_success
                            false -> R.string.settings_account_ai_failed
                            null -> R.string.settings_account_ai_unverified
                        }
                        Text(stringResource(R.string.settings_account_ai_verification, stringResource(outcome)))
                        if (verification != null) {
                            if (!verification.succeeded && verification.errorCode == AI_PROVIDER_AUTH_REJECTED) {
                                Text(stringResource(R.string.status_ai_provider_auth_rejected), color = MaterialTheme.colorScheme.error)
                            }
                            Text(DateFormat.format("yyyy-MM-dd HH:mm", verification.checkedAt * 1000L).toString(),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            TonalToolButton(stringResource(R.string.settings_account_ai_refresh), { refresh++ },
                { Icon(Icons.Default.Refresh, null, Modifier.size(20.dp)) },
                Modifier.fillMaxWidth().testTag("account-ai-status-refresh"), enabled = result != null)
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
        item { Text(stringResource(R.string.settings_developer_tools), style = MaterialTheme.typography.titleLarge) }
        item { SecondaryAction(stringResource(R.string.settings_back), onBack) }
        item { PrimaryAction(stringResource(R.string.nav_prototype_states), onPrototypeStates) }
        if (onRegisterSource != null) {
            item { OutlinedTextField(sourceUrl, { sourceUrl = it }, Modifier.fillMaxWidth().testTag("source-url"), label = { Text(stringResource(R.string.settings_detail_source_url_label)) }) }
            item { OutlinedTextField(version, { version = it }, Modifier.fillMaxWidth().testTag("source-version"), label = { Text(stringResource(R.string.settings_source_version_label)) }) }
            item { OutlinedTextField(detailJson, { detailJson = it }, Modifier.fillMaxWidth().testTag("source-json"), label = { Text(stringResource(R.string.settings_meal_detail_json_label)) }, minLines = 2, maxLines = 5) }
            item { SecondaryAction(stringResource(R.string.settings_register_detail), {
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

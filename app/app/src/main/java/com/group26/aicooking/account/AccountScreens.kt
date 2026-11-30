package com.group26.aicooking.account

import android.text.format.DateFormat
import android.util.Patterns
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.R
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.components.ConfirmationDialog
import com.group26.aicooking.ui.components.LanguageSelector
import com.group26.aicooking.ui.components.primaryActionColors
import com.group26.aicooking.ui.recipe.RecipePrimaryAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Retained across rotation; explicitly cleared on account changes, including all cooking timers. */
class AccountScopeViewModel : ViewModel() {
    private var identity: String? = null
    private var owner: ViewModelStoreOwner? = null
    fun owner(identity: String): ViewModelStoreOwner {
        if (this.identity != identity) {
            clear()
            this.identity = identity
            owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        }
        return checkNotNull(owner)
    }
    fun clear() { owner?.viewModelStore?.clear(); owner = null; identity = null }
    override fun onCleared() = clear()
}

@Composable
fun AccountApp(dependencies: AppDependencies, launching: Boolean = false) {
    if (!dependencies.requiresAuthentication) { CookingApp(dependencies, launching = launching); return }
    val context = LocalContext.current
    val runtime = remember(dependencies) { dependencies.createAccountRuntime(context) }
    AccountContent(dependencies, runtime, launching)
}

@Composable
internal fun AccountContent(dependencies: AppDependencies, runtime: AccountRuntime, launching: Boolean = false) {
    val auth by runtime.state.collectAsStateWithLifecycle()
    val holder: AccountScopeViewModel = viewModel()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The bundled catalogue is shared across accounts and can load during session restoration or sign-in.
    LaunchedEffect(dependencies.recipes) {
        try { dependencies.recipes.preloadCatalog() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Browse can retry through its normal loading flow. */ }
    }
    LaunchedEffect(runtime, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { runtime.requestSync(); delay(30_000) }
        }
    }
    when {
        auth.loading -> Box(Modifier.fillMaxSize().padding(32.dp)) { CircularProgressIndicator() }
        auth.session == null -> {
            SideEffect { holder.clear(); dependencies.modelSettings.clear() }
            AuthForm(runtime, auth)
        }
        else -> {
            val session = checkNotNull(auth.session)
            val key = "${session.userId}:${auth.epoch}"
            val owner = remember(key) { holder.owner(key) }
            val repositories = remember(key) { runtime.repositories(session.userId) }
            val scoped = remember(key, dependencies) { AppDependencies(runtime.cookingClient(session, dependencies.ai,
                bilingual = dependencies.bilingualAccountAi), dependencies.modelSettings,
                dependencies.realDevices, dependencies.createVoice, dependencies.createCamera, dependencies.recipes,
                { repositories.preferences }, { repositories.favorites }, dependencies.startupRecommendationEnabled,
                dependencies.localTimeProvider, { repositories.shopping }, createPersonalRepository = { repositories.personal },
                createWakeWordDetector = dependencies.createWakeWordDetector,
                createMealPlanRepository = { repositories.mealPlan },
                createBrowseHistoryRepository = { repositories.browseHistory },
                createSearchPersonalizationRepository = { repositories.searchPersonalization }) }
            val loadAiStatus = remember(runtime, session) { suspend { runtime.aiStatus(session) } }
            key(key) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    val finishSetup = remember(runtime, session) { suspend { runtime.finishPreferenceSetup(session) } }
                    CookingApp(scoped, loadAiStatus = loadAiStatus, launching = launching,
                        completePreferenceSetup = finishSetup.takeIf { auth.needsPreferenceSetup },
                        accountPage = { hasDrafts -> AccountPanel(runtime, repositories, hasDrafts) })
                    if (!launching && !auth.needsPreferenceSetup) LegacyImportPrompt(runtime, repositories)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthForm(runtime: AccountRuntime, state: AccountState) {
    var mode by rememberSaveable { mutableStateOf("login") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var challenge by remember { mutableStateOf<String?>(null) }
    var cooldown by remember { mutableIntStateOf(0) }
    var submitted by remember { mutableStateOf(false) }
    LaunchedEffect(cooldown) { if (cooldown > 0) { delay(1000); cooldown-- } }
    LaunchedEffect(state.info) {
        if (state.info == "PASSWORD_RESET") { mode = "login"; password = ""; repeated = ""; code = ""; challenge = null; submitted = false }
    }
    fun select(next: String) { mode = next; password = ""; repeated = ""; code = ""; challenge = null; submitted = false; runtime.clearMessage() }
    val emailValid = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && email.trim().length <= 254
    val passwordValid = password.length in (if (mode == "login") 1..128 else 8..20)
    val title = stringResource(when (mode) { "register" -> R.string.account_register; "reset" -> R.string.account_reset; else -> R.string.account_login })
    AuthLayout(showIntro = mode == "login") {
        val colors = MaterialTheme.colorScheme
        val fieldShape = MaterialTheme.shapes.medium
        val fieldColors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = colors.surfaceVariant, focusedContainerColor = colors.surface,
            unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary,
            errorContainerColor = colors.surface,
        )
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold))
        OutlinedTextField(email, { email = it; challenge = null; code = ""; runtime.clearMessage() },
            Modifier.fillMaxWidth().testTag("auth-email"), label = { Text(stringResource(R.string.account_email)) },
            shape = fieldShape, colors = fieldColors, singleLine = true, enabled = !state.busy, isError = submitted && !emailValid,
            leadingIcon = { Icon(Icons.Outlined.Email, null, tint = colors.primary) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().testTag("auth-password"),
            label = { Text(stringResource(R.string.account_password)) }, shape = fieldShape, colors = fieldColors, singleLine = true, enabled = !state.busy,
            leadingIcon = { Icon(Icons.Outlined.Lock, null, tint = colors.primary) },
            isError = submitted && !passwordValid,
            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { TextButton({ reveal = !reveal }) { Text(stringResource(if (reveal) R.string.account_hide else R.string.account_show)) } })
        if (mode == "login") {
            TextButton({ select("reset") }, Modifier.align(Alignment.End), enabled = !state.busy) {
                Text(stringResource(R.string.account_forgot))
            }
        } else {
            Text(stringResource(R.string.account_password_rule), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(repeated, { repeated = it }, Modifier.fillMaxWidth().testTag("auth-password-confirm"),
                label = { Text(stringResource(R.string.account_confirm_password)) }, shape = fieldShape, colors = fieldColors, singleLine = true, enabled = !state.busy,
                isError = submitted && password != repeated, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth().testTag("auth-code"),
                label = { Text(stringResource(R.string.account_code)) }, shape = fieldShape, colors = fieldColors, singleLine = true, enabled = !state.busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedButton({ runtime.requestCode(email, if (mode == "register") "register" else "reset_password") {
                challenge = it.challengeId; cooldown = it.retryAfterSeconds
            } }, enabled = emailValid && cooldown == 0 && !state.busy, modifier = Modifier.testTag("auth-send-code")) {
                Text(if (cooldown > 0) stringResource(R.string.account_resend_wait, cooldown) else stringResource(R.string.account_send_code))
            }
        }
        if (state.error != null) Text(stringResource(accountMessage(state.error)), color = MaterialTheme.colorScheme.error)
        if (state.info != null) Text(stringResource(accountMessage(state.info)))
        if (submitted && (!emailValid || !passwordValid || mode != "login" && password != repeated))
            Text(stringResource(R.string.account_check_fields), color = MaterialTheme.colorScheme.error)
        RecipePrimaryAction(title, {
            submitted = true
            if (emailValid && passwordValid && (mode == "login" || password == repeated && challenge != null && code.length == 6))
                runtime.authenticate(email, password, if (mode == "login") null else challenge, code, reset = mode == "reset")
        }, enabled = !state.busy && (mode == "login" || challenge != null && code.length == 6),
            modifier = Modifier.testTag("auth-submit"), centerLabel = true)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (mode != "register") TextButton({ select("register") }, enabled = !state.busy) { Text(stringResource(R.string.account_register)) }
            if (mode != "login") TextButton({ select("login") }, enabled = !state.busy) { Text(stringResource(R.string.account_login)) }
        }
    }
}

@Composable
private fun AuthLayout(showIntro: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme.copy(surfaceVariant = Color(0xFFF4EFE3))
    val scroll = rememberScrollState()
    val wash = Brush.verticalGradient(listOf(colors.primaryContainer, colors.background),
        endY = with(LocalDensity.current) { 295.dp.toPx() })
    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Box(Modifier.fillMaxSize().background(wash).statusBarsPadding().navigationBarsPadding()
                .displayCutoutPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(scroll)
                    .padding(start = 26.dp, end = 26.dp, top = 4.dp, bottom = 24.dp)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { LanguageSelector(compact = true) }
                    if (showIntro) {
                        AuthIntro(scroll)
                    } else {
                        Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Image(painterResource(R.drawable.ic_startup_chef_hat), null, Modifier.size(34.dp))
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                    Column(Modifier.fillMaxWidth().padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content)
                }
            }
        }
    }
}

@Composable
private fun AuthIntro(scroll: ScrollState) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 26.dp)) {
        val available = maxWidth / LocalDensity.current.fontScale
        val artworkSize = if (available >= 290.dp) (maxWidth * .42f).coerceAtMost(160.dp) else 84.dp
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, color = colors.primary,
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, lineHeight = 35.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.65).sp))
                Text(stringResource(R.string.account_intro), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (available >= 212.dp) AuthArtwork(artworkSize, scroll)
        }
    }
}

@Composable
private fun AuthArtwork(size: Dp, scroll: ScrollState) {
    val colors = MaterialTheme.colorScheme
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size * .84f).offset(x = 4.dp, y = 7.dp)
            .background(Brush.radialGradient(listOf(colors.inversePrimary.copy(alpha = .46f), Color.Transparent)), CircleShape))
        Image(painterResource(R.drawable.browse_cover_collage), null, Modifier.fillMaxSize().graphicsLayer {
            rotationZ = -7f
            if (motionScale?.scaleFactor != 0f) translationY = minOf(scroll.value.toFloat(), 70.dp.toPx()) * .12f
        })
        Image(painterResource(R.drawable.ic_startup_chef_hat), null,
            Modifier.size(size * .53f).offset(x = 2.dp, y = 4.dp).graphicsLayer {
                rotationZ = 6f
                if (motionScale?.scaleFactor != 0f) translationY = minOf(scroll.value.toFloat(), 70.dp.toPx()) * .21f
            })
    }
}

internal fun accountMessage(code: String): Int = when (code) {
    "INVALID_CREDENTIALS" -> R.string.account_invalid_credentials
    "CODE_INVALID", "CODE_INVALID_OR_ACCOUNT_EXISTS" -> R.string.account_invalid_code
    "RATE_LIMITED" -> R.string.account_rate_limited
    "MAIL_UNAVAILABLE" -> R.string.account_mail_unavailable
    "SESSION_INVALID" -> R.string.account_session_expired
    "PASSWORD_RESET" -> R.string.account_password_reset
    "NETWORK" -> R.string.account_network_error
    "LOCAL_STORAGE" -> R.string.account_storage_error
    "PERSONAL_RECIPE_NAME_CONFLICT" -> R.string.personal_name_conflict
    "PERSONAL_RECIPE_DELETED" -> R.string.personal_deleted_conflict
    "PERSONAL_RECIPE_SOURCE_CHANGED" -> R.string.personal_source_conflict
    else -> R.string.account_request_error
}

@Composable
private fun AccountPanel(runtime: AccountRuntime, repositories: AccountRepositories, hasDrafts: Boolean) {
    val auth by runtime.state.collectAsStateWithLifecycle()
    val sync by runtime.sync.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    var import by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.account_title), style = MaterialTheme.typography.headlineMedium)
        Text(auth.session?.email.orEmpty(), Modifier.testTag("account-email"))
        Text(stringResource(when (sync.phase) {
            SyncPhase.SYNCING -> R.string.account_syncing
            SyncPhase.SYNCED -> R.string.account_synced
            SyncPhase.PENDING -> R.string.account_pending
            SyncPhase.OFFLINE -> R.string.account_offline
            SyncPhase.ERROR -> R.string.account_sync_error
            SyncPhase.IDLE -> R.string.account_sync_idle
        }))
        Text(stringResource(R.string.account_pending_count, sync.pending))
        if (sync.lastSuccess > 0) Text(stringResource(R.string.account_last_sync, DateFormat.format("yyyy-MM-dd HH:mm", sync.lastSuccess).toString()))
        sync.error?.let { Text(stringResource(accountMessage(it)), color = MaterialTheme.colorScheme.error) }
        auth.error?.let { Text(stringResource(accountMessage(it)), color = MaterialTheme.colorScheme.error) }
        Button(runtime::requestSync, enabled = sync.phase != SyncPhase.SYNCING, modifier = Modifier.testTag("account-sync"),
            colors = primaryActionColors()) { Text(stringResource(R.string.account_sync_now)) }
        Text(stringResource(R.string.account_sync_policy), style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ import = true }) { Text(stringResource(R.string.account_import)) }
        OutlinedButton({ if (hasDrafts || sync.pending > 0) confirm = true else runtime.signOut() }, enabled = !auth.busy,
            modifier = Modifier.testTag("account-signout")) { Text(stringResource(R.string.account_logout_or_switch)) }
    }
    if (confirm) ConfirmationDialog(stringResource(R.string.account_logout), stringResource(R.string.account_logout_warning),
        stringResource(R.string.account_logout), { confirm = false; runtime.signOut() }, { confirm = false })
    if (import) LegacyImportPrompt(runtime, repositories, manual = true, onClose = { import = false })
}

@Composable
private fun LegacyImportPrompt(runtime: AccountRuntime, repositories: AccountRepositories, manual: Boolean = false, onClose: () -> Unit = {}) {
    var summary by remember { mutableStateOf<LegacySummary?>(null) }
    var dismissed by rememberSaveable { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val sync by runtime.sync.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(repositories) { summary = repositories.legacySummary(); checked = true }
    if (!dismissed && (summary != null || manual && checked)) AlertDialog(
        onDismissRequest = { if (!busy) { dismissed = true; onClose() } },
        title = { Text(stringResource(R.string.account_import)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (summary == null) Text(stringResource(R.string.account_no_legacy))
            else {
                Text(stringResource(R.string.account_legacy_counts, summary!!.favorites, summary!!.shopping,
                    stringResource(if (summary!!.preferences) R.string.account_yes else R.string.account_no)))
                Text(stringResource(R.string.account_import_policy))
                if (sync.lastSuccess == 0L) Text(stringResource(R.string.account_import_sync_first))
                if (error) Text(stringResource(R.string.account_storage_error), color = MaterialTheme.colorScheme.error)
            }
        } },
        confirmButton = { if (summary != null) TextButton({
            busy = true
            scope.launch {
                try { repositories.importLegacy(); dismissed = true; onClose() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { error = true }
                finally { busy = false }
            }
        }, enabled = !busy && sync.lastSuccess > 0) { Text(stringResource(R.string.account_import_confirm)) } },
        dismissButton = { TextButton({ dismissed = true; onClose() }, enabled = !busy) { Text(stringResource(R.string.account_later)) } })
}

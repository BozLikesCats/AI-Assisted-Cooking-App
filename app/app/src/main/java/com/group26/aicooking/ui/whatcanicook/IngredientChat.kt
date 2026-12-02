package com.group26.aicooking.ui.whatcanicook

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.group26.aicooking.R
import com.group26.aicooking.ai.AiTaskState
import com.group26.aicooking.ui.components.AiRequestPanel
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.PrimaryAction
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.voice.VoiceInputUi
import com.group26.aicooking.voice.VoiceUtterance
import com.group26.aicooking.voice.appVoiceLanguage
import com.group26.aicooking.voice.requiredLanguageStatus

@Composable
internal fun IngredientChat(greeting: String?, draft: String,
    onDraft: (String) -> Unit, onReview: () -> Unit, aiTask: AiTaskState,
    onCancelAi: () -> Unit, onRetryAi: () -> Unit, voice: VoiceInputUi?, listState: LazyListState,
    onDismiss: () -> Unit,
    state: IngredientsUiState, onApproveVoice: () -> Unit, onSearch: () -> Unit, onRetrySearch: () -> Unit,
    recipeDetail: (String) -> Recipe?, onRecipe: (Recipe) -> Unit,
    spokenReplyIds: List<String>, onReplySpoken: (String) -> Unit, inputNotice: String?, inputRevision: Long) {
    val colors = MaterialTheme.colorScheme
    val language = appVoiceLanguage()
    val voiceTurns = state.voiceTurns
    val showSearchResults = state.activeCookieCriteria != null
    val canReview = draft.isNotBlank() && !aiTask.running && voice?.holding != true
    val turnReplies = voiceTurns.filterNot { it.processing }.mapNotNull { turn ->
        turn.cookieCriteria?.let { return@mapNotNull turn.id to cookieSearchReply(it) }
        if (state.cookieRecipeSearch) return@mapNotNull null
        val names = if (turn.approved && turn.added.isNotEmpty()) turn.ingredients.zip(turn.displayNames)
            .filter { it.first in turn.added }.map { it.second } else turn.displayNames
        turn.id to stringResource(if (turn.approved) {
            if (turn.added.isEmpty()) R.string.cookie_ingredients_already_added else R.string.cookie_ingredients_added
        } else R.string.cookie_ingredients_proposal,
            names.joinToString(if (language.tag == "zh-CN") "、" else ", ")
                .ifBlank { stringResource(R.string.cookie_ingredients_none) })
    }.toMap()
    val speechError = if (voice?.state?.error == true) {
        val status = appLabel(voice.state.status)
        if (voice.state.status == language.requiredLanguageStatus) status
        else stringResource(R.string.cookie_speech_not_recognized)
    } else null
    val taskError = aiTask.error?.let { appLabel(it) }.let { translated ->
        if (language.tag == "zh-CN" && translated?.any { it in 'A'..'Z' || it in 'a'..'z' } == true)
            stringResource(R.string.cookie_request_failed) else translated
    }
    val latestTurn = voiceTurns.lastOrNull()
    var noticeHistory by rememberSaveable(language) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val currentNotices = listOfNotNull(
        inputNotice?.let { "input-$inputRevision-$it" to it },
        taskError?.let { "error-${aiTask.requestId}-$it" to it },
        speechError?.let { "speech-${voice?.eventId}" to it })
        .map { (id, text) -> "${latestTurn?.id.orEmpty()}:$id" to text }
    // Audio status changes as soon as TTS starts. Keep replies independently in the conversation.
    val notices = noticeHistory + currentNotices
    LaunchedEffect(currentNotices) { noticeHistory = noticeHistory + currentNotices }
    val replies = listOfNotNull(
        latestTurn?.let { turn -> turnReplies[turn.id]?.let { "turn-${turn.id}-${turn.approved}" to it } }) + notices.toList()
    val nextReply = replies.firstOrNull { it.first !in spokenReplyIds }
    // Consume before playback so returning to the dialog cannot restart interrupted speech.
    LaunchedEffect(nextReply?.first, aiTask.running, voice?.active) {
        if (nextReply != null && !aiTask.running && voice != null && !voice.active) {
            onReplySpoken(nextReply.first)
            voice.read(VoiceUtterance(nextReply.second, language))
        }
    }
    val itemCount = (if (greeting == null) 0 else 1) + voiceTurns.size + turnReplies.size +
        (if (aiTask.running || aiTask.error != null) 1 else 0) +
        notices.size
    LaunchedEffect(itemCount, latestTurn, showSearchResults) {
        if (showSearchResults) listState.animateScrollToItem(itemCount)
        else if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = LocalFocusManager.current
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = true
                    isAppearanceLightNavigationBars = true
                }
            }
        }
        val review = { if (canReview) { focus.clearFocus(); onReview() } }
        Surface(Modifier.fillMaxSize().testTag("ingredient-discovery-sheet"), color = colors.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Surface(color = colors.surface, shadowElevation = 1.dp) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onDismiss, Modifier.size(48.dp).testTag("ingredient-discovery-close")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                        }
                        Image(painterResource(R.drawable.ic_startup_chef_hat), null, Modifier.size(32.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.cookie_chat_name), Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("ingredient-discovery-list"),
                    state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (greeting != null) item(key = "cookie-greeting") {
                        IngredientChatBubble(greeting, false, Modifier.testTag("ingredient-cookie-greeting"))
                    }
                    noticeBubbles(notices, null)
                    voiceTurns.forEachIndexed { index, turn ->
                        item(key = "user-message-${turn.id}") {
                            IngredientChatBubble(turn.text, true, Modifier.testTag("ingredient-user-message-$index"))
                        }
                        turnReplies[turn.id]?.let { reply -> item(key = "voice-result-${turn.id}") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                IngredientChatBubble(reply, false, Modifier.testTag("ingredient-ai-message-$index"))
                                if (turn.cookieCriteria != null && turn.id == latestTurn?.id && !showSearchResults) {
                                    PrimaryAction(stringResource(R.string.cookie_search_now), onSearch,
                                        Modifier.testTag("cookie-search-now"), enabled = !aiTask.running)
                                }
                                if (!turn.approved && turn.id == latestTurn?.id && turn.ingredients.isNotEmpty())
                                    FilledTonalButton(onApproveVoice,
                                        Modifier.testTag("approve-voice-ingredients"), enabled = !aiTask.running,
                                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.primaryContainer)) {
                                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.cookie_ingredients_accept))
                                    }
                            }
                        } }
                        noticeBubbles(notices, turn.id)
                    }
                    if (aiTask.running || aiTask.error != null) item {
                        AiRequestPanel(aiTask.copy(error = taskError), onCancelAi, onRetryAi)
                    }
                    if (showSearchResults) cookieSearchResults(state, onRetrySearch, recipeDetail, onRecipe)
                }
                Surface(color = colors.surface, shadowElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (voice != null) IngredientChatVoiceButton(voice, enabled = !aiTask.running)
                            else Spacer(Modifier.size(48.dp))
                            OutlinedTextField(draft, onDraft,
                                Modifier.weight(1f).testTag("ingredient-description"),
                                placeholder = { Text(stringResource(if (state.cookieRecipeSearch)
                                    R.string.cookie_search_input else R.string.cookie_chat_input),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                enabled = !aiTask.running && voice?.holding != true, minLines = 1, maxLines = 4,
                                shape = RoundedCornerShape(16.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { review() }))
                            FilledTonalIconButton(review, Modifier.size(48.dp).testTag("extract-ingredients"),
                                enabled = canReview, shape = RoundedCornerShape(14.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
                                    disabledContainerColor = colors.primaryContainer.copy(alpha = .45f),
                                    disabledContentColor = colors.onPrimaryContainer.copy(alpha = .45f))) {
                                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.cookie_chat_review), Modifier.size(24.dp))
                            }
                        }
                        if (voice != null) Text(
                            appLabel(voice.permissionNotice ?: if (voice.holding) stringResource(R.string.cookie_release_to_send)
                                else if (voice.showStatus) voice.state.status else stringResource(R.string.cookie_hold_to_talk)),
                            Modifier.testTag("ingredient-voice-status").semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun IngredientChatBubble(text: String, fromUser: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val sender = stringResource(if (fromUser) R.string.chat_you else R.string.cookie_chat_name)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val bubbleWidth = maxWidth * .86f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
            Surface(Modifier.widthIn(max = bubbleWidth).semantics { contentDescription = sender },
                color = if (fromUser) Color(0xFFE4F1D8) else colors.primaryContainer,
                contentColor = colors.onSurface,
                shape = RoundedCornerShape(topStart = if (fromUser) 18.dp else 4.dp, topEnd = if (fromUser) 4.dp else 18.dp,
                    bottomStart = 18.dp, bottomEnd = 18.dp)) {
                Text(text, modifier.padding(horizontal = 16.dp, vertical = 13.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private fun LazyListScope.noticeBubbles(notices: Map<String, String>, turnId: String?) {
    notices.filterKeys { it.startsWith("${turnId.orEmpty()}:") }.forEach { (id, text) ->
        item(key = id) {
            IngredientChatBubble(text, false, Modifier.testTag("ingredient-notice-message"))
        }
    }
}

@Composable
private fun IngredientChatVoiceButton(voice: VoiceInputUi, enabled: Boolean) {
    val current by rememberUpdatedState(voice)
    val canRecord = enabled && (!voice.state.processing || voice.holding)
    val label = stringResource(if (voice.holding) R.string.cookie_release_to_send else R.string.cookie_hold_to_talk)
    Surface(Modifier.size(48.dp).testTag("ingredient-voice").semantics {
        contentDescription = label
        role = Role.Button
        if (!canRecord) disabled()
        onClick(label) {
            if (canRecord) { if (current.holding) current.releaseHeld() else current.startHeld() }
            canRecord
        }
    }.pointerInput(canRecord) {
        if (canRecord) detectTapGestures(onPress = {
            current.startHeld()
            var released = false
            try {
                released = tryAwaitRelease()
                if (released) current.releaseHeld()
            } finally {
                if (!released) current.stop()
            }
        })
    },
        shape = RoundedCornerShape(14.dp),
        color = if (voice.holding) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (voice.holding) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_voice_message), null, Modifier.size(24.dp)) }
    }
}

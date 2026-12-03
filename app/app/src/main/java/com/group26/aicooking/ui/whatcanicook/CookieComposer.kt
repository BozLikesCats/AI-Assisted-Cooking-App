package com.group26.aicooking.ui.whatcanicook

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.voice.VoiceActionButton
import com.group26.aicooking.voice.VoiceInputUi

@Composable
internal fun CookieComposer(draft: String, onDraft: (String) -> Unit, onSend: () -> Unit,
    sending: Boolean, voice: VoiceInputUi?, transcriptReady: Boolean, recipeSearch: Boolean) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val editing = !sending && voice?.capturing != true
    val tooLong = draft.length > INGREDIENT_DESCRIPTION_LIMIT
    val canSend = editing && draft.isNotBlank() && !tooLong
    val send = { if (canSend) { focus.clearFocus(); onSend() } }
    val status = when {
        voice?.permissionNotice != null -> CookieVoiceStatus(appLabel(voice.permissionNotice), error = true)
        voice?.state?.processing == true -> CookieVoiceStatus(appLabel(voice.state.status), processing = true)
        voice?.state?.listening == true -> CookieVoiceStatus(appLabel(voice.state.status), icon = R.drawable.ic_voice_message)
        voice?.capturing == true -> CookieVoiceStatus(stringResource(R.string.cookie_voice_permission))
        voice?.showStatus == true && voice.state.error -> CookieVoiceStatus(appLabel(voice.state.status), error = true)
        tooLong -> CookieVoiceStatus(stringResource(R.string.cookie_input_length), error = true)
        transcriptReady && draft.isNotBlank() -> CookieVoiceStatus(stringResource(R.string.cookie_transcript_ready))
        voice?.state?.speaking == true -> CookieVoiceStatus(appLabel(voice.state.status), icon = R.drawable.ic_voice_message)
        else -> null
    }
    Surface(color = colors.surface, shadowElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (voice != null) {
                val recording = voice.state.listening
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    VoiceActionButton(
                        stringResource(if (recording) R.string.voice_finish_recording else R.string.voice_use),
                        onClick = {
                            if (recording) voice.finishListening()
                            else { focus.clearFocus(); voice.start() }
                        },
                        modifier = Modifier.weight(1f).testTag(if (recording) "ingredient-voice-finish" else "ingredient-voice"),
                        enabled = !sending && !voice.state.processing && (recording || !voice.capturing),
                        icon = if (recording) R.drawable.ic_voice_message else R.drawable.ic_voice_mic,
                        highlighted = recording)
                    VoiceActionButton(stringResource(R.string.voice_stop), voice.stop,
                        Modifier.weight(1f).testTag("ingredient-voice-stop"),
                        enabled = voice.active, icon = R.drawable.ic_voice_muted)
                }
                Spacer(Modifier.height(8.dp))
            }
            AnimatedContent(status, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "Cookie voice status") { current ->
                if (current != null) CookieStatusStrip(current, Modifier.padding(bottom = 8.dp))
            }
            OutlinedTextField(draft, onDraft,
                Modifier.fillMaxWidth().testTag("ingredient-description"),
                placeholder = { Text(stringResource(if (recipeSearch) R.string.cookie_search_input else R.string.cookie_chat_input)) },
                trailingIcon = {
                    FilledTonalIconButton(send, Modifier.padding(horizontal = 4.dp).size(48.dp).testTag("extract-ingredients"),
                        enabled = canSend,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)) {
                        Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.cookie_chat_review), Modifier.size(22.dp))
                    }
                },
                enabled = editing, maxLines = 4, shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }))
        }
    }
}

private data class CookieVoiceStatus(val text: String, val error: Boolean = false,
    val processing: Boolean = false, val icon: Int = R.drawable.ic_voice_mic)

@Composable
private fun CookieStatusStrip(status: CookieVoiceStatus, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = if (status.error) colors.errorContainer else colors.surfaceVariant.copy(alpha = .35f),
        contentColor = if (status.error) colors.onErrorContainer else colors.onSurfaceVariant) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.processing) CircularProgressIndicator(Modifier.padding(top = 2.dp).size(16.dp), strokeWidth = 2.dp)
            else Icon(painterResource(if (status.error) R.drawable.ic_voice_muted else status.icon),
                null, Modifier.size(18.dp))
            Text(status.text, Modifier.weight(1f).testTag("ingredient-voice-status")
                .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
        }
    }
}

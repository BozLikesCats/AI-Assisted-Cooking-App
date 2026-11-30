package com.group26.aicooking.ui.components

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.group26.aicooking.R

@Composable
internal fun LanguageSelector(compact: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    val chinese = LocalConfiguration.current.locales[0]?.language == "zh"
    val englishLabel = stringResource(R.string.language_english)
    val chineseLabel = stringResource(R.string.language_simplified_chinese)
    val current = if (chinese) chineseLabel else englishLabel
    val description = stringResource(R.string.app_language_current, current)
    if (compact) {
        TextButton({ open = true }, Modifier.testTag("app-language").semantics { contentDescription = description },
            colors = ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .7f))) {
            Text(current, Modifier.clearAndSetSemantics { })
            Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp))
        }
    } else {
        TonalToolButton(description, { open = true },
            { Icon(painterResource(R.drawable.ic_language_outline), null, Modifier.size(20.dp)) },
            Modifier.fillMaxWidth().testTag("app-language"))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.app_language)) },
            text = {
                Column {
                    listOf("en" to englishLabel, "zh-CN" to chineseLabel).forEach { (tag, label) ->
                        val selected = (tag == "zh-CN") == chinese
                        Row(
                            Modifier.fillMaxWidth().testTag("app-language-$tag").selectable(
                                selected = selected, role = Role.RadioButton,
                                onClick = {
                                    open = false
                                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                                }
                            ).padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(end = 12.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

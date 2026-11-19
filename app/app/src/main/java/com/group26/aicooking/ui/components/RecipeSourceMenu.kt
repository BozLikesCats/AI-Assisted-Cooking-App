package com.group26.aicooking.ui.components

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.prototype.PrototypeRecipe

@Composable
fun RecipeSourceMenu(source: PrototypeRecipe, rawSourceTags: String? = null, showOriginalText: Boolean = false) {
    var menuOpen by rememberSaveable(source.sourceKey, source.version) { mutableStateOf(false) }
    var showSource by rememberSaveable(source.sourceKey, source.version) { mutableStateOf(false) }
    Box {
        IconButton({ menuOpen = true }, Modifier.testTag("recipe-more-options")) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.settings_more_options))
        }
        DropdownMenu(menuOpen, { menuOpen = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.detail_recipe_source)) }, modifier = Modifier.testTag("recipe-source-menu-item"),
                onClick = { menuOpen = false; showSource = true })
        }
    }
    if (showSource) AlertDialog(
        modifier = Modifier.testTag("recipe-source-dialog"),
        onDismissRequest = { showSource = false },
        title = { Text(stringResource(R.string.detail_recipe_source)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("recipe-source-content"),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RecipeDataSources(source.recipe)
                Text(stringResource(R.string.detail_source_version, appLabel(source.source), source.version), Modifier.testTag("detail-source"),
                    style = MaterialTheme.typography.bodySmall)
                rawSourceTags?.takeIf { it.isNotBlank() }?.let {
                    Text(stringResource(R.string.detail_source_tags, it), style = MaterialTheme.typography.bodySmall)
                }
                if (showOriginalText) {
                    Text(appLabel(source.preparationLabel), style = MaterialTheme.typography.labelLarge)
                    Text(source.rawText, Modifier.testTag("review-original"))
                }
            }
        },
        confirmButton = {
            TextButton({ showSource = false }, Modifier.testTag("recipe-source-close")) { Text(stringResource(R.string.action_close)) }
        },
    )
}

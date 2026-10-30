package com.group26.aicooking.ui.components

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
            Icon(Icons.Default.MoreVert, "More options")
        }
        DropdownMenu(menuOpen, { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Recipe source") }, modifier = Modifier.testTag("recipe-source-menu-item"),
                onClick = { menuOpen = false; showSource = true })
        }
    }
    if (showSource) AlertDialog(
        modifier = Modifier.testTag("recipe-source-dialog"),
        onDismissRequest = { showSource = false },
        title = { Text("Recipe source") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("recipe-source-content"),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RecipeDataSources(source.recipe)
                Text("${source.source}\nVersion: ${source.version}", Modifier.testTag("detail-source"),
                    style = MaterialTheme.typography.bodySmall)
                rawSourceTags?.takeIf { it.isNotBlank() }?.let {
                    Text("Source tags (not reviewed for dietary filtering): $it", style = MaterialTheme.typography.bodySmall)
                }
                if (showOriginalText) {
                    Text(source.preparationLabel, style = MaterialTheme.typography.labelLarge)
                    Text(source.rawText, Modifier.testTag("review-original"))
                }
            }
        },
        confirmButton = {
            TextButton({ showSource = false }, Modifier.testTag("recipe-source-close")) { Text("Close") }
        },
    )
}

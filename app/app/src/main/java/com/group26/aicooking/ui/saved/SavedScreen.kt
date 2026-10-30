package com.group26.aicooking.ui.saved

import androidx.compose.runtime.Composable
import com.group26.aicooking.ui.components.*

@Composable
fun SavedScreen(onBrowse: () -> Unit) {
    ScreenList("saved-screen") {
        item { PageHeading("Your collection", "Saved recipes") }
        item { EmptyState("Favorites are not available yet", "You can still browse recipes.") }
        item { PrimaryAction("Browse recipes", onBrowse) }
    }
}

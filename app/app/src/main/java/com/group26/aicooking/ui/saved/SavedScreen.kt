package com.group26.aicooking.ui.saved

import androidx.compose.runtime.Composable
import com.group26.aicooking.ui.components.*

@Composable
fun SavedScreen(onBrowse: () -> Unit) {
    ScreenList("saved-screen") {
        item { DemoBanner() }
        item { PageHeading("Your collection", "Saved recipes") }
        item { EmptyState("Saving is not connected yet", "This is a navigation preview. No favorites have been stored.") }
        item { PrimaryAction("Browse recipes", onBrowse) }
    }
}

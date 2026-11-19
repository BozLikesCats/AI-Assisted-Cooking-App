package com.group26.aicooking

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.os.LocaleListCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BilingualUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies

        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(CatalogRecipeDataSource()))
        }

        override fun after() {
            AppDependencyProvider.installForTests(previous)
        }
    }).around(compose)

    @Test
    fun settingsSwitchesTheActiveScreenAndPersistsThroughRecreation() {
        try {
            compose.onNodeWithTag("nav-settings").performClick()
            compose.onNodeWithTag("app-language").performClick()
            compose.onNodeWithTag("app-language-zh-CN").performClick()
            compose.onNodeWithText("设置").assertIsDisplayed()
            compose.onNodeWithText("应用语言：简体中文").assertIsDisplayed()

            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("应用语言：简体中文").assertIsDisplayed()
            compose.onNodeWithTag("app-language").performClick()
            compose.onNodeWithTag("app-language-en").performClick()
            compose.onNodeWithText("Settings").assertIsDisplayed()
            compose.onNodeWithText("App language: English").assertIsDisplayed()
        } finally {
            compose.runOnIdle {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            }
        }
    }
}

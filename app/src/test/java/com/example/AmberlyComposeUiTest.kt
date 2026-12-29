package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AmberlyDatabase
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.LocalAmberlyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class AmberlyComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AmberlyDatabase
    private lateinit var tempPrefsFile: File
    private lateinit var repository: LocalAmberlyRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = AmberlyDatabase.createInMemory(context)
        tempPrefsFile = File(context.cacheDir, "ui_prefs_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) { tempPrefsFile }
        repository = LocalAmberlyRepository(
            database = database,
            settingsStore = DataStoreSettingsRepository(dataStore),
        )
    }

    @After
    fun tearDown() {
        database.close()
        tempPrefsFile.delete()
    }

    @Test
    fun `all five primary navigation tabs render their screens`() {
        composeRule.setContent {
            AmberlyApp(repository = repository)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tasks").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tasks_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_rewards").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rewards_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_wallet").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wallet_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_screen").assertIsDisplayed()
    }

    @Test
    fun `withdraw screen validates invalid input and shows prototype notice`() {
        composeRule.setContent {
            AmberlyApp(repository = repository)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_wallet").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wallet_withdraw_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("withdraw_screen").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("withdraw_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("withdrawal_amount_input"))
        composeRule.onNodeWithTag("withdrawal_amount_input").performTextClearance()
        composeRule.onNodeWithTag("withdrawal_amount_input").performTextInput("1.00")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("review_withdrawal_button"))
        composeRule.onNodeWithTag("review_withdrawal_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(
            androidx.compose.ui.test.hasText("Minimum withdrawal", substring = true),
        )
        composeRule.onNodeWithText("Minimum withdrawal", substring = true).assertIsDisplayed()
    }

    @Test
    fun `notifications screen allows marking all as read`() {
        composeRule.setContent {
            AmberlyApp(repository = repository)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("notifications_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("notifications_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_all_read_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("All caught up").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("All caught up").assertIsDisplayed()
    }

    @Test
    fun `settings screen opens currency picker and switches to EUR`() {
        composeRule.setContent {
            AmberlyApp(repository = repository)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("profile_menu_settings"))
        composeRule.onNodeWithTag("profile_menu_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onNodeWithTag("settings_screen").isDisplayed()
        }

        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("settings_currency_row"))
        composeRule.onNodeWithTag("settings_currency_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EUR (€)").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("EUR").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("EUR").assertIsDisplayed()
    }
}

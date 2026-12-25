package com.bl4ckswordsman.nekoyume

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/**
 * Instrumented UI tests for Nekoyume verifying the real Material 3 Expressive Sound Mixer screen.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class NekoyumeInstrumentedTest {

    private val grantNotificationsRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val instrumentation = InstrumentationRegistry.getInstrumentation()
                    instrumentation.uiAutomation.grantRuntimePermission(
                        instrumentation.targetContext.packageName,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                }
                base.evaluate()
            }
        }
    }

    private val composeTestRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain
        .outerRule(grantNotificationsRule)
        .around(composeTestRule)

    @After
    fun tearDown() {
        val stopNodes = composeTestRule.onAllNodesWithContentDescription("Stop").fetchSemanticsNodes()
        if (stopNodes.isNotEmpty()) {
            composeTestRule.onNodeWithContentDescription("Stop").performClick()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun app_launchesAndDisplaysCatalogSoundCards() {
        composeTestRule.onNodeWithText("Nekoyume").assertIsDisplayed()
        composeTestRule.onNodeWithText("Gentle Rain").assertIsDisplayed()
        composeTestRule.onNodeWithText("Forest Ambience").assertIsDisplayed()
        composeTestRule.onNodeWithText("Classic White Noise").assertIsDisplayed()
    }

    @Test
    fun app_displaysMasterControlsAndPlayButton() {
        composeTestRule.onNodeWithText("Master volume").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test
    fun toggleSoundCard_activatesTrackAndRevealsControls() {
        composeTestRule.onNodeWithContentDescription("Toggle Gentle Rain")
            .assertIsDisplayed()
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeTestRule.onNodeWithContentDescription("Mute Gentle Rain").fetchSemanticsNode()
            }.isSuccess
        }
        composeTestRule.onNodeWithContentDescription("Volume for Gentle Rain").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Stop").assertIsDisplayed()
    }

    @Test
    fun stopButton_clearsActiveTracks() {
        composeTestRule.onNodeWithContentDescription("Toggle Gentle Rain").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeTestRule.onNodeWithContentDescription("Stop").fetchSemanticsNode()
            }.isSuccess
        }

        composeTestRule.onNodeWithContentDescription("Stop").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeTestRule.onNodeWithContentDescription("Play").fetchSemanticsNode()
            }.isSuccess
        }
    }

    @Test
    fun app_handlesConfigurationChanges() {
        composeTestRule.onNodeWithText("Gentle Rain").assertIsDisplayed()
        composeTestRule.activityRule.scenario.recreate()
        composeTestRule.onNodeWithText("Nekoyume").assertIsDisplayed()
        composeTestRule.onNodeWithText("Gentle Rain").assertIsDisplayed()
    }
}

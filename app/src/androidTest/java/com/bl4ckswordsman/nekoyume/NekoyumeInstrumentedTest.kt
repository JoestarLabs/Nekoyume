package com.bl4ckswordsman.nekoyume

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for Nekoyume verifying the real Material 3 Expressive Sound Mixer screen.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class NekoyumeInstrumentedTest {

    @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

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

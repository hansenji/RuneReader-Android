package dev.vikingsen.runereader.feature.login.impl

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class LoginScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: android.content.Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `initial login mode shows Connect to Kavita and Use Local Only`() {
        var localOnlyClicked = false

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                LoginScreen(
                    uiState = LoginUiState(
                        isReauth = false,
                        serverUrl = "kavita.example.com",
                        normalizedServerUrl = "https://kavita.example.com",
                    ),
                    onServerUrlChanged = {},
                    onUsernameChanged = {},
                    onPasswordChanged = {},
                    onTogglePasswordVisibility = {},
                    onSubmitLogin = {},
                    onUseLocalOnly = { localOnlyClicked = true },
                    onNavigateBack = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_connect_button))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.login_server_url_normalized_hint, "https://kavita.example.com"),
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_use_local_only_button))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertTrue(localOnlyClicked)
    }

    @Test
    fun `reauth mode shows Session Expired, Continue Offline, and error banner`() {
        var backClicked = false
        var visibilityToggled = false

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                LoginScreen(
                    uiState = LoginUiState(
                        isReauth = true,
                        serverUrl = "https://kavita.example.com",
                        username = "alice",
                        generalErrorRes = R.string.login_error_invalid_credentials,
                    ),
                    onServerUrlChanged = {},
                    onUsernameChanged = {},
                    onPasswordChanged = {},
                    onTogglePasswordVisibility = { visibilityToggled = true },
                    onSubmitLogin = {},
                    onUseLocalOnly = {},
                    onNavigateBack = { backClicked = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.login_reauth_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_error_invalid_credentials))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.login_cd_show_password))
            .performScrollTo()
            .performClick()
        assertTrue(visibilityToggled)

        composeRule.onNodeWithText(context.getString(R.string.login_continue_offline_button))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(backClicked)
    }
}

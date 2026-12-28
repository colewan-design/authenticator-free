package com.example.authenticator.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.domain.usecase.AccountInputErrors
import com.example.authenticator.features.account.ManualEntryForm
import com.example.authenticator.features.account.ManualEntryState
import com.example.authenticator.features.lockscreen.LockContent
import com.example.authenticator.ui.components.AccountCard
import com.example.authenticator.ui.components.AccountCardState
import com.example.authenticator.ui.theme.AuthenticatorTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeUiTest {

    @get:Rule
    val compose = createComposeRule()

    private fun card(
        code: String? = "012345",
        type: OtpType = OtpType.TOTP,
        seconds: Int = 12,
        expiring: Boolean = false,
    ) = AccountCardState(
        id = UUID.randomUUID(),
        title = "GitHub",
        subtitle = "octocat",
        color = "#00796B",
        icon = "letter",
        type = type,
        digits = 6,
        isFavorite = false,
        code = code,
        secondsRemaining = seconds,
        progress = seconds / 30f,
        isExpiring = expiring,
        counter = 4,
        unavailable = false,
    )

    @Test
    fun accountCardAnnouncesCodeWithLeadingZeroAndCopies() {
        var copies = 0
        compose.setContent {
            AuthenticatorTheme {
                AccountCard(card(), onCopy = { copies++ }, onOpen = {}, onNextCode = {})
            }
        }
        compose.onNodeWithText("GitHub").assertIsDisplayed()
        compose.onNodeWithContentDescription("code 0 1 2 3 4 5", substring = true).assertExists()
        compose.onNodeWithContentDescription("12 seconds left", substring = true).assertExists()
        compose.onNodeWithContentDescription("Copy code").performClick()
        assertEquals(1, copies)
    }

    @Test
    fun hotpCardOffersExplicitNextCodeButton() {
        var nextRequests = 0
        compose.setContent {
            AuthenticatorTheme {
                AccountCard(card(type = OtpType.HOTP), onCopy = {}, onOpen = {}, onNextCode = { nextRequests++ })
            }
        }
        compose.onNodeWithText("Counter 4").assertIsDisplayed()
        // Rendering alone never requests a new code.
        assertEquals(0, nextRequests)
        compose.onNodeWithContentDescription("Generate next code").performClick()
        assertEquals(1, nextRequests)
    }

    @Test
    fun unavailableCodeCannotBeCopied() {
        compose.setContent {
            AuthenticatorTheme {
                AccountCard(card(code = null), onCopy = {}, onOpen = {}, onNextCode = {})
            }
        }
        compose.onNodeWithContentDescription("code unavailable", substring = true).assertExists()
        compose.onNodeWithContentDescription("Copy code").assertIsNotEnabled()
    }

    @Test
    fun editActionIsAccessible() {
        var opens = 0
        compose.setContent {
            AuthenticatorTheme {
                AccountCard(card(), onCopy = {}, onOpen = { opens++ }, onNextCode = {})
            }
        }
        compose.onNodeWithContentDescription("Edit account").performClick()
        assertEquals(1, opens)
    }

    @Test
    fun brandLogoIsRecognisedFromIssuer() {
        assertEquals("github", com.example.authenticator.ui.components.resolveBrand("GitHub", "letter")?.key)
        assertEquals(null, com.example.authenticator.ui.components.resolveBrand("My Bank", "letter"))
        assertEquals(null, com.example.authenticator.ui.components.resolveBrand("GitHub", "bank"))
    }

    @Test
    fun addAccountSheetOffersFourOptions() {
        var picked = ""
        compose.setContent {
            AuthenticatorTheme {
                com.example.authenticator.ui.components.ActionSheetDialog(
                    options = listOf("Scan QR Code", "Upload Photo", "Enter Manually", "Google Authenticator").map { label ->
                        label to { picked = label }
                    },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Upload Photo").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        compose.onNodeWithText("Google Authenticator").performClick()
        assertEquals("Google Authenticator", picked)
    }

    @Test
    fun lockScreenShowsUnlockAndErrors() {
        var unlocks = 0
        compose.setContent {
            AuthenticatorTheme { LockContent(message = "Too many attempts", unlocking = false, onUnlock = { unlocks++ }) }
        }
        compose.onNodeWithText("Authenticator is locked").assertIsDisplayed()
        compose.onNodeWithTag("lockMessage").assertIsDisplayed()
        compose.onNodeWithTag("unlock").performClick()
        assertEquals(1, unlocks)
    }

    @Test
    fun manualEntryShowsValidationErrorsAndAcceptsInput() {
        var saves = 0
        compose.setContent {
            var state by remember {
                mutableStateOf(ManualEntryState(errors = AccountInputErrors(secret = "Enter the setup key.")))
            }
            AuthenticatorTheme {
                ManualEntryForm(
                    state = state,
                    categories = emptyList(),
                    onChange = { transform -> state = state.transform() },
                    onSave = { saves++ },
                )
            }
        }
        compose.onNodeWithText("Enter the setup key.").assertIsDisplayed()
        compose.onNodeWithTag("issuer").performTextInput("GitHub")
        compose.onNodeWithText("GitHub").assertExists()
        compose.onNodeWithTag("save").performScrollTo().performClick()
        assertEquals(1, saves)
    }
}

package ru.pubchat.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.pubchat.app.core.crypto.PeerSafetyNumber
import ru.pubchat.app.core.crypto.SafetyNumberComparison
import ru.pubchat.app.ui.components.SafetyNumberDialog
import ru.pubchat.app.ui.theme.PubChatTheme

/** Actual display with synthetic already-computed public codes, no account/network or key store. */
@RunWith(AndroidJUnit4::class)
class SafetyNumberDialogTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun comparisonOnlyDisplaysMatchingContextAndNeverOffersVerificationMutation() {
        val code="87051 71076 66291 45315 97388 92126 12418 22704"
        val result=SafetyNumberComparison("owner","peer","local-device",listOf(PeerSafetyNumber("peer-device",code)))
        var shouldMixAccount=false
        compose.setContent {
            PubChatTheme(darkTheme=false) {
                SafetyNumberDialog("owner","peer",load={ done -> done(if (shouldMixAccount) result.copy(ownerUid="other") else result,null) },onDismiss={})
            }
        }
        compose.onNodeWithText(code).assertExists()
        compose.onNodeWithText("Не проверено",substring=true).assertExists()
        compose.onNodeWithText("Код совпал").assertDoesNotExist()
        compose.runOnIdle { shouldMixAccount=true }
        compose.onNodeWithText("Обновить").performClick()
        compose.onNodeWithText(code).assertDoesNotExist()
        compose.onNodeWithText("Диалог изменился. Откройте проверку заново.").assertExists()
    }
}

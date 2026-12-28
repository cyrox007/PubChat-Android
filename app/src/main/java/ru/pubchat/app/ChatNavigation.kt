package ru.pubchat.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** The top-level tabs are not a fake back stack. Only nested screens consume Back. */
internal fun appBackDestination(section: AppSection, personReturnSection: AppSection): AppSection? =
    when (section) {
        AppSection.SPACE -> AppSection.SPACES
        AppSection.MESSENGER_CHAT -> AppSection.MESSENGER
        AppSection.PERSON -> if (personReturnSection == AppSection.FRIENDSHIPS) AppSection.FRIENDSHIPS else AppSection.PEOPLE
        AppSection.FRIENDSHIPS -> AppSection.PEOPLE
        else -> null
    }

/** Let Android's IME consume its own Back before navigation changes the conversation. */
@Composable
internal fun NestedBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = enabled && !imeVisible, onBack = onBack)
}

/** Scaffold has already reserved/consumed its bars; consume only the remaining IME inset. */
internal fun Modifier.chatViewportInsets(padding: PaddingValues): Modifier =
    fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()

/**
 * Histories use reverseLayout (newest item is index zero) so the newest message
 * naturally stays against the composer during IME resize. Stable message keys
 * preserve an older reading position when new messages arrive.
 */
@Composable
internal fun rememberChatTimelineState(conversationKey: String?, newestMessageKey: String?): LazyListState {
    val state = remember(conversationKey) { LazyListState() }
    val nearOffset = with(LocalDensity.current) { 48.dp.roundToPx() }
    LaunchedEffect(conversationKey, newestMessageKey) {
        if (newestMessageKey != null && state.firstVisibleItemIndex <= 1 &&
            state.firstVisibleItemScrollOffset <= nearOffset) {
            state.scrollToItem(0)
        }
    }
    return state
}

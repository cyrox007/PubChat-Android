package ru.pubchat.app

import org.junit.Assert.*
import org.junit.Test

class ChatNavigationTest {
    @Test fun nestedDestinationsMatchExplicitNavigation() {
        assertEquals(AppSection.SPACES, appBackDestination(AppSection.SPACE, AppSection.PEOPLE))
        assertEquals(AppSection.MESSENGER, appBackDestination(AppSection.MESSENGER_CHAT, AppSection.PEOPLE))
        assertEquals(AppSection.PEOPLE, appBackDestination(AppSection.PERSON, AppSection.PEOPLE))
        assertEquals(AppSection.FRIENDSHIPS, appBackDestination(AppSection.PERSON, AppSection.FRIENDSHIPS))
        assertEquals(AppSection.PEOPLE, appBackDestination(AppSection.FRIENDSHIPS, AppSection.PEOPLE))
    }

    @Test fun rootsAreNotInterceptedAndUnexpectedPersonParentFailsSafely() {
        listOf(AppSection.SPACES, AppSection.PEOPLE, AppSection.MESSENGER,
            AppSection.NOTIFICATIONS, AppSection.PROFILE).forEach {
            assertNull(appBackDestination(it, AppSection.FRIENDSHIPS))
        }
        assertEquals(AppSection.PEOPLE, appBackDestination(AppSection.PERSON, AppSection.PERSON))
    }
}

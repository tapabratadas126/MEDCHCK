package com.mediwell.app

import com.mediwell.app.data.preferences.OnboardingStore
import com.mediwell.app.ui.navigation.Screen
import com.mediwell.app.ui.navigation.StartDestinationResolver
import com.mediwell.app.ui.navigation.StartupAuthState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartDestinationResolverTest {

    private class FakeOnboardingStore(
        initialUsers: Set<String> = emptySet()
    ) : OnboardingStore {
        val users = initialUsers.toMutableSet()

        override suspend fun hasSeenOnboarding(userId: String): Boolean = userId in users

        override suspend fun markOnboardingSeen(userId: String) {
            users.add(userId)
        }
    }

    @Test
    fun loadingAuthStateDoesNotDefaultToOnboardingOrAuth() = runBlocking {
        val store = FakeOnboardingStore()
        val resolver = StartDestinationResolver(
            onboardingStore = store,
            hasRemoteOnboarding = { false },
            markRemoteOnboarding = {}
        )

        val route = resolver.resolveStartRoute(StartupAuthState.Loading)
        assertNull("Start route must remain null while session is loading", route)
    }

    @Test
    fun unauthenticatedStateRoutesToAuth() = runBlocking {
        val store = FakeOnboardingStore()
        val resolver = StartDestinationResolver(
            onboardingStore = store,
            hasRemoteOnboarding = { false },
            markRemoteOnboarding = {}
        )

        val route = resolver.resolveStartRoute(StartupAuthState.Unauthenticated)
        assertEquals(Screen.Auth.route, route)
    }

    @Test
    fun locallyOnboardedUserRoutesDirectlyToDashboardWithoutRemoteCall() = runBlocking {
        val userId = "11111111-1111-1111-1111-111111111111"
        val store = FakeOnboardingStore(setOf(userId))
        var remoteCalls = 0
        val resolver = StartDestinationResolver(
            onboardingStore = store,
            hasRemoteOnboarding = {
                remoteCalls++
                false
            },
            markRemoteOnboarding = {}
        )

        val route = resolver.resolveStartRoute(StartupAuthState.Authenticated(userId))
        assertEquals(Screen.Dashboard.route, route)
        assertEquals(0, remoteCalls)
    }

    @Test
    fun remotelyOnboardedUserCachesLocallyAndRoutesToDashboard() = runBlocking {
        val userId = "22222222-2222-2222-2222-222222222222"
        val store = FakeOnboardingStore()
        val resolver = StartDestinationResolver(
            onboardingStore = store,
            hasRemoteOnboarding = { it == userId },
            markRemoteOnboarding = {}
        )

        val route = resolver.resolveStartRoute(StartupAuthState.Authenticated(userId))
        assertEquals(Screen.Dashboard.route, route)
        assertTrue("Remote onboarding status should be cached locally", store.hasSeenOnboarding(userId))
    }

    @Test
    fun newAuthenticatedUserRoutesToOnboarding() = runBlocking {
        val userId = "33333333-3333-3333-3333-333333333333"
        val store = FakeOnboardingStore()
        val resolver = StartDestinationResolver(
            onboardingStore = store,
            hasRemoteOnboarding = { false },
            markRemoteOnboarding = {}
        )

        val route = resolver.resolveStartRoute(StartupAuthState.Authenticated(userId))
        assertEquals(Screen.Onboarding.route, route)
        assertFalse(store.hasSeenOnboarding(userId))
    }

    @Test
    fun markOnboardingCompletedPersistsLocallyEvenIfRemoteSyncFails() = runBlocking {
        val userId = "44444444-4444-4444-4444-444444444444"
        val store = FakeOnboardingStore()
        val resolver = StartDestinationResolver(
            onboardingStore = store,
            hasRemoteOnboarding = { false },
            markRemoteOnboarding = { error("Simulated network failure") }
        )

        resolver.markOnboardingCompleted(userId)

        assertTrue(store.hasSeenOnboarding(userId))
        assertEquals(Screen.Dashboard.route, resolver.resolvePostAuthRoute(userId))
    }
}

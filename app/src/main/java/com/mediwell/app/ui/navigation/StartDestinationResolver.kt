package com.mediwell.app.ui.navigation

import com.mediwell.app.data.preferences.OnboardingStore

/**
 * Represents the authentication state used to gate protected navigation destinations.
 * [Loading] indicates that a persisted session is still being restored from storage.
 */
sealed interface StartupAuthState {
    data object Loading : StartupAuthState
    data class Authenticated(val userId: String) : StartupAuthState
    data object Unauthenticated : StartupAuthState
}

/**
 * Resolves the initial NavHost start destination and post-login destination using
 * persisted local onboarding state with a remote profile fallback.
 */
class StartDestinationResolver(
    private val onboardingStore: OnboardingStore,
    private val hasRemoteOnboarding: suspend (String) -> Boolean,
    private val markRemoteOnboarding: suspend (String) -> Unit
) {
    /**
     * Returns whether [userId] has completed onboarding, checking local DataStore first
     * and caching remote Supabase state locally when present.
     */
    suspend fun hasCompletedOnboarding(userId: String): Boolean {
        if (onboardingStore.hasSeenOnboarding(userId)) {
            return true
        }
        val remoteSeen = runCatching { hasRemoteOnboarding(userId) }.getOrDefault(false)
        if (remoteSeen) {
            onboardingStore.markOnboardingSeen(userId)
        }
        return remoteSeen
    }

    /**
     * Resolves the start route once [authState] has finished loading, or returns `null`
     * while the session is still initializing.
     */
    suspend fun resolveStartRoute(authState: StartupAuthState): String? {
        return when (authState) {
            StartupAuthState.Loading -> null
            StartupAuthState.Unauthenticated -> Screen.Auth.route
            is StartupAuthState.Authenticated -> resolvePostAuthRoute(authState.userId)
        }
    }

    /**
     * Returns the route an authenticated user should land on ([Screen.Dashboard] or [Screen.Onboarding]).
     */
    suspend fun resolvePostAuthRoute(userId: String): String {
        return if (hasCompletedOnboarding(userId)) {
            Screen.Dashboard.route
        } else {
            Screen.Onboarding.route
        }
    }

    /**
     * Persists onboarding completion locally immediately and syncs to the remote profile best-effort.
     */
    suspend fun markOnboardingCompleted(userId: String) {
        onboardingStore.markOnboardingSeen(userId)
        runCatching { markRemoteOnboarding(userId) }
    }
}

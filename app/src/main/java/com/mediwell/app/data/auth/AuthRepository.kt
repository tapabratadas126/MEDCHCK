package com.mediwell.app.data.auth

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.mediwell.app.data.client.SupabaseClientProvider
import com.mediwell.app.ui.navigation.StartupAuthState
import com.mediwell.app.util.AppResult
import com.mediwell.app.util.Config
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class UserSession(
    val userId: String,
    val email: String?,
    val displayName: String?,
    val isAnonymous: Boolean = false
)

class AuthRepository(private val context: Context) {
    private val tag = "AuthRepository"
    private val supabaseAuth = SupabaseClientProvider.auth
    private val credentialManager = CredentialManager.create(context)

    // Flow of session state
    val sessionStatus: Flow<SessionStatus> = supabaseAuth.sessionStatus

    val currentUserSession: Flow<UserSession?> = supabaseAuth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Authenticated -> {
                val user = status.session.user
                if (user != null && user.id.isValidUuid()) {
                    UserSession(
                        userId = user.id,
                        email = user.email,
                        displayName = user.email ?: "Authenticated User"
                    )
                } else null
            }
            else -> null
        }
    }

    /**
     * Observes Supabase session status without treating [SessionStatus.Initializing]
     * as logged-out, preventing premature redirects during process/Activity restoration.
     */
    fun observeAuthState(): Flow<StartupAuthState> = supabaseAuth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Initializing -> StartupAuthState.Loading
            is SessionStatus.Authenticated -> {
                val userId = status.session.user?.id?.takeIf { it.isValidUuid() }
                if (userId != null) StartupAuthState.Authenticated(userId)
                else StartupAuthState.Unauthenticated
            }
            is SessionStatus.RefreshFailure -> {
                val fallbackUserId = getCurrentUserId()
                if (fallbackUserId != null) StartupAuthState.Authenticated(fallbackUserId)
                else StartupAuthState.Unauthenticated
            }
            is SessionStatus.NotAuthenticated -> StartupAuthState.Unauthenticated
        }
    }

    /**
     * Synchronous snapshot for initial Compose state on Activity recreation.
     */
    fun currentAuthStateSnapshot(): StartupAuthState {
        val userId = getCurrentUserId()
        if (userId != null) return StartupAuthState.Authenticated(userId)
        val status = (supabaseAuth.sessionStatus as? StateFlow<*>)?.value as? SessionStatus
        return when (status) {
            is SessionStatus.NotAuthenticated -> StartupAuthState.Unauthenticated
            is SessionStatus.Authenticated -> status.session.user?.id?.takeIf { it.isValidUuid() }
                ?.let { StartupAuthState.Authenticated(it) } ?: StartupAuthState.Unauthenticated
            else -> StartupAuthState.Loading
        }
    }

    /**
     * Get the current active user ID for database operations.
     */
    fun getCurrentUserId(): String? = supabaseAuth.currentUserOrNull()?.id?.takeIf { it.isValidUuid() }

    /**
     * Authenticates an existing user using Supabase Email + Password.
     */
    suspend fun signInWithEmail(email: String, password: String): AppResult<UserSession> {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isBlank()) {
            return AppResult.Error("Please enter both email and password")
        }

        try {
            if (!Config.isSupabaseConfigured) {
                return AppResult.Error("Supabase is not configured. Please set SUPABASE_URL and SUPABASE_ANON_KEY.")
            }

            supabaseAuth.signInWith(Email) {
                this.email = cleanEmail
                this.password = password
            }

            val user = supabaseAuth.currentUserOrNull()
            return if (user != null) {
                AppResult.Success(
                    UserSession(
                        userId = user.id,
                        email = user.email,
                        displayName = user.email ?: "Authenticated User"
                    )
                )
            } else {
                AppResult.Error("Sign in completed but user profile was null")
            }
        } catch (e: Exception) {
            Log.e(tag, "Supabase email sign in error: ${e.message}", e)
            val friendlyMessage = when {
                e.message?.contains("Invalid login credentials", ignoreCase = true) == true ->
                    "Invalid email or password. Please verify and try again."
                e.message?.contains("Email not confirmed", ignoreCase = true) == true ->
                    "Please confirm your email address before logging in."
                e.message?.contains("email rate limit exceeded", ignoreCase = true) == true ||
                    e.message?.contains("over_email_send_rate_limit", ignoreCase = true) == true ->
                    "Too many confirmation emails have been requested. Please wait before trying again. If this keeps happening, the account email provider needs attention."
                else -> e.localizedMessage ?: "Failed to sign in. Please try again."
            }
            return AppResult.Error(friendlyMessage, e)
        }
    }

    /**
     * Registers a new user with Supabase Auth using Email + Password.
     */
    suspend fun signUpWithEmail(email: String, password: String): AppResult<UserSession> {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isBlank()) {
            return AppResult.Error("Please enter both email and password")
        }
        if (password.length < 6) {
            return AppResult.Error("Password must be at least 6 characters")
        }

        try {
            if (!Config.isSupabaseConfigured) {
                return AppResult.Error("Supabase is not configured. Please set SUPABASE_URL and SUPABASE_ANON_KEY.")
            }

            supabaseAuth.signUpWith(Email) {
                this.email = cleanEmail
                this.password = password
            }

            val user = supabaseAuth.currentUserOrNull()
            return if (user != null) {
                AppResult.Success(
                    UserSession(
                        userId = user.id,
                        email = user.email,
                        displayName = user.email ?: cleanEmail
                    )
                )
            } else {
                // Supabase might have sent a confirmation email if email confirmation is enabled
                AppResult.Success(
                    UserSession(
                        userId = "pending_confirmation",
                        email = cleanEmail,
                        displayName = cleanEmail
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(tag, "Supabase email sign up error: ${e.message}", e)
            val friendlyMessage = when {
                e.message?.contains("User already registered", ignoreCase = true) == true ->
                    "An account with this email already exists. Please sign in instead."
                e.message?.contains("Password should be", ignoreCase = true) == true ->
                    "Password is too weak. Please use at least 6 characters."
                e.message?.contains("email rate limit exceeded", ignoreCase = true) == true ||
                    e.message?.contains("over_email_send_rate_limit", ignoreCase = true) == true ->
                    "Too many confirmation emails have been requested. Please wait before trying again. If this keeps happening, the account email provider needs attention."
                else -> e.localizedMessage ?: "Failed to create account. Please try again."
            }
            return AppResult.Error(friendlyMessage, e)
        }
    }

    /**
     * Initiates Google Sign-In using Android's modern Credential Manager API.
     * Passes the ID token to Supabase Auth GoTrue.
     */
    suspend fun signInWithGoogle(serverClientId: String? = null): AppResult<UserSession> {
        try {
            if (!Config.isSupabaseConfigured) {
                return AppResult.Error("Supabase authentication is not configured. Sign-in is unavailable right now.")
            }

            // If a Google Web Client ID is available, use Credential Manager
            if (!serverClientId.isNullOrBlank()) {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(serverClientId)
                    .setAutoSelectEnabled(false)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val result = credentialManager.getCredential(context = context, request = request)
                val credential = result.credential

                if (credential is androidx.credentials.CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleIdTokenCredential.idToken

                    // Sign in to Supabase with Google ID Token
                    supabaseAuth.signInWith(IDToken) {
                        this.idToken = idToken
                        this.provider = Google
                    }

                    val user = supabaseAuth.currentUserOrNull()
                    return if (user != null) {
                        AppResult.Success(
                            UserSession(
                                userId = user.id,
                                email = user.email,
                                displayName = user.userMetadata?.get("full_name")?.toString()?.replace("\"", "")
                            )
                        )
                    } else {
                        AppResult.Error("Supabase authentication succeeded but user was null")
                    }
                }
            }

            // Fallback for demo/development when Web Client ID is not yet provisioned in Google Cloud Console
            return AppResult.Error("Google Sign-In is not configured for this app yet. Please sign in with email and password.")
        } catch (e: GetCredentialException) {
            Log.e(tag, "Credential Manager error: ${e.message}", e)
            return AppResult.Error("Google Sign-In failed: ${e.message}", e)
        } catch (e: Exception) {
            Log.e(tag, "Google Sign-In exception: ${e.message}", e)
            return AppResult.Error("Authentication error: ${e.localizedMessage ?: "Unknown error"}", e)
        }
    }

    suspend fun signOut() {
        try {
            if (Config.isSupabaseConfigured) {
                supabaseAuth.signOut()
            }
        } catch (e: Exception) {
            Log.e(tag, "Sign out error: ${e.message}")
        }
    }

    private fun String.isValidUuid(): Boolean = runCatching {
        UUID.fromString(this).toString().equals(this, ignoreCase = true)
    }.getOrDefault(false)
}

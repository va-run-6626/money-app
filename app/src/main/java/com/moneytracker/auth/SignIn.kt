package com.moneytracker.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.moneytracker.BuildConfig

/** The name and picture, and nothing else. No token is kept, because nothing needs one. */
data class Profile(val name: String, val pictureUri: String?)

sealed interface SignInOutcome {
    data class Success(val profile: Profile) : SignInOutcome

    /** The sheet was dismissed. Not an error: the name field is right there. */
    data object Cancelled : SignInOutcome

    /** No client id in this build, no Google account on the phone, no Play Services. */
    data class Unavailable(val reason: String) : SignInOutcome

    data class Failed(val reason: String) : SignInOutcome
}

/**
 * Signing in is the only thing this app ever sends, so it sits behind one small interface:
 * everything above it works the same whether Google is available or not, and the fallback —
 * typing your name — is a first-class path rather than an error state.
 */
interface SignIn {
    /** False when this build has no OAuth client id, which is the usual case for a sideload. */
    val isConfigured: Boolean

    suspend fun signIn(activity: Activity): SignInOutcome
}

class GoogleSignIn(
    context: Context,
    private val webClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID,
) : SignIn {

    private val credentials = CredentialManager.create(context.applicationContext)

    override val isConfigured: Boolean get() = webClientId.isNotBlank()

    override suspend fun signIn(activity: Activity): SignInOutcome {
        if (!isConfigured) {
            return SignInOutcome.Unavailable(
                "This build has no Google client id, so type your name instead.",
            )
        }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        return try {
            val response = credentials.getCredential(activity, request)
            val credential = response.credential
            if (
                credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                val name = google.displayName?.takeIf { it.isNotBlank() }
                    ?: google.givenName?.takeIf { it.isNotBlank() }
                    ?: google.id.substringBefore('@')
                SignInOutcome.Success(Profile(name, google.profilePictureUri?.toString()))
            } else {
                SignInOutcome.Failed("That credential was not a Google account.")
            }
        } catch (e: GetCredentialCancellationException) {
            SignInOutcome.Cancelled
        } catch (e: NoCredentialException) {
            SignInOutcome.Unavailable("No Google account on this phone. Type your name instead.")
        } catch (e: GetCredentialException) {
            SignInOutcome.Failed(e.message ?: "Google sign-in did not complete.")
        }
    }
}

/** For builds and tests with no Google at all. Keeps the name field as the only path. */
object NoSignIn : SignIn {
    override val isConfigured: Boolean = false
    override suspend fun signIn(activity: Activity): SignInOutcome =
        SignInOutcome.Unavailable("Google sign-in is switched off in this build.")
}

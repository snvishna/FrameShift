package io.github.snvishna.frameshift.data.photos

import android.app.Activity
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

sealed class GoogleAuthOutcome {
    data class TokenReady(val accessToken: String) : GoogleAuthOutcome()
    data class NeedsConsent(val intentSenderRequest: IntentSenderRequest) : GoogleAuthOutcome()
    data class Error(val message: String) : GoogleAuthOutcome()
}

class GooglePhotosAuthManager {

    private val requestedScopes = listOf(Scope(GooglePhotosApiFactory.PICKER_SCOPE))

    fun requestPickerAuthorization(
        activity: Activity,
        onOutcome: (GoogleAuthOutcome) -> Unit
    ) {
        val request = AuthorizationRequest.Builder()
            .setRequestedScopes(requestedScopes)
            .build()

        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        val senderRequest = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        onOutcome(GoogleAuthOutcome.NeedsConsent(senderRequest))
                    } else {
                        onOutcome(GoogleAuthOutcome.Error("Google authorization required, but no consent prompt was provided."))
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onOutcome(GoogleAuthOutcome.TokenReady(token))
                    } else {
                        onOutcome(GoogleAuthOutcome.Error("No OAuth access token returned by Google Play Services."))
                    }
                }
            }
            .addOnFailureListener { error ->
                val code = (error as? ApiException)?.statusCode
                val friendly = when (code) {
                    10 -> "Google Cloud OAuth client (SHA-1) is not configured for this build yet. You can still import Google Photos albums instantly using the built-in Cloud Photo Picker below."
                    7 -> "Network unavailable. Check your internet connection and try again."
                    12501 -> "Google sign-in was cancelled."
                    else -> "Could not connect to Google Photos API (${error.localizedMessage ?: "status $code"}). You can also use the built-in Cloud Photo Picker below."
                }
                onOutcome(GoogleAuthOutcome.Error(friendly))
            }
    }

    fun parseAuthorizationIntent(activity: Activity, data: Intent?): GoogleAuthOutcome {
        if (data == null) {
            return GoogleAuthOutcome.Error("Google authorization was cancelled.")
        }
        return try {
            val result = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                GoogleAuthOutcome.TokenReady(token)
            } else {
                GoogleAuthOutcome.Error("Google did not return an access token.")
            }
        } catch (e: ApiException) {
            GoogleAuthOutcome.Error("Google Photos authorization failed (code ${e.statusCode}).")
        } catch (e: Exception) {
            GoogleAuthOutcome.Error("Unable to complete Google Photos sign-in.")
        }
    }
}

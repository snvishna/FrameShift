package io.github.snvishna.frameshift.data.photos

import android.app.Activity
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import io.github.snvishna.frameshift.R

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
                        onOutcome(GoogleAuthOutcome.Error(activity.getString(R.string.error_google_auth_no_consent_prompt)))
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onOutcome(GoogleAuthOutcome.TokenReady(token))
                    } else {
                        onOutcome(GoogleAuthOutcome.Error(activity.getString(R.string.error_google_auth_no_token_play_services)))
                    }
                }
            }
            .addOnFailureListener { error ->
                val code = (error as? ApiException)?.statusCode
                val friendly = when (code) {
                    10 -> activity.getString(R.string.error_google_auth_not_configured)
                    7 -> activity.getString(R.string.error_google_auth_network)
                    12501 -> activity.getString(R.string.error_google_auth_sign_in_cancelled)
                    else -> activity.getString(
                        R.string.error_google_auth_connect_failed,
                        error.localizedMessage ?: activity.getString(R.string.error_google_auth_status_code, code.toString())
                    )
                }
                onOutcome(GoogleAuthOutcome.Error(friendly))
            }
    }

    fun parseAuthorizationIntent(activity: Activity, data: Intent?): GoogleAuthOutcome {
        if (data == null) {
            return GoogleAuthOutcome.Error(activity.getString(R.string.error_google_auth_cancelled))
        }
        return try {
            val result = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                GoogleAuthOutcome.TokenReady(token)
            } else {
                GoogleAuthOutcome.Error(activity.getString(R.string.error_google_auth_no_token))
            }
        } catch (e: ApiException) {
            GoogleAuthOutcome.Error(activity.getString(R.string.error_google_auth_failed_code, e.statusCode))
        } catch (e: Exception) {
            GoogleAuthOutcome.Error(activity.getString(R.string.error_google_auth_sign_in_failed))
        }
    }
}

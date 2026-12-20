package de.eli.bildercloudsave

import cloud.securelink.backup.R

import android.app.Activity
import android.content.Context
import android.util.Log
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.ISingleAccountPublicClientApplication
import com.microsoft.identity.client.IPublicClientApplication
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.SilentAuthenticationCallback
import com.microsoft.identity.client.exception.MsalException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.io.File

class AuthManager(private val context: Context) {
    private val scopes = arrayOf("Files.ReadWrite", "Contacts.ReadWrite")
    private var app: ISingleAccountPublicClientApplication? = null

    fun reset() {
        app = null
        try {
            File(context.cacheDir, "msal_config.json").delete()
        } catch (error: Exception) {
            Log.w("CloudLinkAuth", "Could not delete stale MSAL configuration", error)
        }
    }

    suspend fun clearCachedAccount() {
        try {
            signOut()
        } catch (error: Exception) {
            Log.w("CloudLinkAuth", "Could not sign out stale broker account", error)
        } finally {
            reset()
        }
    }

    suspend fun client(): ISingleAccountPublicClientApplication {
        app?.let { return it }
        val config = AppConfigurationManager.load(context)
        if (!config.isComplete) {
            throw IllegalStateException(context.getString(R.string.configuration_missing))
        }
        val redirectUri = "msauth://cloud.securelink.backup/CLHkWmkdQbkUs86sSD6T6VwNfr4%3D"
        val msalJson = JSONObject()
            .put("client_id", config.clientId)
            .put("authorization_user_agent", "DEFAULT")
            .put("redirect_uri", redirectUri)
            .put("broker_redirect_uri_registered", true)
            .put("account_mode", "SINGLE")
            .put("authorities", org.json.JSONArray().put(
                JSONObject()
                    .put("type", "AAD")
                    .put("default", true)
                    .put("audience", JSONObject()
                        .put("type", "AzureADMyOrg")
                        .put("tenant_id", config.tenantId))
            ))
        val configFile = try {
            val file = File(context.cacheDir, "msal_config.json")
            file.writeText(msalJson.toString())
            file
        } catch (error: Exception) {
            throw IllegalStateException(context.getString(R.string.configuration_missing), error)
        }
        return suspendCancellableCoroutine { continuation ->
            PublicClientApplication.createSingleAccountPublicClientApplication(
                context,
                configFile,
                object : IPublicClientApplication.ISingleAccountApplicationCreatedListener {
                    override fun onCreated(application: ISingleAccountPublicClientApplication) {
                        app = application
                        continuation.resume(application)
                    }

                    override fun onError(exception: MsalException) {
                        continuation.resumeWithException(exception)
                    }
                }
            )
        }
    }

    suspend fun currentAccount(): com.microsoft.identity.client.IAccount? =
        currentAccountIn(client())

    suspend fun signIn(activity: Activity): IAuthenticationResult =
        client().let { application ->
            val existing = try {
                currentAccountIn(application)
            } catch (_: Exception) {
                null
            }
            if (existing != null) {
                try {
                    return suspendCancellableCoroutine<IAuthenticationResult> { continuation ->
                    application.acquireTokenSilentAsync(
                        scopes,
                        "https://login.microsoftonline.com/${AppConfigurationManager.load(context).tenantId}",
                        object : SilentAuthenticationCallback {
                            override fun onSuccess(result: IAuthenticationResult) =
                                continuation.resume(result)
                            override fun onError(error: MsalException) =
                                continuation.resumeWithException(error)
                        }
                    )
                    }
                } catch (error: Exception) {
                    Log.w("CloudLinkAuth", "Silent account token expired; starting interactive login", error)
                    reset()
                    try {
                        signOut()
                    } catch (signOutError: Exception) {
                        Log.w("CloudLinkAuth", "Could not remove stale account before interactive login", signOutError)
                    } finally {
                        reset()
                    }
                }
            }
            val freshApplication = client()
            suspendCancellableCoroutine { continuation ->
                freshApplication.signIn(activity, null, scopes, object : AuthenticationCallback {
                    override fun onSuccess(authenticationResult: IAuthenticationResult) =
                        continuation.resume(authenticationResult)
                    override fun onError(exception: MsalException) =
                        continuation.resumeWithException(exception)
                    override fun onCancel() =
                                continuation.resumeWithException(
                                    IllegalStateException(context.getString(R.string.sign_in_cancelled))
                                )
                })
            }
        }

    suspend fun accessToken(): String =
        client().let { application ->
            suspendCancellableCoroutine { continuation ->
                val tenantId = AppConfigurationManager.load(context).tenantId
                application.acquireTokenSilentAsync(
                    scopes,
                    "https://login.microsoftonline.com/$tenantId",
                    object : SilentAuthenticationCallback {
                        override fun onSuccess(authenticationResult: IAuthenticationResult) =
                            continuation.resume(authenticationResult.accessToken)
                        override fun onError(exception: MsalException) =
                            continuation.resumeWithException(exception)
                    }
                )
            }
        }

    suspend fun signOut(): Unit =
        client().let { application ->
            suspendCancellableCoroutine { continuation ->
                application.signOut(object : ISingleAccountPublicClientApplication.SignOutCallback {
                    override fun onSignOut() = continuation.resume(Unit)
                    override fun onError(exception: MsalException) =
                        continuation.resumeWithException(exception)
                }
                )
            }
        }
}

internal suspend fun currentAccountIn(
    application: ISingleAccountPublicClientApplication
): com.microsoft.identity.client.IAccount? =
    suspendCancellableCoroutine { continuation ->
        application.getCurrentAccountAsync(
            object : ISingleAccountPublicClientApplication.CurrentAccountCallback {
                override fun onAccountLoaded(activeAccount: com.microsoft.identity.client.IAccount?) =
                    continuation.resume(activeAccount)
                // MSAL also calls onAccountLoaded after reporting a change.
                override fun onAccountChanged(
                    priorAccount: com.microsoft.identity.client.IAccount?,
                    currentAccount: com.microsoft.identity.client.IAccount?
                ) = Unit
                override fun onError(error: MsalException) =
                    continuation.resumeWithException(error)
            }
        )
    }

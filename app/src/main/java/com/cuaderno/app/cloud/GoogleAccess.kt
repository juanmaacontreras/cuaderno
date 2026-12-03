package com.cuaderno.app.cloud

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

/** Getting a token to write to his Drive: Google's own, through the tablet's Play services. */
interface Access {
    sealed class Token {
        class Ok(val value: String) : Token()
        /** He has to connect again (never connected, or the permission was taken back). */
        object Connect : Token()
        /** No answer (no internet, Play services busy): try again at the next moment. */
        object Failed : Token()
    }

    /** A token without showing anything. Off the main thread. */
    fun token(): Token

    /** Asks for the permission: may open Google's own screens (choose the account, allow). */
    fun connect(activity: Activity, done: (Boolean) -> Unit)

    /** Google's screens came back to the activity with [data]: whether the permission was given. */
    fun connected(data: Intent?): Boolean
}

/**
 * The permission is `drive.file`: only the files Cuaderno makes. Google recognises the app by
 * its package and signature (an "Android" credential in his Google Cloud project): no key here.
 * Claude's deliveries (phase 7) need [READ] too, asked for apart ([forClaude]), with its own
 * [code], so the page and the backup keep working until he allows it.
 */
class GoogleAccess(private val context: Context, private val scopes: List<String> = listOf(DriveNow.SCOPE),
                   private val code: Int = REQUEST) : Access {
    private val client get() = Identity.getAuthorizationClient(context)
    private fun request() = AuthorizationRequest.builder().setRequestedScopes(scopes.map { Scope(it) }).build()

    override fun token(): Access.Token = try {
        val result = Tasks.await(client.authorize(request()), 20, TimeUnit.SECONDS)
        val token = result.accessToken
        if (result.hasResolution() || token == null) Access.Token.Connect else Access.Token.Ok(token)
    } catch (e: Exception) {
        Access.Token.Failed
    }

    override fun connect(activity: Activity, done: (Boolean) -> Unit) {
        client.authorize(request())
            .addOnSuccessListener { result ->
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    try {
                        @Suppress("DEPRECATION")
                        activity.startIntentSenderForResult(pending.intentSender, code, null, 0, 0, 0)
                    } catch (e: Exception) {
                        done(false)
                    }
                } else {
                    done(result.accessToken != null)
                }
            }
            .addOnFailureListener { done(false) }
    }

    override fun connected(data: Intent?): Boolean = try {
        client.getAuthorizationResultFromIntent(data).accessToken != null
    } catch (e: Exception) {
        false
    }

    companion object {
        const val REQUEST = 7406
        const val READ_REQUEST = 7407
        /** Reading the whole Drive, to see the files Claude's connector makes (it cannot write into the app's, nor the app see its). */
        const val READ = "https://www.googleapis.com/auth/drive.readonly"

        fun forClaude(context: Context) = GoogleAccess(context, listOf(DriveNow.SCOPE, READ), READ_REQUEST)
    }
}

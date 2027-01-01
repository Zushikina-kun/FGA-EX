package io.github.fate_grand_automata.util

import io.github.fate_grand_automata.prefs.core.PrefsCore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GitHubBackupService @Inject constructor(private val prefsCore: PrefsCore) {
    sealed class ConnectionResult {
        object Connected : ConnectionResult()
        object TokenError : ConnectionResult()
        object NotFound : ConnectionResult()
        data class NetworkError(val message: String) : ConnectionResult()
    }

    data class RemoteConfigEntry(val name: String, val sha: String, val downloadUrl: String)

    private fun buildClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun baseUrl(): String {
        val account = prefsCore.githubBackupAccount.get()
        val repo = prefsCore.githubBackupRepo.get()
        return "https://api.github.com/repos/$account/$repo/contents/fga-configs"
    }

    private fun authHeader(): String = "token ${prefsCore.githubBackupToken.get()}"

    fun testConnection(): ConnectionResult = try {
        val client = buildClient()
        val request = Request.Builder()
            .url(baseUrl())
            .header("Authorization", authHeader())
            .header("Accept", "application/vnd.github.v3+json")
            .get()
            .build()

        val response = client.newCall(request).execute()
        when (response.code) {
            200, 201 -> ConnectionResult.Connected
            404 -> ConnectionResult.NotFound
            401, 403 -> ConnectionResult.TokenError
            else -> ConnectionResult.NetworkError("HTTP ${response.code}")
        }
    } catch (e: IOException) {
        ConnectionResult.NetworkError(e.message ?: "network error")
    }

    fun listRemoteConfigs(): List<RemoteConfigEntry> {
        return try {
            val client = buildClient()
            val request = Request.Builder()
                .url(baseUrl())
                .header("Authorization", authHeader())
                .header("Accept", "application/vnd.github.v3+json")
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return emptyList()

            val body = response.body?.string() ?: return emptyList()
            val arr = JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.getString("name")
                    if (!name.endsWith(".fga")) continue
                    val sha = obj.getString("sha")
                    val downloadUrl = obj.getString("download_url")
                    add(RemoteConfigEntry(name.removeSuffix(".fga"), sha, downloadUrl))
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "GitHubBackup: listRemoteConfigs failed")
            emptyList()
        }
    }

    fun uploadConfig(id: String, contentBytes: ByteArray, existingSha: String? = null): Boolean = try {
        val client = buildClient()
        val encoded = Base64.getEncoder().encodeToString(contentBytes)
        val json = JSONObject().apply {
            put("message", if (existingSha != null) "Update config $id" else "Add config $id")
            put("content", encoded)
            if (existingSha != null) put("sha", existingSha)
        }
        val body = json.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("${baseUrl()}/$id.fga")
            .header("Authorization", authHeader())
            .header("Accept", "application/vnd.github.v3+json")
            .put(body)
            .build()

        val response = client.newCall(request).execute()
        response.isSuccessful
    } catch (e: Exception) {
        Timber.w(e, "GitHubBackup: uploadConfig failed for $id")
        false
    }

    fun downloadConfig(id: String): ByteArray? {
        return try {
            val client = buildClient()
            val request = Request.Builder()
                .url("${baseUrl()}/$id.fga")
                .header("Authorization", authHeader())
                .header("Accept", "application/vnd.github.v3.raw")
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return null
            response.body?.bytes()
        } catch (e: Exception) {
            Timber.w(e, "GitHubBackup: downloadConfig failed for $id")
            null
        }
    }

    fun deleteRemoteConfig(id: String, sha: String): Boolean = try {
        val client = buildClient()
        val json = JSONObject().apply {
            put("message", "Delete config $id")
            put("sha", sha)
        }
        val body = json.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("${baseUrl()}/$id.fga")
            .header("Authorization", authHeader())
            .header("Accept", "application/vnd.github.v3+json")
            .delete(body)
            .build()

        val response = client.newCall(request).execute()
        response.isSuccessful
    } catch (e: Exception) {
        Timber.w(e, "GitHubBackup: deleteRemoteConfig failed for $id")
        false
    }
}

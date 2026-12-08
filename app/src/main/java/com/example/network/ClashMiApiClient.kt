package com.example.network

import com.example.data.model.ClashAutoSwitchSettings
import com.example.data.model.ClashLastSwitchEvent
import com.example.data.model.ClashProxyGroup
import com.example.data.model.ClashSwitchRule
import com.example.data.model.ClashSwitchTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * HTTP REST client for Clash Mi / Mihomo External Controller API (default: http://127.0.0.1:9090).
 *
 * Uses standard Mihomo endpoints:
 * - GET /version
 * - GET /proxies
 * - PUT /proxies/{encodedGroupName}  body: {"name":"<proxy>"}
 * - DELETE /connections (optional, resets stuck sockets on switch)
 */
class ClashMiApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    sealed interface FetchGroupsResult {
        data class Success(
            val coreVersion: String,
            val groups: List<ClashProxyGroup>,
        ) : FetchGroupsResult

        data class Failure(val reason: String) : FetchGroupsResult
    }

    suspend fun fetchVersionAndGroups(
        apiUrl: String,
        secret: String,
    ): FetchGroupsResult = withContext(Dispatchers.IO) {
        val baseUrl = ClashAutoSwitchSettings.normalizeApiUrl(apiUrl)
        if (!ClashAutoSwitchSettings.isValidApiUrl(baseUrl)) {
            return@withContext FetchGroupsResult.Failure("Некорректный адрес API")
        }

        val versionText = try {
            val versionReq = buildRequest("$baseUrl/version", secret).get().build()
            client.newCall(versionReq).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext FetchGroupsResult.Failure("Неверный Secret (HTTP ${resp.code})")
                }
                if (!resp.isSuccessful) {
                    return@withContext FetchGroupsResult.Failure("Clash API HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                parseVersionLabel(body)
            }
        } catch (_: ConnectException) {
            return@withContext FetchGroupsResult.Failure(
                "Нет связи с $baseUrl. Проверьте, что Clash Mi запущен и External Controller включён."
            )
        } catch (_: SocketTimeoutException) {
            return@withContext FetchGroupsResult.Failure("Таймаут подключения к $baseUrl")
        } catch (e: IOException) {
            return@withContext FetchGroupsResult.Failure(
                e.localizedMessage ?: "Ошибка подключения к Clash API"
            )
        }

        try {
            val proxiesReq = buildRequest("$baseUrl/proxies", secret).get().build()
            client.newCall(proxiesReq).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext FetchGroupsResult.Failure("Неверный Secret (HTTP ${resp.code})")
                }
                if (!resp.isSuccessful) {
                    return@withContext FetchGroupsResult.Failure("Ошибка /proxies: HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val groups = parseSelectorGroups(body)
                FetchGroupsResult.Success(
                    coreVersion = versionText,
                    groups = groups,
                )
            }
        } catch (e: Exception) {
            FetchGroupsResult.Failure(e.localizedMessage ?: "Не удалось прочитать группы прокси")
        }
    }

    suspend fun applyRules(
        settings: ClashAutoSwitchSettings,
        target: ClashSwitchTarget,
    ): ClashLastSwitchEvent = withContext(Dispatchers.IO) {
        val validRules = settings.rules.filter { it.isValid() }
        if (validRules.isEmpty()) {
            return@withContext ClashLastSwitchEvent(
                target = target,
                appliedCount = 0,
                totalCount = 0,
                success = false,
                summary = "Не добавлено ни одного правила групп",
            )
        }

        val baseUrl = ClashAutoSwitchSettings.normalizeApiUrl(settings.apiUrl)
        var switchedCount = 0
        var firstError: String? = null

        for (rule in validRules) {
            val proxyName = rule.proxyFor(target)
            val result = switchSingleGroup(
                baseUrl = baseUrl,
                secret = settings.secret,
                groupName = rule.groupName,
                proxyName = proxyName,
            )
            if (result == null) {
                switchedCount++
            } else if (firstError == null) {
                firstError = "${rule.groupName}: $result"
            }
        }

        if (switchedCount > 0 && settings.closeConnectionsOnSwitch) {
            closeAllConnections(baseUrl, settings.secret)
        }

        val modeLabel = if (target == ClashSwitchTarget.WHITELIST) "БС" else "Обычный"
        val allSuccess = switchedCount == validRules.size
        val summary = when {
            allSuccess -> "Режим «$modeLabel»: переключено групп $switchedCount/${validRules.size}"
            switchedCount > 0 -> "Частично ($switchedCount/${validRules.size}): ${firstError.orEmpty()}"
            else -> firstError ?: "Не удалось переключить группы"
        }

        ClashLastSwitchEvent(
            target = target,
            appliedCount = switchedCount,
            totalCount = validRules.size,
            success = allSuccess,
            summary = summary,
        )
    }

    /**
     * Returns null on success, or an error description on failure.
     */
    private fun switchSingleGroup(
        baseUrl: String,
        secret: String,
        groupName: String,
        proxyName: String,
    ): String? {
        val encodedGroup = encodePathSegment(groupName)
        val payload = JSONObject().put("name", proxyName).toString()
        val requestBody = payload.toRequestBody(JSON_MEDIA_TYPE)
        val request = buildRequest("$baseUrl/proxies/$encodedGroup", secret)
            .put(requestBody)
            .build()

        return try {
            client.newCall(request).execute().use { resp ->
                when {
                    resp.isSuccessful -> null
                    resp.code == 401 || resp.code == 403 -> "неверный Secret (HTTP ${resp.code})"
                    resp.code == 404 -> "группа «$groupName» не найдена"
                    resp.code == 400 -> "узел «$proxyName» не найден в группе"
                    else -> "HTTP ${resp.code}"
                }
            }
        } catch (_: ConnectException) {
            "Clash Mi не отвечает ($baseUrl)"
        } catch (_: SocketTimeoutException) {
            "таймаут API"
        } catch (e: IOException) {
            e.localizedMessage ?: "ошибка сети"
        }
    }

    private fun closeAllConnections(baseUrl: String, secret: String) {
        runCatching {
            val req = buildRequest("$baseUrl/connections", secret).delete().build()
            client.newCall(req).execute().close()
        }
    }

    private fun buildRequest(url: String, secret: String): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
        val trimmedSecret = secret.trim()
        if (trimmedSecret.isNotEmpty()) {
            builder.header("Authorization", "Bearer $trimmedSecret")
        }
        return builder
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun encodePathSegment(segment: String): String {
            return URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }

        fun parseVersionLabel(jsonString: String): String {
            return runCatching {
                val obj = JSONObject(jsonString)
                val version = obj.optString("version").trim()
                val isMeta = obj.optBoolean("meta", false)
                when {
                    version.isNotEmpty() && isMeta -> "Mihomo $version"
                    version.isNotEmpty() -> version
                    else -> "Clash API"
                }
            }.getOrDefault("Clash API")
        }

        fun parseSelectorGroups(jsonString: String): List<ClashProxyGroup> {
            return runCatching {
                val root = JSONObject(jsonString)
                val proxiesObj = root.optJSONObject("proxies") ?: return emptyList()
                val result = mutableListOf<ClashProxyGroup>()
                val keys = proxiesObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = proxiesObj.optJSONObject(key) ?: continue
                    val type = item.optString("type").trim()
                    if (!type.equals("Selector", ignoreCase = true)) continue

                    val allArray = item.optJSONArray("all") ?: continue
                    val allNodes = buildList {
                        for (i in 0 until allArray.length()) {
                            val node = allArray.optString(i).trim()
                            if (node.isNotEmpty()) add(node)
                        }
                    }
                    if (allNodes.isEmpty()) continue

                    result.add(
                        ClashProxyGroup(
                            name = item.optString("name").trim().ifEmpty { key },
                            current = item.optString("now").trim(),
                            all = allNodes,
                            type = type,
                        )
                    )
                }
                result.sortedWith(
                    compareBy<ClashProxyGroup> { it.name.equals("GLOBAL", ignoreCase = true) }
                        .thenBy { it.name.lowercase() }
                )
            }.getOrDefault(emptyList())
        }
    }
}

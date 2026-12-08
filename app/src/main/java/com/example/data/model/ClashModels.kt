package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject

enum class ClashSwitchTarget {
    NORMAL,
    WHITELIST,
}

data class ClashSwitchRule(
    val groupName: String,
    val normalProxy: String,
    val whitelistProxy: String,
) {
    fun proxyFor(target: ClashSwitchTarget): String = when (target) {
        ClashSwitchTarget.NORMAL -> normalProxy
        ClashSwitchTarget.WHITELIST -> whitelistProxy
    }

    fun isValid(): Boolean =
        groupName.isNotBlank() && normalProxy.isNotBlank() && whitelistProxy.isNotBlank()

    companion object {
        fun encodeList(rules: List<ClashSwitchRule>): String {
            val array = JSONArray()
            rules.filter { it.isValid() }.forEach { rule ->
                array.put(
                    JSONObject().apply {
                        put("group", rule.groupName.trim())
                        put("normal", rule.normalProxy.trim())
                        put("whitelist", rule.whitelistProxy.trim())
                    }
                )
            }
            return array.toString()
        }

        fun decodeList(raw: String?): List<ClashSwitchRule> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val rule = ClashSwitchRule(
                            groupName = obj.optString("group").trim(),
                            normalProxy = obj.optString("normal").trim(),
                            whitelistProxy = obj.optString("whitelist").trim(),
                        )
                        if (rule.isValid()) add(rule)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

data class ClashProxyGroup(
    val name: String,
    val current: String,
    val all: List<String>,
    val type: String,
)

data class ClashAutoSwitchSettings(
    val enabled: Boolean = false,
    val apiUrl: String = DEFAULT_API_URL,
    val secret: String = "",
    val debounceCount: Int = DEFAULT_DEBOUNCE_COUNT,
    val closeConnectionsOnSwitch: Boolean = true,
    val switchToNormalOnWifi: Boolean = true,
    val rules: List<ClashSwitchRule> = emptyList(),
) {
    companion object {
        const val DEFAULT_API_URL = "http://127.0.0.1:9090"
        const val DEFAULT_DEBOUNCE_COUNT = 2

        fun normalizeApiUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return DEFAULT_API_URL
            return if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }

        fun isValidApiUrl(raw: String): Boolean {
            val normalized = normalizeApiUrl(raw)
            val withoutScheme = normalized
                .removePrefix("http://")
                .removePrefix("https://")
                .removePrefix("HTTP://")
                .removePrefix("HTTPS://")
            if (withoutScheme.isBlank() || withoutScheme.contains(" ")) return false
            val hostPart = withoutScheme.substringBefore("/").substringBefore(":")
            return hostPart.isNotBlank()
        }
    }
}

data class ClashLastSwitchEvent(
    val target: ClashSwitchTarget,
    val appliedCount: Int,
    val totalCount: Int,
    val success: Boolean,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

sealed interface ClashConnectionUiState {
    data object Idle : ClashConnectionUiState
    data object Loading : ClashConnectionUiState
    data class Connected(
        val coreVersion: String,
        val groups: List<ClashProxyGroup>,
    ) : ClashConnectionUiState

    data class Error(val message: String) : ClashConnectionUiState
}

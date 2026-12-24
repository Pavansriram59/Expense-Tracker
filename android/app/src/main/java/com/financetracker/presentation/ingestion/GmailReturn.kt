package com.financetracker.presentation.ingestion

import java.net.URI
import java.time.Instant

/** Accept only Google's HTTPS web consent endpoint, not an arbitrary server redirect. */
internal fun gmailConsentUrl(value: String): URI? = runCatching { URI(value) }.getOrNull()?.takeIf {
    it.scheme == "https" && it.rawAuthority == "accounts.google.com" &&
        it.rawPath == "/o/oauth2/v2/auth" && it.rawFragment == null
}

internal class GmailReturn(val flowId: String, val status: String, val result: String?)

/** The callback may carry a short-lived opaque proof, never an OAuth code or provider token. */
internal fun parseGmailReturn(value: String, host: String): GmailReturn? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.rawAuthority != host || uri.rawPath != "/gmail" || uri.rawQuery != null) return null
    val entries = uri.rawFragment.orEmpty().split('&').map { it.split('=', limit = 2) }
    if (entries.any { it.size != 2 } || entries.map { it[0] }.toSet().size != entries.size) return null
    val fields = entries.associate { it[0] to it[1] }
    val id = fields["flow_id"]?.takeIf { it.matches(Regex("[0-9a-f-]{36}")) } ?: return null
    val status = fields["status"] ?: return null
    val result = fields["result"]
    return when {
        status == "authorized" && fields.size == 3 && result?.matches(Regex("[A-Za-z0-9_-]{43}")) == true ->
            GmailReturn(id, status, result)
        status in setOf("denied", "provider_error") && fields.size == 2 -> GmailReturn(id, status, null)
        else -> null
    }
}

internal fun gmailFlowIsCurrent(
    storedId: String?, storedOwner: String?, deadline: String?, id: String, owner: String, now: Instant = Instant.now(),
): Boolean = storedId == id && storedOwner == owner && deadline != null &&
    runCatching { Instant.parse(deadline) > now }.getOrDefault(false)

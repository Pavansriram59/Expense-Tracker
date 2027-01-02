package com.financetracker.data.ingestion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.BaseColumns
import android.provider.Telephony
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject

/** Stable inbox position for a paged local scan; never transmitted. */
internal data class InboxPosition(val receivedMillis: Long, val rowId: Long)

/** Ephemeral provider input, deliberately not a serializable value or a data class. */
internal class InboxMessage(
    val position: InboxPosition,
    val body: String?,
    val address: String? = null,
)

private val PersonalPhoneNumber = Regex("""^\+?[\d\s().-]{10,}$""")
private val PhoneFormatting = Regex("""[\s().-]""")

/**
 * Conservatively filters out obvious personal phone numbers while preserving alphanumeric
 * bank/UPI headers (e.g., `AD-HDFCBK`, `VM-SBIINB`, `AMZNIN`) and short numeric service codes.
 * Sender addresses stay strictly in memory and are never stored, transmitted, or logged.
 */
internal fun isLikelyTransactionalSender(address: String?): Boolean {
    val trimmed = address?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    if (PersonalPhoneNumber.matches(trimmed)) {
        val digitCount = PhoneFormatting.replace(trimmed, "").count(Char::isDigit)
        if (digitCount >= 10) return false
    }
    return true
}

internal sealed interface InboxScan {
    data object Unavailable : InboxScan
    class Page(val messages: List<InboxMessage>, val next: InboxPosition?) : InboxScan
}

/** Isolates missing or revoked permissions from the rest of the parser pipeline. */
internal class PermissionAwareSmsInbox(
    private val permitted: () -> Boolean,
    private val query: (Instant, Instant, InboxPosition?) -> InboxScan,
) {
    fun read(start: Instant, end: Instant, after: InboxPosition?): InboxScan {
        require(start < end) { "Choose a non-empty SMS delivery window." }
        return try {
            if (permitted()) query(start, end, after) else InboxScan.Unavailable
        } catch (_: SecurityException) {
            InboxScan.Unavailable
        }
    }
}

/** Android inbox integration for opt-in distributions with granted READ_SMS. */
internal class DeviceSmsInbox @Inject constructor(@ApplicationContext private val context: Context) {
    private val inbox = PermissionAwareSmsInbox(
        permitted = {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) &&
                context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        },
        query = ::queryPage,
    )

    /** Read one local page. A missing SMS capability leaves manual entry available. */
    fun read(start: Instant, end: Instant, after: InboxPosition?): InboxScan = inbox.read(start, end, after)

    private fun queryPage(start: Instant, end: Instant, after: InboxPosition?): InboxScan {
        val date = Telephony.TextBasedSmsColumns.DATE
        val id = BaseColumns._ID
        val address = Telephony.TextBasedSmsColumns.ADDRESS
        val selection = "$date >= ? AND $date < ?"
        val window = arrayOf(start.toEpochMilli().toString(), end.toEpochMilli().toString())
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(id, date, Telephony.TextBasedSmsColumns.BODY, address),
            if (after == null) selection else "$selection AND ($date > ? OR ($date = ? AND $id > ?))",
            if (after == null) window else window + arrayOf(
                after.receivedMillis.toString(), after.receivedMillis.toString(), after.rowId.toString(),
            ),
            "$date ASC, $id ASC",
        ) ?: return InboxScan.Unavailable
        return cursor.use {
            val messages = buildList {
                while (size < PageLimit && it.moveToNext()) {
                    add(
                        InboxMessage(
                            position = InboxPosition(it.getLong(1), it.getLong(0)),
                            body = it.getString(2),
                            address = it.getString(3),
                        ),
                    )
                }
            }
            InboxScan.Page(messages, if (it.moveToNext()) messages.last().position else null)
        }
    }

    private companion object {
        const val PageLimit = 100
    }
}

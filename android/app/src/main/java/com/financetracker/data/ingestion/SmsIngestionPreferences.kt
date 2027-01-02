package com.financetracker.data.ingestion

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stores non-PII SMS ingestion preferences in private app storage.
 * Raw SMS text, sender addresses, and sensitive codes are never stored here.
 */
@Singleton
internal class SmsIngestionPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
    private val autoScanFlow = MutableStateFlow(preferences.getBoolean(KeyAutoScanEnabled, false))
    private val lastSubmittedFlow = MutableStateFlow(
        if (preferences.contains(KeyLastScanSubmitted)) preferences.getInt(KeyLastScanSubmitted, 0) else null,
    )
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        when (key) {
            KeyAutoScanEnabled -> autoScanFlow.value = prefs.getBoolean(KeyAutoScanEnabled, false)
            KeyLastScanSubmitted -> lastSubmittedFlow.value =
                if (prefs.contains(KeyLastScanSubmitted)) prefs.getInt(KeyLastScanSubmitted, 0) else null
        }
    }

    init {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    val autoScanEnabled: StateFlow<Boolean> = autoScanFlow.asStateFlow()
    val lastScanSubmitted: StateFlow<Int?> = lastSubmittedFlow.asStateFlow()

    fun isAutoScanEnabled(): Boolean = preferences.getBoolean(KeyAutoScanEnabled, false)

    fun setAutoScanEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KeyAutoScanEnabled, enabled).apply()
        autoScanFlow.value = enabled
    }

    fun isDisclosureAccepted(): Boolean = preferences.getBoolean(KeyDisclosureAccepted, false)

    fun setDisclosureAccepted(accepted: Boolean) {
        preferences.edit().putBoolean(KeyDisclosureAccepted, accepted).apply()
    }

    fun recordScanResult(submitted: Int, epochMillis: Long = System.currentTimeMillis()) {
        preferences.edit()
            .putInt(KeyLastScanSubmitted, submitted)
            .putLong(KeyLastScanEpochMs, epochMillis)
            .apply()
        lastSubmittedFlow.value = submitted
    }

    companion object {
        const val PrefsName = "sms_ingestion"
        private const val KeyAutoScanEnabled = "auto_scan_enabled"
        private const val KeyDisclosureAccepted = "disclosure_accepted"
        private const val KeyLastScanSubmitted = "last_scan_submitted"
        private const val KeyLastScanEpochMs = "last_scan_epoch_ms"
    }
}

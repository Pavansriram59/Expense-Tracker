package com.financetracker.presentation.ingestion

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.financetracker.R
import com.financetracker.data.ingestion.SmsIngestionPreferences

/** Current OS capability and permission snapshot for SMS scanning. */
internal data class SmsPermissionStatus(
    val hasTelephony: Boolean,
    val readSmsGranted: Boolean,
    val receiveSmsGranted: Boolean,
)

/** Reads current SMS capability and granted runtime permissions without touching the inbox. */
internal fun readSmsPermissionStatus(context: Context): SmsPermissionStatus = SmsPermissionStatus(
    hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
    readSmsGranted = context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED,
    receiveSmsGranted = context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED,
)

/** Finds the enclosing [Activity] from a Compose context for rationale checks and Settings launches. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Opens the system App Details page so users can restore permanently denied SMS permissions. */
internal fun openAppPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

/** Handle returned by [rememberSmsPermissionRequester] for triggering opt-in SMS access. */
internal class SmsPermissionRequester(
    val status: SmsPermissionStatus,
    private val launch: () -> Unit,
) {
    fun request() = launch()
}

/**
 * Reusable disclosure + runtime permission flow for `READ_SMS` and optional `RECEIVE_SMS`.
 * Re-checks permission status on resume so revoked permissions degrade cleanly to manual entry.
 */
@Composable
internal fun rememberSmsPermissionRequester(
    onPermissionGranted: () -> Unit,
    onDenied: (String) -> Unit = {},
): SmsPermissionRequester {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.applicationContext.getSharedPreferences(SmsIngestionPreferences.PrefsName, Context.MODE_PRIVATE)
    }
    var status by remember { mutableStateOf(readSmsPermissionStatus(context)) }
    var showDisclosure by remember { mutableStateOf(false) }
    var showSettingsPrompt by remember { mutableStateOf(false) }
    var awaitingPermissionResult by remember { mutableStateOf(false) }

    val deniedNotice = stringResource(R.string.sms_permission_denied_notice)
    val unavailableNotice = stringResource(R.string.sms_telephony_unavailable_notice)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        status = readSmsPermissionStatus(context)
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        awaitingPermissionResult = false
        val updated = readSmsPermissionStatus(context)
        status = updated
        val readGranted = results[Manifest.permission.READ_SMS] == true || updated.readSmsGranted
        if (readGranted) {
            preferences.edit()
                .putBoolean("disclosure_accepted", true)
                .putBoolean("auto_scan_enabled", true)
                .apply()
            onPermissionGranted()
        } else {
            val activity = context.findActivity()
            val canShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_SMS)
            if (!canShowRationale) {
                showSettingsPrompt = true
            }
            onDenied(deniedNotice)
        }
    }

    fun startSystemPrompt() {
        awaitingPermissionResult = true
        launcher.launch(
            arrayOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.RECEIVE_SMS,
            ),
        )
    }

    if (showDisclosure) {
        SmsDisclosureDialog(
            onConfirm = {
                showDisclosure = false
                preferences.edit().putBoolean("disclosure_accepted", true).apply()
                startSystemPrompt()
            },
            onDismiss = { showDisclosure = false },
        )
    }

    if (showSettingsPrompt) {
        SmsSettingsRedirectDialog(
            onOpenSettings = {
                showSettingsPrompt = false
                openAppPermissionSettings(context)
            },
            onDismiss = { showSettingsPrompt = false },
        )
    }

    return remember(status, awaitingPermissionResult) {
        SmsPermissionRequester(status = status) {
            val current = readSmsPermissionStatus(context)
            status = current
            when {
                !current.hasTelephony -> onDenied(unavailableNotice)
                current.readSmsGranted -> {
                    preferences.edit().putBoolean("disclosure_accepted", true).apply()
                    onPermissionGranted()
                }
                !preferences.getBoolean("disclosure_accepted", false) -> showDisclosure = true
                !awaitingPermissionResult -> startSystemPrompt()
            }
        }
    }
}

/** Explicit privacy disclosure shown before requesting Android SMS permissions. */
@Composable
internal fun SmsDisclosureDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sms_disclosure_title)) },
        text = { Text(stringResource(R.string.sms_disclosure_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.sms_disclosure_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel_action))
            }
        },
    )
}

/** Prompt shown when SMS access was permanently denied, directing the user to App Settings. */
@Composable
internal fun SmsSettingsRedirectDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sms_settings_prompt_title)) },
        text = { Text(stringResource(R.string.sms_settings_prompt_body)) },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.sms_open_app_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel_action))
            }
        },
    )
}

package com.financetracker.presentation.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileSettingsTest {
    @Test
    fun mapsGmailStatusToSettingsBadge() {
        assertEquals(
            GmailSettingsBadge("Reconnect", GmailBadgeTone.Warning),
            gmailSettingsBadge("reauthorization_required"),
        )
        assertEquals(
            GmailSettingsBadge("Connected", GmailBadgeTone.Positive),
            gmailSettingsBadge("connected"),
        )
        assertEquals(
            GmailSettingsBadge("Pending", GmailBadgeTone.Neutral),
            gmailSettingsBadge("revocation_pending"),
        )
        assertNull(gmailSettingsBadge("disconnected"))
        assertNull(gmailSettingsBadge(null))
    }

    @Test
    fun resolvesAppearancePreferenceWithSystemDefault() {
        assertEquals(Appearance.LIGHT, Appearance.fromPreference("LIGHT"))
        assertEquals(Appearance.DARK, Appearance.fromPreference("DARK"))
        assertEquals(Appearance.SYSTEM, Appearance.fromPreference("SYSTEM"))
        assertEquals(Appearance.SYSTEM, Appearance.fromPreference(null))
        assertEquals(Appearance.SYSTEM, Appearance.fromPreference("UNKNOWN"))
    }

    @Test
    fun formatsInlineSyncStatusSummary() {
        assertEquals("All changes synced on this device" to false, syncStatusSummary(0))
        assertEquals("All changes synced on this device" to false, syncStatusSummary(-1))
        assertEquals("1 change waiting to sync · Open" to true, syncStatusSummary(1))
        assertEquals("3 changes waiting to sync · Open" to true, syncStatusSummary(3))
    }

    @Test
    fun mapsSmsRescanRowStateForSettings() {
        assertEquals(
            SmsRescanRowState(
                subtitle = "Sign in to scan bank SMS alerts",
                badge = null,
                enabled = false,
            ),
            smsRescanRowState(signedIn = false, scanning = false, hasReadSms = true, lastSummary = null),
        )
        assertEquals(
            SmsRescanRowState(
                subtitle = "Scanning SMS inbox…",
                badge = GmailSettingsBadge("Scanning", GmailBadgeTone.Neutral),
                enabled = false,
            ),
            smsRescanRowState(signedIn = true, scanning = true, hasReadSms = true, lastSummary = null),
        )
        assertEquals(
            SmsRescanRowState(
                subtitle = "Allow SMS access to scan bank alerts",
                badge = GmailSettingsBadge("Permission off", GmailBadgeTone.Warning),
                enabled = true,
            ),
            smsRescanRowState(signedIn = true, scanning = false, hasReadSms = false, lastSummary = "Submitted 2"),
        )
        assertEquals(
            SmsRescanRowState(
                subtitle = "Submitted 2 SMS observations for review.",
                badge = null,
                enabled = true,
            ),
            smsRescanRowState(
                signedIn = true,
                scanning = false,
                hasReadSms = true,
                lastSummary = "Submitted 2 SMS observations for review.",
            ),
        )
        assertEquals(
            SmsRescanRowState(
                subtitle = "Scan last 7 days on this device",
                badge = null,
                enabled = true,
            ),
            smsRescanRowState(signedIn = true, scanning = false, hasReadSms = true, lastSummary = null),
        )
    }
}

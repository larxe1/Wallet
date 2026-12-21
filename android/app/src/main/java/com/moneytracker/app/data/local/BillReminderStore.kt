package com.moneytracker.app.data.local

import android.content.Context
import com.moneytracker.app.data.model.BillReminderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BillReminderStore(
    private val storage: KeyValueStorage
) {
    constructor(context: Context) : this(
        SharedPrefsKeyValueStorage(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val lock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val _settingsFlow = MutableStateFlow(readSettingsInternal())
    val settingsFlow: StateFlow<BillReminderSettings> = _settingsFlow.asStateFlow()

    fun getSettings(): BillReminderSettings = synchronized(lock) {
        val current = readSettingsInternal()
        _settingsFlow.value = current
        current
    }

    fun saveSettings(settings: BillReminderSettings) = synchronized(lock) {
        val sanitized = settings.copy(
            leadDays = settings.leadDays.coerceIn(0, 14),
            hourOfDay = settings.hourOfDay.coerceIn(0, 23),
            minute = settings.minute.coerceIn(0, 59)
        )
        storage.putString(KEY_SETTINGS, json.encodeToString(sanitized))
        _settingsFlow.value = sanitized
    }

    fun wasNotifiedOnDate(reminderId: String, dateYmd: String): Boolean = synchronized(lock) {
        val map = readNotifiedMapInternal()
        map[reminderId] == dateYmd
    }

    fun markNotified(reminderId: String, dateYmd: String) = synchronized(lock) {
        val map = readNotifiedMapInternal().toMutableMap()
        map[reminderId] = dateYmd
        storage.putString(KEY_NOTIFIED_DATES, json.encodeToString(map))
    }

    fun pruneNotifiedBefore(dateYmd: String) = synchronized(lock) {
        val map = readNotifiedMapInternal()
        val filtered = map.filterValues { it >= dateYmd }
        if (filtered.size != map.size) {
            if (filtered.isEmpty()) {
                storage.remove(KEY_NOTIFIED_DATES)
            } else {
                storage.putString(KEY_NOTIFIED_DATES, json.encodeToString(filtered))
            }
        }
        pruneExpiredSnoozesInternal(dateYmd)
    }

    /**
     * Snoozes [reminderId] until [untilYmd] (YYYY-MM-DD, exclusive: suppressed while todayYmd < untilYmd,
     * eligible to notify again starting on [untilYmd]).
     */
    fun snoozeReminderUntil(reminderId: String, untilYmd: String) = synchronized(lock) {
        val cleanId = reminderId.trim()
        val cleanUntil = untilYmd.trim().take(10)
        if (cleanId.isEmpty() || cleanUntil.length < 10) return@synchronized
        val map = readSnoozedMapInternal().toMutableMap()
        map[cleanId] = cleanUntil
        storage.putString(KEY_SNOOZED_UNTIL, json.encodeToString(map))
    }

    /**
     * Returns true if [reminderId] is snoozed on [todayYmd] (i.e. stored untilYmd > todayYmd).
     */
    fun isSnoozedOnDate(reminderId: String, todayYmd: String): Boolean = synchronized(lock) {
        val until = readSnoozedMapInternal()[reminderId] ?: return@synchronized false
        todayYmd.take(10) < until.take(10)
    }

    /**
     * Prunes snooze entries whose snooze window has already expired (untilYmd <= todayYmd).
     */
    fun pruneExpiredSnoozes(todayYmd: String) = synchronized(lock) {
        pruneExpiredSnoozesInternal(todayYmd)
    }

    private fun pruneExpiredSnoozesInternal(todayYmd: String) {
        val cleanToday = todayYmd.trim().take(10)
        val map = readSnoozedMapInternal()
        val filtered = map.filterValues { it.take(10) > cleanToday }
        if (filtered.size != map.size) {
            if (filtered.isEmpty()) {
                storage.remove(KEY_SNOOZED_UNTIL)
            } else {
                storage.putString(KEY_SNOOZED_UNTIL, json.encodeToString(filtered))
            }
        }
    }

    private fun readSettingsInternal(): BillReminderSettings {
        val raw = storage.getString(KEY_SETTINGS) ?: return BillReminderSettings()
        return runCatching { json.decodeFromString<BillReminderSettings>(raw) }
            .getOrDefault(BillReminderSettings())
    }

    private fun readNotifiedMapInternal(): Map<String, String> {
        val raw = storage.getString(KEY_NOTIFIED_DATES) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }
            .getOrDefault(emptyMap())
    }

    private fun readSnoozedMapInternal(): Map<String, String> {
        val raw = storage.getString(KEY_SNOOZED_UNTIL) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }
            .getOrDefault(emptyMap())
    }

    companion object {
        private const val PREFS_NAME = "money_tracker_bill_reminders"
        private const val KEY_SETTINGS = "bill_reminder_settings_json"
        private const val KEY_NOTIFIED_DATES = "bill_reminder_notified_dates_json"
        private const val KEY_SNOOZED_UNTIL = "bill_reminder_snoozed_until_json"
    }
}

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

    companion object {
        private const val PREFS_NAME = "money_tracker_bill_reminders"
        private const val KEY_SETTINGS = "bill_reminder_settings_json"
        private const val KEY_NOTIFIED_DATES = "bill_reminder_notified_dates_json"
    }
}

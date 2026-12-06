package com.moneytracker.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.moneytracker.app.data.model.PendingTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface KeyValueStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

internal class SharedPrefsKeyValueStorage(
    private val prefs: SharedPreferences
) : KeyValueStorage {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

class OfflineQueueStore(
    private val storage: KeyValueStorage
) {
    constructor(context: Context) : this(
        SharedPrefsKeyValueStorage(createSecurePrefs(context.applicationContext))
    )

    private val lock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val _pendingFlow = MutableStateFlow<List<PendingTransaction>>(readQueueInternal())
    val pendingFlow: StateFlow<List<PendingTransaction>> = _pendingFlow.asStateFlow()

    private val _pendingCountFlow = MutableStateFlow(_pendingFlow.value.size)
    val pendingCountFlow: StateFlow<Int> = _pendingCountFlow.asStateFlow()

    fun getAll(): List<PendingTransaction> = synchronized(lock) {
        val current = readQueueInternal()
        publishLocked(current)
        current
    }

    fun enqueue(tx: PendingTransaction): Boolean = synchronized(lock) {
        val current = readQueueInternal().toMutableList()
        if (current.any { it.clientRequestId == tx.clientRequestId }) {
            return@synchronized false
        }
        current.add(tx)
        persistLocked(current)
        true
    }

    fun enqueueAll(txs: List<PendingTransaction>): Int = synchronized(lock) {
        if (txs.isEmpty()) return@synchronized 0
        val current = readQueueInternal().toMutableList()
        val existingIds = current.mapTo(mutableSetOf()) { it.clientRequestId }
        var added = 0
        for (tx in txs) {
            if (existingIds.add(tx.clientRequestId)) {
                current.add(tx)
                added++
            }
        }
        if (added > 0) {
            persistLocked(current)
        }
        added
    }

    fun markAttemptFailed(clientRequestId: String, errorMessage: String?) = synchronized(lock) {
        val current = readQueueInternal()
        var changed = false
        val updated = current.map { item ->
            if (item.clientRequestId == clientRequestId) {
                changed = true
                item.copy(
                    attempts = item.attempts + 1,
                    lastError = errorMessage?.take(300)
                )
            } else {
                item
            }
        }
        if (changed) {
            persistLocked(updated)
        }
    }

    fun remove(clientRequestId: String): Boolean = synchronized(lock) {
        val current = readQueueInternal()
        val next = current.filterNot { it.clientRequestId == clientRequestId }
        if (next.size == current.size) return@synchronized false
        persistLocked(next)
        true
    }

    fun clear() = synchronized(lock) {
        storage.remove(KEY_PENDING_QUEUE)
        publishLocked(emptyList())
    }

    private fun readQueueInternal(): List<PendingTransaction> {
        val raw = storage.getString(KEY_PENDING_QUEUE) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PendingTransaction>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun persistLocked(items: List<PendingTransaction>) {
        if (items.isEmpty()) {
            storage.remove(KEY_PENDING_QUEUE)
        } else {
            storage.putString(KEY_PENDING_QUEUE, json.encodeToString(items))
        }
        publishLocked(items)
    }

    private fun publishLocked(items: List<PendingTransaction>) {
        _pendingFlow.value = items
        _pendingCountFlow.value = items.size
    }

    companion object {
        private const val PREFS_NAME_ENCRYPTED = "money_tracker_offline_queue_enc"
        private const val PREFS_NAME_FALLBACK = "money_tracker_offline_queue_fallback"
        private const val KEY_PENDING_QUEUE = "pending_transactions_json"

        private fun createSecurePrefs(appContext: Context): SharedPreferences {
            return runCatching {
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appContext,
                    PREFS_NAME_ENCRYPTED,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrElse {
                appContext.getSharedPreferences(PREFS_NAME_FALLBACK, Context.MODE_PRIVATE)
            }
        }
    }
}

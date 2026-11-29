package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.nocDataStore: DataStore<Preferences> by preferencesDataStore(name = "cristalina_noc_prefs")

class NocPreferencesRepository(private val context: Context) {

    private object Keys {
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val NOC_SCRIPT_ENABLED = booleanPreferencesKey("noc_script_enabled")
        val NOTIFY_NEW = booleanPreferencesKey("notify_new")
        val NOTIFY_OVERDUE = booleanPreferencesKey("notify_overdue")
        val NOTIFY_CRITICAL = booleanPreferencesKey("notify_critical")
        val NOTIFY_DOWNLOADS = booleanPreferencesKey("notify_downloads")
        val BG_SYNC_MINUTES = intPreferencesKey("bg_sync_minutes")
        val SUPPORT_WEB_URL = stringPreferencesKey("support_web_url")
        val LAST_SIG = stringPreferencesKey("last_notified_sig")
        val LAST_TOTAL = intPreferencesKey("last_total_open")
        val LAST_OVERDUE = intPreferencesKey("last_overdue_count")
        val LAST_SCAN_AT = longPreferencesKey("last_scan_at")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val DOWNLOADS_JSON = stringPreferencesKey("downloads_json")
        val ALERTS_JSON = stringPreferencesKey("alerts_json")
    }

    val preferencesFlow: Flow<NocPreferences> = context.nocDataStore.data.map { prefs ->
        NocPreferences(
            isDesktopMode = prefs[Keys.DESKTOP_MODE] ?: false,
            nocScriptEnabled = prefs[Keys.NOC_SCRIPT_ENABLED] ?: true,
            notifyOnNewTickets = prefs[Keys.NOTIFY_NEW] ?: true,
            notifyOnOverdue = prefs[Keys.NOTIFY_OVERDUE] ?: true,
            notifyOnCritical = prefs[Keys.NOTIFY_CRITICAL] ?: true,
            notifyOnDownloads = prefs[Keys.NOTIFY_DOWNLOADS] ?: true,
            backgroundSyncMinutes = prefs[Keys.BG_SYNC_MINUTES] ?: 0,
            supportWebUrl = prefs[Keys.SUPPORT_WEB_URL] ?: "https://statiq.in",
            lastNotifiedSignature = prefs[Keys.LAST_SIG] ?: "",
            lastKnownTotalOpen = prefs[Keys.LAST_TOTAL] ?: 0,
            lastKnownOverdueCount = prefs[Keys.LAST_OVERDUE] ?: 0,
            lastKnownScanAt = prefs[Keys.LAST_SCAN_AT] ?: 0L,
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL] ?: "",
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            downloads = parseDownloads(prefs[Keys.DOWNLOADS_JSON] ?: "[]"),
            alerts = parseAlerts(prefs[Keys.ALERTS_JSON] ?: "[]")
        )
    }

    suspend fun current(): NocPreferences = preferencesFlow.first()

    suspend fun setDesktopMode(enabled: Boolean) {
        context.nocDataStore.edit { it[Keys.DESKTOP_MODE] = enabled }
    }

    suspend fun setNocScriptEnabled(enabled: Boolean) {
        context.nocDataStore.edit { it[Keys.NOC_SCRIPT_ENABLED] = enabled }
    }

    suspend fun setSupportWebUrl(url: String) {
        context.nocDataStore.edit { it[Keys.SUPPORT_WEB_URL] = url }
    }

    suspend fun setUpdateSettings(manifestUrl: String, autoCheck: Boolean) {
        context.nocDataStore.edit { prefs ->
            prefs[Keys.UPDATE_MANIFEST_URL] = manifestUrl.trim()
            prefs[Keys.AUTO_CHECK_UPDATES] = autoCheck
        }
    }

    suspend fun updateNotificationSettings(
        notifyNew: Boolean? = null,
        notifyOverdue: Boolean? = null,
        notifyCritical: Boolean? = null,
        notifyDownloads: Boolean? = null,
        syncMinutes: Int? = null
    ) {
        context.nocDataStore.edit { prefs ->
            notifyNew?.let { prefs[Keys.NOTIFY_NEW] = it }
            notifyOverdue?.let { prefs[Keys.NOTIFY_OVERDUE] = it }
            notifyCritical?.let { prefs[Keys.NOTIFY_CRITICAL] = it }
            notifyDownloads?.let { prefs[Keys.NOTIFY_DOWNLOADS] = it }
            syncMinutes?.let { prefs[Keys.BG_SYNC_MINUTES] = it }
        }
    }

    suspend fun updateSnapshotCache(
        signature: String,
        totalOpen: Int,
        overdueCount: Int,
        scannedAt: Long
    ) {
        context.nocDataStore.edit { prefs ->
            prefs[Keys.LAST_SIG] = signature
            prefs[Keys.LAST_TOTAL] = totalOpen
            prefs[Keys.LAST_OVERDUE] = overdueCount
            prefs[Keys.LAST_SCAN_AT] = scannedAt
        }
    }

    suspend fun addDownload(item: DownloadedFileItem) {
        context.nocDataStore.edit { prefs ->
            val current = parseDownloads(prefs[Keys.DOWNLOADS_JSON] ?: "[]").toMutableList()
            current.add(0, item)
            prefs[Keys.DOWNLOADS_JSON] = encodeDownloads(current.take(50))
        }
    }

    suspend fun removeDownload(id: String) {
        context.nocDataStore.edit { prefs ->
            val filtered = parseDownloads(prefs[Keys.DOWNLOADS_JSON] ?: "[]").filterNot { it.id == id }
            prefs[Keys.DOWNLOADS_JSON] = encodeDownloads(filtered)
        }
    }

    suspend fun clearDownloads() {
        context.nocDataStore.edit { it[Keys.DOWNLOADS_JSON] = "[]" }
    }

    suspend fun addAlert(item: NocAlertItem) {
        context.nocDataStore.edit { prefs ->
            val current = parseAlerts(prefs[Keys.ALERTS_JSON] ?: "[]").toMutableList()
            current.add(0, item)
            prefs[Keys.ALERTS_JSON] = encodeAlerts(current.take(50))
        }
    }

    suspend fun clearAlerts() {
        context.nocDataStore.edit { it[Keys.ALERTS_JSON] = "[]" }
    }

    private fun parseDownloads(raw: String): List<DownloadedFileItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { idx ->
            val o = arr.getJSONObject(idx)
            DownloadedFileItem(
                id = o.optString("id"),
                fileName = o.optString("fileName"),
                mimeType = o.optString("mimeType"),
                uriString = o.optString("uriString"),
                sizeBytes = o.optLong("sizeBytes"),
                timestamp = o.optLong("timestamp")
            )
        }
    }.getOrDefault(emptyList())

    private fun encodeDownloads(items: List<DownloadedFileItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("fileName", item.fileName)
                    put("mimeType", item.mimeType)
                    put("uriString", item.uriString)
                    put("sizeBytes", item.sizeBytes)
                    put("timestamp", item.timestamp)
                }
            )
        }
        return arr.toString()
    }

    private fun parseAlerts(raw: String): List<NocAlertItem> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { idx ->
            val o = arr.getJSONObject(idx)
            NocAlertItem(
                id = o.optString("id"),
                title = o.optString("title"),
                body = o.optString("body"),
                ticketId = o.optString("ticketId"),
                category = o.optString("category"),
                timestamp = o.optLong("timestamp")
            )
        }
    }.getOrDefault(emptyList())

    private fun encodeAlerts(items: List<NocAlertItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("body", item.body)
                    put("ticketId", item.ticketId)
                    put("category", item.category)
                    put("timestamp", item.timestamp)
                }
            )
        }
        return arr.toString()
    }
}

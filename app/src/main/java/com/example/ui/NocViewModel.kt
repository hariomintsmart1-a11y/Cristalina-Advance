package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppUpdatePhase
import com.example.data.AppUpdateUiState
import com.example.data.CsmsLookupContext
import com.example.data.DownloadedFileItem
import com.example.data.NocAlertItem
import com.example.data.NocPreferences
import com.example.data.NocPreferencesRepository
import com.example.data.NocSnapshot
import com.example.data.PortalTab
import com.example.data.TabWebState
import com.example.downloads.DownloadStorageHelper
import com.example.notifications.NocMonitorWorker
import com.example.notifications.NocNotificationManager
import com.example.updates.AppUpdateManager
import com.example.updates.InstallLaunchResult
import com.example.updates.RemoteReleaseInfo
import com.example.updates.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

data class NocUiState(
    val isAuthenticated: Boolean = false,
    val authErrorMessage: String? = null,
    val activeTab: PortalTab = PortalTab.CRISTALINA,
    val isSplitView: Boolean = false,
    val supportWebMounted: Boolean = false,
    val cristalinaTab: TabWebState = TabWebState(
        url = DEFAULT_PORTAL_URL,
        title = "Cristalina NOC"
    ),
    val csmsTab: TabWebState = TabWebState(
        url = DEFAULT_CSMS_URL,
        title = "CSMS Chargers"
    ),
    val supportTab: TabWebState = TabWebState(
        url = DEFAULT_SUPPORT_URL,
        title = "Support Web",
        isLoading = false
    ),
    val csmsLookup: CsmsLookupContext? = null,
    val pendingCsmsSearchQuery: String? = null,
    val isFullscreen: Boolean = false,
    val snapshot: NocSnapshot = NocSnapshot(),
    val preferences: NocPreferences = NocPreferences(),
    val pendingComplaintToOpen: String? = null,
    val pendingViewToSwitch: String? = null,
    val capturedScreenshotItem: DownloadedFileItem? = null,
    val capturedScreenshotBitmap: Bitmap? = null,
    val appUpdate: AppUpdateUiState = AppUpdateUiState(),
    val snackbarMessage: String? = null
) {
    val activeTabState: TabWebState
        get() = when (activeTab) {
            PortalTab.CRISTALINA -> cristalinaTab
            PortalTab.CSMS -> csmsTab
            PortalTab.SUPPORT -> supportTab
        }

    companion object {
        const val DEFAULT_PORTAL_URL = "https://cristalina.statiq.in/Complaints"
        const val DEFAULT_CSMS_URL = "https://csms.statiq.in/charger-management/all-chargers"
        const val DEFAULT_SUPPORT_URL = "https://statiq.in"
    }
}

class NocViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repo = NocPreferencesRepository(appContext)

    private val _uiState = MutableStateFlow(NocUiState())
    val uiState: StateFlow<NocUiState> = _uiState.asStateFlow()

    @Volatile
    private var cachedScript: String? = null
    @Volatile
    private var cachedCsmsScript: String? = null
    private var lastAlertSignature: String = ""

    init {
        NocNotificationManager.ensureChannels(appContext)
        viewModelScope.launch {
            repo.preferencesFlow.collect { prefs ->
                lastAlertSignature = prefs.lastNotifiedSignature
                _uiState.update { state ->
                    state.copy(
                        preferences = prefs,
                        supportTab = if (!state.supportWebMounted) {
                            state.supportTab.copy(url = prefs.supportWebUrl)
                        } else {
                            state.supportTab
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            val prefs = repo.current()
            NocMonitorWorker.schedule(appContext, prefs.backgroundSyncMinutes)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { getNocScript() }
            runCatching { getCsmsScript() }
        }
    }

    suspend fun getNocScript(): String = withContext(Dispatchers.IO) {
        cachedScript ?: appContext.assets.open("statiq_noc_suite.js")
            .bufferedReader()
            .use { it.readText() }
            .also { cachedScript = it }
    }

    suspend fun getCsmsScript(): String = withContext(Dispatchers.IO) {
        cachedCsmsScript ?: appContext.assets.open("csms_mobile_helper.js")
            .bufferedReader()
            .use { it.readText() }
            .also { cachedCsmsScript = it }
    }

    fun signIn(username: String, password: String): Boolean {
        val normUser = username.trim().lowercase(Locale.US)
        val userHash = sha256Hex(normUser)
        val passHash = sha256Hex(password)
        val userOk = MessageDigest.isEqual(
            userHash.toByteArray(Charsets.UTF_8),
            EXPECTED_USER_SHA256.toByteArray(Charsets.UTF_8)
        )
        val passOk = MessageDigest.isEqual(
            passHash.toByteArray(Charsets.UTF_8),
            EXPECTED_PASS_SHA256.toByteArray(Charsets.UTF_8)
        )
        return if (userOk && passOk) {
            _uiState.update { it.copy(isAuthenticated = true, authErrorMessage = null) }
            true
        } else {
            _uiState.update { it.copy(authErrorMessage = "Invalid username or password") }
            false
        }
    }

    fun clearAuthError() {
        _uiState.update { it.copy(authErrorMessage = null) }
    }

    fun signOut() {
        _uiState.update { it.copy(isAuthenticated = false, authErrorMessage = null) }
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val EXPECTED_USER_SHA256 =
            "f7b3781c5eafc2779a96bae2e4875a83ecce46f198e9f81916521d9d218c7da7"
        const val EXPECTED_PASS_SHA256 =
            "6c5ad499275b19ecd774dd51337bac3444f792e48e31e4a685c4dd3600d79656"
    }

    fun selectTab(tab: PortalTab) {
        _uiState.update { state ->
            state.copy(
                activeTab = tab,
                supportWebMounted = state.supportWebMounted || tab == PortalTab.SUPPORT
            )
        }
    }

    fun toggleSplitView() {
        _uiState.update { it.copy(isSplitView = !it.isSplitView) }
    }

    fun normalizeAndSaveSupportUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val normalized = when {
            trimmed.isBlank() -> NocUiState.DEFAULT_SUPPORT_URL
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
        viewModelScope.launch {
            repo.setSupportWebUrl(normalized)
        }
        _uiState.update { state ->
            state.copy(
                supportWebMounted = true,
                supportTab = state.supportTab.copy(url = normalized, hasError = false, errorMessage = null)
            )
        }
        return normalized
    }

    fun openInCsms(chargerQuery: String, ticketId: String) {
        val cleanQuery = chargerQuery.trim()
        val cleanId = ticketId.trim()
        _uiState.update { state ->
            state.copy(
                activeTab = PortalTab.CSMS,
                csmsLookup = if (cleanQuery.isNotBlank() || cleanId.isNotBlank()) {
                    CsmsLookupContext(chargerQuery = cleanQuery, ticketId = cleanId)
                } else {
                    state.csmsLookup
                },
                pendingCsmsSearchQuery = cleanQuery.takeIf { it.isNotBlank() }
            )
        }
    }

    fun triggerCsmsSearch(query: String) {
        if (query.isBlank()) return
        _uiState.update { it.copy(pendingCsmsSearchQuery = query) }
    }

    fun consumePendingCsmsSearch() {
        _uiState.update { it.copy(pendingCsmsSearchQuery = null) }
    }

    fun dismissCsmsLookup() {
        _uiState.update { it.copy(csmsLookup = null) }
    }

    fun onScreenshotCaptured(bitmap: Bitmap) {
        viewModelScope.launch {
            val result = DownloadStorageHelper.saveBitmapScreenshot(appContext, bitmap)
            result.onSuccess { item ->
                repo.addDownload(item)
                _uiState.update {
                    it.copy(
                        capturedScreenshotItem = item,
                        capturedScreenshotBitmap = bitmap
                    )
                }
            }.onFailure { err ->
                bitmap.recycle()
                showMessage("Screenshot failed: ${err.message ?: "Unknown error"}")
            }
        }
    }

    fun dismissScreenshotPreview() {
        _uiState.update {
            it.copy(capturedScreenshotItem = null, capturedScreenshotBitmap = null)
        }
    }

    fun onPageStarted(tab: PortalTab, url: String?) {
        updateTabState(tab) {
            it.copy(
                url = url ?: it.url,
                isLoading = true,
                hasError = false,
                errorMessage = null
            )
        }
    }

    fun onPageFinished(
        tab: PortalTab,
        url: String?,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        updateTabState(tab) {
            it.copy(
                url = url ?: it.url,
                title = title?.takeIf { t -> t.isNotBlank() } ?: it.title,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
    }

    fun onHistoryUpdated(
        tab: PortalTab,
        url: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        updateTabState(tab) {
            it.copy(
                url = url ?: it.url,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
    }

    fun onProgressChanged(tab: PortalTab, progress: Int) {
        updateTabState(tab) {
            it.copy(
                progress = progress.coerceIn(0, 100),
                isLoading = progress < 100
            )
        }
    }

    fun onLoadError(tab: PortalTab, message: String?) {
        val defaultMsg = when (tab) {
            PortalTab.CRISTALINA -> "Unable to load Cristalina portal. Check your internet connection."
            PortalTab.CSMS -> "Unable to load CSMS portal. Check your internet connection."
            PortalTab.SUPPORT -> "Unable to load support page. Check URL or connection."
        }
        updateTabState(tab) {
            it.copy(
                isLoading = false,
                hasError = true,
                errorMessage = message?.ifBlank { null } ?: defaultMsg
            )
        }
    }

    fun clearError(tab: PortalTab) {
        updateTabState(tab) { it.copy(hasError = false, errorMessage = null) }
    }

    private inline fun updateTabState(
        tab: PortalTab,
        crossinline transform: (TabWebState) -> TabWebState
    ) {
        _uiState.update { state ->
            when (tab) {
                PortalTab.CRISTALINA -> state.copy(cristalinaTab = transform(state.cristalinaTab))
                PortalTab.CSMS -> state.copy(csmsTab = transform(state.csmsTab))
                PortalTab.SUPPORT -> state.copy(supportTab = transform(state.supportTab))
            }
        }
    }

    fun setDesktopMode(enabled: Boolean) {
        viewModelScope.launch {
            repo.setDesktopMode(enabled)
        }
    }

    fun setNocScriptEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setNocScriptEnabled(enabled)
            showMessage(
                if (enabled) "Statiq NOC Suite enabled" else "Statiq NOC Suite paused (reload to restore stock page)"
            )
        }
    }

    fun toggleFullscreen() {
        _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun setFullscreen(enabled: Boolean) {
        _uiState.update { it.copy(isFullscreen = enabled) }
    }

    fun updateNotificationPrefs(
        notifyNew: Boolean? = null,
        notifyOverdue: Boolean? = null,
        notifyCritical: Boolean? = null,
        notifyDownloads: Boolean? = null,
        syncMinutes: Int? = null
    ) {
        viewModelScope.launch {
            repo.updateNotificationSettings(
                notifyNew = notifyNew,
                notifyOverdue = notifyOverdue,
                notifyCritical = notifyCritical,
                notifyDownloads = notifyDownloads,
                syncMinutes = syncMinutes
            )
            if (syncMinutes != null) {
                NocMonitorWorker.schedule(appContext, syncMinutes)
            }
        }
    }

    fun onNocSnapshotJson(rawJson: String) {
        val snap = runCatching {
            val obj = JSONObject(rawJson)
            val idsArr = obj.optJSONArray("newTicketIds")
            val ticketIds = if (idsArr != null) {
                List(idsArr.length()) { idx -> idsArr.optString(idx) }.filter { it.isNotBlank() }
            } else {
                emptyList()
            }
            NocSnapshot(
                mounted = obj.optBoolean("mounted", false),
                onComplaints = obj.optBoolean("onComplaints", false),
                view = obj.optString("view", "complaints"),
                totalOpen = obj.optInt("totalOpen", 0),
                overdueCount = obj.optInt("overdueCount", 0),
                dueTodayCount = obj.optInt("dueTodayCount", 0),
                criticalCount = obj.optInt("criticalCount", 0),
                noEngCount = obj.optInt("noEngCount", 0),
                newCount = obj.optInt("newCount", 0),
                newTicketIds = ticketIds,
                scannedAt = obj.optLong("scannedAt", System.currentTimeMillis())
            )
        }.getOrNull() ?: return

        val prev = _uiState.value.snapshot
        _uiState.update { it.copy(snapshot = snap) }

        viewModelScope.launch {
            val prefs = repo.current()
            val sig = buildString {
                append(snap.newTicketIds.sorted().joinToString(","))
                append("|O=").append(snap.overdueCount)
                append("|C=").append(snap.criticalCount)
            }

            repo.updateSnapshotCache(
                signature = sig,
                totalOpen = snap.totalOpen,
                overdueCount = snap.overdueCount,
                scannedAt = snap.scannedAt
            )

            if (!prefs.nocScriptEnabled || sig == lastAlertSignature) return@launch

            var notified = false
            if (prefs.notifyOnNewTickets && snap.newCount > 0 && snap.newTicketIds.isNotEmpty()) {
                val leadId = snap.newTicketIds.first()
                val title = if (snap.newCount == 1) {
                    "New Complaint: $leadId"
                } else {
                    "${snap.newCount} New Complaints"
                }
                val body = "Tickets: ${snap.newTicketIds.take(4).joinToString(", ")} • Open queue: ${snap.totalOpen}"
                if (NocNotificationManager.showComplaintAlert(appContext, title, body, leadId, "NEW_TICKET")) {
                    repo.addAlert(
                        NocAlertItem(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            body = body,
                            ticketId = leadId,
                            category = "NEW",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    notified = true
                }
            } else if (prefs.notifyOnOverdue && snap.overdueCount > prev.overdueCount && snap.overdueCount > 0) {
                val title = "Overdue SLA Alert (${snap.overdueCount})"
                val body = "${snap.overdueCount} complaints overdue, ${snap.dueTodayCount} due today, ${snap.noEngCount} unassigned."
                if (NocNotificationManager.showComplaintAlert(appContext, title, body, "", "SLA_OVERDUE")) {
                    repo.addAlert(
                        NocAlertItem(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            body = body,
                            category = "OVERDUE",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    notified = true
                }
            } else if (prefs.notifyOnCritical && snap.criticalCount > prev.criticalCount && snap.criticalCount > 0) {
                val title = "Critical Priority Alert (${snap.criticalCount})"
                val body = "${snap.criticalCount} critical open complaints need NOC attention."
                if (NocNotificationManager.showComplaintAlert(appContext, title, body, "", "CRITICAL")) {
                    repo.addAlert(
                        NocAlertItem(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            body = body,
                            category = "CRITICAL",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    notified = true
                }
            }

            if (notified) {
                lastAlertSignature = sig
            }
        }
    }

    fun onWebNotification(title: String, body: String, ticketId: String) {
        viewModelScope.launch {
            val cleanTitle = title.ifBlank { "Cristalina NOC Alert" }
            val cleanBody = body.ifBlank { "New update in Cristalina Complaints" }
            NocNotificationManager.showComplaintAlert(
                context = appContext,
                title = cleanTitle,
                body = cleanBody,
                ticketId = ticketId,
                category = "PORTAL"
            )
            repo.addAlert(
                NocAlertItem(
                    id = UUID.randomUUID().toString(),
                    title = cleanTitle,
                    body = cleanBody,
                    ticketId = ticketId,
                    category = "PORTAL",
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun onDownloadBase64(base64: String, fileName: String, mimeType: String) {
        viewModelScope.launch {
            val result = DownloadStorageHelper.saveBase64File(appContext, base64, fileName, mimeType)
            handleDownloadResult(result)
        }
    }

    suspend fun saveGeneratedPdfBytes(bytes: ByteArray, fileName: String): Result<DownloadedFileItem> {
        val result = DownloadStorageHelper.saveBytesFile(appContext, bytes, fileName, "application/pdf")
        handleDownloadResult(result)
        return result
    }

    fun onDownloadHttpUrl(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        viewModelScope.launch {
            showMessage("Downloading file…")
            val result = DownloadStorageHelper.downloadHttpUrl(
                context = appContext,
                urlString = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType
            )
            handleDownloadResult(result)
        }
    }

    private suspend fun handleDownloadResult(result: Result<DownloadedFileItem>) {
        result.onSuccess { item ->
            repo.addDownload(item)
            val prefs = repo.current()
            if (prefs.notifyOnDownloads) {
                NocNotificationManager.showDownloadComplete(
                    context = appContext,
                    fileName = item.fileName,
                    contentUri = Uri.parse(item.uriString),
                    mimeType = item.mimeType
                )
            }
            showMessage("Saved ${item.fileName} to Downloads")
        }.onFailure { err ->
            showMessage("Download failed: ${err.message ?: "Unknown error"}")
        }
    }

    fun sendTestNotification() {
        viewModelScope.launch {
            if (!NocNotificationManager.hasNotificationPermission(appContext)) {
                showMessage("Grant notification permission first to receive alerts")
                return@launch
            }
            val snap = _uiState.value.snapshot
            val title = if (snap.totalOpen > 0) {
                "NOC Test Alert • ${snap.totalOpen} Open"
            } else {
                "Cristalina NOC Alerts Active"
            }
            val body = if (snap.overdueCount > 0) {
                "${snap.overdueCount} overdue and ${snap.criticalCount} critical complaints detected. Tap to open NOC Suite."
            } else {
                "Push notifications and manual SLA alerts are configured and ready."
            }
            val posted = NocNotificationManager.showComplaintAlert(
                context = appContext,
                title = title,
                body = body,
                ticketId = snap.newTicketIds.firstOrNull() ?: "",
                category = "TEST"
            )
            if (posted) {
                repo.addAlert(
                    NocAlertItem(
                        id = UUID.randomUUID().toString(),
                        title = title,
                        body = body,
                        ticketId = snap.newTicketIds.firstOrNull() ?: "",
                        category = "TEST",
                        timestamp = System.currentTimeMillis()
                    )
                )
                showMessage("Test push notification sent")
            } else {
                showMessage("Notification blocked by system settings")
            }
        }
    }

    fun openDownload(item: DownloadedFileItem) {
        if (!DownloadStorageHelper.openFile(appContext, item)) {
            showMessage("No app found to open ${item.fileName}")
        }
    }

    fun shareDownload(item: DownloadedFileItem) {
        if (!DownloadStorageHelper.shareFile(appContext, item)) {
            showMessage("Unable to share ${item.fileName}")
        }
    }

    fun removeDownload(id: String) {
        viewModelScope.launch { repo.removeDownload(id) }
    }

    fun clearDownloads() {
        viewModelScope.launch { repo.clearDownloads() }
    }

    fun clearAlerts() {
        viewModelScope.launch { repo.clearAlerts() }
    }

    fun handleDeepLink(complaintId: String?, openNocView: Boolean) {
        _uiState.update {
            it.copy(
                activeTab = PortalTab.CRISTALINA,
                pendingComplaintToOpen = complaintId?.takeIf { id -> id.isNotBlank() },
                pendingViewToSwitch = if (openNocView) "noc" else it.pendingViewToSwitch
            )
        }
    }

    fun consumePendingComplaint() {
        _uiState.update { it.copy(pendingComplaintToOpen = null) }
    }

    fun consumePendingView() {
        _uiState.update { it.copy(pendingViewToSwitch = null) }
    }

    fun effectiveUpdateManifestUrl(): String {
        val saved = _uiState.value.preferences.updateManifestUrl.trim()
        return saved.ifEmpty { AppUpdateManager.defaultManifestUrl(appContext) }
    }

    fun saveUpdateSettings(manifestUrl: String, autoCheck: Boolean) {
        viewModelScope.launch {
            val normalized = AppUpdateManager.normalizeManifestUrl(manifestUrl)
            val toSave = if (manifestUrl.isBlank()) "" else normalized.ifEmpty { manifestUrl.trim() }
            repo.setUpdateSettings(toSave, autoCheck)
            showMessage(
                if (toSave.isBlank()) "Update feed cleared" else "Saved GitHub update feed"
            )
        }
    }

    fun checkForAppUpdates(manual: Boolean, customManifestUrl: String? = null) {
        if (_uiState.value.appUpdate.phase == AppUpdatePhase.CHECKING ||
            _uiState.value.appUpdate.phase == AppUpdatePhase.DOWNLOADING
        ) {
            return
        }
        viewModelScope.launch {
            val prefs = repo.current()
            if (!manual && !prefs.autoCheckUpdates) return@launch
            val urlToUse = customManifestUrl?.trim()?.takeIf { it.isNotEmpty() }
                ?: prefs.updateManifestUrl.trim().ifEmpty { AppUpdateManager.defaultManifestUrl(appContext) }
            if (urlToUse.isBlank()) {
                if (manual) {
                    showMessage("Enter your GitHub owner/repo or version.json URL first")
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        phase = AppUpdatePhase.CHECKING,
                        errorMessage = null
                    )
                )
            }

            when (val res = AppUpdateManager.checkForUpdate(urlToUse)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val rel = res.release
                    _uiState.update {
                        it.copy(
                            appUpdate = AppUpdateUiState(
                                phase = AppUpdatePhase.AVAILABLE,
                                showDialog = true,
                                remoteVersionCode = rel.versionCode,
                                remoteVersionName = rel.versionName,
                                apkUrl = rel.apkUrl,
                                sha256 = rel.sha256,
                                forceUpdate = rel.force,
                                releaseNotes = rel.notes
                            )
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update { it.copy(appUpdate = AppUpdateUiState()) }
                    if (manual) {
                        showMessage("You are on the latest version (v${res.currentVersionName})")
                    }
                }
                is UpdateCheckResult.NotConfigured -> {
                    _uiState.update { it.copy(appUpdate = AppUpdateUiState()) }
                    if (manual) showMessage(res.reason)
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            appUpdate = if (manual) {
                                AppUpdateUiState(
                                    phase = AppUpdatePhase.ERROR,
                                    showDialog = false,
                                    errorMessage = res.message
                                )
                            } else {
                                AppUpdateUiState()
                            }
                        )
                    }
                    if (manual) showMessage("Update check failed: ${res.message}")
                }
            }
        }
    }

    fun startUpdateDownloadAndInstall() {
        val current = _uiState.value.appUpdate
        if (current.phase == AppUpdatePhase.DOWNLOADING || current.apkUrl.isBlank()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        phase = AppUpdatePhase.DOWNLOADING,
                        showDialog = true,
                        downloadedBytes = 0L,
                        totalBytes = -1L,
                        errorMessage = null
                    )
                )
            }

            val release = RemoteReleaseInfo(
                versionCode = current.remoteVersionCode,
                versionName = current.remoteVersionName,
                apkUrl = current.apkUrl,
                sha256 = current.sha256,
                force = current.forceUpdate,
                notes = current.releaseNotes
            )

            val downloadResult = AppUpdateManager.downloadAndVerifyApk(
                context = appContext,
                release = release
            ) { bytes, total ->
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            phase = AppUpdatePhase.DOWNLOADING,
                            downloadedBytes = bytes,
                            totalBytes = total
                        )
                    )
                }
            }

            downloadResult.onSuccess { apkFile ->
                when (val installRes = AppUpdateManager.launchApkInstaller(appContext, apkFile)) {
                    InstallLaunchResult.Launched -> {
                        _uiState.update {
                            it.copy(
                                appUpdate = it.appUpdate.copy(
                                    phase = AppUpdatePhase.READY_TO_INSTALL,
                                    downloadedApkPath = apkFile.absolutePath,
                                    errorMessage = null
                                )
                            )
                        }
                    }
                    InstallLaunchResult.NeedsUnknownSourcesPermission -> {
                        _uiState.update {
                            it.copy(
                                appUpdate = it.appUpdate.copy(
                                    phase = AppUpdatePhase.NEEDS_PERMISSION,
                                    downloadedApkPath = apkFile.absolutePath,
                                    errorMessage = null
                                )
                            )
                        }
                    }
                    is InstallLaunchResult.Failed -> {
                        _uiState.update {
                            it.copy(
                                appUpdate = it.appUpdate.copy(
                                    phase = AppUpdatePhase.ERROR,
                                    downloadedApkPath = apkFile.absolutePath,
                                    errorMessage = installRes.message
                                )
                            )
                        }
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            phase = AppUpdatePhase.ERROR,
                            errorMessage = err.message ?: "Download failed"
                        )
                    )
                }
            }
        }
    }

    fun retryDownloadedApkInstall() {
        val path = _uiState.value.appUpdate.downloadedApkPath ?: return
        val file = java.io.File(path)
        if (!file.exists()) {
            startUpdateDownloadAndInstall()
            return
        }
        when (val res = AppUpdateManager.launchApkInstaller(appContext, file)) {
            InstallLaunchResult.Launched -> {
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            phase = AppUpdatePhase.READY_TO_INSTALL,
                            errorMessage = null
                        )
                    )
                }
            }
            InstallLaunchResult.NeedsUnknownSourcesPermission -> {
                _uiState.update {
                    it.copy(appUpdate = it.appUpdate.copy(phase = AppUpdatePhase.NEEDS_PERMISSION))
                }
            }
            is InstallLaunchResult.Failed -> {
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            phase = AppUpdatePhase.ERROR,
                            errorMessage = res.message
                        )
                    )
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        val current = _uiState.value.appUpdate
        if (current.forceUpdate && current.phase != AppUpdatePhase.READY_TO_INSTALL) return
        _uiState.update {
            it.copy(appUpdate = it.appUpdate.copy(showDialog = false))
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}

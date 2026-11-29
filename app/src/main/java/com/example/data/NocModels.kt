package com.example.data

enum class PortalTab {
    CRISTALINA,
    CSMS,
    SUPPORT
}

data class TabWebState(
    val url: String,
    val title: String,
    val progress: Int = 0,
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val errorMessage: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false
)

data class CsmsLookupContext(
    val chargerQuery: String,
    val ticketId: String
)

data class NocSnapshot(
    val mounted: Boolean = false,
    val onComplaints: Boolean = false,
    val view: String = "complaints",
    val totalOpen: Int = 0,
    val overdueCount: Int = 0,
    val dueTodayCount: Int = 0,
    val criticalCount: Int = 0,
    val noEngCount: Int = 0,
    val newCount: Int = 0,
    val newTicketIds: List<String> = emptyList(),
    val scannedAt: Long = 0L
)

data class DownloadedFileItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val uriString: String,
    val sizeBytes: Long,
    val timestamp: Long
)

data class NocAlertItem(
    val id: String,
    val title: String,
    val body: String,
    val ticketId: String = "",
    val category: String = "NOC",
    val timestamp: Long
)

data class NocPreferences(
    val isDesktopMode: Boolean = false,
    val nocScriptEnabled: Boolean = true,
    val notifyOnNewTickets: Boolean = true,
    val notifyOnOverdue: Boolean = true,
    val notifyOnCritical: Boolean = true,
    val notifyOnDownloads: Boolean = true,
    val backgroundSyncMinutes: Int = 0,
    val supportWebUrl: String = "https://statiq.in",
    val lastNotifiedSignature: String = "",
    val lastKnownTotalOpen: Int = 0,
    val lastKnownOverdueCount: Int = 0,
    val lastKnownScanAt: Long = 0L,
    val updateManifestUrl: String = "",
    val autoCheckUpdates: Boolean = true,
    val downloads: List<DownloadedFileItem> = emptyList(),
    val alerts: List<NocAlertItem> = emptyList()
)

enum class AppUpdatePhase {
    IDLE,
    CHECKING,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    NEEDS_PERMISSION,
    READY_TO_INSTALL,
    ERROR
}

data class AppUpdateUiState(
    val phase: AppUpdatePhase = AppUpdatePhase.IDLE,
    val showDialog: Boolean = false,
    val remoteVersionCode: Int = 0,
    val remoteVersionName: String = "",
    val apkUrl: String = "",
    val sha256: String = "",
    val forceUpdate: Boolean = false,
    val releaseNotes: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null,
    val downloadedApkPath: String? = null
)

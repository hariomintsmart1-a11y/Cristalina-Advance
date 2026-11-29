package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Base64
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.camera.GpsPhotoStamper
import com.example.data.AppUpdatePhase
import com.example.data.CsmsLookupContext
import com.example.data.NocSnapshot
import com.example.data.PortalTab
import com.example.data.TabWebState
import com.example.downloads.PdfReportHelper
import com.example.notifications.NocNotificationManager
import com.example.updates.AppUpdateManager
import com.example.ui.theme.NocBlue
import com.example.ui.theme.NocGreen
import com.example.ui.theme.NocNavy
import com.example.ui.theme.NocNavyDark
import com.example.ui.theme.NocNavyLight
import com.example.ui.theme.NocOrange
import com.example.ui.theme.NocRed
import com.example.webview.CristalinaWebBridge
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CristalinaWebScreen(viewModel: NocViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    if (!uiState.isAuthenticated) {
        SignInScreen(
            errorMessage = uiState.authErrorMessage,
            onClearError = { viewModel.clearAuthError() },
            onSignIn = { user, pass -> viewModel.signIn(user, pass) }
        )
        return
    }

    val snackbarHostState = remember { SnackbarHostState() }

    var cristalinaWebView by remember { mutableStateOf<WebView?>(null) }
    var csmsWebView by remember { mutableStateOf<WebView?>(null) }
    var supportWebView by remember { mutableStateOf<WebView?>(null) }

    val activeWebView = when (uiState.activeTab) {
        PortalTab.CRISTALINA -> cristalinaWebView
        PortalTab.CSMS -> csmsWebView
        PortalTab.SUPPORT -> supportWebView
    }

    var showDownloadsSheet by remember { mutableStateOf(false) }
    var showAlertsSheet by remember { mutableStateOf(false) }
    var showUploadChooser by remember { mutableStateOf(false) }
    var showSupportUrlDialog by remember { mutableStateOf(false) }
    var showLaunchSplash by remember { mutableStateOf(false) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingAllowMultiple by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingGpsDeferred by remember { mutableStateOf<Deferred<GpsPhotoStamper.GpsSnapshot>?>(null) }

    var hasNotificationPermission by remember {
        mutableStateOf(NocNotificationManager.hasNotificationPermission(context))
    }
    var hasLocationPermission by remember {
        mutableStateOf(GpsPhotoStamper.hasLocationPermission(context))
    }

    fun finishFileChooser(uris: Array<Uri>?) {
        pendingFileCallback?.onReceiveValue(uris)
        pendingFileCallback = null
        showUploadChooser = false
    }

    LaunchedEffect(showUploadChooser) {
        hasLocationPermission = GpsPhotoStamper.hasLocationPermission(context)
        if (showUploadChooser && hasLocationPermission) {
            pendingGpsDeferred?.cancel()
            pendingGpsDeferred = scope.async(Dispatchers.IO) {
                GpsPhotoStamper.captureCurrentLocation(context, timeoutMs = 2600L)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted && NocNotificationManager.hasNotificationPermission(context)
        if (granted) {
            viewModel.showMessage("Push notifications enabled")
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { saved ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        val gpsJob = pendingGpsDeferred
        pendingCameraUri = null
        pendingCameraFile = null
        pendingGpsDeferred = null

        if (saved && uri != null && file != null) {
            scope.launch {
                val gps = runCatching { gpsJob?.await() }.getOrNull()
                    ?: GpsPhotoStamper.captureCurrentLocation(context, timeoutMs = 2200L)
                val stampedResult = GpsPhotoStamper.stampPhotoWithGpsAndTime(context, file, gps)
                stampedResult.onSuccess {
                    val statusMsg = if (gps.hasFix) {
                        "Photo stamped with GPS location & timestamp"
                    } else {
                        "Photo stamped with timestamp (GPS unavailable)"
                    }
                    viewModel.showMessage(statusMsg)
                }
                finishFileChooser(arrayOf(uri))
            }
        } else if (saved && uri != null) {
            finishFileChooser(arrayOf(uri))
        } else {
            finishFileChooser(null)
        }
    }

    fun launchCameraCapture() {
        hasLocationPermission = GpsPhotoStamper.hasLocationPermission(context)
        if (hasLocationPermission && (pendingGpsDeferred == null || pendingGpsDeferred?.isCancelled == true)) {
            pendingGpsDeferred = scope.async(Dispatchers.IO) {
                GpsPhotoStamper.captureCurrentLocation(context, timeoutMs = 2800L)
            }
        }
        val dir = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }
        val photoFile = File(dir, "noc_gps_capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        pendingCameraFile = photoFile
        pendingCameraUri = uri
        showUploadChooser = false
        takePictureLauncher.launch(uri)
    }

    val cameraAndLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val cameraGranted = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasLocationPermission = GpsPhotoStamper.hasLocationPermission(context)
        if (cameraGranted) {
            launchCameraCapture()
        } else {
            viewModel.showMessage("Camera permission denied")
            finishFileChooser(null)
        }
    }

    fun requestGpsCameraCapture() {
        val cameraGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        val locGranted = GpsPhotoStamper.hasLocationPermission(context)
        hasLocationPermission = locGranted
        if (cameraGranted && locGranted) {
            launchCameraCapture()
        } else {
            val needed = buildList {
                if (!cameraGranted) add(Manifest.permission.CAMERA)
                if (!locGranted) {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            }
            cameraAndLocationPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    val pickSingleVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        finishFileChooser(uri?.let { arrayOf(it) })
    }

    val pickMultipleVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        finishFileChooser(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    val openSingleDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        finishFileChooser(uri?.let { arrayOf(it) })
    }

    val openMultipleDocumentsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        finishFileChooser(if (uris.isNotEmpty()) uris.toTypedArray() else null)
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (AppUpdateManager.canRequestPackageInstalls(context)) {
            viewModel.retryDownloadedApkInstall()
        } else {
            viewModel.showMessage("Allow 'Install unknown apps' to upgrade the APK")
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.checkForAppUpdates(manual = false)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = NocNotificationManager.hasNotificationPermission(context)
                cristalinaWebView?.onResume()
                csmsWebView?.onResume()
                supportWebView?.onResume()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                cristalinaWebView?.onPause()
                csmsWebView?.onPause()
                supportWebView?.onPause()
                CookieManager.getInstance().flush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    fun applyViewModeToWebView(wv: WebView?, desktop: Boolean, useCsmsHelper: Boolean) {
        wv ?: return
        val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
        wv.settings.userAgentString = if (desktop) DESKTOP_USER_AGENT else defaultUa
        wv.settings.loadWithOverviewMode = desktop
        wv.settings.useWideViewPort = true
        val arg = if (desktop) "true" else "false"
        val js = if (useCsmsHelper) {
            "window.__CSMS_HELPER__ && window.__CSMS_HELPER__.setViewMode($arg);"
        } else {
            "window.__NQ_API__ && window.__NQ_API__.setViewMode($arg);"
        }
        wv.evaluateJavascript(js, null)
    }

    // Apply Mobile / Desktop mode across ALL mounted live portals
    LaunchedEffect(uiState.preferences.isDesktopMode, cristalinaWebView, csmsWebView, supportWebView) {
        val desktop = uiState.preferences.isDesktopMode
        applyViewModeToWebView(cristalinaWebView, desktop, useCsmsHelper = false)
        applyViewModeToWebView(csmsWebView, desktop, useCsmsHelper = true)
        applyViewModeToWebView(supportWebView, desktop, useCsmsHelper = true)
    }

    // Trigger pending charger search in CSMS when jumped from Cristalina
    LaunchedEffect(uiState.pendingCsmsSearchQuery, uiState.csmsTab.isLoading, csmsWebView) {
        val query = uiState.pendingCsmsSearchQuery ?: return@LaunchedEffect
        val wv = csmsWebView ?: return@LaunchedEffect
        if (uiState.csmsTab.isLoading) return@LaunchedEffect
        val quoted = JSONObject.quote(query)
        wv.evaluateJavascript(
            "window.__CSMS_HELPER__ && window.__CSMS_HELPER__.searchCharger($quoted);",
            null
        )
        viewModel.consumePendingCsmsSearch()
    }

    // Handle deep links into NOC View or specific Complaint ID
    LaunchedEffect(
        uiState.snapshot.mounted,
        uiState.pendingViewToSwitch,
        uiState.pendingComplaintToOpen,
        cristalinaWebView
    ) {
        val wv = cristalinaWebView ?: return@LaunchedEffect
        if (!uiState.snapshot.mounted) return@LaunchedEffect

        uiState.pendingViewToSwitch?.let { targetView ->
            val quoted = JSONObject.quote(targetView)
            wv.evaluateJavascript("window.__NQ_API__ && window.__NQ_API__.setView($quoted);", null)
            viewModel.consumePendingView()
        }

        uiState.pendingComplaintToOpen?.let { ticketId ->
            val quoted = JSONObject.quote(ticketId)
            wv.evaluateJavascript("window.__NQ_API__ && window.__NQ_API__.openComplaint($quoted);", null)
            viewModel.consumePendingComplaint()
        }
    }

    val activeCanGoBack = uiState.activeTabState.canGoBack
    BackHandler(enabled = uiState.isFullscreen || activeCanGoBack) {
        when {
            uiState.isFullscreen -> viewModel.setFullscreen(false)
            activeWebView?.canGoBack() == true -> activeWebView.goBack()
        }
    }

    fun injectPortalScript(tab: PortalTab, view: WebView, url: String?) {
        val host = url?.let { runCatching { Uri.parse(it).host.orEmpty() }.getOrNull() }.orEmpty()
        if (tab != PortalTab.SUPPORT && !host.endsWith("statiq.in", ignoreCase = true)) return

        val desktop = uiState.preferences.isDesktopMode
        val modeArg = if (desktop) "true" else "false"

        if (tab == PortalTab.CRISTALINA) {
            if (!uiState.preferences.nocScriptEnabled) return
            view.evaluateJavascript(
                "(function(){if(window.__NQ5__){if(window.__NQ_API__)window.__NQ_API__.setViewMode($modeArg);return '1';}return '0';})()"
            ) { result ->
                if (result != "\"1\"") {
                    scope.launch {
                        val script = viewModel.getNocScript()
                        view.evaluateJavascript(script) {
                            view.evaluateJavascript(
                                "window.__NQ_API__ && window.__NQ_API__.setViewMode($modeArg);",
                                null
                            )
                        }
                    }
                }
            }
        } else {
            // CSMS and Support Web share the lightweight csms_mobile_helper.js (universal copy/paste + viewport + blob helper)
            view.evaluateJavascript(
                "(function(){if(window.__CSMS_HELPER_LOADED__){if(window.__CSMS_HELPER__)window.__CSMS_HELPER__.setViewMode($modeArg);return '1';}return '0';})()"
            ) { result ->
                if (result != "\"1\"") {
                    scope.launch {
                        val script = viewModel.getCsmsScript()
                        view.evaluateJavascript(script) {
                            view.evaluateJavascript(
                                "window.__CSMS_HELPER__ && window.__CSMS_HELPER__.setViewMode($modeArg);",
                                null
                            )
                            if (tab == PortalTab.CSMS) {
                                val pendingQ = uiState.pendingCsmsSearchQuery
                                if (!pendingQ.isNullOrBlank()) {
                                    val quoted = JSONObject.quote(pendingQ)
                                    view.evaluateJavascript(
                                        "window.__CSMS_HELPER__ && window.__CSMS_HELPER__.searchCharger($quoted);",
                                        null
                                    )
                                    viewModel.consumePendingCsmsSearch()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun copySelectionFromActivePortal() {
        val wv = activeWebView
        if (wv == null) {
            viewModel.showMessage("Portal not ready yet")
            return
        }
        val js = """
            (function(){
              if (window.__NQ_API__ && window.__NQ_API__.copySelectionOrInfo) {
                window.__NQ_API__.copySelectionOrInfo();
                return;
              }
              if (window.__CSMS_HELPER__ && window.__CSMS_HELPER__.copySelectionOrInfo) {
                window.__CSMS_HELPER__.copySelectionOrInfo();
                return;
              }
              var sel = window.getSelection ? String(window.getSelection()).trim() : '';
              var text = sel || (document.title + ' - ' + location.href);
              if (window.AndroidBridge && window.AndroidBridge.copyToClipboard) {
                window.AndroidBridge.copyToClipboard(text);
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    fun copyActivePageUrl() {
        val url = activeWebView?.url?.takeIf { it.isNotBlank() } ?: uiState.activeTabState.url
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Portal URL", url))
        viewModel.showMessage("Copied page URL")
    }

    fun pasteClipboardIntoActivePortal() {
        val wv = activeWebView
        if (wv == null) {
            viewModel.showMessage("Portal not ready yet")
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (clipText.isEmpty()) {
            viewModel.showMessage("Clipboard is empty")
            return
        }
        val quoted = JSONObject.quote(clipText)
        val js = """
            (function(){
              var txt = $quoted;
              if (window.__NQ_API__ && window.__NQ_API__.pasteText) {
                return window.__NQ_API__.pasteText(txt) ? '1' : '0';
              }
              if (window.__CSMS_HELPER__ && window.__CSMS_HELPER__.pasteText) {
                return window.__CSMS_HELPER__.pasteText(txt) ? '1' : '0';
              }
              var el = document.activeElement;
              if (!el || !('value' in el)) return '0';
              var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
              var desc = Object.getOwnPropertyDescriptor(proto, 'value');
              if (desc && desc.set) desc.set.call(el, txt); else el.value = txt;
              el.dispatchEvent(new Event('input', { bubbles: true }));
              el.dispatchEvent(new Event('change', { bubbles: true }));
              return '1';
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { res ->
            if (res == "\"1\"") {
                viewModel.showMessage("Pasted into active field")
            } else {
                viewModel.showMessage("Tap an input field first, then paste")
            }
        }
    }

    fun captureScreenshot() {
        val wv = activeWebView
        if (wv == null || wv.width <= 0 || wv.height <= 0) {
            viewModel.showMessage("Wait for page to render before capturing")
            return
        }
        captureWebViewBitmap(context, wv) { bmp ->
            if (bmp != null) {
                viewModel.onScreenshotCaptured(bmp)
            } else {
                viewModel.showMessage("Unable to capture screenshot")
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                )
            },
            topBar = {
                AnimatedVisibility(visible = !uiState.isFullscreen) {
                    CristalinaTopBar(
                        activeTab = uiState.activeTab,
                        activeTabUrl = uiState.activeTabState.url,
                        isSplitView = uiState.isSplitView,
                        isDesktopMode = uiState.preferences.isDesktopMode,
                        snapshot = uiState.snapshot,
                        cristalinaLoading = uiState.cristalinaTab.isLoading,
                        csmsLoading = uiState.csmsTab.isLoading,
                        supportLoading = uiState.supportTab.isLoading,
                        onSelectTab = { tab ->
                            viewModel.selectTab(tab)
                            if (tab == PortalTab.SUPPORT && uiState.isSplitView) {
                                viewModel.toggleSplitView()
                            }
                        },
                        onToggleSplitView = {
                            if (uiState.activeTab == PortalTab.SUPPORT) {
                                viewModel.selectTab(PortalTab.CRISTALINA)
                            }
                            viewModel.toggleSplitView()
                        },
                        onSelectMobile = { viewModel.setDesktopMode(false) },
                        onSelectDesktop = { viewModel.setDesktopMode(true) },
                        onToggleFullscreen = { viewModel.toggleFullscreen() },
                        onCaptureScreenshot = { captureScreenshot() },
                        onCopySelection = { copySelectionFromActivePortal() },
                        onCopyPageUrl = { copyActivePageUrl() },
                        onPasteClipboard = { pasteClipboardIntoActivePortal() }
                    )
                }
            },
            bottomBar = {
                AnimatedVisibility(visible = !uiState.isFullscreen) {
                    val tabState = uiState.activeTabState
                    CristalinaBottomBar(
                        activeTab = uiState.activeTab,
                        canGoBack = tabState.canGoBack,
                        canGoForward = tabState.canGoForward,
                        isNocView = uiState.snapshot.view == "noc",
                        nocMounted = uiState.snapshot.mounted,
                        downloadsCount = uiState.preferences.downloads.size,
                        alertBadgeCount = if (uiState.snapshot.overdueCount > 0) {
                            uiState.snapshot.overdueCount
                        } else {
                            uiState.preferences.alerts.size
                        },
                        onBack = { activeWebView?.goBack() },
                        onForward = { activeWebView?.goForward() },
                        onReload = { activeWebView?.reload() },
                        onPrimaryCenterAction = {
                            when (uiState.activeTab) {
                                PortalTab.CRISTALINA -> {
                                    val wv = cristalinaWebView
                                    if (wv != null && uiState.snapshot.mounted) {
                                        wv.evaluateJavascript("window.__NQ_API__ && window.__NQ_API__.toggleView();", null)
                                    } else {
                                        wv?.loadUrl(NocUiState.DEFAULT_PORTAL_URL)
                                    }
                                }
                                PortalTab.CSMS -> {
                                    csmsWebView?.loadUrl(NocUiState.DEFAULT_CSMS_URL)
                                }
                                PortalTab.SUPPORT -> {
                                    showSupportUrlDialog = true
                                }
                            }
                        },
                        onOpenDownloads = { showDownloadsSheet = true },
                        onOpenAlerts = { showAlertsSheet = true }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
            ) {
                if (uiState.isSplitView && uiState.activeTab != PortalTab.SUPPORT) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val horizontalSplit = maxWidth >= 720.dp
                        if (horizontalSplit) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                    PortalWebViewPane(
                                        tab = PortalTab.CRISTALINA,
                                        initialUrl = NocUiState.DEFAULT_PORTAL_URL,
                                        tabState = uiState.cristalinaTab,
                                        isVisible = true,
                                        isDesktopMode = uiState.preferences.isDesktopMode,
                                        splitHeaderLabel = "Cristalina",
                                        isSplitFocused = uiState.activeTab == PortalTab.CRISTALINA,
                                        onFocusTab = { viewModel.selectTab(PortalTab.CRISTALINA) },
                                        onWebViewCreated = { cristalinaWebView = it },
                                        viewModel = viewModel,
                                        onInjectScript = { wv, url -> injectPortalScript(PortalTab.CRISTALINA, wv, url) },
                                        onRequestFileChooser = { cb, multi, captureDirect ->
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = cb
                                            pendingAllowMultiple = multi
                                            if (captureDirect) {
                                                requestGpsCameraCapture()
                                            } else {
                                                showUploadChooser = true
                                            }
                                        }
                                    )
                                }
                                VerticalDivider(thickness = 2.dp, color = NocNavyLight)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        CsmsLookupBar(
                                            lookup = uiState.csmsLookup,
                                            onSearchAgain = { viewModel.triggerCsmsSearch(it) },
                                            onBackToCristalina = { viewModel.selectTab(PortalTab.CRISTALINA) },
                                            onDismiss = { viewModel.dismissCsmsLookup() }
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            PortalWebViewPane(
                                                tab = PortalTab.CSMS,
                                                initialUrl = NocUiState.DEFAULT_CSMS_URL,
                                                tabState = uiState.csmsTab,
                                                isVisible = true,
                                                isDesktopMode = uiState.preferences.isDesktopMode,
                                                splitHeaderLabel = "CSMS Logs",
                                                isSplitFocused = uiState.activeTab == PortalTab.CSMS,
                                                onFocusTab = { viewModel.selectTab(PortalTab.CSMS) },
                                                onWebViewCreated = { csmsWebView = it },
                                                viewModel = viewModel,
                                                onInjectScript = { wv, url -> injectPortalScript(PortalTab.CSMS, wv, url) },
                                                onRequestFileChooser = { cb, multi, captureDirect ->
                                                    pendingFileCallback?.onReceiveValue(null)
                                                    pendingFileCallback = cb
                                                    pendingAllowMultiple = multi
                                                    if (captureDirect) requestGpsCameraCapture() else showUploadChooser = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    PortalWebViewPane(
                                        tab = PortalTab.CRISTALINA,
                                        initialUrl = NocUiState.DEFAULT_PORTAL_URL,
                                        tabState = uiState.cristalinaTab,
                                        isVisible = true,
                                        isDesktopMode = uiState.preferences.isDesktopMode,
                                        splitHeaderLabel = "Cristalina",
                                        isSplitFocused = uiState.activeTab == PortalTab.CRISTALINA,
                                        onFocusTab = { viewModel.selectTab(PortalTab.CRISTALINA) },
                                        onWebViewCreated = { cristalinaWebView = it },
                                        viewModel = viewModel,
                                        onInjectScript = { wv, url -> injectPortalScript(PortalTab.CRISTALINA, wv, url) },
                                        onRequestFileChooser = { cb, multi, captureDirect ->
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = cb
                                            pendingAllowMultiple = multi
                                            if (captureDirect) requestGpsCameraCapture() else showUploadChooser = true
                                        }
                                    )
                                }
                                HorizontalDivider(thickness = 2.dp, color = NocOrange)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        CsmsLookupBar(
                                            lookup = uiState.csmsLookup,
                                            onSearchAgain = { viewModel.triggerCsmsSearch(it) },
                                            onBackToCristalina = { viewModel.selectTab(PortalTab.CRISTALINA) },
                                            onDismiss = { viewModel.dismissCsmsLookup() }
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            PortalWebViewPane(
                                                tab = PortalTab.CSMS,
                                                initialUrl = NocUiState.DEFAULT_CSMS_URL,
                                                tabState = uiState.csmsTab,
                                                isVisible = true,
                                                isDesktopMode = uiState.preferences.isDesktopMode,
                                                splitHeaderLabel = "CSMS Logs",
                                                isSplitFocused = uiState.activeTab == PortalTab.CSMS,
                                                onFocusTab = { viewModel.selectTab(PortalTab.CSMS) },
                                                onWebViewCreated = { csmsWebView = it },
                                                viewModel = viewModel,
                                                onInjectScript = { wv, url -> injectPortalScript(PortalTab.CSMS, wv, url) },
                                                onRequestFileChooser = { cb, multi, captureDirect ->
                                                    pendingFileCallback?.onReceiveValue(null)
                                                    pendingFileCallback = cb
                                                    pendingAllowMultiple = multi
                                                    if (captureDirect) requestGpsCameraCapture() else showUploadChooser = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val isCristalinaActive = uiState.activeTab == PortalTab.CRISTALINA
                    val isCsmsActive = uiState.activeTab == PortalTab.CSMS
                    val isSupportActive = uiState.activeTab == PortalTab.SUPPORT

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (isCristalinaActive) 2f else 0f)
                    ) {
                        PortalWebViewPane(
                            tab = PortalTab.CRISTALINA,
                            initialUrl = NocUiState.DEFAULT_PORTAL_URL,
                            tabState = uiState.cristalinaTab,
                            isVisible = isCristalinaActive,
                            isDesktopMode = uiState.preferences.isDesktopMode,
                            splitHeaderLabel = null,
                            isSplitFocused = true,
                            onFocusTab = {},
                            onWebViewCreated = { cristalinaWebView = it },
                            viewModel = viewModel,
                            onInjectScript = { wv, url -> injectPortalScript(PortalTab.CRISTALINA, wv, url) },
                            onRequestFileChooser = { cb, multi, captureDirect ->
                                pendingFileCallback?.onReceiveValue(null)
                                pendingFileCallback = cb
                                pendingAllowMultiple = multi
                                if (captureDirect) requestGpsCameraCapture() else showUploadChooser = true
                            }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (isCsmsActive) 2f else 0f)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (isCsmsActive) {
                                CsmsLookupBar(
                                    lookup = uiState.csmsLookup,
                                    onSearchAgain = { viewModel.triggerCsmsSearch(it) },
                                    onBackToCristalina = { viewModel.selectTab(PortalTab.CRISTALINA) },
                                    onDismiss = { viewModel.dismissCsmsLookup() }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                PortalWebViewPane(
                                    tab = PortalTab.CSMS,
                                    initialUrl = NocUiState.DEFAULT_CSMS_URL,
                                    tabState = uiState.csmsTab,
                                    isVisible = isCsmsActive,
                                    isDesktopMode = uiState.preferences.isDesktopMode,
                                    splitHeaderLabel = null,
                                    isSplitFocused = true,
                                    onFocusTab = {},
                                    onWebViewCreated = { csmsWebView = it },
                                    viewModel = viewModel,
                                    onInjectScript = { wv, url -> injectPortalScript(PortalTab.CSMS, wv, url) },
                                    onRequestFileChooser = { cb, multi, captureDirect ->
                                        pendingFileCallback?.onReceiveValue(null)
                                        pendingFileCallback = cb
                                        pendingAllowMultiple = multi
                                        if (captureDirect) requestGpsCameraCapture() else showUploadChooser = true
                                    }
                                )
                            }
                        }
                    }

                    // 3rd WebView is lazy-mounted ONLY after Support Web is opened so cold start remains ultra-fast
                    if (uiState.supportWebMounted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (isSupportActive) 2f else 0f)
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (isSupportActive) {
                                    SupportUrlBar(
                                        currentUrl = uiState.supportTab.url,
                                        onEditUrl = { showSupportUrlDialog = true }
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    PortalWebViewPane(
                                        tab = PortalTab.SUPPORT,
                                        initialUrl = uiState.preferences.supportWebUrl,
                                        tabState = uiState.supportTab,
                                        isVisible = isSupportActive,
                                        isDesktopMode = uiState.preferences.isDesktopMode,
                                        splitHeaderLabel = null,
                                        isSplitFocused = true,
                                        onFocusTab = {},
                                        onWebViewCreated = { supportWebView = it },
                                        viewModel = viewModel,
                                        onInjectScript = { wv, url -> injectPortalScript(PortalTab.SUPPORT, wv, url) },
                                        onRequestFileChooser = { cb, multi, captureDirect ->
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = cb
                                            pendingAllowMultiple = multi
                                            if (captureDirect) requestGpsCameraCapture() else showUploadChooser = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating exit fullscreen button when fullscreen is active
                if (uiState.isFullscreen) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(12.dp)
                            .zIndex(5f)
                            .testTag("exit_fullscreen_button"),
                        shape = CircleShape,
                        color = NocNavy.copy(alpha = 0.88f),
                        shadowElevation = 6.dp
                    ) {
                        IconButton(
                            onClick = { viewModel.setFullscreen(false) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FullscreenExit,
                                contentDescription = stringResource(R.string.action_exit_fullscreen),
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Non-blocking launch attribution banner ("Designed by Hari Mishra") while WebViews load underneath
        AnimatedVisibility(
            visible = showLaunchSplash,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(20f)
        ) {
            LaunchAttributionOverlay(onDismiss = { showLaunchSplash = false })
        }
    }

    if (showUploadChooser) {
        UploadChooserSheet(
            allowMultiple = pendingAllowMultiple,
            hasLocationPermission = hasLocationPermission,
            onDismiss = { finishFileChooser(null) },
            onTakePhoto = {
                requestGpsCameraCapture()
            },
            onPickMedia = {
                showUploadChooser = false
                val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                if (pendingAllowMultiple) {
                    pickMultipleVisualMediaLauncher.launch(req)
                } else {
                    pickSingleVisualMediaLauncher.launch(req)
                }
            },
            onPickFiles = {
                showUploadChooser = false
                if (pendingAllowMultiple) {
                    openMultipleDocumentsLauncher.launch(arrayOf("*/*"))
                } else {
                    openSingleDocumentLauncher.launch(arrayOf("*/*"))
                }
            }
        )
    }

    if (showDownloadsSheet) {
        DownloadsSheet(
            downloads = uiState.preferences.downloads,
            onDismiss = { showDownloadsSheet = false },
            onOpen = { viewModel.openDownload(it) },
            onShare = { viewModel.shareDownload(it) },
            onDelete = { viewModel.removeDownload(it) },
            onClearAll = { viewModel.clearDownloads() }
        )
    }

    if (showAlertsSheet) {
        AlertsAndSettingsSheet(
            snapshot = uiState.snapshot,
            preferences = uiState.preferences,
            hasNotificationPermission = hasNotificationPermission,
            onDismiss = { showAlertsSheet = false },
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    hasNotificationPermission = NocNotificationManager.hasNotificationPermission(context)
                }
            },
            onToggleNocScript = { enabled ->
                viewModel.setNocScriptEnabled(enabled)
                if (enabled) {
                    cristalinaWebView?.let { injectPortalScript(PortalTab.CRISTALINA, it, it.url) }
                }
            },
            onUpdateNotificationPrefs = { newT, overdue, critical, downloads, syncMins ->
                viewModel.updateNotificationPrefs(newT, overdue, critical, downloads, syncMins)
            },
            onSendTestNotification = { viewModel.sendTestNotification() },
            onOpenComplaint = { ticketId ->
                viewModel.selectTab(PortalTab.CRISTALINA)
                val wv = cristalinaWebView ?: return@AlertsAndSettingsSheet
                val quoted = JSONObject.quote(ticketId)
                wv.evaluateJavascript("window.__NQ_API__ && window.__NQ_API__.openComplaint($quoted);", null)
            },
            onClearAlerts = { viewModel.clearAlerts() },
            effectiveUpdateUrl = viewModel.effectiveUpdateManifestUrl(),
            isCheckingUpdate = uiState.appUpdate.phase == AppUpdatePhase.CHECKING,
            onSaveUpdateSettings = { url, auto -> viewModel.saveUpdateSettings(url, auto) },
            onCheckForUpdate = { customUrl -> viewModel.checkForAppUpdates(manual = true, customManifestUrl = customUrl) },
            onLockApp = {
                showAlertsSheet = false
                viewModel.signOut()
            }
        )
    }

    if (showSupportUrlDialog) {
        SupportUrlDialog(
            currentUrl = uiState.supportTab.url,
            onDismiss = { showSupportUrlDialog = false },
            onOpenUrl = { newUrl ->
                val normalized = viewModel.normalizeAndSaveSupportUrl(newUrl)
                supportWebView?.loadUrl(normalized)
                showSupportUrlDialog = false
            }
        )
    }

    val capturedItem = uiState.capturedScreenshotItem
    if (capturedItem != null) {
        ScreenshotPreviewSheet(
            item = capturedItem,
            bitmap = uiState.capturedScreenshotBitmap,
            onDismiss = { viewModel.dismissScreenshotPreview() },
            onOpen = { viewModel.openDownload(it) },
            onShare = { viewModel.shareDownload(it) }
        )
    }

    if (uiState.appUpdate.showDialog) {
        AppUpdateDialog(
            state = uiState.appUpdate,
            onDismiss = { viewModel.dismissUpdateDialog() },
            onStartUpdate = { viewModel.startUpdateDownloadAndInstall() },
            onRequestInstallPermission = {
                unknownSourcesLauncher.launch(AppUpdateManager.buildUnknownSourcesSettingsIntent(context))
            },
            onRetryInstall = { viewModel.retryDownloadedApkInstall() }
        )
    }
}

private fun captureWebViewBitmap(
    context: Context,
    webView: WebView,
    onCaptured: (Bitmap?) -> Unit
) {
    val width = webView.width
    val height = webView.height
    if (width <= 0 || height <= 0) {
        onCaptured(null)
        return
    }
    val bitmap = runCatching {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }.getOrNull() ?: run {
        onCaptured(null)
        return
    }

    val window = (context as? Activity)?.window
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window != null) {
        val loc = IntArray(2)
        webView.getLocationInWindow(loc)
        val rect = Rect(loc[0], loc[1], loc[0] + width, loc[1] + height)
        try {
            PixelCopy.request(
                window,
                rect,
                bitmap,
                { result ->
                    if (result == PixelCopy.SUCCESS) {
                        onCaptured(bitmap)
                    } else {
                        drawWebViewFallback(webView, bitmap)
                        onCaptured(bitmap)
                    }
                },
                Handler(Looper.getMainLooper())
            )
            return
        } catch (_: IllegalArgumentException) {
            // Fall through to canvas draw if surface rect is unavailable
        }
    }

    drawWebViewFallback(webView, bitmap)
    onCaptured(bitmap)
}

private fun drawWebViewFallback(webView: WebView, bitmap: Bitmap) {
    val canvas = Canvas(bitmap)
    canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
    webView.draw(canvas)
}

@Composable
private fun LaunchAttributionOverlay(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NocNavy)
            .clickable(onClick = onDismiss)
            .testTag("launch_attribution_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = NocOrange,
                shadowElevation = 10.dp,
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = stringResource(R.string.app_name),
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Text(
                text = "NOC Suite • CSMS Logs • Realtime Support",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB7C0DF),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = NocNavyLight,
                border = BorderStroke(1.dp, NocOrange.copy(alpha = 0.6f))
            ) {
                Text(
                    text = stringResource(R.string.designed_by_credit),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PortalWebViewPane(
    tab: PortalTab,
    initialUrl: String,
    tabState: TabWebState,
    isVisible: Boolean,
    isDesktopMode: Boolean,
    splitHeaderLabel: String?,
    isSplitFocused: Boolean,
    onFocusTab: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    viewModel: NocViewModel,
    onInjectScript: (WebView, String?) -> Unit,
    onRequestFileChooser: (ValueCallback<Array<Uri>>, Boolean, Boolean) -> Unit
) {
    var localWebView by remember { mutableStateOf<WebView?>(null) }
    val paneScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        if (splitHeaderLabel != null) {
            Surface(
                color = if (isSplitFocused) NocNavy else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (isSplitFocused) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onFocusTab)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$splitHeaderLabel ${if (isSplitFocused) "• Active" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tabState.url.removePrefix("https://"),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isSplitFocused) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        val defaultUa = WebSettings.getDefaultUserAgent(ctx)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            allowContentAccess = true
                            allowFileAccess = false
                            useWideViewPort = true
                            loadWithOverviewMode = isDesktopMode
                            userAgentString = if (isDesktopMode) DESKTOP_USER_AGENT else defaultUa
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            setSupportMultipleWindows(true)
                            javaScriptCanOpenWindowsAutomatically = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            mediaPlaybackRequiresUserGesture = false
                            offscreenPreRaster = true
                            setGeolocationEnabled(true)
                        }

                        val webView = this
                        CookieManager.getInstance().apply {
                            setAcceptCookie(true)
                            setAcceptThirdPartyCookies(webView, true)
                        }

                        setOnTouchListener { _, _ ->
                            if (splitHeaderLabel != null) onFocusTab()
                            false
                        }

                        addJavascriptInterface(
                            CristalinaWebBridge(
                                context = ctx,
                                onBase64Download = { b64, fname, mime ->
                                    viewModel.onDownloadBase64(b64, fname, mime)
                                },
                                onShowNotification = { title, body, tag ->
                                    viewModel.onWebNotification(title, body, tag)
                                },
                                onSnapshotJson = { json ->
                                    if (tab == PortalTab.CRISTALINA) {
                                        viewModel.onNocSnapshotJson(json)
                                    }
                                },
                                onClipboardCopied = { msg ->
                                    viewModel.showMessage(msg)
                                },
                                onOpenInCsms = { chargerQuery, ticketId ->
                                    viewModel.openInCsms(chargerQuery, ticketId)
                                },
                                onGenerateFsrPdf = { htmlContent, fileName, callbackId ->
                                    val resolvedName = if (fileName.endsWith(".pdf", ignoreCase = true)) {
                                        fileName
                                    } else {
                                        "${fileName.ifBlank { "FSR_Report" }}.pdf"
                                    }
                                    PdfReportHelper.renderHtmlToPdf(ctx, htmlContent) { res ->
                                        res.onSuccess { pdfBytes ->
                                            paneScope.launch {
                                                val saved = viewModel.saveGeneratedPdfBytes(pdfBytes, resolvedName)
                                                val finalName = saved.getOrNull()?.fileName ?: resolvedName
                                                val b64 = Base64.encodeToString(pdfBytes, Base64.NO_WRAP)
                                                webView.post {
                                                    val js = "window.__NQ_API__ && window.__NQ_API__.onFsrPdfGenerated(" +
                                                        "${JSONObject.quote(callbackId)}, " +
                                                        "${JSONObject.quote(finalName)}, " +
                                                        "${JSONObject.quote(b64)}, null);"
                                                    webView.evaluateJavascript(js, null)
                                                }
                                            }
                                        }.onFailure { err ->
                                            val errMsg = err.message ?: "PDF render failed"
                                            viewModel.showMessage("PDF error: $errMsg")
                                            webView.post {
                                                val js = "window.__NQ_API__ && window.__NQ_API__.onFsrPdfGenerated(" +
                                                    "${JSONObject.quote(callbackId)}, '', '', ${JSONObject.quote(errMsg)});"
                                                webView.evaluateJavascript(js, null)
                                            }
                                        }
                                    }
                                },
                                onPrintHtml = { htmlContent, jobName ->
                                    PdfReportHelper.printHtml(
                                        context = ctx,
                                        htmlContent = htmlContent,
                                        jobName = jobName.ifBlank { "Statiq_Field_Service_Report" }
                                    )
                                },
                                onGenerateFsrPdfFromJson = { jsonData, fileName, callbackId ->
                                    val resolvedName = if (fileName.endsWith(".pdf", ignoreCase = true)) {
                                        fileName
                                    } else {
                                        "${fileName.ifBlank { "FSR_Report" }}.pdf"
                                    }
                                    paneScope.launch {
                                        val res = withContext(Dispatchers.Default) {
                                            PdfReportHelper.renderFsrJsonToPdf(jsonData)
                                        }
                                        res.onSuccess { output ->
                                            val saved = viewModel.saveGeneratedPdfBytes(output.pdfBytes, resolvedName)
                                            val finalName = saved.getOrNull()?.fileName ?: resolvedName
                                            val b64 = Base64.encodeToString(output.pdfBytes, Base64.NO_WRAP)
                                            webView.post {
                                                val js = "window.__NQ_API__ && window.__NQ_API__.onFsrPdfGenerated(" +
                                                    "${JSONObject.quote(callbackId)}, " +
                                                    "${JSONObject.quote(finalName)}, " +
                                                    "${JSONObject.quote(b64)}, null);"
                                                webView.evaluateJavascript(js, null)
                                            }
                                        }.onFailure { err ->
                                            val errMsg = err.message ?: "PDF render failed"
                                            viewModel.showMessage("PDF error: $errMsg")
                                            webView.post {
                                                val js = "window.__NQ_API__ && window.__NQ_API__.onFsrPdfGenerated(" +
                                                    "${JSONObject.quote(callbackId)}, '', '', ${JSONObject.quote(errMsg)});"
                                                webView.evaluateJavascript(js, null)
                                            }
                                        }
                                    }
                                },
                                onPrintFsrFromJson = { jsonData, jobName ->
                                    paneScope.launch(Dispatchers.Default) {
                                        PdfReportHelper.printFsrJson(
                                            context = ctx,
                                            jsonData = jsonData,
                                            jobName = jobName.ifBlank { "Statiq_Field_Service_Report" },
                                            onError = { errMsg -> viewModel.showMessage("Print error: $errMsg") }
                                        )
                                    }
                                }
                            ),
                            "AndroidBridge"
                        )

                        setDownloadListener(
                            DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                when {
                                    url.startsWith("data:") -> {
                                        val comma = url.indexOf(',')
                                        if (comma > 0) {
                                            val header = url.substring(5, comma)
                                            val resolvedMime = header.substringBefore(';').ifBlank { mimeType ?: "application/octet-stream" }
                                            val data = url.substring(comma + 1)
                                            val name = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
                                            viewModel.onDownloadBase64(data, name, resolvedMime)
                                        }
                                    }
                                    url.startsWith("blob:") -> {
                                        val js = """
                                            (function(){
                                              fetch(${JSONObject.quote(url)})
                                                .then(function(r){ return r.blob(); })
                                                .then(function(b){
                                                  var reader = new FileReader();
                                                  reader.onloadend = function(){
                                                    var res = String(reader.result || '');
                                                    var idx = res.indexOf(',');
                                                    var b64 = idx >= 0 ? res.slice(idx + 1) : res;
                                                    if (window.AndroidBridge && window.AndroidBridge.saveBase64File) {
                                                      window.AndroidBridge.saveBase64File(b64, 'statiq_export_' + Date.now(), b.type || 'application/octet-stream');
                                                    }
                                                  };
                                                  reader.readAsDataURL(b);
                                                }).catch(function(){});
                                            })();
                                        """.trimIndent()
                                        evaluateJavascript(js, null)
                                    }
                                    else -> {
                                        viewModel.onDownloadHttpUrl(url, userAgent, contentDisposition, mimeType)
                                    }
                                }
                            }
                        )

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url ?: return false
                                val scheme = target.scheme?.lowercase().orEmpty()
                                if (scheme != "http" && scheme != "https") {
                                    return runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, target).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        })
                                        true
                                    }.getOrDefault(false)
                                }
                                if (target.host.orEmpty().contains("wa.me", ignoreCase = true) ||
                                    target.host.orEmpty().contains("whatsapp.com", ignoreCase = true)
                                ) {
                                    return runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, target).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        })
                                        true
                                    }.getOrDefault(false)
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                viewModel.onPageStarted(tab, url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (view != null) {
                                    viewModel.onPageFinished(
                                        tab = tab,
                                        url = url,
                                        title = view.title,
                                        canGoBack = view.canGoBack(),
                                        canGoForward = view.canGoForward()
                                    )
                                    onInjectScript(view, url)
                                }
                            }

                            override fun doUpdateVisitedHistory(
                                view: WebView?,
                                url: String?,
                                isReload: Boolean
                            ) {
                                if (view != null) {
                                    viewModel.onHistoryUpdated(
                                        tab = tab,
                                        url = url,
                                        canGoBack = view.canGoBack(),
                                        canGoForward = view.canGoForward()
                                    )
                                    onInjectScript(view, url)
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    viewModel.onLoadError(tab, error?.description?.toString())
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                viewModel.onProgressChanged(tab, newProgress)
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                if (filePathCallback == null) return false
                                val multi = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                                val captureDirect = fileChooserParams?.isCaptureEnabled == true
                                onRequestFileChooser(filePathCallback, multi, captureDirect)
                                return true
                            }

                            override fun onGeolocationPermissionsShowPrompt(
                                origin: String?,
                                callback: GeolocationPermissions.Callback?
                            ) {
                                val locGranted = GpsPhotoStamper.hasLocationPermission(ctx)
                                callback?.invoke(origin, locGranted, false)
                            }

                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?
                            ): Boolean {
                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                val tempWebView = WebView(ctx)
                                tempWebView.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        popupView: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val popupUrl = request?.url ?: return true
                                        val scheme = popupUrl.scheme?.lowercase().orEmpty()
                                        if (scheme == "http" || scheme == "https") {
                                            view?.loadUrl(popupUrl.toString())
                                        } else {
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, popupUrl).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                })
                                            }
                                        }
                                        tempWebView.destroy()
                                        return true
                                    }
                                }
                                transport.webView = tempWebView
                                resultMsg.sendToTarget()
                                return true
                            }
                        }

                        localWebView = this
                        onWebViewCreated(this)
                        loadUrl(initialUrl)
                    }
                },
                update = { wv ->
                    wv.visibility = if (isVisible) View.VISIBLE else View.GONE
                }
            )

            if (isVisible && tabState.isLoading && tabState.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { tabState.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.TopCenter),
                    color = NocOrange,
                    trackColor = Color.Transparent
                )
            }

            if (isVisible && tabState.hasError) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = "Connection error",
                            tint = NocOrange,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Connection Interrupted",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tabState.errorMessage ?: "Unable to reach portal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = {
                                viewModel.clearError(tab)
                                localWebView?.reload()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("retry_load_button_${tab.name.lowercase()}"),
                            colors = ButtonDefaults.buttonColors(containerColor = NocOrange)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportUrlBar(
    currentUrl: String,
    onEditUrl: () -> Unit
) {
    Surface(
        color = Color(0xFFF1F5F9),
        contentColor = NocNavy,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Language,
                contentDescription = "Support URL",
                tint = NocBlue,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentUrl,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Realtime support • Shared cookies & copy/paste enabled",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .testTag("edit_support_url_button")
                    .clickable(onClick = onEditUrl),
                color = NocNavy,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit Support URL",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Change URL",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun CsmsLookupBar(
    lookup: CsmsLookupContext?,
    onSearchAgain: (String) -> Unit,
    onBackToCristalina: () -> Unit,
    onDismiss: () -> Unit
) {
    if (lookup == null) return
    Surface(
        color = Color(0xFFEFF6FF),
        contentColor = NocNavy,
        border = BorderStroke(1.dp, Color(0xFFBFDBFE))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.EvStation,
                contentDescription = "CSMS Charger Lookup",
                tint = NocBlue,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildString {
                        if (lookup.ticketId.isNotBlank()) append("Ticket #${lookup.ticketId}")
                        if (lookup.ticketId.isNotBlank() && lookup.chargerQuery.isNotBlank()) append(" • ")
                        if (lookup.chargerQuery.isNotBlank()) append(lookup.chargerQuery)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Shared session active — check logs & return to update",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (lookup.chargerQuery.isNotBlank()) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .testTag("csms_search_charger_button")
                        .clickable { onSearchAgain(lookup.chargerQuery) },
                    color = NocBlue,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Find charger in CSMS",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Find",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
            Surface(
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .testTag("csms_back_to_cristalina_button")
                    .clickable(onClick = onBackToCristalina),
                color = NocOrange,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "Update Cristi",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss lookup bar",
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CristalinaTopBar(
    activeTab: PortalTab,
    activeTabUrl: String,
    isSplitView: Boolean,
    isDesktopMode: Boolean,
    snapshot: NocSnapshot,
    cristalinaLoading: Boolean,
    csmsLoading: Boolean,
    supportLoading: Boolean,
    onSelectTab: (PortalTab) -> Unit,
    onToggleSplitView: () -> Unit,
    onSelectMobile: () -> Unit,
    onSelectDesktop: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onCaptureScreenshot: () -> Unit,
    onCopySelection: () -> Unit,
    onCopyPageUrl: () -> Unit,
    onPasteClipboard: () -> Unit
) {
    var copyMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = NocNavy,
        contentColor = Color.White,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NocOrange,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = "Cristalina NOC",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (activeTab) {
                            PortalTab.CRISTALINA -> stringResource(R.string.app_name)
                            PortalTab.CSMS -> "CSMS Logs"
                            PortalTab.SUPPORT -> stringResource(R.string.tab_support)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when {
                        activeTab == PortalTab.CSMS -> "csms.statiq.in • Shared"
                        activeTab == PortalTab.SUPPORT -> activeTabUrl.removePrefix("https://").removePrefix("http://")
                        snapshot.mounted && snapshot.overdueCount > 0 ->
                            "${snapshot.totalOpen} open • ${snapshot.overdueCount} overdue"
                        snapshot.mounted ->
                            "${snapshot.totalOpen} open complaints"
                        else -> "Designed by Hari Mishra"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeTab == PortalTab.CRISTALINA && snapshot.overdueCount > 0) {
                            Color(0xFFFFB4A2)
                        } else {
                            Color(0xFFB7C0DF)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Mobile vs Desktop View Toggle
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = NocNavyLight,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier.padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ViewModeChip(
                            label = stringResource(R.string.mode_mobile),
                            icon = Icons.Filled.PhoneAndroid,
                            selected = !isDesktopMode,
                            tag = "view_mode_mobile",
                            onClick = onSelectMobile
                        )
                        ViewModeChip(
                            label = stringResource(R.string.mode_desktop),
                            icon = Icons.Filled.DesktopWindows,
                            selected = isDesktopMode,
                            tag = "view_mode_desktop",
                            onClick = onSelectDesktop
                        )
                    }
                }

                IconButton(
                    onClick = onToggleSplitView,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("split_view_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Splitscreen,
                        contentDescription = stringResource(R.string.action_split_view),
                        tint = if (isSplitView && activeTab != PortalTab.SUPPORT) NocOrange else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("fullscreen_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fullscreen,
                        contentDescription = stringResource(R.string.action_fullscreen),
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            // Triple Live Browser Tab Strip + In-App Screenshot & Copy/Paste Quick Tools
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NocNavyDark.copy(alpha = 0.72f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PortalTabChip(
                    label = stringResource(R.string.tab_cristalina),
                    badge = when {
                        snapshot.overdueCount > 0 -> "${snapshot.overdueCount}"
                        snapshot.mounted && snapshot.totalOpen > 0 -> "${snapshot.totalOpen}"
                        else -> null
                    },
                    badgeColor = if (snapshot.overdueCount > 0) NocRed else NocOrange,
                    isLoading = cristalinaLoading,
                    selected = activeTab == PortalTab.CRISTALINA,
                    tag = "portal_tab_cristalina",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(PortalTab.CRISTALINA) }
                )
                PortalTabChip(
                    label = stringResource(R.string.tab_csms),
                    badge = if (csmsLoading) "…" else null,
                    badgeColor = NocBlue,
                    isLoading = csmsLoading,
                    selected = activeTab == PortalTab.CSMS,
                    tag = "portal_tab_csms",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(PortalTab.CSMS) }
                )
                PortalTabChip(
                    label = stringResource(R.string.tab_support),
                    badge = if (supportLoading) "…" else null,
                    badgeColor = NocGreen,
                    isLoading = supportLoading,
                    selected = activeTab == PortalTab.SUPPORT,
                    tag = "portal_tab_support",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(PortalTab.SUPPORT) }
                )

                IconButton(
                    onClick = onCaptureScreenshot,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("capture_screenshot_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = stringResource(R.string.action_screenshot),
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { copyMenuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("copy_paste_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy_paste),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = copyMenuExpanded,
                        onDismissRequest = { copyMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Copy Selection / Info") },
                            leadingIcon = {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                            },
                            onClick = {
                                copyMenuExpanded = false
                                onCopySelection()
                            },
                            modifier = Modifier.testTag("action_copy_selection")
                        )
                        DropdownMenuItem(
                            text = { Text("Copy Current Page URL") },
                            leadingIcon = {
                                Icon(Icons.Filled.Link, contentDescription = null)
                            },
                            onClick = {
                                copyMenuExpanded = false
                                onCopyPageUrl()
                            },
                            modifier = Modifier.testTag("action_copy_url")
                        )
                        DropdownMenuItem(
                            text = { Text("Paste Clipboard into Field") },
                            leadingIcon = {
                                Icon(Icons.Filled.ContentPaste, contentDescription = null)
                            },
                            onClick = {
                                copyMenuExpanded = false
                                onPasteClipboard()
                            },
                            modifier = Modifier.testTag("action_paste_clipboard")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PortalTabChip(
    label: String,
    badge: String?,
    badgeColor: Color,
    isLoading: Boolean,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(9.dp))
            .testTag(tag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = if (selected) NocNavyLight else Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) NocOrange else Color.White.copy(alpha = 0.14f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else Color(0xFFCBD5E1),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!badge.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (isLoading) NocOrange.copy(alpha = 0.85f) else badgeColor
                ) {
                    Text(
                        text = badge,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .testTag(tag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) NocOrange else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = Color.White
            )
        }
    }
}

@Composable
private fun CristalinaBottomBar(
    activeTab: PortalTab,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isNocView: Boolean,
    nocMounted: Boolean,
    downloadsCount: Int,
    alertBadgeCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onPrimaryCenterAction: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenAlerts: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            IconButton(
                onClick = onBack,
                enabled = canGoBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back)
                )
            }

            IconButton(
                onClick = onForward,
                enabled = canGoForward,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_forward_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.action_forward)
                )
            }

            IconButton(
                onClick = onReload,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_reload_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_refresh)
                )
            }

            Button(
                onClick = onPrimaryCenterAction,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag("nav_noc_toggle_button"),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = when {
                        activeTab == PortalTab.CSMS -> NocBlue
                        activeTab == PortalTab.SUPPORT -> NocNavy
                        isNocView -> NocNavy
                        else -> NocOrange
                    },
                    contentColor = Color.White
                )
            ) {
                Icon(
                    imageVector = when {
                        activeTab == PortalTab.CSMS -> Icons.Filled.EvStation
                        activeTab == PortalTab.SUPPORT -> Icons.Filled.Language
                        isNocView -> Icons.Filled.ViewList
                        else -> Icons.Filled.Dashboard
                    },
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        activeTab == PortalTab.CSMS -> "All Chargers"
                        activeTab == PortalTab.SUPPORT -> "Set URL"
                        !nocMounted -> "Complaints"
                        isNocView -> "Table"
                        else -> "NOC Suite"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            IconButton(
                onClick = onOpenDownloads,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_downloads_button")
            ) {
                BadgedBox(
                    badge = {
                        if (downloadsCount > 0) {
                            Badge(containerColor = NocGreen, contentColor = Color.White) {
                                Text(downloadsCount.coerceAtMost(99).toString())
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.nav_downloads)
                    )
                }
            }

            IconButton(
                onClick = onOpenAlerts,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("nav_alerts_button")
            ) {
                BadgedBox(
                    badge = {
                        if (alertBadgeCount > 0) {
                            Badge(containerColor = NocRed, contentColor = Color.White) {
                                Text(alertBadgeCount.coerceAtMost(99).toString())
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = stringResource(R.string.nav_alerts)
                    )
                }
            }
        }
    }
}

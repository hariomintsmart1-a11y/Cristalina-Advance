package com.example.webview

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.JavascriptInterface
import com.example.camera.GpsPhotoStamper

class CristalinaWebBridge(
    private val context: Context,
    private val onBase64Download: (base64: String, filename: String, mimeType: String) -> Unit,
    private val onShowNotification: (title: String, body: String, ticketId: String) -> Unit,
    private val onSnapshotJson: (json: String) -> Unit,
    private val onClipboardCopied: (message: String) -> Unit,
    private val onOpenInCsms: (chargerQuery: String, ticketId: String) -> Unit = { _, _ -> },
    private val onGenerateFsrPdf: (htmlContent: String, fileName: String, callbackId: String) -> Unit = { _, _, _ -> },
    private val onPrintHtml: (htmlContent: String, jobName: String) -> Unit = { _, _ -> },
    private val onGenerateFsrPdfFromJson: (jsonData: String, fileName: String, callbackId: String) -> Unit = { _, _, _ -> },
    private val onPrintFsrFromJson: (jsonData: String, jobName: String) -> Unit = { _, _ -> }
) {

    @JavascriptInterface
    fun saveBase64File(base64: String, filename: String, mimeType: String) {
        onBase64Download(base64, filename, mimeType)
    }

    @JavascriptInterface
    fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Cristalina NOC", text))
        onClipboardCopied("Copied to clipboard")
    }

    @JavascriptInterface
    fun readClipboard(): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        val clip = clipboard.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        return clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
    }

    @JavascriptInterface
    fun showNotification(title: String, body: String, tag: String) {
        onShowNotification(title, body, tag)
    }

    @JavascriptInterface
    fun onNocSnapshot(json: String) {
        onSnapshotJson(json)
    }

    @JavascriptInterface
    fun openInCsms(chargerQuery: String, ticketId: String) {
        onOpenInCsms(chargerQuery, ticketId)
    }

    @JavascriptInterface
    fun generateFsrPdf(htmlContent: String, fileName: String, callbackId: String) {
        onGenerateFsrPdf(htmlContent, fileName, callbackId)
    }

    @JavascriptInterface
    fun printHtmlReport(htmlContent: String, jobName: String) {
        onPrintHtml(htmlContent, jobName)
    }

    @JavascriptInterface
    fun generateFsrPdfFromJson(jsonData: String, fileName: String, callbackId: String) {
        onGenerateFsrPdfFromJson(jsonData, fileName, callbackId)
    }

    @JavascriptInterface
    fun printFsrFromJson(jsonData: String, jobName: String) {
        onPrintFsrFromJson(jsonData, jobName)
    }

    @JavascriptInterface
    fun getCurrentGpsInfo(): String {
        return GpsPhotoStamper.getQuickGpsJson(context)
    }
}

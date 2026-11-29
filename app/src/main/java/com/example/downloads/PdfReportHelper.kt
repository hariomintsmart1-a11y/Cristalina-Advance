package com.example.downloads

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

object PdfReportHelper {

    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val PDF_MARGIN_PT = 16f
    private const val CSS_WIDTH_PX = 794
    private const val CSS_PAGE_HEIGHT_PX = 1142
    private const val MAX_PAGES = 20

    // Native vector A4 layout constants (in PDF points @ 72 dpi)
    private const val FRAME_MARGIN = 18f
    private const val FRAME_TOP = 18f
    private const val FRAME_BOTTOM = A4_HEIGHT_PT - 18f
    private const val CONTENT_PAD_X = 14f
    private const val CONTENT_LEFT = FRAME_MARGIN + CONTENT_PAD_X
    private const val CONTENT_RIGHT = A4_WIDTH_PT - FRAME_MARGIN - CONTENT_PAD_X
    private const val CONTENT_WIDTH = CONTENT_RIGHT - CONTENT_LEFT // 531pt
    private const val CONTENT_BOTTOM = A4_HEIGHT_PT - 48f
    private const val FOOTER_Y = A4_HEIGHT_PT - 34f

    private val COLOR_PRIMARY = Color.parseColor("#004AAD")
    private val COLOR_ACCENT = Color.parseColor("#FC5735")
    private val COLOR_DARK_TEXT = Color.parseColor("#0F172A")
    private val COLOR_BODY_TEXT = Color.parseColor("#1E293B")
    private val COLOR_MUTED = Color.parseColor("#64748B")
    private val COLOR_SUBTLE = Color.parseColor("#94A3B8")
    private val COLOR_BORDER = Color.parseColor("#CBD5E1")
    private val COLOR_CARD_BORDER = Color.parseColor("#E2E8F0")
    private val COLOR_CARD_BG = Color.parseColor("#F8FAFC")
    private val COLOR_TH_BG = Color.parseColor("#EFF6FF")
    private val COLOR_SEC_LINE = Color.parseColor("#DBEAFE")
    private val COLOR_BEFORE = Color.parseColor("#DC2626")
    private val COLOR_AFTER = Color.parseColor("#16A34A")

    data class FsrRenderOutput(
        val pdfBytes: ByteArray,
        val pageCount: Int
    )

    private data class FsrReportData(
        val custName: String,
        val contPerson: String,
        val contNum: String,
        val tkt: String,
        val chargerName: String,
        val serialNo: String,
        val srvType: String,
        val sysType: String,
        val simNum: String,
        val callType: String,
        val callStatus: String,
        val startDate: String,
        val endDate: String,
        val addr: String,
        val rn: String,
        val yn: String,
        val bn: String,
        val pen: String,
        val ry: String,
        val yb: String,
        val br: String,
        val en: String,
        val mLED: String,
        val fLED: String,
        val eStop: String,
        val smr: String,
        val obs: String,
        val action: String,
        val recom: String,
        val sigCustName: String,
        val sigCustRemark: String,
        val sigEngName: String,
        val sparesUsed: List<List<String>>,
        val sparesFaulty: List<List<String>>,
        val powerMods: List<List<String>>,
        val beforeImgs: List<String>,
        val afterImgs: List<String>,
        val custSig: String,
        val engSig: String
    )

    private fun parseFsrJson(rawJson: String): FsrReportData {
        val o = JSONObject(rawJson)
        fun str(k: String): String = o.optString(k, "").trim()
        fun strList(k: String): List<String> {
            val arr = o.optJSONArray(k) ?: return emptyList()
            return List(arr.length()) { idx -> arr.optString(idx, "").trim() }.filter { it.isNotEmpty() }
        }
        fun tableRows(k: String): List<List<String>> {
            val arr: JSONArray = o.optJSONArray(k) ?: return emptyList()
            val out = mutableListOf<List<String>>()
            for (i in 0 until arr.length()) {
                val r = arr.optJSONArray(i) ?: continue
                val row = List(r.length()) { c -> r.optString(c, "").trim() }
                if (row.any { it.isNotEmpty() }) out.add(row)
            }
            return out
        }

        return FsrReportData(
            custName = str("custName"),
            contPerson = str("contPerson"),
            contNum = str("contNum"),
            tkt = str("tkt"),
            chargerName = str("chargerName"),
            serialNo = str("serialNo"),
            srvType = str("srvType"),
            sysType = str("sysType"),
            simNum = str("simNum"),
            callType = str("callType"),
            callStatus = str("callStatus"),
            startDate = str("startDate"),
            endDate = str("endDate"),
            addr = str("addr"),
            rn = str("rn"),
            yn = str("yn"),
            bn = str("bn"),
            pen = str("pen"),
            ry = str("ry"),
            yb = str("yb"),
            br = str("br"),
            en = str("en"),
            mLED = str("mLED"),
            fLED = str("fLED"),
            eStop = str("eStop"),
            smr = str("smr"),
            obs = str("obs"),
            action = str("action"),
            recom = str("recom"),
            sigCustName = str("sigCustName"),
            sigCustRemark = str("sigCustRemark"),
            sigEngName = str("sigEngName"),
            sparesUsed = tableRows("sparesUsed"),
            sparesFaulty = tableRows("sparesFaulty"),
            powerMods = tableRows("powerMods"),
            beforeImgs = strList("beforeImgs"),
            afterImgs = strList("afterImgs"),
            custSig = str("custSig"),
            engSig = str("engSig")
        )
    }

    fun renderFsrJsonToPdf(jsonData: String): Result<FsrRenderOutput> = runCatching {
        val data = parseFsrJson(jsonData)
        val doc = NativeFsrPdfBuilder(data).build()
        doc
    }

    fun printFsrJson(
        context: Context,
        jsonData: String,
        jobName: String,
        onError: (String) -> Unit = {}
    ) {
        val result = renderFsrJsonToPdf(jsonData)
        val output = result.getOrElse { err ->
            onError(err.message ?: "Unable to prepare print report")
            return
        }
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val activity = findActivity(context)
            val printMgr = (activity ?: context).getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printMgr == null) {
                onError("Print service unavailable")
                return@post
            }
            val safeJob = jobName.ifBlank { "Statiq_Field_Service_Report" }
            val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
            printMgr.print(
                safeJob,
                PdfBytesPrintAdapter(output.pdfBytes, output.pageCount, safeJob),
                attrs
            )
        }
    }

    private class PdfBytesPrintAdapter(
        private val pdfBytes: ByteArray,
        private val pageCount: Int,
        private val jobName: String
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("$jobName.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pageCount.coerceAtLeast(1))
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onWriteCancelled()
                return
            }
            val pfd = destination ?: run {
                callback?.onWriteFailed("Missing output descriptor")
                return
            }
            try {
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.write(pdfBytes)
                    out.flush()
                }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (t: Throwable) {
                callback?.onWriteFailed(t.message ?: "Failed writing print PDF")
            }
        }
    }

    private class NativeFsrPdfBuilder(private val data: FsrReportData) {
        private val pdf = PdfDocument()
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas = Canvas()
        private var pageNum = 0
        private var curY = 0f

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        private val compTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PRIMARY
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val compSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val bannerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10.5f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val runningHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PRIMARY
            textSize = 8.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val sectionTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PRIMARY
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val subLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_TEXT
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val cardLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val cardValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_TEXT
            textSize = 8.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val thTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PRIMARY
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val tdTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BODY_TEXT
            textSize = 8.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val tdMutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SUBTLE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }
        private val sumLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PRIMARY
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val sumBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_TEXT
            textSize = 8.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        private fun valOrDash(v: String): String = v.trim().ifEmpty { "-" }

        private fun fmtDt(v: String): String = v.trim().replace("T", " ").ifEmpty { "-" }

        private fun layoutText(text: String, paint: TextPaint, width: Float): StaticLayout {
            val safe = text.ifEmpty { "-" }
            val w = width.roundToInt().coerceAtLeast(24)
            return StaticLayout.Builder.obtain(safe, 0, safe.length, paint, w)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setLineSpacing(1.2f, 1.05f)
                .build()
        }

        private fun drawLayout(layout: StaticLayout, x: Float, y: Float) {
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }

        private fun finishCurrentPage() {
            val p = currentPage ?: return
            drawFooter()
            pdf.finishPage(p)
            currentPage = null
        }

        private fun startNewPage() {
            finishCurrentPage()
            pageNum++
            val info = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pageNum).create()
            val page = pdf.startPage(info)
            currentPage = page
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            // Outer report frame
            strokePaint.color = COLOR_PRIMARY
            strokePaint.strokeWidth = 1.2f
            canvas.drawRoundRect(
                FRAME_MARGIN,
                FRAME_TOP,
                A4_WIDTH_PT - FRAME_MARGIN,
                FRAME_BOTTOM,
                6f,
                6f,
                strokePaint
            )

            if (pageNum == 1) {
                drawPage1Header()
            } else {
                drawContinuationHeader()
            }
        }

        private fun drawPage1Header() {
            val hdrTop = FRAME_TOP + 10f
            val logoSize = 46f
            val logoLeft = CONTENT_LEFT
            val logoTop = hdrTop

            // Rounded Statiq badge
            fillPaint.color = COLOR_PRIMARY
            canvas.drawRoundRect(logoLeft, logoTop, logoLeft + logoSize, logoTop + logoSize, 9f, 9f, fillPaint)

            // Orange lightning bolt (scaled from 68x68 SVG path: M38 14 L22 37 h12 l-4 17 16 -23 H34 l4 -17 z)
            val s = logoSize / 68f
            val bolt = Path().apply {
                moveTo(logoLeft + 38f * s, logoTop + 13f * s)
                lineTo(logoLeft + 22f * s, logoTop + 36f * s)
                lineTo(logoLeft + 34f * s, logoTop + 36f * s)
                lineTo(logoLeft + 30f * s, logoTop + 53f * s)
                lineTo(logoLeft + 46f * s, logoTop + 30f * s)
                lineTo(logoLeft + 34f * s, logoTop + 30f * s)
                close()
            }
            fillPaint.color = COLOR_ACCENT
            canvas.drawPath(bolt, fillPaint)

            val statiqPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 6.3f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("STATIQ", logoLeft + logoSize / 2f, logoTop + logoSize - 4.2f, statiqPaint)

            // Vertical divider
            val divX = logoLeft + logoSize + 12f
            strokePaint.color = COLOR_CARD_BORDER
            strokePaint.strokeWidth = 1.2f
            canvas.drawLine(divX, logoTop + 2f, divX, logoTop + logoSize - 2f, strokePaint)

            // Company details
            val compX = divX + 12f
            val compW = CONTENT_RIGHT - compX
            val compTitle = layoutText("SHARIFY SERVICES PRIVATE LIMITED", compTitlePaint, compW)
            drawLayout(compTitle, compX, logoTop + 3f)
            val addrText = "Registered Office: Building No. 9B, 3rd Floor, DLF Cyber City, Gurugram, Haryana, 122022"
            val compAddr = layoutText(addrText, compSubPaint, compW)
            drawLayout(compAddr, compX, logoTop + 3f + compTitle.height + 3f)

            val barTop = hdrTop + logoSize + 10f
            val barH = 22f
            fillPaint.color = COLOR_PRIMARY
            canvas.drawRect(FRAME_MARGIN + 0.6f, barTop, A4_WIDTH_PT - FRAME_MARGIN - 0.6f, barTop + barH, fillPaint)
            val textY = barTop + barH / 2f - (bannerPaint.descent() + bannerPaint.ascent()) / 2f
            canvas.drawText("FIELD SERVICE REPORT", A4_WIDTH_PT / 2f, textY, bannerPaint)

            curY = barTop + barH + 10f
        }

        private fun drawContinuationHeader() {
            val barTop = FRAME_TOP + 0.6f
            val barH = 21f
            fillPaint.color = COLOR_TH_BG
            canvas.drawRect(FRAME_MARGIN + 0.6f, barTop, A4_WIDTH_PT - FRAME_MARGIN - 0.6f, barTop + barH, fillPaint)
            strokePaint.color = COLOR_SEC_LINE
            strokePaint.strokeWidth = 0.9f
            canvas.drawLine(FRAME_MARGIN + 0.6f, barTop + barH, A4_WIDTH_PT - FRAME_MARGIN - 0.6f, barTop + barH, strokePaint)

            val baseline = barTop + barH / 2f - (runningHeaderPaint.descent() + runningHeaderPaint.ascent()) / 2f
            canvas.drawText("SHARIFY SERVICES PRIVATE LIMITED — FIELD SERVICE REPORT", CONTENT_LEFT, baseline, runningHeaderPaint)
            if (data.tkt.isNotBlank()) {
                val rightPaint = TextPaint(runningHeaderPaint).apply {
                    color = COLOR_DARK_TEXT
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("Ticket #${data.tkt}", CONTENT_RIGHT, baseline, rightPaint)
            }
            curY = barTop + barH + 10f
        }

        private fun drawFooter() {
            strokePaint.color = COLOR_CARD_BORDER
            strokePaint.strokeWidth = 0.8f
            canvas.drawLine(FRAME_MARGIN + 0.6f, FOOTER_Y - 12f, A4_WIDTH_PT - FRAME_MARGIN - 0.6f, FOOTER_Y - 12f, strokePaint)

            val leftPaint = TextPaint(footerPaint).apply { textAlign = Paint.Align.LEFT }
            canvas.drawText(
                "For any assistance, please contact Statiq Customer Care 24×7: +91 8070743743",
                CONTENT_LEFT,
                FOOTER_Y,
                leftPaint
            )

            val rightPaint = TextPaint(footerPaint).apply {
                textAlign = Paint.Align.RIGHT
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                color = COLOR_PRIMARY
            }
            val rightLabel = if (data.tkt.isNotBlank()) "Ticket #${data.tkt}  •  Page $pageNum" else "Page $pageNum"
            canvas.drawText(rightLabel, CONTENT_RIGHT, FOOTER_Y, rightPaint)
        }

        private fun ensureSpace(needed: Float) {
            if (curY + needed > CONTENT_BOTTOM) {
                startNewPage()
            }
        }

        private fun drawSectionHeader(title: String, minFollowingHeight: Float = 26f) {
            ensureSpace(18f + minFollowingHeight)
            val layout = layoutText(title.uppercase(), sectionTitlePaint, CONTENT_WIDTH)
            drawLayout(layout, CONTENT_LEFT, curY)
            curY += layout.height + 3f
            strokePaint.color = COLOR_SEC_LINE
            strokePaint.strokeWidth = 1.2f
            canvas.drawLine(CONTENT_LEFT, curY, CONTENT_RIGHT, curY, strokePaint)
            curY += 7f
        }

        private fun drawCardGrid(items: List<Pair<String, String>>, columns: Int, gap: Float = 7f) {
            val colW = (CONTENT_WIDTH - gap * (columns - 1)) / columns
            val padX = 7f
            val padY = 5f
            val innerW = colW - padX * 2f

            var i = 0
            while (i < items.size) {
                val rowItems = items.subList(i, min(i + columns, items.size))
                val spanSingle = rowItems.size == 1 && columns > 1 && items.size == 1
                val measured = rowItems.map { (lbl, value) ->
                    val w = if (spanSingle) CONTENT_WIDTH else colW
                    val iw = w - padX * 2f
                    val lblLayout = layoutText(lbl, cardLabelPaint, iw)
                    val valLayout = layoutText(valOrDash(value), cardValuePaint, iw)
                    val h = padY * 2f + lblLayout.height + 2.5f + valLayout.height
                    Triple(lblLayout, valLayout, h)
                }
                val rowH = measured.maxOf { it.third }
                ensureSpace(rowH + 6f)

                measured.forEachIndexed { idx, (lblLayout, valLayout, _) ->
                    val w = if (spanSingle) CONTENT_WIDTH else colW
                    val x = CONTENT_LEFT + idx * (colW + gap)
                    fillPaint.color = COLOR_CARD_BG
                    canvas.drawRoundRect(x, curY, x + w, curY + rowH, 4f, 4f, fillPaint)
                    strokePaint.color = COLOR_CARD_BORDER
                    strokePaint.strokeWidth = 0.7f
                    canvas.drawRoundRect(x, curY, x + w, curY + rowH, 4f, 4f, strokePaint)

                    drawLayout(lblLayout, x + padX, curY + padY)
                    drawLayout(valLayout, x + padX, curY + padY + lblLayout.height + 2.5f)
                }

                curY += rowH + 6f
                i += columns
            }
        }

        private fun drawTable(
            title: String,
            headers: List<String>,
            colFractions: List<Float>,
            rows: List<List<String>>
        ) {
            val colWidths = colFractions.map { CONTENT_WIDTH * it }
            val padX = 5f
            val padY = 4.5f

            val headerLayouts = headers.mapIndexed { idx, h ->
                layoutText(h, thTextPaint, colWidths[idx] - padX * 2f)
            }
            val headerH = headerLayouts.maxOf { it.height } + padY * 2f

            fun drawHeaderRow() {
                var x = CONTENT_LEFT
                headerLayouts.forEachIndexed { idx, layout ->
                    val w = colWidths[idx]
                    fillPaint.color = COLOR_TH_BG
                    canvas.drawRect(x, curY, x + w, curY + headerH, fillPaint)
                    strokePaint.color = COLOR_BORDER
                    strokePaint.strokeWidth = 0.7f
                    canvas.drawRect(x, curY, x + w, curY + headerH, strokePaint)
                    drawLayout(layout, x + padX, curY + padY)
                    x += w
                }
                curY += headerH
            }

            drawSectionHeader(title, minFollowingHeight = headerH + 22f)
            ensureSpace(headerH + 18f)
            drawHeaderRow()

            if (rows.isEmpty()) {
                val nilLayout = layoutText("Nil", tdMutedPaint, CONTENT_WIDTH - padX * 2f)
                val rowH = nilLayout.height + padY * 2f
                ensureSpace(rowH)
                fillPaint.color = Color.WHITE
                canvas.drawRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + rowH, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.7f
                canvas.drawRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + rowH, strokePaint)
                val centeredPaint = TextPaint(tdMutedPaint).apply { textAlign = Paint.Align.CENTER }
                val baseY = curY + rowH / 2f - (centeredPaint.descent() + centeredPaint.ascent()) / 2f
                canvas.drawText("Nil", (CONTENT_LEFT + CONTENT_RIGHT) / 2f, baseY, centeredPaint)
                curY += rowH + 8f
                return
            }

            rows.forEach { row ->
                val cellLayouts = headers.indices.map { idx ->
                    val cellText = row.getOrNull(idx).orEmpty().trim().ifEmpty { "-" }
                    layoutText(cellText, tdTextPaint, colWidths[idx] - padX * 2f)
                }
                val rowH = (cellLayouts.maxOf { it.height } + padY * 2f).coerceAtLeast(18f)
                if (curY + rowH > CONTENT_BOTTOM) {
                    startNewPage()
                    drawHeaderRow()
                }
                var x = CONTENT_LEFT
                cellLayouts.forEachIndexed { idx, layout ->
                    val w = colWidths[idx]
                    fillPaint.color = Color.WHITE
                    canvas.drawRect(x, curY, x + w, curY + rowH, fillPaint)
                    strokePaint.color = COLOR_BORDER
                    strokePaint.strokeWidth = 0.7f
                    canvas.drawRect(x, curY, x + w, curY + rowH, strokePaint)
                    drawLayout(layout, x + padX, curY + padY)
                    x += w
                }
                curY += rowH
            }
            curY += 9f
        }

        private fun drawSummaryBox(label: String, bodyText: String) {
            val padX = 8f
            val padY = 6f
            val innerW = CONTENT_WIDTH - padX * 2f
            val lblLayout = layoutText(label, sumLabelPaint, innerW)
            val fullLayout = layoutText(valOrDash(bodyText), sumBodyPaint, innerW)
            val totalNeeded = padY * 2f + lblLayout.height + 3f + fullLayout.height

            if (curY + totalNeeded <= CONTENT_BOTTOM) {
                fillPaint.color = Color.parseColor("#FAFAFA")
                canvas.drawRoundRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + totalNeeded, 5f, 5f, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.7f
                canvas.drawRoundRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + totalNeeded, 5f, 5f, strokePaint)
                drawLayout(lblLayout, CONTENT_LEFT + padX, curY + padY)
                drawLayout(fullLayout, CONTENT_LEFT + padX, curY + padY + lblLayout.height + 3f)
                curY += totalNeeded + 6f
                return
            }

            // If box fits cleanly on a fresh page, move it there intact
            val maxPerPage = CONTENT_BOTTOM - (FRAME_TOP + 34f)
            if (totalNeeded <= maxPerPage) {
                startNewPage()
                fillPaint.color = Color.parseColor("#FAFAFA")
                canvas.drawRoundRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + totalNeeded, 5f, 5f, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.7f
                canvas.drawRoundRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + totalNeeded, 5f, 5f, strokePaint)
                drawLayout(lblLayout, CONTENT_LEFT + padX, curY + padY)
                drawLayout(fullLayout, CONTENT_LEFT + padX, curY + padY + lblLayout.height + 3f)
                curY += totalNeeded + 6f
                return
            }

            // Very long multi-page narrative fallback: paginate line by line safely
            var startLine = 0
            val totalLines = fullLayout.lineCount
            while (startLine < totalLines) {
                val headerSpace = if (startLine == 0) lblLayout.height + 3f else 0f
                if (CONTENT_BOTTOM - curY < padY * 2f + headerSpace + 20f) {
                    startNewPage()
                }
                val availTextH = (CONTENT_BOTTOM - curY) - padY * 2f - headerSpace
                var endLine = startLine
                val startTop = fullLayout.getLineTop(startLine)
                while (endLine < totalLines && (fullLayout.getLineBottom(endLine) - startTop) <= availTextH) {
                    endLine++
                }
                if (endLine == startLine) endLine = (startLine + 1).coerceAtMost(totalLines)

                val sliceH = fullLayout.getLineBottom(endLine - 1) - startTop
                val boxH = padY * 2f + headerSpace + sliceH
                fillPaint.color = Color.parseColor("#FAFAFA")
                canvas.drawRoundRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + boxH, 5f, 5f, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.7f
                canvas.drawRoundRect(CONTENT_LEFT, curY, CONTENT_RIGHT, curY + boxH, 5f, 5f, strokePaint)

                var textY = curY + padY
                if (startLine == 0) {
                    drawLayout(lblLayout, CONTENT_LEFT + padX, textY)
                    textY += lblLayout.height + 3f
                }
                val chunkText = fullLayout.text.subSequence(
                    fullLayout.getLineStart(startLine),
                    fullLayout.getLineEnd(endLine - 1)
                ).toString()
                val chunkLayout = layoutText(chunkText, sumBodyPaint, innerW)
                drawLayout(chunkLayout, CONTENT_LEFT + padX, textY)

                curY += boxH + 6f
                startLine = endLine
            }
        }

        private fun decodeDataUrlBitmap(dataUrl: String, maxDim: Int): Bitmap? {
            val raw = dataUrl.trim()
            if (raw.isEmpty()) return null
            val comma = raw.indexOf(',')
            val b64 = if (raw.startsWith("data:", ignoreCase = true) && comma > 0) {
                raw.substring(comma + 1)
            } else {
                raw
            }
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return null
            if (bytes.isEmpty()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sample = 1
            while ((srcW / sample) > maxDim || (srcH / sample) > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
        }

        private fun drawBitmapFitInside(bmp: Bitmap, box: RectF, cropCenter: Boolean) {
            val bw = bmp.width.toFloat().coerceAtLeast(1f)
            val bh = bmp.height.toFloat().coerceAtLeast(1f)
            val rw = box.width().coerceAtLeast(1f)
            val rh = box.height().coerceAtLeast(1f)

            if (cropCenter) {
                val targetAspect = rw / rh
                val bmpAspect = bw / bh
                val srcRect = if (bmpAspect > targetAspect) {
                    val cropW = (bh * targetAspect).roundToInt().coerceAtLeast(1)
                    val left = ((bw - cropW) / 2f).roundToInt().coerceAtLeast(0)
                    Rect(left, 0, left + cropW, bmp.height)
                } else {
                    val cropH = (bw / targetAspect).roundToInt().coerceAtLeast(1)
                    val top = ((bh - cropH) / 2f).roundToInt().coerceAtLeast(0)
                    Rect(0, top, bmp.width, top + cropH)
                }
                canvas.drawBitmap(bmp, srcRect, box, null)
            } else {
                val scale = min(rw / bw, rh / bh)
                val dw = bw * scale
                val dh = bh * scale
                val dx = box.left + (rw - dw) / 2f
                val dy = box.top + (rh - dh) / 2f
                val dst = RectF(dx, dy, dx + dw, dy + dh)
                canvas.drawBitmap(bmp, null, dst, null)
            }
        }

        private data class MeasuredPhoto(
            val bmp: Bitmap?,
            val drawW: Float,
            val drawH: Float,
            val colSpanFull: Boolean
        )

        private fun drawPhotoGroup(label: String, color: Int, imgs: List<String>) {
            if (imgs.isEmpty()) return
            val gap = 10f
            val twoColW = (CONTENT_WIDTH - gap) / 2f
            val maxImgH = 480f

            // Build rows preserving natural aspect ratio (zero cropping)
            val rows = mutableListOf<List<MeasuredPhoto>>()
            var pendingLeft: MeasuredPhoto? = null

            imgs.forEach { dataUrl ->
                val bmp = decodeDataUrlBitmap(dataUrl, 1400)
                if (bmp == null) {
                    val miss = MeasuredPhoto(null, twoColW, 110f, false)
                    val left = pendingLeft
                    if (left == null) {
                        pendingLeft = miss
                    } else {
                        rows.add(listOf(left, miss))
                        pendingLeft = null
                    }
                    return@forEach
                }

                val bw = bmp.width.toFloat().coerceAtLeast(1f)
                val bh = bmp.height.toFloat().coerceAtLeast(1f)
                val aspect = bh / bw
                val isPanoramic = bw > bh * 2.15f
                val isOnlySingle = imgs.size == 1

                val targetMaxW = when {
                    isPanoramic -> CONTENT_WIDTH
                    isOnlySingle -> min(380f, CONTENT_WIDTH)
                    else -> twoColW
                }
                var drawW = targetMaxW
                var drawH = drawW * aspect
                if (drawH > maxImgH) {
                    val s = maxImgH / drawH
                    drawH = maxImgH
                    drawW *= s
                }

                val measured = MeasuredPhoto(bmp, drawW, drawH, isPanoramic || isOnlySingle)
                if (measured.colSpanFull) {
                    pendingLeft?.let {
                        rows.add(listOf(it))
                        pendingLeft = null
                    }
                    rows.add(listOf(measured))
                } else {
                    val left = pendingLeft
                    if (left == null) {
                        pendingLeft = measured
                    } else {
                        rows.add(listOf(left, measured))
                        pendingLeft = null
                    }
                }
            }
            pendingLeft?.let { rows.add(listOf(it)) }

            val lblPaint = TextPaint(subLabelPaint).apply { this.color = color }
            val lblLayout = layoutText(label, lblPaint, CONTENT_WIDTH)
            val firstRowH = rows.firstOrNull()?.maxOf { it.drawH } ?: 0f
            ensureSpace(lblLayout.height + 6f + firstRowH + 8f)

            drawLayout(lblLayout, CONTENT_LEFT, curY)
            curY += lblLayout.height + 5f

            rows.forEach { row ->
                val rowH = row.maxOf { it.drawH }
                ensureSpace(rowH + 10f)

                row.forEachIndexed { colIdx, item ->
                    val slotW = if (item.colSpanFull) CONTENT_WIDTH else twoColW
                    val slotLeft = if (item.colSpanFull) CONTENT_LEFT else CONTENT_LEFT + colIdx * (twoColW + gap)
                    val imgLeft = slotLeft + (slotW - item.drawW) / 2f
                    val imgRect = RectF(imgLeft, curY, imgLeft + item.drawW, curY + item.drawH)

                    fillPaint.color = COLOR_CARD_BG
                    canvas.drawRect(imgRect, fillPaint)

                    val bmp = item.bmp
                    if (bmp != null) {
                        canvas.drawBitmap(bmp, null, imgRect, null)
                        bmp.recycle()
                    } else {
                        val missPaint = TextPaint(tdMutedPaint).apply { textAlign = Paint.Align.CENTER }
                        canvas.drawText("Photo unavailable", imgRect.centerX(), imgRect.centerY(), missPaint)
                    }

                    strokePaint.color = COLOR_BORDER
                    strokePaint.strokeWidth = 0.8f
                    canvas.drawRect(imgRect, strokePaint)
                }

                curY += rowH + 10f
            }
        }

        private fun drawSignatoriesSection() {
            val sigBoxH = 86f
            // Reserve space if possible so title + fields + signatures stay cohesive
            ensureSpace(165f)
            drawSectionHeader("Signatories", minFollowingHeight = 36f)
            drawCardGrid(
                items = listOf(
                    "Customer Name" to (data.sigCustName.ifBlank { data.custName }),
                    "Customer Remark" to data.sigCustRemark,
                    "Engineer Name" to data.sigEngName
                ),
                columns = 3
            )

            ensureSpace(sigBoxH + 8f)
            val gap = 14f
            val boxW = (CONTENT_WIDTH - gap) / 2f
            val sigItems = listOf(
                "Customer Signature" to data.custSig,
                "Engineer Signature" to data.engSig
            )
            sigItems.forEachIndexed { idx, (label, sigUrl) ->
                val x = CONTENT_LEFT + idx * (boxW + gap)
                val cardRect = RectF(x, curY, x + boxW, curY + sigBoxH)
                fillPaint.color = Color.parseColor("#FAFAFA")
                canvas.drawRoundRect(cardRect, 5f, 5f, fillPaint)
                strokePaint.color = COLOR_BORDER
                strokePaint.strokeWidth = 0.7f
                canvas.drawRoundRect(cardRect, 5f, 5f, strokePaint)

                val lblPaint = TextPaint(subLabelPaint).apply {
                    textAlign = Paint.Align.CENTER
                    textSize = 8.2f
                }
                canvas.drawText(label, cardRect.centerX(), curY + 14f, lblPaint)

                val imgBox = RectF(x + 10f, curY + 20f, x + boxW - 10f, curY + sigBoxH - 8f)
                val bmp = decodeDataUrlBitmap(sigUrl, 480)
                if (bmp != null) {
                    drawBitmapFitInside(bmp, imgBox, cropCenter = false)
                    bmp.recycle()
                } else {
                    val notSignedPaint = TextPaint(tdMutedPaint).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = 8.5f
                    }
                    val cy = imgBox.centerY() - (notSignedPaint.descent() + notSignedPaint.ascent()) / 2f
                    canvas.drawText("Not signed", imgBox.centerX(), cy, notSignedPaint)
                }
            }
            curY += sigBoxH + 8f
        }

        fun build(): FsrRenderOutput {
            startNewPage()

            // 1. Ticket & Site Visit Details
            drawCardGrid(
                items = listOf(
                    "Customer Name" to data.custName,
                    "Site Contact Person" to data.contPerson,
                    "Contact Number" to data.contNum,
                    "Ticket ID" to data.tkt,
                    "Charger Name" to data.chargerName,
                    "Serial No." to data.serialNo,
                    "Service Category" to data.srvType,
                    "Charger Type" to data.sysType,
                    "SIM Card Number" to data.simNum,
                    "Nature of Call" to data.callType,
                    "Status" to data.callStatus,
                    "Service Start / End" to "${fmtDt(data.startDate)} → ${fmtDt(data.endDate)}"
                ),
                columns = 3
            )
            drawCardGrid(items = listOf("Site Address" to data.addr), columns = 1)
            curY += 3f

            // 2. Power Input Parameters & Operational Checklist
            drawSectionHeader("Power Input Parameters & Operational Checklist", minFollowingHeight = 32f)
            drawCardGrid(
                items = listOf(
                    "R to N (V)" to data.rn,
                    "Y to N (V)" to data.yn,
                    "B to N (V)" to data.bn,
                    "PE to N (V)" to data.pen,
                    "R to Y (V)" to data.ry,
                    "Y to B (V)" to data.yb,
                    "B to R (V)" to data.br,
                    "Earthing Condition" to data.en,
                    "Mains LED" to data.mLED,
                    "Fault LED" to data.fLED,
                    "Emergency Switch" to data.eStop,
                    "SPD Status" to data.smr
                ),
                columns = 4
            )
            curY += 3f

            // 3. Spares & Power Modules Tables
            drawTable(
                title = "Spares / Components Consumed",
                headers = listOf("Description", "Serial", "Remark", "Qty", "SKU"),
                colFractions = listOf(0.30f, 0.22f, 0.22f, 0.10f, 0.16f),
                rows = data.sparesUsed
            )
            drawTable(
                title = "Defective Components",
                headers = listOf("Description", "Serial", "Remark", "Qty", "SKU"),
                colFractions = listOf(0.30f, 0.22f, 0.22f, 0.10f, 0.16f),
                rows = data.sparesFaulty
            )
            drawTable(
                title = "Power Module Details",
                headers = listOf("Serial No", "Status", "Remarks"),
                colFractions = listOf(0.32f, 0.24f, 0.44f),
                rows = data.powerMods
            )

            // 4. Visit Summary
            drawSectionHeader("Visit Summary", minFollowingHeight = 34f)
            drawSummaryBox("Detailed Observation", data.obs)
            drawSummaryBox("Action Taken", data.action)
            drawSummaryBox("Recommendations to Customer", data.recom)
            curY += 3f

            // 5. Site Photos
            if (data.beforeImgs.isNotEmpty() || data.afterImgs.isNotEmpty()) {
                drawSectionHeader("Site Photos", minFollowingHeight = 40f)
                drawPhotoGroup("Before Rectification Photos", COLOR_BEFORE, data.beforeImgs)
                drawPhotoGroup("After Rectification Photos", COLOR_AFTER, data.afterImgs)
            }

            // 6. Signatories
            drawSignatoriesSection()

            finishCurrentPage()
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            pdf.close()
            return FsrRenderOutput(pdfBytes = out.toByteArray(), pageCount = pageNum)
        }
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    // Legacy HTML fallback kept only if JS bridge falls back to raw HTML
    @SuppressLint("SetJavaScriptEnabled")
    fun renderHtmlToPdf(
        context: Context,
        htmlContent: String,
        onComplete: (Result<ByteArray>) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val activity = findActivity(context)
            val rootContainer = activity?.findViewById<ViewGroup>(android.R.id.content)
            val finished = AtomicBoolean(false)
            val webView = WebView(activity ?: context)

            fun cleanup() {
                runCatching {
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    webView.stopLoading()
                    webView.destroy()
                }
            }

            fun finishWith(result: Result<ByteArray>) {
                if (finished.compareAndSet(false, true)) {
                    cleanup()
                    onComplete(result)
                }
            }

            val timeoutRunnable = Runnable {
                finishWith(Result.failure(IllegalStateException("PDF render timed out")))
            }
            mainHandler.postDelayed(timeoutRunnable, 15000L)

            try {
                webView.setLayerType(View.LAYER_TYPE_NONE, null)
                webView.setInitialScale(0)
                webView.isVerticalScrollBarEnabled = false
                webView.isHorizontalScrollBarEnabled = false
                webView.settings.apply {
                    javaScriptEnabled = true
                    loadsImagesAutomatically = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    allowFileAccess = false
                }

                if (rootContainer != null) {
                    webView.alpha = 0.01f
                    webView.translationX = -10000f
                    webView.isFocusable = false
                    webView.isClickable = false
                    rootContainer.addView(
                        webView,
                        FrameLayout.LayoutParams(CSS_WIDTH_PX, CSS_PAGE_HEIGHT_PX)
                    )
                }

                val wSpec = View.MeasureSpec.makeMeasureSpec(CSS_WIDTH_PX, View.MeasureSpec.EXACTLY)
                val hSpec = View.MeasureSpec.makeMeasureSpec(CSS_PAGE_HEIGHT_PX, View.MeasureSpec.EXACTLY)
                webView.measure(wSpec, hSpec)
                webView.layout(0, 0, CSS_WIDTH_PX, CSS_PAGE_HEIGHT_PX)

                fun renderMeasuredHeight(totalViewHeight: Int) {
                    if (finished.get()) return
                    try {
                        val lp = webView.layoutParams
                        if (lp != null) {
                            lp.width = CSS_WIDTH_PX
                            lp.height = totalViewHeight
                            webView.layoutParams = lp
                        }
                        webView.requestLayout()

                        mainHandler.postDelayed({
                            if (finished.get()) return@postDelayed
                            try {
                                val fullW = View.MeasureSpec.makeMeasureSpec(CSS_WIDTH_PX, View.MeasureSpec.EXACTLY)
                                val fullH = View.MeasureSpec.makeMeasureSpec(totalViewHeight, View.MeasureSpec.EXACTLY)
                                webView.measure(fullW, fullH)
                                webView.layout(0, 0, CSS_WIDTH_PX, totalViewHeight)

                                val contentWidthPt = A4_WIDTH_PT - (PDF_MARGIN_PT * 2f)
                                val contentHeightPt = A4_HEIGHT_PT - (PDF_MARGIN_PT * 2f)
                                val pdfScale = contentWidthPt / CSS_WIDTH_PX.toFloat()
                                val pageStepPx = (contentHeightPt / pdfScale).roundToInt().coerceAtLeast(200)

                                val pdf = PdfDocument()
                                var yOffset = 0
                                var pageNum = 1
                                while (yOffset < totalViewHeight && pageNum <= MAX_PAGES) {
                                    if (pageNum > 1 && (totalViewHeight - yOffset) < 18) break

                                    val pageInfo = PdfDocument.PageInfo.Builder(
                                        A4_WIDTH_PT,
                                        A4_HEIGHT_PT,
                                        pageNum
                                    ).create()
                                    val page = pdf.startPage(pageInfo)
                                    val canvas = page.canvas
                                    canvas.save()
                                    canvas.translate(PDF_MARGIN_PT, PDF_MARGIN_PT)
                                    canvas.clipRect(0f, 0f, contentWidthPt, contentHeightPt)
                                    canvas.scale(pdfScale, pdfScale)
                                    canvas.translate(0f, -yOffset.toFloat())
                                    webView.draw(canvas)
                                    canvas.restore()
                                    pdf.finishPage(page)

                                    yOffset += pageStepPx
                                    pageNum++
                                }

                                val out = ByteArrayOutputStream()
                                pdf.writeTo(out)
                                pdf.close()
                                mainHandler.removeCallbacks(timeoutRunnable)
                                finishWith(Result.success(out.toByteArray()))
                            } catch (t: Throwable) {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                finishWith(Result.failure(t))
                            }
                        }, 450L)
                    } catch (t: Throwable) {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        finishWith(Result.failure(t))
                    }
                }

                fun measureAndAwaitImages(attemptsLeft: Int) {
                    if (finished.get()) return
                    val measureJs = """
                        (function(){
                          var imgs = Array.prototype.slice.call(document.images || []);
                          var pending = imgs.some(function(i){ return !i.complete; });
                          var d = document.documentElement;
                          var b = document.body;
                          var sw = Math.max(d ? d.scrollWidth : 0, b ? b.scrollWidth : 0, 794);
                          var sh = Math.max(d ? d.scrollHeight : 0, b ? b.scrollHeight : 0, 1123);
                          var vw = window.innerWidth || sw || 794;
                          return JSON.stringify({ pending: pending, sw: sw, sh: sh, vw: vw });
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(measureJs) { raw ->
                        if (finished.get()) return@evaluateJavascript
                        try {
                            val cleaned = raw?.trim().orEmpty()
                            val jsonStr = if (cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                                JSONObject("{\"v\":$cleaned}").getString("v")
                            } else {
                                cleaned
                            }
                            val obj = JSONObject(jsonStr)
                            val pending = obj.optBoolean("pending", false)
                            if (pending && attemptsLeft > 0) {
                                mainHandler.postDelayed({ measureAndAwaitImages(attemptsLeft - 1) }, 160L)
                                return@evaluateJavascript
                            }
                            val cssHeight = obj.optDouble("sh", CSS_PAGE_HEIGHT_PX.toDouble())
                            val vw = obj.optDouble("vw", CSS_WIDTH_PX.toDouble()).coerceAtLeast(1.0)
                            val viewPerCss = CSS_WIDTH_PX.toDouble() / vw
                            val totalViewHeight = ceil(cssHeight * viewPerCss).toInt()
                                .coerceAtLeast(CSS_PAGE_HEIGHT_PX)
                                .coerceAtMost(CSS_PAGE_HEIGHT_PX * MAX_PAGES)
                            renderMeasuredHeight(totalViewHeight)
                        } catch (_: Throwable) {
                            @Suppress("DEPRECATION")
                            val fallback = (webView.contentHeight * webView.scale).toInt()
                                .coerceAtLeast(CSS_PAGE_HEIGHT_PX)
                                .coerceAtMost(CSS_PAGE_HEIGHT_PX * MAX_PAGES)
                            renderMeasuredHeight(fallback)
                        }
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        mainHandler.postDelayed({ measureAndAwaitImages(10) }, 180L)
                    }
                }

                webView.loadDataWithBaseURL(
                    "https://cristalina.statiq.in/",
                    htmlContent,
                    "text/html",
                    "UTF-8",
                    null
                )
            } catch (t: Throwable) {
                mainHandler.removeCallbacks(timeoutRunnable)
                finishWith(Result.failure(t))
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun printHtml(
        context: Context,
        htmlContent: String,
        jobName: String
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val activity = findActivity(context) ?: return@post
            val rootContainer = activity.findViewById<ViewGroup>(android.R.id.content)
            val webView = WebView(activity)
            webView.alpha = 0.01f
            webView.translationX = -10000f
            webView.settings.apply {
                javaScriptEnabled = false
                loadsImagesAutomatically = true
                useWideViewPort = true
                loadWithOverviewMode = true
                allowFileAccess = false
            }
            rootContainer?.addView(webView, FrameLayout.LayoutParams(CSS_WIDTH_PX, CSS_PAGE_HEIGHT_PX))
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    mainHandler.postDelayed({
                        runCatching {
                            val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                            val adapter = webView.createPrintDocumentAdapter(jobName)
                            val attrs = PrintAttributes.Builder()
                                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                .build()
                            printManager?.print(jobName, adapter, attrs)
                        }
                        mainHandler.postDelayed({
                            runCatching {
                                (webView.parent as? ViewGroup)?.removeView(webView)
                                webView.destroy()
                            }
                        }, 60000L)
                    }, 350L)
                }
            }
            webView.loadDataWithBaseURL(
                "https://cristalina.statiq.in/",
                htmlContent,
                "text/html",
                "UTF-8",
                null
            )
        }
    }
}

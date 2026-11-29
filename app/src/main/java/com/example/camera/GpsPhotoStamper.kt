package com.example.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.ExifInterface
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

object GpsPhotoStamper {

    private const val MAX_PHOTO_DIM_PX = 1600
    private const val RECENT_FIX_MAX_AGE_MS = 90_000L

    data class GpsSnapshot(
        val latitude: Double?,
        val longitude: Double?,
        val accuracyMeters: Float?,
        val address: String?,
        val timestampText: String,
        val hasFix: Boolean,
        val permissionGranted: Boolean
    )

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun formatCurrentTimestamp(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm:ss a z", Locale.getDefault())
        return fmt.format(Date(nowMillis))
    }

    @SuppressLint("MissingPermission")
    fun getBestLastKnownLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }.distinct()

        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching {
                if (lm.isProviderEnabled(provider) || provider == LocationManager.PASSIVE_PROVIDER) {
                    lm.getLastKnownLocation(provider)
                } else {
                    null
                }
            }.getOrNull() ?: continue
            best = pickBetterLocation(best, loc)
        }
        return best
    }

    private fun pickBetterLocation(currentBest: Location?, candidate: Location?): Location? {
        if (candidate == null) return currentBest
        if (currentBest == null) return candidate

        val timeDelta = candidate.time - currentBest.time
        val isSignificantlyNewer = timeDelta > 60_000L
        val isSignificantlyOlder = timeDelta < -60_000L
        if (isSignificantlyNewer) return candidate
        if (isSignificantlyOlder) return currentBest

        val accDelta = (candidate.accuracy - currentBest.accuracy).toInt()
        val isMoreAccurate = accDelta < 0
        val isNewer = timeDelta > 0
        val isSignificantlyLessAccurate = accDelta > 150
        return when {
            isMoreAccurate -> candidate
            isNewer && !isSignificantlyLessAccurate -> candidate
            else -> currentBest
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(context: Context, timeoutMs: Long): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val preferredProvider = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
                LocationManager.FUSED_PROVIDER
            runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                LocationManager.GPS_PROVIDER
            runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                LocationManager.NETWORK_PROVIDER
            else -> null
        } ?: return null

        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val cancelSignal = CancellationSignal()
                    cont.invokeOnCancellation { cancelSignal.cancel() }
                    runCatching {
                        lm.getCurrentLocation(
                            preferredProvider,
                            cancelSignal,
                            ContextCompat.getMainExecutor(context)
                        ) { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            runCatching { lm.removeUpdates(this) }
                            if (cont.isActive) cont.resume(location)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                    }
                    cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
                    runCatching {
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(preferredProvider, listener, Looper.getMainLooper())
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    private suspend fun reverseGeocode(context: Context, lat: Double, lon: Double): String? =
        withTimeoutOrNull(1800L) {
            withContext(Dispatchers.IO) {
                if (!Geocoder.isPresent()) return@withContext null
                val geocoder = Geocoder(context, Locale.getDefault())
                val addr: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        runCatching {
                            geocoder.getFromLocation(lat, lon, 1) { list ->
                                if (cont.isActive) cont.resume(list.firstOrNull())
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    runCatching { geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() }.getOrNull()
                }
                formatAddress(addr)
            }
        }

    private fun formatAddress(addr: Address?): String? {
        if (addr == null) return null
        val fullLine = addr.getAddressLine(0)?.trim()
        if (!fullLine.isNullOrBlank()) return fullLine
        val parts = listOfNotNull(
            addr.featureName,
            addr.thoroughfare,
            addr.subLocality,
            addr.locality,
            addr.adminArea,
            addr.postalCode
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return parts.joinToString(", ").takeIf { it.isNotBlank() }
    }

    suspend fun captureCurrentLocation(context: Context, timeoutMs: Long = 2600L): GpsSnapshot {
        val granted = hasLocationPermission(context)
        val ts = formatCurrentTimestamp()
        if (!granted) {
            return GpsSnapshot(
                latitude = null,
                longitude = null,
                accuracyMeters = null,
                address = null,
                timestampText = ts,
                hasFix = false,
                permissionGranted = false
            )
        }

        val cached = getBestLastKnownLocation(context)
        val now = System.currentTimeMillis()
        val cachedFreshAndAccurate = cached != null &&
            (now - cached.time) <= RECENT_FIX_MAX_AGE_MS &&
            cached.accuracy <= 60f

        val fresh = if (cachedFreshAndAccurate) null else requestFreshLocation(context, timeoutMs)
        val chosen = pickBetterLocation(cached, fresh)

        if (chosen == null) {
            return GpsSnapshot(
                latitude = null,
                longitude = null,
                accuracyMeters = null,
                address = null,
                timestampText = formatCurrentTimestamp(),
                hasFix = false,
                permissionGranted = true
            )
        }

        val address = reverseGeocode(context, chosen.latitude, chosen.longitude)
        return GpsSnapshot(
            latitude = chosen.latitude,
            longitude = chosen.longitude,
            accuracyMeters = chosen.accuracy,
            address = address,
            timestampText = formatCurrentTimestamp(),
            hasFix = true,
            permissionGranted = true
        )
    }

    fun getQuickGpsJson(context: Context): String {
        val granted = hasLocationPermission(context)
        val loc = getBestLastKnownLocation(context)
        return JSONObject().apply {
            put("permissionGranted", granted)
            put("timestamp", formatCurrentTimestamp())
            put("hasFix", loc != null)
            if (loc != null) {
                put("latitude", loc.latitude)
                put("longitude", loc.longitude)
                put("accuracyMeters", loc.accuracy.toDouble())
            }
        }.toString()
    }

    suspend fun stampPhotoWithGpsAndTime(
        context: Context,
        photoFile: File,
        gps: GpsSnapshot
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val exif = runCatching { ExifInterface(photoFile.absolutePath) }.getOrNull()
            val orientation = exif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            ) ?: ExifInterface.ORIENTATION_NORMAL

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photoFile.absolutePath, bounds)
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            require(rawW > 0 && rawH > 0) { "Invalid captured image" }

            var sample = 1
            while ((rawW / sample) > MAX_PHOTO_DIM_PX || (rawH / sample) > MAX_PHOTO_DIM_PX) {
                sample *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(photoFile.absolutePath, decodeOpts)
                ?: error("Unable to decode captured photo")

            val upright = applyExifOrientation(decoded, orientation)
            if (upright !== decoded) {
                decoded.recycle()
            }

            val stamped = if (upright.isMutable) {
                upright
            } else {
                upright.copy(Bitmap.Config.ARGB_8888, true).also { upright.recycle() }
            }

            drawGpsOverlay(stamped, gps)

            FileOutputStream(photoFile).use { out ->
                stamped.compress(Bitmap.CompressFormat.JPEG, 92, out)
                out.flush()
            }
            stamped.recycle()

            // Write normalized orientation & GPS EXIF tags
            runCatching {
                val outExif = ExifInterface(photoFile.absolutePath)
                outExif.setAttribute(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL.toString()
                )
                outExif.setAttribute(
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                )
                if (gps.hasFix && gps.latitude != null && gps.longitude != null) {
                    outExif.setAttribute(
                        ExifInterface.TAG_GPS_LATITUDE,
                        toExifDms(gps.latitude)
                    )
                    outExif.setAttribute(
                        ExifInterface.TAG_GPS_LATITUDE_REF,
                        if (gps.latitude >= 0.0) "N" else "S"
                    )
                    outExif.setAttribute(
                        ExifInterface.TAG_GPS_LONGITUDE,
                        toExifDms(gps.longitude)
                    )
                    outExif.setAttribute(
                        ExifInterface.TAG_GPS_LONGITUDE_REF,
                        if (gps.longitude >= 0.0) "E" else "W"
                    )
                }
                outExif.saveAttributes()
            }

            photoFile
        }
    }

    private fun toExifDms(coordinate: Double): String {
        val absCoord = kotlin.math.abs(coordinate)
        val deg = absCoord.toInt()
        val minFloat = (absCoord - deg) * 60.0
        val min = minFloat.toInt()
        val secThousandths = ((minFloat - min) * 60.0 * 1000.0).roundToInt()
        return "$deg/1,$min/1,$secThousandths/1000"
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun drawGpsOverlay(bitmap: Bitmap, gps: GpsSnapshot) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val shortEdge = kotlin.math.min(w, h)
        val scale = (shortEdge / 900f).coerceIn(0.65f, 1.8f)

        val margin = 16f * scale
        val padX = 16f * scale
        val padY = 12f * scale
        val accentW = 6f * scale
        val textLeftOffset = accentW + 10f * scale
        val cardWidth = (w - margin * 2f).coerceAtLeast(180f)
        val innerTextWidth = (cardWidth - padX * 2f - textLeftOffset).roundToInt().coerceAtLeast(120)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFB703")
            textSize = 21f * scale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tsPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 23f * scale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val coordPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#93C5FD")
            textSize = 21f * scale
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val addrPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            textSize = 19.5f * scale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val headerLine = "STATIQ GPS CAMERA"
        val tsLine = gps.timestampText
        val coordLine = if (gps.hasFix && gps.latitude != null && gps.longitude != null) {
            val acc = gps.accuracyMeters?.roundToInt()?.let { " (±${it}m)" } ?: ""
            String.format(
                Locale.US,
                "Lat: %.6f°  |  Lon: %.6f°%s",
                gps.latitude,
                gps.longitude,
                acc
            )
        } else if (!gps.permissionGranted) {
            "GPS: Location permission denied • Timestamp verified"
        } else {
            "GPS: Signal unavailable • Timestamp verified"
        }

        val headerLayout = StaticLayout.Builder.obtain(headerLine, 0, headerLine.length, titlePaint, innerTextWidth)
            .setIncludePad(false)
            .build()
        val tsLayout = StaticLayout.Builder.obtain(tsLine, 0, tsLine.length, tsPaint, innerTextWidth)
            .setIncludePad(false)
            .build()
        val coordLayout = StaticLayout.Builder.obtain(coordLine, 0, coordLine.length, coordPaint, innerTextWidth)
            .setIncludePad(false)
            .build()

        val addrText = gps.address?.trim().orEmpty()
        val addrLayout = if (addrText.isNotEmpty()) {
            StaticLayout.Builder.obtain(addrText, 0, addrText.length, addrPaint, innerTextWidth)
                .setIncludePad(false)
                .setMaxLines(2)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
        } else {
            null
        }

        val lineGap = 4.5f * scale
        var contentH = headerLayout.height + lineGap + tsLayout.height + lineGap + coordLayout.height
        if (addrLayout != null) {
            contentH += lineGap + addrLayout.height
        }
        val cardH = max(contentH + padY * 2f, 64f * scale)
        val cardTop = (h - margin - cardH).coerceAtLeast(margin)
        val cardRect = RectF(margin, cardTop, margin + cardWidth, cardTop + cardH)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(214, 12, 20, 38)
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * scale
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FC5735")
            style = Paint.Style.FILL
        }

        val radius = 12f * scale
        canvas.drawRoundRect(cardRect, radius, radius, bgPaint)
        canvas.drawRoundRect(cardRect, radius, radius, borderPaint)

        val accentRect = RectF(
            cardRect.left + padX * 0.55f,
            cardRect.top + padY,
            cardRect.left + padX * 0.55f + accentW,
            cardRect.bottom - padY
        )
        canvas.drawRoundRect(accentRect, accentW / 2f, accentW / 2f, accentPaint)

        var y = cardRect.top + padY
        val tx = cardRect.left + padX + textLeftOffset

        fun drawStatic(layout: StaticLayout, xPos: Float, yPos: Float) {
            canvas.save()
            canvas.translate(xPos, yPos)
            layout.draw(canvas)
            canvas.restore()
        }

        drawStatic(headerLayout, tx, y)
        y += headerLayout.height + lineGap
        drawStatic(tsLayout, tx, y)
        y += tsLayout.height + lineGap
        drawStatic(coordLayout, tx, y)
        if (addrLayout != null) {
            y += coordLayout.height + lineGap
            drawStatic(addrLayout, tx, y)
        }
    }
}

package com.example.kasir.cloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Pure EMVCo QRIS static-to-dynamic converter + CRC-16/CCITT-FALSE calculator.
 * Compatible with Indonesian Bank Indonesia QRIS specification.
 */
object QrisDynamicHelper {
    private const val TAG_PAYLOAD_FORMAT = "00"
    private const val TAG_INITIATION = "01"
    private const val TAG_MERCHANT_INFO = "26"
    private const val TAG_MCC = "52"
    private const val TAG_CURRENCY = "53"
    private const val TAG_AMOUNT = "54"
    private const val TAG_COUNTRY = "58"
    private const val TAG_MERCHANT_NAME = "59"
    private const val TAG_MERCHANT_CITY = "60"
    private const val TAG_POSTAL = "61"
    private const val TAG_CRC = "63"

    /**
     * Clearly labeled demo/test EMVCo QRIS payload (valid structure & CRC-16).
     * Replace via the in-app QRIS Settings with the store's real static QRIS string before live payments.
     */
    val DEFAULT_DEMO_QRIS_PAYLOAD: String by lazy {
        val body = buildString {
            append(tlv(TAG_PAYLOAD_FORMAT, "01"))
            append(tlv(TAG_INITIATION, "11"))
            val merchantSub = buildString {
                append(tlv("00", "COM.NOBUBANK.WWW"))
                append(tlv("01", "936005030000000000"))
                append(tlv("02", "ID2025000000001"))
                append(tlv("03", "UMI"))
            }
            append(tlv(TAG_MERCHANT_INFO, merchantSub))
            append(tlv(TAG_MCC, "5812"))
            append(tlv(TAG_CURRENCY, "360"))
            append(tlv(TAG_COUNTRY, "ID"))
            append(tlv(TAG_MERCHANT_NAME, "BAKMIE JUDES CONTOH"))
            append(tlv(TAG_MERCHANT_CITY, "BANDUNG"))
            append(tlv(TAG_POSTAL, "40132"))
        }
        appendCrc(body)
    }

    data class TlvEntry(val tag: String, val value: String)

    fun tlv(tag: String, value: String): String =
        "$tag${value.length.toString().padStart(2, '0')}$value"

    fun parseTlv(raw: String): List<TlvEntry>? {
        val clean = raw.trim().replace("\n", "").replace("\r", "")
        if (clean.length < 16 || !clean.startsWith("000201")) return null
        val entries = mutableListOf<TlvEntry>()
        var idx = 0
        while (idx + 4 <= clean.length) {
            val tag = clean.substring(idx, idx + 2)
            val lenStr = clean.substring(idx + 2, idx + 4)
            val len = lenStr.toIntOrNull() ?: return null
            if (len < 0 || idx + 4 + len > clean.length) return null
            val value = clean.substring(idx + 4, idx + 4 + len)
            entries.add(TlvEntry(tag, value))
            idx += 4 + len
        }
        if (idx != clean.length) return null
        return entries
    }

    fun isValidStaticQris(raw: String): Boolean {
        val entries = parseTlv(raw) ?: return false
        val hasFormat = entries.any { it.tag == TAG_PAYLOAD_FORMAT && it.value == "01" }
        val hasMerchantName = entries.any { it.tag == TAG_MERCHANT_NAME && it.value.isNotBlank() }
        val hasCountry = entries.any { it.tag == TAG_COUNTRY }
        val hasCrc = entries.any { it.tag == TAG_CRC && it.value.length == 4 }
        return hasFormat && hasMerchantName && hasCountry && hasCrc
    }

    fun extractMerchantName(raw: String): String {
        val entries = parseTlv(raw) ?: return "Merchant QRIS"
        return entries.firstOrNull { it.tag == TAG_MERCHANT_NAME }?.value?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "Merchant QRIS"
    }

    /**
     * Converts a static EMVCo QRIS payload into a dynamic QRIS payload locked to [amountRupiah].
     */
    fun toDynamicPayload(staticPayload: String, amountRupiah: Long): String? {
        val parsed = parseTlv(staticPayload) ?: return null
        val safeAmount = amountRupiah.coerceAtLeast(0L)
        val filtered = parsed.filterNot { it.tag == TAG_CRC || it.tag == TAG_AMOUNT }
        val sb = StringBuilder()
        var amountInserted = false
        for (entry in filtered) {
            val valueToWrite = if (entry.tag == TAG_INITIATION) "12" else entry.value
            sb.append(tlv(entry.tag, valueToWrite))
            if (entry.tag == TAG_CURRENCY && safeAmount > 0L) {
                sb.append(tlv(TAG_AMOUNT, safeAmount.toString()))
                amountInserted = true
            }
        }
        if (!amountInserted && safeAmount > 0L) {
            sb.append(tlv(TAG_AMOUNT, safeAmount.toString()))
        }
        return appendCrc(sb.toString())
    }

    fun computeCrc16Ccitt(payload: String): String {
        var crc = 0xFFFF
        val bytes = payload.toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            for (bit in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc.toString(16).uppercase().padStart(4, '0')
    }

    private fun appendCrc(bodyWithoutCrc: String): String {
        val prefix = bodyWithoutCrc + "6304"
        return prefix + computeCrc16Ccitt(prefix)
    }

    fun renderQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Decodes a QR code string from a gallery [Uri] safely using zero-permission Photo Picker URIs.
     * Call from a background dispatcher (e.g. `Dispatchers.IO`).
     */
    fun decodeQrFromUri(context: Context, uri: Uri): String? {
        val bitmap = decodeScaledBitmap(context, uri, maxSidePx = 1280) ?: return null
        return try {
            decodeQrFromBitmap(bitmap)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    /**
     * Decodes a QR code from [bitmap] using multiple binarizers and a center crop retry
     * to handle printed QRIS standees with lighting gradients or wide borders.
     */
    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        val candidates = buildList {
            add(bitmap to false)
            if (bitmap.width >= 300 && bitmap.height >= 300) {
                val cropW = (bitmap.width * 0.72f).toInt().coerceAtLeast(1)
                val cropH = (bitmap.height * 0.72f).toInt().coerceAtLeast(1)
                val startX = ((bitmap.width - cropW) / 2).coerceAtLeast(0)
                val startY = ((bitmap.height - cropH) / 2).coerceAtLeast(0)
                val cropped = Bitmap.createBitmap(bitmap, startX, startY, cropW, cropH)
                add(cropped to true)
            }
        }
        try {
            for ((candidate, _) in candidates) {
                decodeSingleBitmap(candidate)?.let { return it }
            }
            return null
        } finally {
            for ((candidate, shouldRecycle) in candidates) {
                if (shouldRecycle && !candidate.isRecycled) {
                    candidate.recycle()
                }
            }
        }
    }

    private fun decodeSingleBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET to "UTF-8"
        )
        val reader = QRCodeReader()
        val binarizers = listOf(
            HybridBinarizer(source),
            GlobalHistogramBinarizer(source),
            HybridBinarizer(source.invert())
        )
        for (binarizer in binarizers) {
            try {
                val result = reader.decode(BinaryBitmap(binarizer), hints)
                if (!result.text.isNullOrBlank()) {
                    return result.text.trim()
                }
            } catch (_: Exception) {
                // Try next binarizer strategy
            } finally {
                reader.reset()
            }
        }
        return null
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxSidePx: Int): Bitmap? {
        return try {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val largest = maxOf(info.size.width, info.size.height)
                    if (largest > maxSidePx) {
                        val scale = maxSidePx.toFloat() / largest.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                var sampleSize = 1
                val largest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                while (largest / sampleSize > maxSidePx * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                }
            }
            if (raw != null && raw.config != Bitmap.Config.ARGB_8888) {
                raw.copy(Bitmap.Config.ARGB_8888, false).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Persists the merchant's static QRIS payload locally.
 * Defaults to [QrisDynamicHelper.DEFAULT_DEMO_QRIS_PAYLOAD] until replaced by the store owner.
 */
class QrisConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("judes_kasir_qris", Context.MODE_PRIVATE)

    fun getStaticPayload(): String {
        val saved = prefs.getString(KEY_STATIC_PAYLOAD, null)?.trim().orEmpty()
        return if (saved.isNotEmpty() && QrisDynamicHelper.isValidStaticQris(saved)) {
            saved
        } else {
            QrisDynamicHelper.DEFAULT_DEMO_QRIS_PAYLOAD
        }
    }

    fun isUsingDemoPayload(): Boolean {
        val saved = prefs.getString(KEY_STATIC_PAYLOAD, null)?.trim().orEmpty()
        return saved.isEmpty() || !QrisDynamicHelper.isValidStaticQris(saved)
    }

    fun saveStaticPayload(rawPayload: String): Boolean {
        val clean = rawPayload.trim().replace("\n", "").replace("\r", "")
        if (!QrisDynamicHelper.isValidStaticQris(clean)) return false
        prefs.edit().putString(KEY_STATIC_PAYLOAD, clean).apply()
        return true
    }

    fun resetToDemo() {
        prefs.edit().remove(KEY_STATIC_PAYLOAD).apply()
    }

    companion object {
        private const val KEY_STATIC_PAYLOAD = "static_qris_payload"
    }
}

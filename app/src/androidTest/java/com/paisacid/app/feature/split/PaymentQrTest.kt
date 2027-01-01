package com.paisacid.app.feature.split

import android.graphics.Bitmap
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.SplitPart
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class PaymentQrTest {
    @Test fun savedPngRoundTripsTheExactIntentWithoutSharingOtherDetails() {
        val part = SplitPart(2, 3333L, "payee-9.test@bank", PartStatus.REVIEW)
        val png = ByteArrayOutputStream()
        assertTrue(paymentQrBitmap(part).compress(Bitmap.CompressFormat.PNG, 100, png))
        val bytes = png.toByteArray()
        val code = requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertEquals(code.width, code.height)
        val pixels = IntArray(code.width * code.height)
        code.getPixels(pixels, 0, code.width, 0, 0, code.width, code.height)
        val source = RGBLuminanceSource(code.width, code.height, pixels)
        val text = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
        assertEquals(upiRequest(part).dataString, text)
        val uri = Uri.parse(text)
        assertEquals("upi", uri.scheme)
        assertEquals("pay", uri.authority)
        assertEquals(part.receiver, uri.getQueryParameter("pa"))
        assertEquals("33.33", uri.getQueryParameter("am"))
        assertEquals("INR", uri.getQueryParameter("cu"))
        assertEquals(setOf("pa", "pn", "am", "cu"), uri.queryParameterNames)
    }

    @Test fun rejectsBadAmountsAndReceiverParameterInjection() {
        val part = SplitPart(1, 0L, "payee@bank", PartStatus.REVIEW)
        assertThrows(IllegalArgumentException::class.java) { paymentQrBitmap(part) }
        assertThrows(IllegalArgumentException::class.java) {
            paymentQrBitmap(part.copy(paise = 100, receiver = "payee@bank&am=7"))
        }
    }
}

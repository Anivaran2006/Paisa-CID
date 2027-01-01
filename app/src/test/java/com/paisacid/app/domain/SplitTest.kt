package com.paisacid.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTest {
    @Test fun payerContactsCanUseAnEmailWithoutAUpiId() {
        assertNull(recipientError("Meera", "9876543210", "", " Meera+home@example.com "))
        assertNull(recipientError("Meera", "9876543210", ""))
        for (email in listOf("missing", "name@@bank.com", "name@example", ".a@bank.io", "a@-b.io", "a@b.io\nother")) {
            assertNotNull(recipientError("Meera", "9876543210", "", email))
        }
    }

    @Test fun canonicalizesIndianMobileNumbersBeforeComparingRecipients() {
        listOf("9876543210", "0 98765 43210", "91-98765-43210", "(+91) 98765 43210").forEach {
            assertEquals("+919876543210", normalizeIndianMobile(it))
        }
        listOf("", "987654321", "+1 9876543210", "1234567890", "9876543210 x3").forEach {
            assertNull(it, normalizeIndianMobile(it))
        }
    }

    @Test fun validatesNamesMobileAndUpiTogether() {
        val number = "9876543210"
        assertNull(recipientError("  मीरा  ", number, " pay@bank  "))
        assertNotNull(recipientError(" ", number, "pay@bank"))
        assertNotNull(recipientError("a".repeat(81), number, "pay@bank"))
        assertNotNull(recipientError("A\u202Elee", number, "pay@bank"))
        assertNotNull(recipientError("Lee", "", "pay@bank"))
        assertNotNull(recipientError("Lee", number, "pay@bank&am=5"))
    }

    @Test fun distributesRemaindersStartingAtPartOne() {
        assertEquals(listOf(3_334L, 3_333L, 3_333L), splitPaise(10_000, 3))
        assertEquals(listOf(2L, 2L, 1L, 1L), splitPaise(6, 4))
        assertEquals(listOf(1L, 1L), splitPaise(2, 2))
    }

    @Test fun preservesEveryPaisaAtEverySupportedCount() {
        for (count in 2..MAX_PARTS) {
            for (total in listOf(count.toLong(), 999L, MAX_PAISE)) {
                val parts = splitPaise(total, count)
                assertEquals(count, parts.size)
                assertEquals(total, parts.sum())
                assertTrue(parts.min() >= 1)
                assertTrue(parts.max() - parts.min() <= 1)
            }
        }
    }

    @Test fun rejectsInvalidCountsTotalsAndZeroValueShares() {
        for (count in listOf(-1, 0, 1, MAX_PARTS + 1, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { splitPaise(MAX_PAISE, count) }
        }
        for (total in listOf(-1L, 0L, 2L, MAX_PAISE + 1, Long.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { splitPaise(total, 3) }
        }
    }

    @Test fun acceptsCommonUpiIdShapes() {
        listOf("name@upi", "0000000000@ybl", "Test.user-2@okicici", "shop_12@bank").forEach {
            assertTrue(it, validUpiId(it))
        }
    }

    @Test fun rejectsMalformedIdsAndPaymentParameters() {
        listOf(
            "", "@upi", "name", "a@", "a@@bank", "a@bank@bank", " user@bank", "a@bank\n",
            "a@bank&am=1", "a@bank%26am=1", "a@bank#foo", "a@bank?cu=INR", "upi://pay?pa=a@bank",
            "a b@bank", "a..b@bank", ".a@bank", "\u0430@bank", "a\u202E@bank", "a".repeat(130) + "@bank",
        ).forEach { assertFalse(it, validUpiId(it)) }
    }
}

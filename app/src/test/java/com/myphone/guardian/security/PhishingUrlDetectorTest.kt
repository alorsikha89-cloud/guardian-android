package com.myphone.guardian.security

import com.myphone.guardian.data.model.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhishingUrlDetectorTest {

    @Test
    fun detectsLookalikeHomoglyphDomains() {
        val googleFake = PhishingUrlDetector.analyzeText("Check https://g00gle.com/login now")
        assertTrue(googleFake.isPhishing)
        assertEquals("google.com", googleFake.matchedBrand)

        val fbFake = PhishingUrlDetector.analyzeText("Verify on http://faceb00k.com/security")
        assertTrue(fbFake.isPhishing)
        assertEquals("facebook.com", fbFake.matchedBrand)

        val paypalFake = PhishingUrlDetector.analyzeText("Login to paypa1.com/account")
        assertTrue(paypalFake.isPhishing)
        assertEquals("paypal.com", paypalFake.matchedBrand)
    }

    @Test
    fun allowsLegitimateDomains() {
        assertFalse(PhishingUrlDetector.analyzeText("https://www.google.com/search?q=test").isPhishing)
        assertFalse(PhishingUrlDetector.analyzeText("https://m.facebook.com").isPhishing)
        assertFalse(PhishingUrlDetector.analyzeText("https://www.bkash.com/").isPhishing)
    }

    @Test
    fun detectsIpAndPunycodeUrls() {
        assertTrue(PhishingUrlDetector.analyzeText("http://192.168.1.50/login").isPhishing)
        assertTrue(PhishingUrlDetector.analyzeText("https://xn--gogle-1qa.com").isPhishing)
    }

    @Test
    fun verifiesAppScannerRiskLevelCalculation() {
        assertEquals(
            RiskLevel.CRITICAL,
            AppScanner.calculateRiskLevel(
                hasAccessibility = true,
                hasOverlay = true,
                hasReadSms = false,
                hasReadCallLog = false,
                hasReadContacts = false
            )
        )
        assertEquals(
            RiskLevel.HIGH,
            AppScanner.calculateRiskLevel(
                hasAccessibility = true,
                hasOverlay = false,
                hasReadSms = false,
                hasReadCallLog = false,
                hasReadContacts = false
            )
        )
        assertEquals(
            RiskLevel.MEDIUM,
            AppScanner.calculateRiskLevel(
                hasAccessibility = false,
                hasOverlay = true,
                hasReadSms = false,
                hasReadCallLog = false,
                hasReadContacts = false
            )
        )
        assertEquals(
            RiskLevel.LOW,
            AppScanner.calculateRiskLevel(
                hasAccessibility = false,
                hasOverlay = false,
                hasReadSms = false,
                hasReadCallLog = false,
                hasReadContacts = false
            )
        )
    }
}

package com.geckoradar

import com.geckoradar.data.AlertRule
import com.geckoradar.data.Formatters
import com.geckoradar.data.ScanParser
import com.geckoradar.data.SignedReceipt
import com.geckoradar.data.SolanaMints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoRadarUnitTest {

    @Test
    fun scanParser_extractsMintsFromQrNfcAndExplorerLinks() {
        assertEquals(
            SolanaMints.SKR,
            ScanParser.extractTokenQuery("geckoradar://token/${SolanaMints.SKR}")
        )
        assertEquals(
            SolanaMints.NVDAX,
            ScanParser.extractTokenQuery(
                "solana:Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU?amount=1&spl-token=${SolanaMints.NVDAX}"
            )
        )
        assertEquals(
            SolanaMints.SOL,
            ScanParser.extractTokenQuery("solana:Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU?amount=0.25")
        )
        assertEquals(
            SolanaMints.JUP,
            ScanParser.extractTokenQuery("Check out https://solscan.io/token/${SolanaMints.JUP} now")
        )
        assertEquals(
            SolanaMints.BONK,
            ScanParser.extractTokenQuery("https://radar-api.94-237-97-125.sslip.io/token/${SolanaMints.BONK}")
        )
        // Must NOT misclassify Solana Pay tx-request URLs as native SOL
        val txReq = "solana:https://clearpay.94-237-97-125.sslip.io/api/actions/pay"
        assertEquals(txReq, ScanParser.extractTokenQuery(txReq))
        // Must NOT slice 88-char Solscan tx signatures into fake 44-char mints
        val txUrl = "https://solscan.io/tx/5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d"
        assertEquals(txUrl, ScanParser.extractTokenQuery(txUrl))
    }

    @Test
    fun formatters_renderCompactUsdPriceAndAge() {
        assertEquals("$59.29", Formatters.price(59.29))
        assertEquals("$0.008786", Formatters.price(0.008786))
        assertEquals("$2.33M", Formatters.compactUsd(2_334_472.0))
        assertEquals("$481.8K", Formatters.compactUsd(481_824.0))
        assertEquals("+12.40%", Formatters.pct(12.4))
        assertEquals("30m", Formatters.age(0.5))
        assertEquals("14d", Formatters.age(336.0))
    }

    @Test
    fun alertRuleAndReceipt_roundTripJsonCleanly() {
        val rules = listOf(
            AlertRule("r1", SolanaMints.SKR, "SKR", "ABOVE", 0.01),
            AlertRule("r2", SolanaMints.NVDAX, "NVDAx", "LIQUIDITY_BELOW", 500_000.0),
        )
        val decodedRules = AlertRule.listFromJson(AlertRule.listToJson(rules))
        assertEquals(rules, decodedRules)

        val receipts = listOf(
            SignedReceipt("id1", "ONCHAIN_ATTESTATION", "solana:devnet", "SKR CLEAR (88/100)", "5abc123", "2026-12-08T17:30:00Z")
        )
        val decodedReceipts = SignedReceipt.listFromJson(SignedReceipt.listToJson(receipts))
        assertEquals(receipts, decodedReceipts)
    }

    @Test
    fun buildConfig_usesHttpsProxyAndContainsNoCoinGeckoApiKey() {
        assertTrue(BuildConfig.RADAR_API_BASE.startsWith("https://"))
        assertFalse(BuildConfig.RADAR_API_BASE.contains("CG-"))
    }

    @Test
    fun authorityStatusLabel_neverDisplaysRevokedForUnknownNullAuthority() {
        assertEquals("Unknown", Formatters.authorityStatusLabel(null))
        assertFalse(Formatters.authorityStatusLabel(null).contains("Revoked", ignoreCase = true))
        assertEquals("ACTIVE ⚠", Formatters.authorityStatusLabel(false))
        assertEquals("Revoked ✓", Formatters.authorityStatusLabel(true))
    }
}

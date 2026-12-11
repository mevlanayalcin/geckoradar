package com.geckoradar.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

object SolanaMints {
    const val SOL = "So11111111111111111111111111111111111111112"
    const val SKR = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
    const val JUP = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
    const val BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
    const val NVDAX = "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh"
    const val TSLAX = "XsDoVfqeBukxuZHWhdvWHBhgEHjGNst4MLodqsJHzoB"
}

data class SolQuote(
    val mint: String = SolanaMints.SOL,
    val symbol: String = "SOL",
    val priceUsd: Double = 0.0,
    val change24hPct: Double = 0.0,
)

data class SkrQuote(
    val mint: String = SolanaMints.SKR,
    val symbol: String = "SKR",
    val name: String = "Seeker",
    val priceUsd: Double = 0.0,
    val liquidityUsd: Double = 0.0,
    val volume24hUsd: Double = 0.0,
    val fdvUsd: Double = 0.0,
)

data class PoolItem(
    val symbol: String,
    val pairName: String,
    val mint: String,
    val poolAddress: String,
    val dex: String,
    val priceUsd: Double,
    val change24hPct: Double,
    val liquidityUsd: Double,
    val volume24hUsd: Double,
    val ageHours: Double?,
    val buys24h: Int,
    val sells24h: Int,
    val verdict: String,
    val score: Int,
)

data class RwaItem(
    val symbol: String,
    val name: String,
    val mint: String,
    val priceUsd: Double,
    val liquidityUsd: Double,
    val volume24hUsd: Double,
)

data class RadarFeed(
    val updatedAtUtc: String = "",
    val attribution: String = "Market & onchain data powered by CoinGecko API",
    val sol: SolQuote = SolQuote(),
    val skr: SkrQuote = SkrQuote(),
    val trending: List<PoolItem> = emptyList(),
    val newLaunches: List<PoolItem> = emptyList(),
    val rwaStocks: List<RwaItem> = emptyList(),
)

data class XRayPool(
    val address: String,
    val dex: String,
    val pairName: String,
    val liquidityUsd: Double,
    val volume24hUsd: Double,
    val ageHours: Double?,
    val buys24h: Int,
    val sells24h: Int,
)

data class XRaySecurity(
    val mintAuthorityRevoked: Boolean?,
    val freezeAuthorityRevoked: Boolean?,
    val top10HolderPct: Double?,
    val gtScore: Double?,
    val holderCount: Int?,
    val hasWebsite: Boolean,
    val hasTwitter: Boolean,
    val buyPressurePct: Int,
)

data class RecentTrade(
    val side: String,
    val usdValue: Double,
    val timestamp: String,
)

data class XRayReport(
    val mint: String,
    val symbol: String,
    val name: String,
    val sourceKind: String,
    val priceUsd: Double,
    val change24hPct: Double,
    val topPool: XRayPool?,
    val security: XRaySecurity,
    val verdict: String,
    val score: Int,
    val reasons: List<String>,
    val sparkline: List<Double>,
    val recentTrades: List<RecentTrade>,
    val nfcUri: String,
    val attribution: String,
    val updatedAtUtc: String,
)

data class WalletHolding(
    val mint: String,
    val symbol: String,
    val name: String,
    val balance: Double,
    val priceUsd: Double,
    val valueUsd: Double,
    val change24hPct: Double,
)

data class SeekerStatus(
    val hasSeekerGenesisToken: Boolean = false,
    val sgtMintDetected: String? = null,
    val skrBalance: Double = 0.0,
    val skrPriceUsd: Double = 0.0,
    val skrUsdValue: Double = 0.0,
    val tier: String = "STANDARD",
    val maxAlertRules: Int = 5,
    val pollIntervalMinutes: Int = 30,
)

data class WalletOverview(
    val address: String,
    val totalUsd: Double,
    val solBalance: Double,
    val solPriceUsd: Double,
    val seekerStatus: SeekerStatus,
    val topMover: WalletHolding?,
    val holdings: List<WalletHolding>,
    val attribution: String,
    val updatedAtUtc: String,
)

data class AlertRule(
    val id: String,
    val mint: String,
    val symbol: String,
    val condition: String, // "ABOVE", "BELOW", "LIQUIDITY_BELOW"
    val threshold: Double,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("mint", mint)
        .put("symbol", symbol)
        .put("condition", condition)
        .put("threshold", threshold)

    companion object {
        fun fromJson(obj: JSONObject): AlertRule = AlertRule(
            id = obj.optString("id"),
            mint = obj.optString("mint"),
            symbol = obj.optString("symbol"),
            condition = obj.optString("condition", "ABOVE"),
            threshold = obj.optDouble("threshold", 0.0),
        )

        fun listToJson(list: List<AlertRule>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<AlertRule> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

data class AlertEvaluation(
    val id: String,
    val mint: String,
    val symbol: String,
    val condition: String,
    val threshold: Double,
    val currentPriceUsd: Double,
    val currentLiquidityUsd: Double,
    val triggered: Boolean,
    val title: String,
    val body: String,
)

data class SignedReceipt(
    val id: String,
    val kind: String, // "MESSAGE_PROOF" or "ONCHAIN_ATTESTATION"
    val cluster: String,
    val summary: String,
    val signature: String,
    val timestampUtc: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", kind)
        .put("cluster", cluster)
        .put("summary", summary)
        .put("signature", signature)
        .put("timestampUtc", timestampUtc)

    companion object {
        fun fromJson(obj: JSONObject): SignedReceipt = SignedReceipt(
            id = obj.optString("id"),
            kind = obj.optString("kind"),
            cluster = obj.optString("cluster"),
            summary = obj.optString("summary"),
            signature = obj.optString("signature"),
            timestampUtc = obj.optString("timestampUtc"),
        )

        fun listToJson(list: List<SignedReceipt>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<SignedReceipt> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

data class WidgetSnapshot(
    val updatedAtUtc: String,
    val attribution: String,
    val solUsd: Double,
    val sol24hPct: Double,
    val jupUsd: Double,
    val skrUsd: Double,
    val nvdaxUsd: Double,
    val walletTotalUsd: Double?,
    val walletTier: String?,
)

object ScanParser {
    private val exactBase58MintRegex = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")
    private val txSignatureRegex = Regex("^[1-9A-HJ-NP-Za-km-z]{64,95}$")
    private val txUrlRegex = Regex("/tx/[1-9A-HJ-NP-Za-km-z]{64,95}", RegexOption.IGNORE_CASE)
    private val splTokenRegex = Regex("[?&]spl-token=([1-9A-HJ-NP-Za-km-z]{32,44})(?:&|$)", RegexOption.IGNORE_CASE)
    private val geckoTokenRegex = Regex("geckoradar://(?:token/|xray\\?mint=)([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE)
    private val appLinkTokenRegex = Regex("^https?://[^/]+/token/([1-9A-HJ-NP-Za-km-z]{32,44})(?:[/?#]|$)", RegexOption.IGNORE_CASE)
    private val nonBase58SplitRegex = Regex("[^1-9A-HJ-NP-Za-km-z]+")

    fun extractTokenQuery(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (txSignatureRegex.matches(trimmed) || txUrlRegex.containsMatchIn(trimmed)) {
            return trimmed
        }
        geckoTokenRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        appLinkTokenRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        if (trimmed.startsWith("solana:", ignoreCase = true)) {
            if (trimmed.startsWith("solana:http://", ignoreCase = true) ||
                trimmed.startsWith("solana:https://", ignoreCase = true)
            ) {
                // Solana Pay transaction-request URLs are not token mints; pass through so backend rejects clearly
                return trimmed
            }
            splTokenRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
            val recipient = trimmed.substring("solana:".length).substringBefore('?').substringBefore('#')
            if (exactBase58MintRegex.matches(recipient)) {
                return SolanaMints.SOL
            }
            return trimmed
        }
        val segments = trimmed.split(nonBase58SplitRegex).filter { exactBase58MintRegex.matches(it) }
        if (segments.isNotEmpty()) {
            return segments.firstOrNull { it.length >= 43 } ?: segments.first()
        }
        return trimmed
    }
}

object Formatters {
    fun price(v: Double): String {
        if (!v.isFinite() || v <= 0.0) return "$0.00"
        return when {
            v >= 1000.0 -> String.format(Locale.US, "$%,.2f", v)
            v >= 1.0 -> String.format(Locale.US, "$%.2f", v)
            v >= 0.01 -> String.format(Locale.US, "$%.4f", v)
            v >= 0.0001 -> String.format(Locale.US, "$%.6f", v)
            else -> String.format(Locale.US, "$%.8f", v)
        }
    }

    fun compactUsd(v: Double): String {
        if (!v.isFinite() || v <= 0.0) return "$0"
        return when {
            v >= 1_000_000_000.0 -> String.format(Locale.US, "$%.2fB", v / 1_000_000_000.0)
            v >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", v / 1_000_000.0)
            v >= 1_000.0 -> String.format(Locale.US, "$%.1fK", v / 1_000.0)
            else -> String.format(Locale.US, "$%.0f", v)
        }
    }

    fun pct(v: Double): String {
        if (!v.isFinite()) return "0.0%"
        val sign = if (v > 0.0) "+" else ""
        return String.format(Locale.US, "%s%.2f%%", sign, v)
    }

    fun age(hours: Double?): String {
        if (hours == null || !hours.isFinite()) return "n/a"
        return when {
            hours < 1.0 -> "${(hours * 60).toInt().coerceAtLeast(1)}m"
            hours < 48.0 -> String.format(Locale.US, "%.1fh", hours)
            else -> "${(hours / 24.0).toInt()}d"
        }
    }

    fun shortAddr(addr: String): String {
        if (addr.length <= 12) return addr
        return "${addr.take(4)}…${addr.takeLast(4)}"
    }

    fun balance(v: Double): String {
        val a = abs(v)
        return when {
            a >= 1000.0 -> String.format(Locale.US, "%,.1f", v)
            a >= 1.0 -> String.format(Locale.US, "%.3f", v)
            else -> String.format(Locale.US, "%.5f", v)
        }
    }

    fun authorityStatusLabel(revoked: Boolean?): String = when (revoked) {
        true -> "Revoked ✓"
        false -> "ACTIVE ⚠"
        null -> "Unknown"
    }
}

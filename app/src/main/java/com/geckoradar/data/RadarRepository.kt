package com.geckoradar.data

import android.content.Context
import com.geckoradar.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class RadarRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val baseUrl = BuildConfig.RADAR_API_BASE.trimEnd('/')

    fun getSavedAddress(): String? = prefs.getString(KEY_WALLET_ADDRESS, null)

    fun saveAddress(address: String?) {
        prefs.edit().apply {
            if (address.isNullOrBlank()) remove(KEY_WALLET_ADDRESS) else putString(KEY_WALLET_ADDRESS, address)
        }.apply()
    }

    fun getSelectedCluster(): String = prefs.getString(KEY_CLUSTER, "solana:mainnet") ?: "solana:mainnet"

    fun saveSelectedCluster(cluster: String) {
        prefs.edit().putString(KEY_CLUSTER, cluster).apply()
    }

    fun getAlertRules(): List<AlertRule> {
        val stored = AlertRule.listFromJson(prefs.getString(KEY_ALERT_RULES, null))
        if (prefs.getBoolean(KEY_RULES_SEEDED, false)) {
            return stored
        }
        if (stored.isNotEmpty()) {
            prefs.edit().putBoolean(KEY_RULES_SEEDED, true).apply()
            return stored
        }
        // Seed 2 realistic Seeker watch rules once on first launch; deleting all rules stays empty across restarts
        val defaults = listOf(
            AlertRule(
                id = "seed-skr-breakout",
                mint = SolanaMints.SKR,
                symbol = "SKR",
                condition = "ABOVE",
                threshold = 0.005,
            ),
            AlertRule(
                id = "seed-nvdax-shield",
                mint = SolanaMints.NVDAX,
                symbol = "NVDAx",
                condition = "LIQUIDITY_BELOW",
                threshold = 500_000.0,
            ),
        )
        saveAlertRules(defaults)
        return defaults
    }

    fun saveAlertRules(rules: List<AlertRule>) {
        prefs.edit()
            .putString(KEY_ALERT_RULES, AlertRule.listToJson(rules))
            .putBoolean(KEY_RULES_SEEDED, true)
            .apply()
    }

    fun getReceipts(): List<SignedReceipt> =
        SignedReceipt.listFromJson(prefs.getString(KEY_RECEIPTS, null))

    fun appendReceipt(receipt: SignedReceipt): List<SignedReceipt> {
        val updated = (listOf(receipt) + getReceipts()).take(20)
        prefs.edit().putString(KEY_RECEIPTS, SignedReceipt.listToJson(updated)).apply()
        return updated
    }

    suspend fun fetchRadar(): RadarFeed = withContext(Dispatchers.IO) {
        val root = getJson("$baseUrl/api/radar")
        val solObj = root.optJSONObject("sol") ?: JSONObject()
        val skrObj = root.optJSONObject("skr") ?: JSONObject()
        RadarFeed(
            updatedAtUtc = root.optString("updatedAtUtc"),
            attribution = root.optString("attribution", "Market & onchain data powered by CoinGecko API"),
            sol = SolQuote(
                mint = solObj.optString("mint", SolanaMints.SOL),
                symbol = solObj.optString("symbol", "SOL"),
                priceUsd = solObj.optDouble("priceUsd", 0.0),
                change24hPct = solObj.optDouble("change24hPct", 0.0),
            ),
            skr = SkrQuote(
                mint = skrObj.optString("mint", SolanaMints.SKR),
                symbol = skrObj.optString("symbol", "SKR"),
                name = skrObj.optString("name", "Seeker"),
                priceUsd = skrObj.optDouble("priceUsd", 0.0),
                liquidityUsd = skrObj.optDouble("liquidityUsd", 0.0),
                volume24hUsd = skrObj.optDouble("volume24hUsd", 0.0),
                fdvUsd = skrObj.optDouble("fdvUsd", 0.0),
            ),
            trending = parsePools(root.optJSONArray("trending")),
            newLaunches = parsePools(root.optJSONArray("newLaunches")),
            rwaStocks = parseRwa(root.optJSONArray("rwaStocks")),
        )
    }

    suspend fun fetchXRay(rawMintOrQuery: String): XRayReport = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(rawMintOrQuery.trim(), "UTF-8")
        val root = getJson("$baseUrl/api/xray?mint=$encoded")
        if (!root.optBoolean("ok", false)) {
            throw IllegalStateException(root.optString("error", "Token lookup failed"))
        }
        val poolObj = root.optJSONObject("topPool")
        val topPool = poolObj?.let {
            XRayPool(
                address = it.optString("address"),
                dex = it.optString("dex"),
                pairName = it.optString("pairName"),
                liquidityUsd = it.optDouble("liquidityUsd", 0.0),
                volume24hUsd = it.optDouble("volume24hUsd", 0.0),
                ageHours = if (it.isNull("ageHours")) null else it.optDouble("ageHours"),
                buys24h = it.optInt("buys24h", 0),
                sells24h = it.optInt("sells24h", 0),
            )
        }
        val secObj = root.optJSONObject("security") ?: JSONObject()
        val security = XRaySecurity(
            mintAuthorityRevoked = if (secObj.isNull("mintAuthorityRevoked")) null else secObj.optBoolean("mintAuthorityRevoked"),
            freezeAuthorityRevoked = if (secObj.isNull("freezeAuthorityRevoked")) null else secObj.optBoolean("freezeAuthorityRevoked"),
            top10HolderPct = if (secObj.isNull("top10HolderPct")) null else secObj.optDouble("top10HolderPct"),
            gtScore = if (secObj.isNull("gtScore")) null else secObj.optDouble("gtScore"),
            holderCount = if (secObj.isNull("holderCount")) null else secObj.optInt("holderCount"),
            hasWebsite = secObj.optBoolean("hasWebsite", false),
            hasTwitter = secObj.optBoolean("hasTwitter", false),
            buyPressurePct = secObj.optInt("buyPressurePct", 50),
        )

        val reasonsArr = root.optJSONArray("reasons") ?: JSONArray()
        val reasons = (0 until reasonsArr.length()).map { reasonsArr.getString(it) }

        val sparkArr = root.optJSONArray("sparkline") ?: JSONArray()
        val sparkline = (0 until sparkArr.length()).mapNotNull {
            val v = sparkArr.optDouble(it, Double.NaN)
            if (v.isFinite()) v else null
        }

        val tradesArr = root.optJSONArray("recentTrades") ?: JSONArray()
        val trades = (0 until tradesArr.length()).map {
            val o = tradesArr.getJSONObject(it)
            RecentTrade(
                side = o.optString("side", "BUY"),
                usdValue = o.optDouble("usdValue", 0.0),
                timestamp = o.optString("timestamp"),
            )
        }

        XRayReport(
            mint = root.optString("mint"),
            symbol = root.optString("symbol"),
            name = root.optString("name"),
            sourceKind = root.optString("sourceKind", "RAW_MINT"),
            priceUsd = root.optDouble("priceUsd", 0.0),
            change24hPct = root.optDouble("change24hPct", 0.0),
            topPool = topPool,
            security = security,
            verdict = root.optString("verdict", "CAUTION"),
            score = root.optInt("score", 50),
            reasons = reasons,
            sparkline = sparkline,
            recentTrades = trades,
            nfcUri = root.optString("nfcUri"),
            attribution = root.optString("attribution", "Market & onchain data powered by CoinGecko API"),
            updatedAtUtc = root.optString("updatedAtUtc"),
        )
    }

    suspend fun fetchWalletOverview(address: String): WalletOverview = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(address.trim(), "UTF-8")
        val root = getJson("$baseUrl/api/wallet?address=$encoded")
        if (!root.optBoolean("ok", false)) {
            throw IllegalStateException(root.optString("error", "Wallet fetch failed"))
        }
        val seekerObj = root.optJSONObject("seekerStatus") ?: JSONObject()
        val seeker = SeekerStatus(
            hasSeekerGenesisToken = seekerObj.optBoolean("hasSeekerGenesisToken", false),
            sgtMintDetected = if (seekerObj.isNull("sgtMintDetected")) null else seekerObj.optString("sgtMintDetected"),
            skrBalance = seekerObj.optDouble("skrBalance", 0.0),
            skrPriceUsd = seekerObj.optDouble("skrPriceUsd", 0.0),
            skrUsdValue = seekerObj.optDouble("skrUsdValue", 0.0),
            tier = seekerObj.optString("tier", "STANDARD"),
            maxAlertRules = seekerObj.optInt("maxAlertRules", 5),
            pollIntervalMinutes = seekerObj.optInt("pollIntervalMinutes", 30),
        )
        val holdingsArr = root.optJSONArray("holdings") ?: JSONArray()
        val holdings = (0 until holdingsArr.length()).map { parseHolding(holdingsArr.getJSONObject(it)) }
        val topMover = root.optJSONObject("topMover")?.let { parseHolding(it) }

        WalletOverview(
            address = root.optString("address", address),
            totalUsd = root.optDouble("totalUsd", 0.0),
            solBalance = root.optDouble("solBalance", 0.0),
            solPriceUsd = root.optDouble("solPriceUsd", 0.0),
            seekerStatus = seeker,
            topMover = topMover,
            holdings = holdings,
            attribution = root.optString("attribution", "Market & onchain data powered by CoinGecko API"),
            updatedAtUtc = root.optString("updatedAtUtc"),
        )
    }

    suspend fun checkAlerts(rules: List<AlertRule>): List<AlertEvaluation> = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("rules", JSONArray(AlertRule.listToJson(rules)))
        val root = postJson("$baseUrl/api/alerts/check", payload)
        val arr = root.optJSONArray("evaluations") ?: JSONArray()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            AlertEvaluation(
                id = o.optString("id"),
                mint = o.optString("mint"),
                symbol = o.optString("symbol"),
                condition = o.optString("condition"),
                threshold = o.optDouble("threshold", 0.0),
                currentPriceUsd = o.optDouble("currentPriceUsd", 0.0),
                currentLiquidityUsd = o.optDouble("currentLiquidityUsd", 0.0),
                triggered = o.optBoolean("triggered", false),
                title = o.optString("title"),
                body = o.optString("body"),
            )
        }
    }

    suspend fun buildAttestationTx(payer: String, cluster: String, memo: String): String = withContext(Dispatchers.IO) {
        val network = if (cluster.contains("mainnet", ignoreCase = true)) "mainnet" else "devnet"
        val payload = JSONObject()
            .put("payer", payer)
            .put("cluster", network)
            .put("memo", memo)
        val root = postJson("$baseUrl/api/tx/attest", payload)
        if (!root.optBoolean("ok", false)) {
            throw IllegalStateException(root.optString("error", "Could not build attestation transaction"))
        }
        root.getString("transactionBase64")
    }

    suspend fun fetchWidgetSnapshot(address: String?): WidgetSnapshot = withContext(Dispatchers.IO) {
        val query = if (!address.isNullOrBlank()) "?address=${URLEncoder.encode(address, "UTF-8")}" else ""
        val root = getJson("$baseUrl/api/widget$query")
        WidgetSnapshot(
            updatedAtUtc = root.optString("updatedAtUtc"),
            attribution = root.optString("attribution", "Powered by CoinGecko API"),
            solUsd = root.optDouble("solUsd", 0.0),
            sol24hPct = root.optDouble("sol24hPct", 0.0),
            jupUsd = root.optDouble("jupUsd", 0.0),
            skrUsd = root.optDouble("skrUsd", 0.0),
            nvdaxUsd = root.optDouble("nvdaxUsd", 0.0),
            walletTotalUsd = if (root.isNull("walletTotalUsd")) null else root.optDouble("walletTotalUsd"),
            walletTier = if (root.isNull("walletTier")) null else root.optString("walletTier"),
        )
    }

    private fun parsePools(arr: JSONArray?): List<PoolItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PoolItem(
                symbol = o.optString("symbol"),
                pairName = o.optString("pairName"),
                mint = o.optString("mint"),
                poolAddress = o.optString("poolAddress"),
                dex = o.optString("dex"),
                priceUsd = o.optDouble("priceUsd", 0.0),
                change24hPct = o.optDouble("change24hPct", 0.0),
                liquidityUsd = o.optDouble("liquidityUsd", 0.0),
                volume24hUsd = o.optDouble("volume24hUsd", 0.0),
                ageHours = if (o.isNull("ageHours")) null else o.optDouble("ageHours"),
                buys24h = o.optInt("buys24h", 0),
                sells24h = o.optInt("sells24h", 0),
                verdict = o.optString("verdict", "CAUTION"),
                score = o.optInt("score", 50),
            )
        }
    }

    private fun parseRwa(arr: JSONArray?): List<RwaItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RwaItem(
                symbol = o.optString("symbol"),
                name = o.optString("name"),
                mint = o.optString("mint"),
                priceUsd = o.optDouble("priceUsd", 0.0),
                liquidityUsd = o.optDouble("liquidityUsd", 0.0),
                volume24hUsd = o.optDouble("volume24hUsd", 0.0),
            )
        }
    }

    private fun parseHolding(o: JSONObject): WalletHolding = WalletHolding(
        mint = o.optString("mint"),
        symbol = o.optString("symbol"),
        name = o.optString("name"),
        balance = o.optDouble("balance", 0.0),
        priceUsd = o.optDouble("priceUsd", 0.0),
        valueUsd = o.optDouble("valueUsd", 0.0),
        change24hPct = o.optDouble("change24hPct", 0.0),
    )

    private fun getJson(urlStr: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("HTTP $code: $text")
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(urlStr: String, body: JSONObject): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("HTTP $code: $text")
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val PREFS_NAME = "geckoradar_prefs"
        private const val KEY_WALLET_ADDRESS = "wallet_address"
        private const val KEY_CLUSTER = "selected_cluster"
        private const val KEY_ALERT_RULES = "alert_rules"
        private const val KEY_RULES_SEEDED = "alert_rules_seeded"
        private const val KEY_RECEIPTS = "signed_receipts"
    }
}

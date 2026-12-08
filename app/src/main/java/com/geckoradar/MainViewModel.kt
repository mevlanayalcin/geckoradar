package com.geckoradar

import android.app.Application
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.geckoradar.data.AlertEvaluation
import com.geckoradar.data.AlertRule
import com.geckoradar.data.RadarFeed
import com.geckoradar.data.RadarRepository
import com.geckoradar.data.ScanParser
import com.geckoradar.data.SignedReceipt
import com.geckoradar.data.SolanaMints
import com.geckoradar.data.WalletOverview
import com.geckoradar.data.XRayReport
import com.geckoradar.sentinel.SentinelNotifications
import com.geckoradar.widget.GeckoRadarWidgetProvider
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

enum class RadarTab(val label: String) {
    RADAR("Radar"),
    XRAY("X-Ray"),
    SENTINEL("Sentinel"),
    WALLET("Seeker"),
}

data class GeckoRadarUiState(
    val selectedTab: RadarTab = RadarTab.RADAR,
    val cluster: String = "solana:devnet",
    val address: String? = null,
    val walletBusy: Boolean = false,
    val statusBanner: String? = null,
    val radarLoading: Boolean = true,
    val radarError: String? = null,
    val radarFeed: RadarFeed = RadarFeed(),
    val xrayQuery: String = SolanaMints.SKR,
    val xrayLoading: Boolean = false,
    val xrayError: String? = null,
    val xrayReport: XRayReport? = null,
    val cameraScannerActive: Boolean = false,
    val lastInboundSource: String? = null,
    val walletLoading: Boolean = false,
    val walletOverview: WalletOverview? = null,
    val alertRules: List<AlertRule> = emptyList(),
    val alertEvaluations: List<AlertEvaluation> = emptyList(),
    val alertsChecking: Boolean = false,
    val receipts: List<SignedReceipt> = emptyList(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = RadarRepository(application)
    val dialogs = SeekerConnectDialogState()

    private val initialCluster = repo.getSelectedCluster()

    private var seekerConnect = createSeekerConnect(application, initialCluster)

    private val _uiState = MutableStateFlow(
        GeckoRadarUiState(
            cluster = initialCluster,
            alertRules = repo.getAlertRules(),
            receipts = repo.getReceipts(),
        )
    )
    val uiState: StateFlow<GeckoRadarUiState> = _uiState.asStateFlow()

    init {
        attachAuthorizationObserver()
        viewModelScope.launch { seekerConnect.restore() }
        SentinelNotifications.scheduleBackgroundSentinel(application, 15L)
        refreshRadar()
        inspectToken(SolanaMints.SKR, source = "Launch Preset")
    }

    private fun createSeekerConnect(app: Application, cluster: String): SeekerConnect<ComponentActivity> =
        SeekerConnect(
            SeekerConnectConfig(
                identity = DappIdentity(
                    name = "GeckoRadar",
                    uri = BuildConfig.RADAR_API_BASE,
                    icon = "favicon.ico",
                ),
                chain = cluster,
            ),
            MwaSeekerLink(app),
            SharedPreferencesAuthorizationCache(app),
            dialogs,
        )

    private fun attachAuthorizationObserver() {
        seekerConnect.authorization
            .onEach { authorization ->
                val addr = authorization?.accounts?.firstOrNull()?.address
                _uiState.update { it.copy(address = addr) }
                repo.saveAddress(addr)
                GeckoRadarWidgetProvider.triggerUpdate(getApplication())
                if (!addr.isNullOrBlank()) {
                    refreshWalletOverview(addr)
                } else {
                    _uiState.update { it.copy(walletOverview = null) }
                }
            }
            .launchIn(viewModelScope)
    }

    fun selectTab(tab: RadarTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setCameraScannerActive(active: Boolean) {
        _uiState.update { it.copy(cameraScannerActive = active) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun toggleCluster(targetCluster: String) {
        if (targetCluster == _uiState.value.cluster) return
        repo.saveSelectedCluster(targetCluster)
        seekerConnect = createSeekerConnect(getApplication(), targetCluster)
        _uiState.update {
            it.copy(
                cluster = targetCluster,
                statusBanner = "Switched cluster to $targetCluster — reconnect wallet if needed.",
            )
        }
        attachAuthorizationObserver()
        viewModelScope.launch { seekerConnect.restore() }
    }

    fun refreshRadar() {
        viewModelScope.launch {
            _uiState.update { it.copy(radarLoading = true, radarError = null) }
            try {
                val feed = repo.fetchRadar()
                _uiState.update { it.copy(radarLoading = false, radarFeed = feed) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(radarLoading = false, radarError = e.message ?: "Failed to load CoinGecko radar")
                }
            }
        }
    }

    fun updateXRayQuery(q: String) {
        _uiState.update { it.copy(xrayQuery = q) }
    }

    fun handleInboundScan(rawPayload: String, source: String) {
        val extracted = ScanParser.extractTokenQuery(rawPayload)
        if (extracted.isBlank()) return
        _uiState.update {
            it.copy(
                selectedTab = RadarTab.XRAY,
                cameraScannerActive = false,
                xrayQuery = extracted,
                lastInboundSource = source,
                statusBanner = "$source decoded -> running live CoinGecko X-Ray...",
            )
        }
        inspectToken(extracted, source = source)
    }

    fun inspectToken(mintOrQuery: String, source: String? = null) {
        val clean = mintOrQuery.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    xrayQuery = clean,
                    xrayLoading = true,
                    xrayError = null,
                    lastInboundSource = source ?: it.lastInboundSource,
                )
            }
            try {
                val report = repo.fetchXRay(clean)
                _uiState.update {
                    it.copy(
                        xrayLoading = false,
                        xrayReport = report,
                        statusBanner = if (source != null) "${report.symbol} X-Ray ready (${report.verdict} ${report.score}/100)" else it.statusBanner,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(xrayLoading = false, xrayError = e.message ?: "Token X-Ray failed")
                }
            }
        }
    }

    fun openTokenInXRay(mint: String, source: String = "Radar Tap") {
        _uiState.update { it.copy(selectedTab = RadarTab.XRAY) }
        inspectToken(mint, source = source)
    }

    fun refreshWalletOverview(address: String? = _uiState.value.address) {
        if (address.isNullOrBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(walletLoading = true) }
            try {
                val overview = repo.fetchWalletOverview(address)
                _uiState.update { it.copy(walletLoading = false, walletOverview = overview) }
                if (overview.seekerStatus.tier == "SEEKER_PRO") {
                    SentinelNotifications.scheduleBackgroundSentinel(getApplication(), 15L)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(walletLoading = false, statusBanner = "Wallet sync note: ${e.message}")
                }
            }
        }
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        performWalletAction {
            seekerConnect.connect(host)
            "Seeker Connect authorized (${_uiState.value.cluster})"
        }
    }

    fun disconnect() = viewModelScope.launch {
        performWalletAction {
            seekerConnect.disconnect()
            "Wallet disconnected"
        }
    }

    fun signProofMessage(host: ComponentActivity, label: String) = host.lifecycleScope.launch {
        performWalletAction {
            val address = checkNotNull(_uiState.value.address) { "Connect wallet first" }
            val ts = Instant.now().toString()
            val payload = "GeckoRadar|$label|wallet=$address|cluster=${_uiState.value.cluster}|ts=$ts"
            val sigBytes = seekerConnect.signMessages(
                host,
                listOf(address),
                listOf(payload.encodeToByteArray()),
            ).single()
            val sigBase58 = Base58.encodeToString(sigBytes)
            val updated = repo.appendReceipt(
                SignedReceipt(
                    id = UUID.randomUUID().toString(),
                    kind = "MESSAGE_PROOF",
                    cluster = _uiState.value.cluster,
                    summary = label,
                    signature = sigBase58,
                    timestampUtc = ts,
                )
            )
            _uiState.update { it.copy(receipts = updated) }
            "Signed via Seeker Connect: ${sigBase58.take(12)}…"
        }
    }

    fun signOnChainAttestation(host: ComponentActivity, report: XRayReport) = host.lifecycleScope.launch {
        performWalletAction {
            val address = checkNotNull(_uiState.value.address) { "Connect wallet first" }
            val ts = Instant.now().toString()
            val memo = "GeckoRadar|${report.symbol}|${report.verdict}:${report.score}|mint=${report.mint.take(12)}|ts=$ts"
            val txBase64 = repo.buildAttestationTx(
                payer = address,
                cluster = _uiState.value.cluster,
                memo = memo,
            )
            val unsignedBytes = Base64.decode(txBase64, Base64.DEFAULT)

            val (sigBase58, modeLabel) = try {
                val txSig = seekerConnect.signAndSendTransactions(host, listOf(unsignedBytes)).single()
                Base58.encodeToString(txSig) to "ONCHAIN_ATTESTATION"
            } catch (_: Exception) {
                // Fallback to offline MWA signTransactions if wallet account has 0 SOL on Devnet/Mainnet
                val signedTx = seekerConnect.signTransactions(host, listOf(unsignedBytes)).single()
                Base58.encodeToString(signedTx.copyOfRange(1, minOf(65, signedTx.size))) to "SIGNED_TX_PROOF"
            }

            val updated = repo.appendReceipt(
                SignedReceipt(
                    id = UUID.randomUUID().toString(),
                    kind = modeLabel,
                    cluster = _uiState.value.cluster,
                    summary = "${report.symbol} ${report.verdict} (${report.score}/100)",
                    signature = sigBase58,
                    timestampUtc = ts,
                )
            )
            _uiState.update { it.copy(receipts = updated) }
            "$modeLabel recorded: ${sigBase58.take(12)}…"
        }
    }

    fun addAlertRule(mint: String, symbol: String, condition: String, threshold: Double) {
        val maxAllowed = _uiState.value.walletOverview?.seekerStatus?.maxAlertRules ?: 5
        val current = _uiState.value.alertRules
        if (current.size >= maxAllowed) {
            _uiState.update {
                it.copy(statusBanner = "Rule limit reached ($maxAllowed). Hold SGT or \$SKR for Seeker Pro (25 rules).")
            }
            return
        }
        val next = listOf(
            AlertRule(
                id = "rule-${System.currentTimeMillis()}",
                mint = mint,
                symbol = symbol.uppercase(),
                condition = condition,
                threshold = threshold,
            )
        ) + current
        repo.saveAlertRules(next)
        _uiState.update {
            it.copy(
                alertRules = next,
                statusBanner = "Push Sentinel rule armed for ${symbol.uppercase()} ($condition $threshold).",
            )
        }
    }

    fun removeAlertRule(id: String) {
        val next = _uiState.value.alertRules.filterNot { it.id == id }
        repo.saveAlertRules(next)
        _uiState.update { it.copy(alertRules = next) }
    }

    fun runAlertCheckNow(postNotifications: Boolean = true) {
        val rules = _uiState.value.alertRules
        if (rules.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Add at least one watch rule first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(alertsChecking = true) }
            try {
                val evals = repo.checkAlerts(rules)
                val fired = evals.filter { it.triggered }
                if (postNotifications) {
                    fired.forEachIndexed { idx, ev ->
                        SentinelNotifications.postAlertNotification(getApplication(), ev, 4200 + idx)
                    }
                }
                _uiState.update {
                    it.copy(
                        alertsChecking = false,
                        alertEvaluations = evals,
                        statusBanner = if (fired.isNotEmpty()) {
                            "Sentinel fired ${fired.size} live CoinGecko alert notification(s)!"
                        } else {
                            "Checked ${evals.size} live CoinGecko watch rules — 0 thresholds crossed."
                        },
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(alertsChecking = false, statusBanner = "Sentinel check failed: ${e.message}")
                }
            }
        }
    }

    private suspend fun performWalletAction(action: suspend () -> String?) {
        _uiState.update { it.copy(walletBusy = true) }
        try {
            val banner = action()
            _uiState.update { it.copy(statusBanner = banner) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(statusBanner = "Seeker Connect: ${e.code}") }
        } catch (e: Exception) {
            _uiState.update { it.copy(statusBanner = "Wallet action failed: ${e.message}") }
        } finally {
            _uiState.update { it.copy(walletBusy = false) }
        }
    }
}

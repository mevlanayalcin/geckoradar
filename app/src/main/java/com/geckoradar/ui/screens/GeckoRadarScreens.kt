package com.geckoradar.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geckoradar.GeckoRadarUiState
import com.geckoradar.data.AlertEvaluation
import com.geckoradar.data.AlertRule
import com.geckoradar.data.Formatters
import com.geckoradar.data.PoolItem
import com.geckoradar.data.RwaItem
import com.geckoradar.data.SolanaMints
import com.geckoradar.data.XRayReport
import com.geckoradar.ui.components.CameraQrScanner
import com.geckoradar.ui.components.SparklineCanvas
import com.geckoradar.ui.theme.CautionAmber
import com.geckoradar.ui.theme.DangerCoral
import com.geckoradar.ui.theme.ObsidianBg
import com.geckoradar.ui.theme.ObsidianBorder
import com.geckoradar.ui.theme.ObsidianCard
import com.geckoradar.ui.theme.ObsidianSurface
import com.geckoradar.ui.theme.SeekerViolet
import com.geckoradar.ui.theme.SignalCyan
import com.geckoradar.ui.theme.SolanaEmerald
import com.geckoradar.ui.theme.TextMuted
import com.geckoradar.ui.theme.TextPrimary
import com.geckoradar.ui.theme.TextSecondary
import com.solanamobile.seekerconnect.compose.SeekerConnectButton

@Composable
fun RadarFeedScreen(
    state: GeckoRadarUiState,
    onRefresh: () -> Unit,
    onConnect: () -> Unit,
    onSelectToken: (String) -> Unit,
    onOpenScanner: () -> Unit,
) {
    var segment by remember { mutableStateOf("TRENDING") }
    val feed = state.radarFeed

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "GECKORADAR",
                        color = SolanaEmerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                    )
                    Text(
                        text = "Solana Seeker Pocket Radar",
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenScanner) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan QR", tint = SolanaEmerald)
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = TextSecondary)
                    }
                }
            }
        }

        // Top SOL + $SKR Hero Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HeroQuoteCard(
                    label = "SOLANA (SOL)",
                    price = Formatters.price(feed.sol.priceUsd),
                    sub = Formatters.pct(feed.sol.change24hPct),
                    accent = if (feed.sol.change24hPct >= 0) SolanaEmerald else DangerCoral,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectToken(SolanaMints.SOL) },
                )
                HeroQuoteCard(
                    label = "SEEKER (\$SKR)",
                    price = Formatters.price(feed.skr.priceUsd),
                    sub = "LP ${Formatters.compactUsd(feed.skr.liquidityUsd)}",
                    accent = SeekerViolet,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectToken(SolanaMints.SKR) },
                )
            }
        }

        // Compact Wallet Banner
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.address != null) {
                                "Seeker Connected · ${Formatters.shortAddr(state.address)}"
                            } else {
                                "Connect Seeker / MWA Wallet"
                            },
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        val sub = when {
                            state.walletOverview != null ->
                                "Balance ${Formatters.compactUsd(state.walletOverview.totalUsd)} · Tier ${state.walletOverview.seekerStatus.tier}"
                            state.address != null -> "Syncing SGT, \$SKR & CoinGecko holdings..."
                            else -> "Unlock SGT/\$SKR Pro alerts & on-chain X-Ray signing"
                        }
                        Text(text = sub, color = TextSecondary, fontSize = 12.sp)
                    }
                    if (state.address == null) {
                        Button(
                            onClick = onConnect,
                            enabled = !state.walletBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = ObsidianBg),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text("Connect", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    } else {
                        StatusPill(
                            text = state.walletOverview?.seekerStatus?.tier ?: "ACTIVE",
                            color = SolanaEmerald,
                        )
                    }
                }
            }
        }

        // Segment Tabs: Trending / New Launches / xStocks RWA
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "TRENDING" to "Trending (${feed.trending.size})",
                    "NEW" to "New Launches (${feed.newLaunches.size})",
                    "RWA" to "xStocks RWA (${feed.rwaStocks.size})",
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = segment == key,
                        onClick = { segment = key },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SolanaEmerald.copy(alpha = 0.16f),
                            selectedLabelColor = SolanaEmerald,
                            containerColor = ObsidianCard,
                            labelColor = TextSecondary,
                        ),
                    )
                }
            }
        }

        if (state.radarLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SolanaEmerald)
                }
            }
        } else if (state.radarError != null) {
            item {
                ErrorCard(message = state.radarError, onRetry = onRefresh)
            }
        } else {
            when (segment) {
                "RWA" -> {
                    items(feed.rwaStocks, key = { it.mint }) { rwa ->
                        RwaRowCard(item = rwa, onClick = { onSelectToken(rwa.mint) })
                    }
                }
                "NEW" -> {
                    items(feed.newLaunches, key = { it.mint }) { pool ->
                        PoolRowCard(item = pool, onClick = { onSelectToken(pool.mint) })
                    }
                }
                else -> {
                    items(feed.trending, key = { it.mint }) { pool ->
                        PoolRowCard(item = pool, onClick = { onSelectToken(pool.mint) })
                    }
                }
            }
        }

        item {
            AttributionFooter(text = feed.attribution, updatedUtc = feed.updatedAtUtc)
        }
    }
}

@Composable
fun XRayScreen(
    state: GeckoRadarUiState,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onToggleCamera: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onInspect: (String) -> Unit,
    onQrScanned: (String) -> Unit,
    onArmAlert: (XRayReport) -> Unit,
    onSignAttestation: (XRayReport) -> Unit,
    onSignOffchainProof: (XRayReport) -> Unit,
    onConnect: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "CAMERA · NFC · SHARE X-RAY",
                        color = SignalCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                    )
                    Text(
                        text = "Scan Before You Buy",
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (state.cameraScannerActive) {
                            onToggleCamera(false)
                        } else if (hasCameraPermission) {
                            onToggleCamera(true)
                        } else {
                            onRequestCameraPermission()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.cameraScannerActive) DangerCoral else SolanaEmerald,
                        contentColor = ObsidianBg,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.cameraScannerActive) "Close Cam" else "Live QR", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        if (state.cameraScannerActive) {
            item {
                CameraQrScanner(
                    onQrDetected = { raw ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onQrScanned(raw)
                    },
                )
            }
        }

        // Mint / URL / Ticker search bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.xrayQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Paste mint, ticker, or Solana Pay QR...", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SolanaEmerald,
                        unfocusedBorderColor = ObsidianBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = ObsidianCard,
                        unfocusedContainerColor = ObsidianCard,
                    ),
                    shape = RoundedCornerShape(12.dp),
                )
                Button(
                    onClick = { onInspect(state.xrayQuery) },
                    colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = ObsidianBg),
                    modifier = Modifier.height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Inspect")
                }
            }
        }

        // Quick-test preset chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val liveLaunch = state.radarFeed.newLaunches.firstOrNull()
                val presets = buildList {
                    add("SKR" to SolanaMints.SKR)
                    add("NVDAx" to SolanaMints.NVDAX)
                    add("JUP" to SolanaMints.JUP)
                    add("BONK" to SolanaMints.BONK)
                    if (liveLaunch != null) add("New: ${liveLaunch.symbol}" to liveLaunch.mint)
                }
                presets.forEach { (label, mint) ->
                    FilterChip(
                        selected = state.xrayReport?.mint == mint,
                        onClick = { onInspect(mint) },
                        label = { Text(label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SeekerViolet.copy(alpha = 0.25f),
                            selectedLabelColor = TextPrimary,
                            containerColor = ObsidianCard,
                            labelColor = TextSecondary,
                        ),
                    )
                }
            }
        }

        if (state.xrayLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SolanaEmerald)
                }
            }
        } else if (state.xrayError != null) {
            item {
                ErrorCard(message = state.xrayError, onRetry = { onInspect(state.xrayQuery) })
            }
        } else if (state.xrayReport != null) {
            val report = state.xrayReport
            item {
                XRayVerdictCard(
                    report = report,
                    walletConnected = state.address != null,
                    walletBusy = state.walletBusy,
                    cluster = state.cluster,
                    onArmAlert = { onArmAlert(report) },
                    onSignAttestation = {
                        if (state.address != null) onSignAttestation(report) else onConnect()
                    },
                    onSignOffchainProof = {
                        if (state.address != null) onSignOffchainProof(report) else onConnect()
                    },
                )
            }
        }

        // NFC & Android Share Sheet Hardware Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Nfc, contentDescription = null, tint = SeekerViolet, modifier = Modifier.size(28.dp))
                    Column {
                        Text("NFC Tap & Share-Sheet Ready", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            text = "Tap any NFC NDEF tag (geckoradar://token/<mint>) or share a mint link from Telegram/X directly to GeckoRadar for instant X-Ray.",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }

        item {
            AttributionFooter(
                text = state.xrayReport?.attribution ?: "Market & onchain data powered by CoinGecko API",
                updatedUtc = state.xrayReport?.updatedAtUtc ?: "",
            )
        }
    }
}

@Composable
private fun XRayVerdictCard(
    report: XRayReport,
    walletConnected: Boolean,
    walletBusy: Boolean,
    cluster: String,
    onArmAlert: () -> Unit,
    onSignAttestation: () -> Unit,
    onSignOffchainProof: () -> Unit,
) {
    val verdictColor = verdictColor(report.verdict)

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${report.symbol} · ${report.name}",
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = Formatters.shortAddr(report.mint),
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                StatusPill(text = "${report.verdict} · ${report.score}/100", color = verdictColor)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = Formatters.price(report.priceUsd),
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = "24h ${Formatters.pct(report.change24hPct)}",
                    color = if (report.change24hPct >= 0) SolanaEmerald else DangerCoral,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (report.sparkline.size >= 2) {
                SparklineCanvas(values = report.sparkline, height = 76.dp)
            }

            // Key On-Chain Metrics Grid
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniMetric(
                    label = "Top Pool LP",
                    value = Formatters.compactUsd(report.topPool?.liquidityUsd ?: 0.0),
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "24h Vol",
                    value = Formatters.compactUsd(report.topPool?.volume24hUsd ?: 0.0),
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "Pool Age",
                    value = Formatters.age(report.topPool?.ageHours),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniMetric(
                    label = "Mint Auth",
                    value = Formatters.authorityStatusLabel(report.security.mintAuthorityRevoked),
                    valueColor = when (report.security.mintAuthorityRevoked) {
                        true -> SolanaEmerald
                        false -> DangerCoral
                        null -> TextSecondary
                    },
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "Freeze Auth",
                    value = Formatters.authorityStatusLabel(report.security.freezeAuthorityRevoked),
                    valueColor = when (report.security.freezeAuthorityRevoked) {
                        true -> SolanaEmerald
                        false -> DangerCoral
                        null -> TextSecondary
                    },
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "Top 10 Hold",
                    value = report.security.top10HolderPct?.let { "${"%.1f".format(it)}%" } ?: "n/a",
                    modifier = Modifier.weight(1f),
                )
            }

            // Buy vs Sell Order Flow Bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("24h Buy Pressure", color = TextSecondary, fontSize = 11.sp)
                    Text(
                        "${report.security.buyPressurePct}% Buys (${report.topPool?.buys24h ?: 0}B / ${report.topPool?.sells24h ?: 0}S)",
                        color = SolanaEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                LinearProgressIndicator(
                    progress = { (report.security.buyPressurePct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = SolanaEmerald,
                    trackColor = DangerCoral.copy(alpha = 0.45f),
                )
            }

            // Plain-English Security Checklist
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                report.reasons.forEach { reason ->
                    Text("• $reason", color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }

            // Phone Actions: Arm Alert + On-Chain Memo + Explicit Separate Gas-Free Proof
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onArmAlert,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, SeekerViolet),
                ) {
                    Icon(Icons.Rounded.AddAlert, contentDescription = null, tint = SeekerViolet, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Push Alert", color = TextPrimary, fontSize = 12.sp)
                }
                Button(
                    onClick = onSignAttestation,
                    enabled = !walletBusy,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = ObsidianBg),
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (walletConnected) "Sign Memo" else "Connect & Sign",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
            if (walletConnected) {
                OutlinedButton(
                    onClick = onSignOffchainProof,
                    enabled = !walletBusy,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, ObsidianBorder),
                ) {
                    Text(
                        text = "Sign Off-Chain Proof (Gas-Free · ${cluster.substringAfter(":")})",
                        color = TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun SentinelScreen(
    state: GeckoRadarUiState,
    onAddRule: (mint: String, symbol: String, condition: String, threshold: Double) -> Unit,
    onRemoveRule: (String) -> Unit,
    onRunCheckNow: () -> Unit,
    onInspectMint: (String) -> Unit,
) {
    var selectedMint by remember { mutableStateOf(SolanaMints.SKR) }
    var selectedSymbol by remember { mutableStateOf("SKR") }
    var condition by remember { mutableStateOf("ABOVE") }
    var thresholdText by remember { mutableStateOf("0.005") }

    val evalById = state.alertEvaluations.associateBy { it.id }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "WORKMANAGER PUSH SENTINEL",
                        color = SeekerViolet,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                    )
                    Text(
                        text = "Background Token Alerts",
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Button(
                    onClick = onRunCheckNow,
                    enabled = !state.alertsChecking,
                    colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = ObsidianBg),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.alertsChecking) "Checking..." else "Test Push Now", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // Create New Alert Rule Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Arm New Watch Rule (51M+ CoinGecko Tokens)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "SKR" to SolanaMints.SKR,
                            "SOL" to SolanaMints.SOL,
                            "NVDAx" to SolanaMints.NVDAX,
                            "JUP" to SolanaMints.JUP,
                            "BONK" to SolanaMints.BONK,
                        ).forEach { (sym, mint) ->
                            FilterChip(
                                selected = selectedMint == mint,
                                onClick = {
                                    selectedMint = mint
                                    selectedSymbol = sym
                                },
                                label = { Text(sym, fontSize = 12.sp) },
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "ABOVE" to "Price >=",
                            "BELOW" to "Price <=",
                            "LIQUIDITY_BELOW" to "LP Rug <=",
                        ).forEach { (cond, label) ->
                            FilterChip(
                                selected = condition == cond,
                                onClick = { condition = cond },
                                label = { Text(label, fontSize = 11.sp) },
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = thresholdText,
                            onValueChange = { thresholdText = it },
                            label = { Text(if (condition == "LIQUIDITY_BELOW") "Min LP (USD)" else "Target USD", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                        )
                        Button(
                            onClick = {
                                val parsed = thresholdText.toDoubleOrNull()
                                if (parsed != null && parsed > 0.0) {
                                    onAddRule(selectedMint, selectedSymbol, condition, parsed)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SeekerViolet, contentColor = TextPrimary),
                            modifier = Modifier.height(52.dp),
                        ) {
                            Text("Arm Rule", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        items(state.alertRules, key = { it.id }) { rule ->
            val ev = evalById[rule.id]
            AlertRuleCard(
                rule = rule,
                eval = ev,
                onRemove = { onRemoveRule(rule.id) },
                onInspect = { onInspectMint(rule.mint) },
            )
        }

        item {
            val tier = state.walletOverview?.seekerStatus?.tier ?: "STANDARD"
            val maxRules = state.walletOverview?.seekerStatus?.maxAlertRules ?: 5
            val cadenceLabel = when {
                state.alertRules.isEmpty() -> "Paused (0 rules armed)"
                tier == "SEEKER_PRO" -> "15m Seeker Pro polling"
                else -> "30m Standard polling"
            }
            Text(
                text = "Active tier: $tier (${state.alertRules.size}/$maxRules rules · $cadenceLabel via WorkManager · 60m cooldown). Powered by CoinGecko API.",
                color = TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
fun WalletSeekerScreen(
    state: GeckoRadarUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSignProof: () -> Unit,
    onToggleCluster: (String) -> Unit,
    onRefreshWallet: () -> Unit,
    onPinWidget: () -> Unit,
    onInspectMint: (String) -> Unit,
) {
    val overview = state.walletOverview

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "SEEKER CONNECT · SGT · WIDGET",
                color = SolanaEmerald,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
            )
            Text(
                text = "Wallet & Seeker Hardware",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // Cluster selector (Mainnet default for real Seeker phones, Devnet toggle for Fake Wallet testing)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Signing Network (Market X-Ray, SGT & \$SKR always read Solana Mainnet)",
                    color = TextSecondary,
                    fontSize = 11.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("solana:mainnet" to "Solana Mainnet", "solana:devnet" to "Solana Devnet").forEach { (id, label) ->
                        FilterChip(
                            selected = state.cluster == id,
                            onClick = { onToggleCluster(id) },
                            label = { Text(label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SolanaEmerald.copy(alpha = 0.16f),
                                selectedLabelColor = SolanaEmerald,
                                containerColor = ObsidianCard,
                                labelColor = TextSecondary,
                            ),
                        )
                    }
                }
            }
        }

        // Official Seeker Connect Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.address == null) {
                        Text(
                            text = "Connect via Seeker Connect / MWA",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            text = "Works natively with Seeker Seed Vault, Phantom, Solflare, and Solana Mobile Fake Wallet.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                        )
                        SeekerConnectButton(
                            onClick = onConnect,
                            enabled = !state.walletBusy,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Connected Wallet", color = TextSecondary, fontSize = 11.sp)
                                Text(
                                    text = Formatters.shortAddr(state.address),
                                    color = SolanaEmerald,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            IconButton(onClick = onRefreshWallet) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Sync Wallet", tint = TextSecondary)
                            }
                        }

                        if (overview != null) {
                            Text(
                                text = Formatters.compactUsd(overview.totalUsd),
                                color = TextPrimary,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "SOL: ${Formatters.balance(overview.solBalance)} (${Formatters.price(overview.solPriceUsd)}/SOL)",
                                color = TextSecondary,
                                fontSize = 12.sp,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onSignProof,
                                enabled = !state.walletBusy,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = SolanaEmerald, contentColor = ObsidianBg),
                            ) {
                                Text("Sign MWA Proof", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onDisconnect,
                                enabled = !state.walletBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Disconnect", color = TextPrimary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Seeker Genesis Token (SGT) & $SKR Holder Perks Card
        item {
            val seeker = overview?.seekerStatus
            val isPro = seeker?.tier == "SEEKER_PRO"
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                border = BorderStroke(1.dp, if (isPro) SeekerViolet else ObsidianBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Verified, contentDescription = null, tint = if (isPro) SolanaEmerald else SeekerViolet)
                        Text(
                            text = if (isPro) "Seeker Holder Pro UNLOCKED" else "Seeker Genesis Token (SGT) & \$SKR Perks",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                    Text(
                        text = "On-chain Token-2022 SGT Check: ${if (seeker?.hasSeekerGenesisToken == true) "VERIFIED ✓" else "Not detected"} · \$SKR Balance: ${Formatters.balance(seeker?.skrBalance ?: 0.0)} (${Formatters.compactUsd(seeker?.skrUsdValue ?: 0.0)})",
                        color = TextSecondary,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "Holding SGT or \$SKR upgrades Push Sentinel from 5 -> 25 active rules with 15-min background cadence.",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        // 1-Tap Android Home-Screen Widget Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, tint = SignalCyan)
                        Column {
                            Text("Home-Screen Portfolio Widget", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("Live SOL, \$SKR, NVDAx & wallet balance on Seeker home", color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(onClick = onPinWidget) {
                        Text("Pin Widget", color = SolanaEmerald, fontSize = 12.sp)
                    }
                }
            }
        }

        // Holdings from CoinGecko Wallet API
        if (overview != null && overview.holdings.isNotEmpty()) {
            item {
                Text("Wallet Holdings (CoinGecko API)", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            items(overview.holdings, key = { it.mint + it.symbol }) { h ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (h.mint.isNotBlank()) onInspectMint(h.mint) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(h.symbol, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("${Formatters.balance(h.balance)} · ${Formatters.price(h.priceUsd)}", color = TextSecondary, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.compactUsd(h.valueUsd), color = TextPrimary, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text(
                                Formatters.pct(h.change24hPct),
                                color = if (h.change24hPct >= 0) SolanaEmerald else DangerCoral,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }

        // Signed MWA Receipts Ledger
        if (state.receipts.isNotEmpty()) {
            item {
                Text("Verified Seeker Connect Receipts (${state.receipts.size})", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            items(state.receipts, key = { it.id }) { receipt ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    border = BorderStroke(1.dp, SolanaEmerald.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(receipt.summary, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            StatusPill(text = receipt.kind, color = SolanaEmerald)
                        }
                        Text(
                            text = "Sig: ${Formatters.shortAddr(receipt.signature)} · ${receipt.cluster}",
                            color = TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }

        item {
            AttributionFooter(text = "Wallet & market data powered by CoinGecko API", updatedUtc = overview?.updatedAtUtc ?: "")
        }
    }
}

@Composable
private fun HeroQuoteCard(
    label: String,
    price: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(1.dp, ObsidianBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Text(price, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text(sub, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PoolRowCard(item: PoolItem, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(1.dp, ObsidianBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.symbol, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StatusPill(text = item.verdict, color = verdictColor(item.verdict))
                }
                Text(
                    text = "${item.dex} · LP ${Formatters.compactUsd(item.liquidityUsd)} · Vol ${Formatters.compactUsd(item.volume24hUsd)} · ${Formatters.age(item.ageHours)}",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Formatters.price(item.priceUsd), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                Text(
                    Formatters.pct(item.change24hPct),
                    color = if (item.change24hPct >= 0) SolanaEmerald else DangerCoral,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun RwaRowCard(item: RwaItem, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.symbol, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    StatusPill(text = "xStock RWA", color = SignalCyan)
                }
                Text(
                    text = "${item.name} · LP ${Formatters.compactUsd(item.liquidityUsd)}",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(Formatters.price(item.priceUsd), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun AlertRuleCard(
    rule: AlertRule,
    eval: AlertEvaluation?,
    onRemove: () -> Unit,
    onInspect: () -> Unit,
) {
    val fired = eval?.triggered == true
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(1.dp, if (fired) SolanaEmerald else ObsidianBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(rule.symbol, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    StatusPill(
                        text = if (fired) "TRIGGERED" else rule.condition,
                        color = if (fired) SolanaEmerald else SeekerViolet,
                    )
                }
                Text(
                    text = "Threshold: $${rule.threshold}" + (eval?.let { " · Live: ${Formatters.price(it.currentPriceUsd)}" } ?: ""),
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Rule", tint = TextMuted)
            }
        }
    }
}

@Composable
private fun MiniMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary,
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = TextMuted, fontSize = 10.sp)
            Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DangerCoral.copy(alpha = 0.12f)),
        border = BorderStroke(1.dp, DangerCoral.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onRetry) {
                Text("Retry", color = TextPrimary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun AttributionFooter(text: String, updatedUtc: String) {
    val hhmm = updatedUtc.substringAfter("T", "").take(8)
    Text(
        text = if (hhmm.isNotEmpty()) "$text · Synced $hhmm UTC" else text,
        color = TextMuted,
        fontSize = 11.sp,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

private fun verdictColor(verdict: String): Color = when (verdict.uppercase()) {
    "CLEAR" -> SolanaEmerald
    "CAUTION" -> CautionAmber
    else -> DangerCoral
}

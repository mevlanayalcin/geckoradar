package com.geckoradar

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geckoradar.ui.screens.RadarFeedScreen
import com.geckoradar.ui.screens.SentinelScreen
import com.geckoradar.ui.screens.WalletSeekerScreen
import com.geckoradar.ui.screens.XRayScreen
import com.geckoradar.ui.theme.GeckoradarTheme
import com.geckoradar.ui.theme.ObsidianBg
import com.geckoradar.ui.theme.ObsidianSurface
import com.geckoradar.ui.theme.SeekerViolet
import com.geckoradar.ui.theme.SolanaEmerald
import com.geckoradar.ui.theme.TextMuted
import com.geckoradar.ui.theme.TextPrimary
import com.geckoradar.widget.GeckoRadarWidgetProvider
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var nfcAdapter: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        handleIncomingIntent(intent)

        setContent {
            GeckoradarTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                var hasCameraPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    )
                }

                val cameraPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasCameraPermission = granted
                    if (granted) viewModel.setCameraScannerActive(true)
                }

                val notifPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* User choice respected */ }

                val requestNotifIfNeeded: () -> Unit = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBg),
                    containerColor = ObsidianBg,
                    bottomBar = {
                        NavigationBar(containerColor = ObsidianSurface) {
                            listOf(
                                RadarTab.RADAR to Icons.Rounded.Radar,
                                RadarTab.XRAY to Icons.Rounded.QrCodeScanner,
                                RadarTab.SENTINEL to Icons.Rounded.NotificationsActive,
                                RadarTab.WALLET to Icons.Rounded.AccountBalanceWallet,
                            ).forEach { (tab, icon) ->
                                NavigationBarItem(
                                    selected = state.selectedTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, fontSize = 11.sp) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SolanaEmerald,
                                        selectedTextColor = SolanaEmerald,
                                        indicatorColor = SolanaEmerald.copy(alpha = 0.14f),
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted,
                                    ),
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        state.statusBanner?.let { banner ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SeekerViolet.copy(alpha = 0.22f))
                                    .clickable { viewModel.clearBanner() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = banner,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text("✕", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (state.selectedTab) {
                                RadarTab.RADAR -> RadarFeedScreen(
                                    state = state,
                                    onRefresh = { viewModel.refreshRadar() },
                                    onConnect = { viewModel.connect(this@MainActivity) },
                                    onSelectToken = { mint -> viewModel.openTokenInXRay(mint, "Radar Tap") },
                                    onOpenScanner = {
                                        viewModel.selectTab(RadarTab.XRAY)
                                        if (hasCameraPermission) {
                                            viewModel.setCameraScannerActive(true)
                                        } else {
                                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                )

                                RadarTab.XRAY -> XRayScreen(
                                    state = state,
                                    hasCameraPermission = hasCameraPermission,
                                    onRequestCameraPermission = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                    onToggleCamera = { active -> viewModel.setCameraScannerActive(active) },
                                    onQueryChange = { q -> viewModel.updateXRayQuery(q) },
                                    onInspect = { q -> viewModel.inspectToken(q) },
                                    onQrScanned = { raw -> viewModel.handleInboundScan(raw, "Camera QR") },
                                    onArmAlert = { report ->
                                        requestNotifIfNeeded()
                                        val target = if (report.priceUsd > 0) report.priceUsd * 1.05 else 1.0
                                        viewModel.addAlertRule(report.mint, report.symbol, "ABOVE", target)
                                        viewModel.selectTab(RadarTab.SENTINEL)
                                    },
                                    onSignAttestation = { report ->
                                        viewModel.signOnChainAttestation(this@MainActivity, report)
                                    },
                                    onSignOffchainProof = { report ->
                                        viewModel.signProofMessage(
                                            this@MainActivity,
                                            "${report.symbol} ${report.verdict} (${report.score}/100)"
                                        )
                                    },
                                    onConnect = { viewModel.connect(this@MainActivity) },
                                )

                                RadarTab.SENTINEL -> SentinelScreen(
                                    state = state,
                                    onAddRule = { mint, sym, cond, thresh ->
                                        requestNotifIfNeeded()
                                        viewModel.addAlertRule(mint, sym, cond, thresh)
                                    },
                                    onRemoveRule = { id -> viewModel.removeAlertRule(id) },
                                    onRunCheckNow = {
                                        requestNotifIfNeeded()
                                        viewModel.runAlertCheckNow(postNotifications = true)
                                    },
                                    onInspectMint = { mint -> viewModel.openTokenInXRay(mint, "Sentinel Rule") },
                                )

                                RadarTab.WALLET -> WalletSeekerScreen(
                                    state = state,
                                    onConnect = { viewModel.connect(this@MainActivity) },
                                    onDisconnect = { viewModel.disconnect() },
                                    onSignProof = { viewModel.signProofMessage(this@MainActivity, "Seeker Identity Proof") },
                                    onToggleCluster = { cluster -> viewModel.toggleCluster(cluster) },
                                    onRefreshWallet = { viewModel.refreshWalletOverview() },
                                    onPinWidget = { requestPinHomeWidget() },
                                    onInspectMint = { mint -> viewModel.openTokenInXRay(mint, "Wallet Holding") },
                                )
                            }
                        }
                    }
                }
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        if (adapter.isEnabled) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_MUTABLE,
            )
            val filters = arrayOf(IntentFilter(NfcAdapter.ACTION_NDEF_DISCOVERED))
            runCatching { adapter.enableForegroundDispatch(this, pendingIntent, filters, null) }
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { nfcAdapter?.disableForegroundDispatch(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!shared.isNullOrBlank()) {
                    viewModel.handleInboundScan(shared, "Share Sheet")
                }
            }
            Intent.ACTION_VIEW -> {
                val uriStr = intent.dataString
                if (!uriStr.isNullOrBlank()) {
                    viewModel.handleInboundScan(uriStr, "Deep Link")
                }
            }
            NfcAdapter.ACTION_NDEF_DISCOVERED -> {
                val uriStr = intent.dataString ?: extractNdefText(intent)
                if (!uriStr.isNullOrBlank()) {
                    viewModel.handleInboundScan(uriStr, "NFC Tap")
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractNdefText(intent: Intent): String? {
        val rawMsgs = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES) ?: return null
        val first = rawMsgs.firstOrNull() as? NdefMessage ?: return null
        val record = first.records.firstOrNull() ?: return null
        return record.toUri()?.toString() ?: String(record.payload, Charsets.UTF_8)
    }

    private fun requestPinHomeWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, GeckoRadarWidgetProvider::class.java)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(provider, null, null)
        }
        GeckoRadarWidgetProvider.triggerUpdate(this)
    }
}

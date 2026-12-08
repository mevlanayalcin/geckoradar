package com.geckoradar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.geckoradar.MainActivity
import com.geckoradar.R
import com.geckoradar.data.Formatters
import com.geckoradar.data.RadarRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeckoRadarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        refreshWidgetsAsync(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, GeckoRadarWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                refreshWidgetsAsync(context, mgr, ids)
            }
        }
    }

    private fun refreshWidgetsAsync(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = RadarRepository(context)
                val address = repo.getSavedAddress()
                val snap = repo.fetchWidgetSnapshot(address)
                val hhmm = snap.updatedAtUtc.substringAfter("T", "").take(5)

                for (widgetId in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_geckoradar)
                    views.setTextViewText(
                        R.id.widget_sol_price,
                        "${Formatters.price(snap.solUsd)} (${Formatters.pct(snap.sol24hPct)})",
                    )
                    views.setTextViewText(R.id.widget_skr_price, Formatters.price(snap.skrUsd))
                    views.setTextViewText(R.id.widget_rwa_price, Formatters.price(snap.nvdaxUsd))
                    val walletLabel = if (snap.walletTotalUsd != null && address != null) {
                        val tierTag = if (snap.walletTier == "SEEKER_PRO") " · PRO" else ""
                        "Wallet ${Formatters.shortAddr(address)}: ${Formatters.compactUsd(snap.walletTotalUsd)}$tierTag"
                    } else {
                        "Tap to connect Seeker Wallet"
                    }
                    views.setTextViewText(R.id.widget_wallet, walletLabel)
                    views.setTextViewText(
                        R.id.widget_footer,
                        if (hhmm.isNotEmpty()) "CoinGecko API · $hhmm UTC" else "CoinGecko API",
                    )

                    val openAppIntent = PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)

                    val refreshIntent = PendingIntent.getBroadcast(
                        context,
                        1,
                        Intent(context, GeckoRadarWidgetProvider::class.java).apply {
                            action = ACTION_REFRESH
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(R.id.widget_refresh, refreshIntent)

                    manager.updateAppWidget(widgetId, views)
                }
            } catch (_: Exception) {
                // Keep last rendered values if offline
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.geckoradar.WIDGET_REFRESH"

        fun triggerUpdate(context: Context) {
            val intent = Intent(context, GeckoRadarWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            context.sendBroadcast(intent)
        }
    }
}

package com.alisadeghi.tradingpro

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

@Composable
fun ChartScreen(symbol: SymbolInfo, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tf by remember { mutableStateOf("1m") }
    var candles by remember { mutableStateOf<List<MarketCandle>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<IndicatorResult?>(null) }
    var tapIdx by remember { mutableStateOf<Int?>(null) }
    var alertsOn by remember { mutableStateOf(Prefs.alertsEnabled) }
    var live by remember { mutableStateOf<BiquoteRepository.Quote?>(null) }
    var visibleBars by remember { mutableStateOf(80) }
    var panBars by remember { mutableStateOf(0) }
    var priceScale by remember { mutableStateOf(1f) }
    var priceShift by remember { mutableStateOf(0f) }
    var chartHidden by remember { mutableStateOf(false) }
    var s by remember { mutableStateOf(Prefs.indicator) }
    var hideMainCandles by remember { mutableStateOf(s.hideMainCandles) }
    var dailyCandles by remember { mutableStateOf<List<MarketCandle>>(emptyList()) }
    var trendMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        alertsOn = granted
        Prefs.alertsEnabled = granted
        if (granted) {
            SignalNotifications.ensureChannels(context)
            AlertService.start(context)
        }
    }

    suspend fun loadTrends(name: String): Map<String, String> = coroutineScope {
        val tfs = listOf("1m", "5m", "15m", "30m", "1h", "4h", "1d")
        val jobs = tfs.map { tfx ->
            async {
                val bars = runCatching { BiquoteRepository.ohlc(name, tfx, 120) }.getOrNull()
                val tr = if (!bars.isNullOrEmpty()) {
                    IndicatorEngine.trendOfCloses(DoubleArray(bars.size) { bars[it].close })
                } else "FLAT"
                tfx to tr
            }
        }
        val map = jobs.awaitAll().toMap().toMutableMap()
        if (!map.containsKey("2h")) map["2h"] = map["1h"] ?: "FLAT"
        map["1w"] = if (map["1d"] == "BULL") "BULL" else if (map["1d"] == "BEAR") "BEAR" else "FLAT"
        map["1M"] = map["1w"] ?: "FLAT"
        map
    }

    fun recompute() {
        val c = candles
        if (c.isNotEmpty()) {
            result = runCatching {
                IndicatorEngine.compute(c, s, dailyCandles, trendMap, symbol.digits)
            }.getOrNull()
        }
    }

    fun load(resetView: Boolean = true) {
        scope.launch {
            error = ""
            runCatching { BiquoteRepository.ohlc(symbol.name, tf, 500) }
                .onSuccess { raw ->
                    candles = raw
                    dailyCandles = runCatching { BiquoteRepository.ohlc(symbol.name, "1d", 10) }.getOrDefault(emptyList())
                    trendMap = runCatching { loadTrends(symbol.name) }.getOrDefault(emptyMap())
                    recompute()
                    tapIdx = null
                    if (resetView) {
                        panBars = 0
                        priceScale = 1f
                        priceShift = 0f
                    }
                }
                .onFailure { error = it.message ?: "خطا" }
        }
    }

    LaunchedEffect(symbol.name, tf) {
        load(true)
    }
    LaunchedEffect(s) {
        recompute()
    }
    LaunchedEffect(symbol.name, tf) {
        while (true) {
            val q = runCatching { BiquoteRepository.quote(symbol.name) }.getOrNull()
            live = q
            val latestBars = runCatching { BiquoteRepository.ohlc(symbol.name, tf, 5) }.getOrNull()
            if (!latestBars.isNullOrEmpty()) {
                val existing = candles.toMutableList()
                if (existing.isEmpty()) {
                    candles = latestBars
                } else {
                    val lastTime = existing.last().time
                    for (b in latestBars) {
                        if (b.time == lastTime) {
                            existing[existing.size - 1] = b
                        } else if (b.time > lastTime) {
                            existing.add(b)
                        }
                    }
                    if (existing.size > 500) {
                        while (existing.size > 500) existing.removeAt(0)
                    }
                    val lastIdx = existing.size - 1
                    var lastC = existing[lastIdx]
                    if (q != null && q.bid.isFinite() && lastC.close.isFinite() && lastC.close > 0.0) {
                        val diffPct = abs(q.bid - lastC.close) / lastC.close
                        if (diffPct < 0.02) {
                            lastC = lastC.copy(
                                close = q.bid,
                                high = max(lastC.high, q.bid),
                                low = min(lastC.low, q.bid)
                            )
                            existing[lastIdx] = lastC
                        }
                    }
                    candles = existing
                }
            }
            recompute()
            delay(3000)
        }
    }

    val totalBars = result?.candles?.size ?: candles.size
    val lastCandle = candles.lastOrNull()
    val displayPrice = lastCandle?.close ?: Double.NaN
    val headerBid = if (displayPrice.isFinite()) displayPrice else (live?.bid ?: Double.NaN)
    val defaultSpread = if (displayPrice > 100.0) 0.14 else if (displayPrice > 1.0) 0.0002 else 0.00002
    val headerAsk = run {
        val q = live
        if (q != null && q.ask.isFinite() && displayPrice.isFinite() && displayPrice > 0.0 &&
            abs(q.ask - displayPrice) / displayPrice < 0.01) q.ask else headerBid + defaultSpread
    }

    fun zoomBy(factor: Float) {
        val newVis = (visibleBars * factor).toInt().coerceIn(15, max(totalBars, 20))
        visibleBars = newVis
        panBars = panBars.coerceIn(0, max(0, totalBars - newVis))
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(10.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹ بازگشت", color = Blue, fontSize = 14.sp,
                modifier = Modifier.clickable { onBack() }.padding(4.dp)
            )
            Spacer(Modifier.weight(1f))
            Text(symbol.name, color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            "Bid " + Formats.price(headerBid, symbol.digits) + "  |  Ask " + Formats.price(headerAsk, symbol.digits),
            color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
        )

        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("1m", "5m", "15m", "30m", "1h", "4h", "1d").forEach { tfx ->
                Box(
                    Modifier
                        .clickable { tf = tfx }
                        .background(if (tfx == tf) Green.copy(alpha = 0.2f) else Panel2, MaterialTheme.shapes.small)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) { Text(tfx, color = if (tfx == tf) Green else Muted, fontSize = 11.sp) }
            }
        }

        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("زوم:", color = Muted, fontSize = 10.sp)
            Box(Modifier.padding(start = 6.dp).background(Panel2, MaterialTheme.shapes.small)
                .clickable { zoomBy(0.75f) }.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text("＋", color = Green, fontSize = 13.sp)
            }
            Box(Modifier.padding(start = 4.dp).background(Panel2, MaterialTheme.shapes.small)
                .clickable { zoomBy(1.3f) }.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text("−", color = Green, fontSize = 13.sp)
            }
            Box(Modifier.padding(start = 4.dp).background(Panel2, MaterialTheme.shapes.small)
                .clickable {
                    visibleBars = 80
                    panBars = 0
                    priceScale = 1f
                    priceShift = 0f
                }.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text("⟲", color = Amber, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("⟳", color = Muted, fontSize = 16.sp, modifier = Modifier.clickable { load(false) }.padding(4.dp))
        }

        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .background(if (hideMainCandles) Green.copy(alpha = 0.25f) else Panel2, MaterialTheme.shapes.small)
                    .clickable {
                        hideMainCandles = !hideMainCandles
                        s = s.copy(hideMainCandles = hideMainCandles)
                        Prefs.indicator = s
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    if (hideMainCandles) "چارت اصلی: مخفی ✓" else "مخفی کردن چارت اصلی",
                    color = if (hideMainCandles) Green else Muted, fontSize = 10.sp
                )
            }
            Box(
                Modifier
                    .background(if (chartHidden) Amber.copy(alpha = 0.25f) else Panel2, MaterialTheme.shapes.small)
                    .clickable { chartHidden = !chartHidden }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    if (chartHidden) "نمایش چارت" else "مخفی کردن کل چارت",
                    color = if (chartHidden) Amber else Muted, fontSize = 10.sp
                )
            }
            Box(
                Modifier
                    .background(if (s.linReg) Blue.copy(alpha = 0.25f) else Panel2, MaterialTheme.shapes.small)
                    .clickable {
                        s = s.copy(linReg = !s.linReg)
                        Prefs.indicator = s
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    if (s.linReg) "LinReg: روشن" else "LinReg: خاموش",
                    color = if (s.linReg) Blue else Muted, fontSize = 10.sp
                )
            }
        }

        val chartCandles = result?.candles ?: candles

        if (!chartHidden) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .padding(top = 6.dp)
                    .background(Panel, MaterialTheme.shapes.small)
            ) {
                if (candles.isEmpty()) {
                    Text(
                        if (error.isNotEmpty()) "خطا: $error" else "در حال دریافت…",
                        color = Muted, modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    PriceChart(
                        candles = candles, result = result, settings = s, digits = symbol.digits,
                        showLinReg = s.linReg, showZones = s.showZones, showSR = s.showSR,
                        showTrails = s.showTrailBuy || s.showTrailSell, showMarkers = true,
                        hideMainCandles = hideMainCandles,
                        visibleCount = visibleBars, panOffset = panBars,
                        priceScale = priceScale, priceShift = priceShift,
                        onTransform = { v, p -> visibleBars = v; panBars = p },
                        onPriceTransform = { sc, sh -> priceScale = sc; priceShift = sh },
                        onTap = { tapIdx = it }
                    )
                }
            }
        }

        val shown = tapIdx?.let { chartCandles.getOrNull(it) } ?: chartCandles.lastOrNull()
        if (shown != null) {
            val d = symbol.digits
            val closeVal = if (tapIdx == null && displayPrice.isFinite()) displayPrice else shown.close
            Text(
                "O " + Formats.price(shown.open, d) + "  H " + Formats.price(shown.high, d) +
                    "  L " + Formats.price(shown.low, d) + "  C " + Formats.price(closeVal, d),
                color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (result != null) {
            val res = result!!
            Card(
                colors = CardDefaults.cardColors(containerColor = Panel),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            val txt = when {
                                res.position == 1 -> "وضعیت: LONG"
                                res.position == -1 -> "وضعیت: SHORT"
                                else -> "وضعیت: FLAT"
                            }
                            Text(
                                txt, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = if (res.position == 1) Green else if (res.position == -1) Red else Muted
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("هشدار", color = Muted, fontSize = 10.sp)
                            Switch(checked = alertsOn, onCheckedChange = { enabled ->
                                if (enabled && android.os.Build.VERSION.SDK_INT >= 33 &&
                                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    alertsOn = enabled
                                    Prefs.alertsEnabled = enabled
                                    if (enabled) {
                                        SignalNotifications.ensureChannels(context)
                                        AlertService.start(context)
                                    } else AlertService.stop(context)
                                }
                            })
                        }
                    }
                    if (s.showDashboard) {
                        Spacer(Modifier.height(6.dp))
                        res.panelText.split("\n").forEach { line ->
                            Text(line, color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

package com.alisadeghi.tradingpro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        setContent { AppRoot() }
    }
}

@Composable
fun AppRoot() {
    var tab by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<SymbolInfo?>(null) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Green, background = Bg)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Column {
                Text(
                    "Ali Sadeghi Trading Pro",
                    color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(14.dp)
                )
                if (selected != null && tab == 0) {
                    ChartScreen(symbol = selected!!, onBack = { selected = null })
                } else {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                        when (tab) {
                            0 -> ChartTab(onPick = { selected = it })
                            1 -> SymbolsTab()
                            2 -> AlertsTab()
                            3 -> SettingsTab()
                        }
                    }
                    BottomBar(tab) { tab = it }
                }
            }
        }
    }
}

@Composable
fun BottomBar(current: Int, onChange: (Int) -> Unit) {
    val items = listOf("چارت", "نمادها", "هشدارها", "تنظیمات")
    Row(
        Modifier.fillMaxWidth().background(Panel).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        items.forEachIndexed { i, t ->
            Text(
                t, color = if (i == current) Green else Muted, fontSize = 12.sp,
                modifier = Modifier.clickable { onChange(i) }.padding(8.dp)
            )
        }
    }
}

@Composable
fun ChartTab(onPick: (SymbolInfo) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var symbols by remember { mutableStateOf<List<SymbolInfo>>(emptyList()) }
    var quotes by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    LaunchedEffect(Unit) {
        symbols = SymbolRepository.all(context)
        scope.launch {
            while (true) {
                val m = mutableMapOf<String, Double>()
                Prefs.watchlist.forEach { w ->
                    val bars = runCatching { BiquoteRepository.ohlc(w, "1m", 2) }.getOrNull()
                    val lastClose = bars?.lastOrNull()?.close
                    val q = runCatching { BiquoteRepository.quote(w) }.getOrNull()
                    var price = lastClose
                    if (price != null && price.isFinite() && q != null && q.bid.isFinite() && price > 0.0) {
                        if (abs(q.bid - price) / price < 0.02) price = q.bid
                    } else if (price == null && q != null) {
                        price = q.bid
                    }
                    if (price != null && price.isFinite()) m[w] = price
                }
                quotes = m
                kotlinx.coroutines.delay(3000)
            }
        }
    }
    SectionCard("واچ‌لیست من") {
        if (symbols.isEmpty()) Text("در حال بارگذاری…", color = Muted, fontSize = 12.sp)
        symbols.filter { Prefs.isWatched(it.name) }.forEach { s ->
            val price = quotes[s.name]
            Row(
                Modifier.fillMaxWidth().clickable { onPick(s) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(s.description, color = Muted, fontSize = 10.sp)
                }
                if (price != null) Text(Formats.price(price, s.digits), color = Green, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun SymbolsTab() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf(AssetGroup.ALL) }
    var symbols by remember { mutableStateOf<List<SymbolInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { symbols = SymbolRepository.all(context); loading = false }

    OutlinedTextField(
        value = query, onValueChange = { query = it },
        label = { Text("جستجوی نماد (مثلاً EURUSD یا BTC)") },
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Green,
            unfocusedBorderColor = Color(0xFF2A2F3A)
        )
    )
    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            AssetGroup.ALL, AssetGroup.FOREX, AssetGroup.CRYPTO,
            AssetGroup.METALS, AssetGroup.INDEX, AssetGroup.COMMODITY
        ).forEach { g ->
            Box(
                Modifier.clickable { group = g }
                    .background(if (g == group) Green.copy(alpha = 0.2f) else Panel2, MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(g.fa, color = if (g == group) Green else Muted, fontSize = 11.sp)
            }
        }
    }
    if (loading) Text("در حال دریافت کاتالوگ از biquote.io…", color = Muted, fontSize = 11.sp)
    val filtered = symbols.filter {
        (group == AssetGroup.ALL || BiquoteRepository.groupOf(it) == group) &&
            (query.isBlank() || it.name.contains(query, true) || it.description.contains(query, true))
    }.take(200)
    Text("${filtered.size} نماد (از ${symbols.size})", color = Muted, fontSize = 10.sp)
    filtered.forEach { s ->
        val watched = Prefs.isWatched(s.name)
        var w by remember(s.name) { mutableStateOf(watched) }
        var bell by remember(s.name) { mutableStateOf(Prefs.isSymbolAlertEnabled(s.name)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.name, color = White, fontSize = 13.sp)
                Text(s.type + (if (s.exchange.isNotBlank()) " · " + s.exchange else ""), color = Muted, fontSize = 9.sp)
            }
            Text(
                if (bell) "🔔" else "🔕",
                color = if (bell) Green else Muted, fontSize = 16.sp,
                modifier = Modifier.clickable {
                    bell = !bell
                    Prefs.setSymbolAlertEnabled(s.name, bell)
                }.padding(6.dp)
            )
            Text(
                if (w) "★" else "☆", color = Amber, fontSize = 18.sp,
                modifier = Modifier.clickable {
                    w = !w
                    if (w) Prefs.addWatch(s.name) else Prefs.removeWatch(s.name)
                }.padding(6.dp)
            )
        }
    }
}

@Composable
fun AlertsTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(Prefs.history(context)) }
    var globalTfs by remember { mutableStateOf(Prefs.alertTimeframes) }
    var symbols by remember { mutableStateOf<List<SymbolInfo>>(emptyList()) }
    var editingSymbol by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        symbols = SymbolRepository.all(context)
    }

    SectionCard("پایش پس‌زمینه") {
        var svc by remember { mutableStateOf(Prefs.serviceEnabled) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("پایش در پس‌زمینه (سرویس)", color = White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Switch(checked = svc, onCheckedChange = {
                svc = it
                Prefs.serviceEnabled = it
                if (it) AlertService.start(context) else AlertService.stop(context)
            })
        }
        var poll by remember { mutableStateOf(Prefs.pollSeconds.toString()) }
        OutlinedTextField(
            value = poll, onValueChange = { poll = it.filter { c -> c.isDigit() } },
            label = { Text("فاصله اسکن (ثانیه)") }, modifier = Modifier.fillMaxWidth()
        )
        TextButton(onClick = {
            Prefs.pollSeconds = (poll.toIntOrNull() ?: 60).coerceIn(20, 600)
            poll = Prefs.pollSeconds.toString()
        }) { Text("ذخیره فاصله اسکن", color = Green) }
        Button(onClick = {
            scope.launch {
                val all = SymbolRepository.all(context)
                AlertsEngine.scanWatchlist(context, all, Prefs.indicator)
                history = Prefs.history(context)
            }
        }, colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("اسکن دستی الان") }
    }

    SectionCard("تایم‌فریم‌های پیش‌فرض هشدار") {
        Text("برای نمادهایی که تایم‌فریم اختصاصی ندارند، این‌ها اسکن می‌شوند:", color = Muted, fontSize = 10.sp)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("1m", "5m", "15m", "30m", "1h", "4h", "1d").forEach { tfx ->
                val on = globalTfs.contains(tfx)
                Box(
                    Modifier.clickable {
                        globalTfs = if (on) globalTfs - tfx else globalTfs + tfx
                        Prefs.alertTimeframes = globalTfs
                    }.background(if (on) Green.copy(alpha = 0.25f) else Panel2, MaterialTheme.shapes.small)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(tfx, color = if (on) Green else Muted, fontSize = 10.sp)
                }
            }
        }
    }

    SectionCard("تنظیم هشدار برای هر نماد") {
        val watched = symbols.filter { Prefs.isWatched(it.name) }
        if (watched.isEmpty()) Text("اول از تب نمادها چند نماد را ستاره دار کن.", color = Muted, fontSize = 11.sp)
        watched.forEach { s ->
            key(s.name, tick) {
                val enabled = Prefs.isSymbolAlertEnabled(s.name)
                val tfs = Prefs.symbolTimeframes(s.name)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "تایم‌فریم: " + (if (tfs == Prefs.alertTimeframes) "پیش‌فرض (" + tfs.joinToString(",") + ")" else tfs.joinToString(",")),
                            color = Muted, fontSize = 10.sp,
                            modifier = Modifier.clickable { editingSymbol = s.name }
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = {
                        Prefs.setSymbolAlertEnabled(s.name, it)
                        tick++
                    })
                }
            }
        }
    }

    val editName = editingSymbol
    if (editName != null) {
        var chosen by remember(editName) { mutableStateOf(Prefs.symbolTimeframes(editName)) }
        AlertDialog(
            onDismissRequest = { editingSymbol = null },
            title = { Text("تایم‌فریم هشدار $editName", color = White, fontSize = 14.sp) },
            text = {
                Column {
                    listOf("1m", "5m", "15m", "30m", "1h", "4h", "1d").forEach { tfx ->
                        val on = chosen.contains(tfx)
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                chosen = if (on) chosen - tfx else chosen + tfx
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (on) "☑" else "☐", color = Green, fontSize = 14.sp)
                            Text("  $tfx", color = White, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Prefs.setSymbolTimeframes(editName, chosen)
                    editingSymbol = null
                    tick++
                }) { Text("ذخیره", color = Green) }
            },
            dismissButton = {
                TextButton(onClick = { editingSymbol = null }) { Text("انصراف", color = Muted) }
            }
        )
    }

    SectionCard("تلگرام (اختیاری)") {
        var token by remember { mutableStateOf(Prefs.telegramToken) }
        var chat by remember { mutableStateOf(Prefs.telegramChat) }
        var status by remember { mutableStateOf("") }
        OutlinedTextField(
            value = token, onValueChange = { token = it },
            label = { Text("Bot Token") }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = chat, onValueChange = { chat = it },
            label = { Text("Chat ID") }, modifier = Modifier.fillMaxWidth()
        )
        Row {
            TextButton(onClick = {
                Prefs.telegramToken = token
                Prefs.telegramChat = chat
                status = if (SignalNotifications.sendTelegram(token, chat, "✅ اتصال Trading Pro تست شد"))
                    "ارسال موفق" else "ارسال ناموفق"
            }) { Text("فعالسازی + تست", color = Green) }
            Text(status, color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterVertically))
        }
    }

    SectionCard("تاریخچه سیگنال‌ها") {
        if (history.isEmpty()) Text("هنوز سیگنالی ثبت نشده", color = Muted, fontSize = 11.sp)
        history.forEach { Text(it, color = Muted, fontSize = 10.sp) }
        TextButton(onClick = { Prefs.clearHistory(); history = emptyList() }) {
            Text("پاک کردن تاریخچه", color = Red)
        }
    }
}

@Composable
fun SettingsTab(onSave: (IndicatorSettings) -> Unit = {}) {
    var s by remember { mutableStateOf(Prefs.indicator) }
    SectionCard("نمایش چارت") {
        SwitchRow("مخفی کردن چارت اصلی (کندل‌های بازار)", s.hideMainCandles) {
            s = s.copy(hideMainCandles = it)
            Prefs.indicator = s
            onSave(s)
        }
        SwitchRow("کندل‌های LinReg", s.linReg) { s = s.copy(linReg = it) }
    }
    SectionCard("اندیکاتور روی چارت (مطابق Pine)") {
        SwitchRow("تریلینگ خرید UT Bot", s.showTrailBuy) { s = s.copy(showTrailBuy = it) }
        SwitchRow("تریلینگ فروش UT Bot", s.showTrailSell) { s = s.copy(showTrailSell = it) }
        NumberRow("حساسیت خرید (a_buy)", s.aBuy) { s = s.copy(aBuy = it) }
        NumberRow("دوره ATR خرید (c_buy)", s.cBuy.toDouble()) { s = s.copy(cBuy = it.toInt()) }
        NumberRow("حساسیت فروش (a_sell)", s.aSell) { s = s.copy(aSell = it) }
        NumberRow("دوره ATR فروش (c_sell)", s.cSell.toDouble()) { s = s.copy(cSell = it.toInt()) }
        NumberRow("طول رگرسیون (linreg_length)", s.linregLength.toDouble()) { s = s.copy(linregLength = it.toInt()) }
        NumberRow("هموارسازی سیگنال (signal_length)", s.signalLength.toDouble()) { s = s.copy(signalLength = it.toInt()) }
        SwitchRow("سیگنال SMA (در غیر این صورت EMA)", s.smaSignal) { s = s.copy(smaSignal = it) }
        SwitchRow("زون‌های Longevity", s.showZones) { s = s.copy(showZones = it) }
        NumberRow("طول Longevity (len_z)", s.longevityLength.toDouble()) { s = s.copy(longevityLength = it.toInt()) }
        SwitchRow("خطوط حمایت و مقاومت (S/R)", s.showSR) { s = s.copy(showSR = it) }
        SwitchRow("پنل داشبورد", s.showDashboard) { s = s.copy(showDashboard = it) }
    }
    SectionCard("اندیکاتورهای پنل") {
        NumberRow("MACD Fast", s.macdFast.toDouble()) { s = s.copy(macdFast = it.toInt()) }
        NumberRow("MACD Slow", s.macdSlow.toDouble()) { s = s.copy(macdSlow = it.toInt()) }
        NumberRow("MACD Signal", s.macdSignal.toDouble()) { s = s.copy(macdSignal = it.toInt()) }
        NumberRow("Stoch Length", s.stochLength.toDouble()) { s = s.copy(stochLength = it.toInt()) }
        NumberRow("Stoch K", s.stochK.toDouble()) { s = s.copy(stochK = it.toInt()) }
        NumberRow("Stoch D", s.stochD.toDouble()) { s = s.copy(stochD = it.toInt()) }
        NumberRow("RSI Length", s.rsiLength.toDouble()) { s = s.copy(rsiLength = it.toInt()) }
        NumberRow("Volume MA Length", s.volMaLen.toDouble()) { s = s.copy(volMaLen = it.toInt()) }
    }
    Button(
        onClick = { Prefs.indicator = s; onSave(s) },
        colors = ButtonDefaults.buttonColors(containerColor = Green),
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
    ) { Text("ذخیره تنظیمات", color = Color.Black) }
}

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Panel),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun NumberRow(title: String, value: Double, onChange: (Double) -> Unit) {
    var txt by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = txt, onValueChange = { v -> txt = v; v.toDoubleOrNull()?.let(onChange) },
        label = { Text(title) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = White)
    )
}

package com.alisadeghi.tradingpro

import android.content.Context

object AlertsEngine {

    fun scanSymbol(context: Context, symbol: String, tf: String, settings: IndicatorSettings, digits: Int) {
        if (!Prefs.isSymbolAlertEnabled(symbol)) return
        val candles = runCatching {
            kotlinx.coroutines.runBlocking { BiquoteRepository.ohlc(symbol, tf, 500) }
        }.getOrNull() ?: return
        val closed = candles.filter { !it.isOpen }
        if (closed.size < 40) return
        val res = IndicatorEngine.compute(closed, settings, emptyList(), emptyMap(), digits)
        val last = closed.last()
        val side = when {
            res.isBuyOnLastBar() -> "BUY"
            res.isSellOnLastBar() -> "SELL"
            else -> return
        }
        fire(context, symbol, tf, side, last, digits)
    }

    private fun fire(context: Context, symbol: String, tf: String, side: String, candle: MarketCandle, digits: Int) {
        if (!Prefs.alertsEnabled) return
        val key = "$symbol|$tf|${candle.time}|$side"
        if (!Prefs.claim(key)) return
        val d = if (digits > 0) digits else IndicatorEngine.guessDigits(candle.close)
        SignalNotifications.notifySignal(context, symbol, tf, side, candle.close, d)
        val tg = "▲ $side $symbol $tf @ " + Formats.price(candle.close, d)
        if (Prefs.telegramToken.isNotBlank() && Prefs.telegramChat.isNotBlank())
            SignalNotifications.sendTelegram(Prefs.telegramToken, Prefs.telegramChat, tg)
        Prefs.addHistory(
            context,
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(candle.time)) +
                " | $symbol | $tf | $side | " + Formats.price(candle.close, d)
        )
    }

    fun scanWatchlist(context: Context, symbols: List<SymbolInfo>, settings: IndicatorSettings) {
        symbols.filter { Prefs.isWatched(it.name) && Prefs.isSymbolAlertEnabled(it.name) }.forEach { s ->
            val tfs = Prefs.symbolTimeframes(s.name)
            tfs.forEach { tf -> runCatching { scanSymbol(context, s.name, tf, settings, s.digits) } }
        }
    }
}

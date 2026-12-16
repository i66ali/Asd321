package com.alisadeghi.tradingpro

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object BiquoteRepository {

    private const val BASE = "https://biquote.io/api"

    private fun get(path: String): String {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw RuntimeException("HTTP $code: $text")
        return text
    }

    data class Quote(val symbol: String, val bid: Double, val ask: Double, val ts: Long)

    suspend fun quote(symbol: String): Quote = withContext(Dispatchers.IO) {
        val o = JSONObject(get("/$symbol?allowStale=false"))
        Quote(
            symbol = o.getString("symbol"),
            bid = o.optDouble("bid", Double.NaN),
            ask = o.optDouble("ask", Double.NaN),
            ts = runCatching { java.time.Instant.parse(o.getString("timestamp")).toEpochMilli() }
                .getOrDefault(System.currentTimeMillis())
        )
    }

    suspend fun ohlc(symbol: String, interval: String, limit: Int = 500): List<MarketCandle> =
        withContext(Dispatchers.IO) {
            val arr = JSONObject(get("/$symbol/ohlc?interval=$interval&limit=$limit")).getJSONArray("bars")
            val out = mutableListOf<MarketCandle>()
            for (i in 0 until arr.length()) {
                val b = arr.getJSONObject(i)
                out.add(
                    MarketCandle(
                        time = java.time.Instant.parse(b.getString("openTime")).toEpochMilli(),
                        open = b.getDouble("open"),
                        high = b.getDouble("high"),
                        low = b.getDouble("low"),
                        close = b.getDouble("close"),
                        volume = b.optDouble("volume", 0.0),
                        isOpen = b.optBoolean("isOpen", i == arr.length() - 1)
                    )
                )
            }
            out
        }

    suspend fun symbols(): List<SymbolInfo> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("/symbols"))
        val out = mutableListOf<SymbolInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optBoolean("isActive", true) || !o.optBoolean("hasData", true)) continue
            out.add(
                SymbolInfo(
                    name = o.getString("name"),
                    description = o.optString("description", o.getString("name")),
                    type = o.optString("type", "Other"),
                    exchange = o.optString("exchange", ""),
                    digits = digitsFor(o.optString("type"), o.getString("name")),
                    active = true
                )
            )
        }
        out.distinctBy { it.name }.sortedBy { it.name }
    }

    fun digitsFor(type: String, name: String): Int = when {
        type.equals("Crypto", true) -> if (name.endsWith("USDT") || name.endsWith("USD")) 2 else 6
        type.equals("Forex", true) && name.endsWith("JPY") -> 3
        type.equals("Forex", true) -> 5
        else -> 2
    }

    fun groupOf(s: SymbolInfo): AssetGroup = when {
        s.type.equals("Forex", true) -> AssetGroup.FOREX
        s.type.equals("Crypto", true) -> AssetGroup.CRYPTO
        s.type.contains("metal", true) || s.name.startsWith("XAU") || s.name.startsWith("XAG") -> AssetGroup.METALS
        s.type.equals("Index", true) -> AssetGroup.INDEX
        s.type.equals("Commodity", true) -> AssetGroup.COMMODITY
        s.type.equals("Stock", true) -> AssetGroup.STOCK
        else -> AssetGroup.OTHER
    }
}

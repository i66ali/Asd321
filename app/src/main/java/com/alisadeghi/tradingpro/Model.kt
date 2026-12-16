package com.alisadeghi.tradingpro

import java.util.Locale

data class MarketCandle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val isOpen: Boolean
)

data class SymbolInfo(
    val name: String,
    val description: String,
    val type: String,
    val exchange: String,
    val digits: Int,
    val active: Boolean
)

enum class AssetGroup(val fa: String) {
    ALL("همه"),
    FOREX("فارکس"),
    CRYPTO("کریپتو"),
    METALS("طلا و فلز"),
    INDEX("شاخص"),
    COMMODITY("کالا"),
    STOCK("سهام"),
    OTHER("سایر")
}

object Formats {
    fun price(v: Double, digits: Int): String =
        if (!v.isFinite()) "—" else String.format(Locale.US, "%." + digits + "f", v)

    fun num(v: Double, decimals: Int = 2): String =
        if (!v.isFinite()) "—" else String.format(Locale.US, "%." + decimals + "f", v)
}

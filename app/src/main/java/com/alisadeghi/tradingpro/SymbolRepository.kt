package com.alisadeghi.tradingpro

import android.content.Context
import kotlinx.coroutines.runBlocking

object SymbolRepository {
    @Volatile
    private var cache: List<SymbolInfo>? = null

    fun all(context: Context): List<SymbolInfo> {
        cache?.let { return it }
        val list = runCatching { runBlocking { BiquoteRepository.symbols() } }
            .getOrDefault(emptyList())
        if (list.isNotEmpty()) cache = list
        return list
    }

    suspend fun refresh(): List<SymbolInfo> {
        val list = BiquoteRepository.symbols()
        cache = list
        return list
    }
}

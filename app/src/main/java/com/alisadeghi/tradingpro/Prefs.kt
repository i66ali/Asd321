package com.alisadeghi.tradingpro

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.getSharedPreferences("tradingpro", Context.MODE_PRIVATE)
    }

    var alertsEnabled: Boolean
        get() = sp.getBoolean("alerts", true)
        set(v) = sp.edit().putBoolean("alerts", v).apply()

    var serviceEnabled: Boolean
        get() = sp.getBoolean("service", false)
        set(v) = sp.edit().putBoolean("service", v).apply()

    var pollSeconds: Int
        get() = sp.getInt("poll", 60)
        set(v) = sp.edit().putInt("poll", v.coerceIn(20, 600)).apply()

    var telegramToken: String
        get() = sp.getString("tg_token", "") ?: ""
        set(v) = sp.edit().putString("tg_token", v.trim()).apply()

    var telegramChat: String
        get() = sp.getString("tg_chat", "") ?: ""
        set(v) = sp.edit().putString("tg_chat", v.trim()).apply()

    var watchlist: Set<String>
        get() = sp.getStringSet("watch", null)?.toSet()
            ?: setOf("EURUSD", "GBPUSD", "XAUUSD", "BTCUSD", "ETHUSD")
        set(v) = sp.edit().putStringSet("watch", v).apply()

    fun addWatch(name: String) { watchlist = watchlist + name }
    fun removeWatch(name: String) { watchlist = watchlist - name }
    fun isWatched(name: String): Boolean = watchlist.contains(name)

    var alertTimeframes: Set<String>
        get() = sp.getStringSet("alert_tfs", null)?.toSet() ?: setOf("1m")
        set(v) = sp.edit().putStringSet("alert_tfs", v).apply()

    private var disabledSymbolAlerts: Set<String>
        get() = sp.getStringSet("disabled_alerts", null)?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("disabled_alerts", v).apply()

    fun isSymbolAlertEnabled(name: String): Boolean = !disabledSymbolAlerts.contains(name)
    fun setSymbolAlertEnabled(name: String, enabled: Boolean) {
        disabledSymbolAlerts = if (enabled) disabledSymbolAlerts - name else disabledSymbolAlerts + name
    }

    fun symbolTimeframes(name: String): Set<String> {
        val raw = sp.getString("sym_tf_$name", null)
        if (raw.isNullOrBlank()) return alertTimeframes
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            .ifEmpty { alertTimeframes }
    }

    fun setSymbolTimeframes(name: String, tfs: Set<String>) {
        if (tfs.isEmpty()) sp.edit().remove("sym_tf_$name").apply()
        else sp.edit().putString("sym_tf_$name", tfs.joinToString(",")).apply()
    }

    var indicator: IndicatorSettings
        get() {
            val ver = sp.getInt("ind_ver", 1)
            if (ver < 7) {
                val def = IndicatorSettings()
                sp.edit().putString("ind_settings", def.toJson()).putInt("ind_ver", 7).apply()
                return def
            }
            return IndicatorSettings.fromJson(sp.getString("ind_settings", null) ?: "")
        }
        set(v) = sp.edit().putString("ind_settings", v.toJson()).putInt("ind_ver", 7).apply()

    fun history(context: Context): List<String> =
        (sp.getString("alert_history", "") ?: "").split("\n").filter { it.isNotBlank() }.reversed()

    fun addHistory(context: Context, line: String) {
        val h = ((sp.getString("alert_history", "") ?: "").split("\n").filter { it.isNotBlank() } + line).takeLast(100)
        sp.edit().putString("alert_history", h.joinToString("\n")).apply()
    }

    fun clearHistory() = sp.edit().putString("alert_history", "").apply()

    private fun seenKeys(): MutableSet<String> =
        (sp.getStringSet("seen", null) ?: emptySet()).toMutableSet()

    fun claim(key: String): Boolean {
        val s = seenKeys()
        if (!s.add(key)) return false
        sp.edit().putStringSet("seen", s).apply()
        return true
    }
}

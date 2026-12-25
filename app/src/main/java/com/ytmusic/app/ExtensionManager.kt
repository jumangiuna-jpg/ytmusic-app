package com.ytmusic.app

import android.content.Context
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject

class ExtensionManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("extensions", Context.MODE_PRIVATE)
    private var webView: WebView? = null

    init {
        if (!prefs.contains("scripts")) {
            val defaults = listOf(
                Script("Anti-Promo / Limpiar UI", "(function(){try{const s=document.createElement('style');s.innerHTML='ytmusic-mealbar-promo-renderer,ytmusic-popup-container{display:none!important}';document.head.appendChild(s)}catch(e){}})();", true),
                Script("Tema oscuro puro", "(function(){document.documentElement.style.setProperty('--ytmusic-general-background-a','#030303');})();", true)
            )
            save(defaults)
        }
    }

    fun getAll(): List<Script> {
        val arr = JSONArray(prefs.getString("scripts", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Script(o.optString("name"), o.optString("code"), o.optBoolean("enabled", true))
        }
    }

    fun save(list: List<Script>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("name", it.name).put("code", it.code).put("enabled", it.enabled))
        }
        prefs.edit().putString("scripts", arr.toString()).apply()
    }

    fun getCustomServer(): String = prefs.getString("custom_server", "") ?: ""
    fun setCustomServer(url: String) = prefs.edit().putString("custom_server", url.trim()).apply()

    fun attachWebView(wv: WebView) {
        webView = wv
        wv.settings.javaScriptEnabled = true
    }

    fun injectEnabled() {
        val wv = webView ?: return
        getAll().filter { it.enabled }.forEach { s ->
            wv.evaluateJavascript(s.code, null)
        }
    }

    data class Script(val name: String, val code: String, val enabled: Boolean)
}

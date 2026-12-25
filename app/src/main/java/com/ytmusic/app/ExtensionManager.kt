package com.ytmusic.app

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ExtensionManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("extensions", Context.MODE_PRIVATE)
    private var webView: WebView? = null

    init { if (!prefs.contains("scripts")) prefs.edit().putString("scripts", "[]").apply() }

    fun getAll(): List<Script> {
        val arr = JSONArray(prefs.getString("scripts", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Script(o.getString("name"), o.getString("code"), o.getBoolean("enabled"))
        }
    }

    fun save(scripts: List<Script>) {
        val arr = JSONArray()
        scripts.forEach { arr.put(JSONObject().put("name", it.name).put("code", it.code).put("enabled", it.enabled)) }
        prefs.edit().putString("scripts", arr.toString()).apply()
    }

    fun attachWebView(webView: WebView) {
        this.webView = webView
        webView.settings.javaScriptEnabled = true
        webView.addJavascriptInterface(object {
            @JavascriptInterface fun onStreamFound(url: String) { /* TODO: pasar URL al reproductor */ }
        }, "AndroidBridge")
    }

    fun injectEnabled() {
        val wv = webView ?: return
        getAll().filter { it.enabled }.forEach { wv.evaluateJavascript(it.code, null) }
    }

    data class Script(val name: String, val code: String, val enabled: Boolean)
}

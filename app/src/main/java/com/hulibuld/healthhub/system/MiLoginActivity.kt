package com.hulibuld.healthhub.system

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import com.hulibuld.healthhub.LifeApplication

class MiLoginActivity : Activity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wv = WebView(this)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                checkCookies(request?.url?.toString().orEmpty())
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                checkCookies(url.orEmpty())
            }
        }
        setContentView(wv)
        wv.loadUrl("https://account.xiaomi.com/pass/serviceLogin?sid=miothealth")
    }

    private fun checkCookies(url: String) {
        val cm = CookieManager.getInstance()
        val raw = listOf(url, "https://account.xiaomi.com", "https://hlth.io.mi.com")
            .mapNotNull { cm.getCookie(it) }
            .joinToString("; ")
        val map = raw.split(";").mapNotNull { kv ->
            val idx = kv.indexOf('=')
            if (idx > 0) kv.substring(0, idx).trim() to kv.substring(idx + 1).trim() else null
        }.toMap()
        val uid = map["userId"] ?: map["cUserId"]
        val pass = map["passToken"]
        if (!uid.isNullOrBlank() && !pass.isNullOrBlank()) {
            val vault = (application as? LifeApplication)?.container?.secureVault
            vault?.setMiUid(uid)
            vault?.setMiPass(pass)
            Toast.makeText(this, "小米账号已加密绑定", Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
        }
    }
}

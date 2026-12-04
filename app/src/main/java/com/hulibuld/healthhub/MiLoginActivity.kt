package com.hulibuld.healthhub

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * 小米登录窗口：加载小米账号登录页，登录后从 Cookie 里抓 userId / passToken 回传。
 * 只用于取得同步凭证，不做其它网页展示。
 */
class MiLoginActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CookieManager.getInstance().setAcceptCookie(true)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.loadsImagesAutomatically = true
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                checkCookies()
            }
        }
        setContentView(web)
        web.loadUrl("https://account.xiaomi.com/pass/serviceLogin?sid=miothealth&_locale=zh_CN&_snsNone=true")
    }

    private fun checkCookies() {
        val cm = CookieManager.getInstance()
        val cookies = listOfNotNull(
            cm.getCookie("https://account.xiaomi.com"),
            cm.getCookie("https://xiaomi.com"),
            cm.getCookie("https://mi.com"),
            cm.getCookie("https://hlth.io.mi.com")
        ).joinToString("; ")
        val uid = pick(cookies, "userId") ?: pick(cookies, "cUserId")
        val pass = pick(cookies, "passToken")
        if (!uid.isNullOrBlank() && !pass.isNullOrBlank()) {
            setResult(RESULT_OK, Intent().putExtra("userId", uid).putExtra("passToken", pass))
            finish()
        }
    }

    private fun pick(cookie: String, name: String): String? {
        val m = Regex("(?:^|;\\s*)" + Regex.escape(name) + "=([^;]+)").find(cookie)
        return m?.groupValues?.get(1)
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}

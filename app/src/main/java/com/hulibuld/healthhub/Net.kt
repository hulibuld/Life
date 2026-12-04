package com.hulibuld.healthhub

import java.net.HttpURLConnection
import java.net.URL

object Net {
    fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "GET"; c.connectTimeout = 20000; c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "Life/1.0")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        val code = c.responseCode
        val ins = if (code in 200..299) c.inputStream else c.errorStream
        return ins?.bufferedReader()?.use { it.readText() } ?: ""
    }
    fun postJson(url: String, headers: Map<String, String>, body: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 20000; c.readTimeout = 60000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", "Life/1.0")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val ins = if (code in 200..299) c.inputStream else c.errorStream
        return code to (ins?.bufferedReader()?.use { it.readText() } ?: "")
    }
}

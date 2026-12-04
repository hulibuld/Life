package com.hulibuld.healthhub

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 专注时长的本地账本：按日期累计秒数，健康/统计页从这里读。
 * 只写本机 SharedPreferences，不上传。
 */
object FocusStore {
    private const val NAME = "focus_ledger"
    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    private fun fmt() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun todayKey(): String = fmt().format(Date())

    fun addSeconds(ctx: Context, sec: Int) {
        if (sec <= 0) return
        val k = todayKey()
        val cur = sp(ctx).getInt(k, 0)
        sp(ctx).edit().putInt(k, cur + sec).apply()
    }

    fun secondsOf(ctx: Context, date: String): Int = sp(ctx).getInt(date, 0)
    fun minutesOf(ctx: Context, date: String): Int = (secondsOf(ctx, date) + 30) / 60
    fun todayMinutes(ctx: Context): Int = minutesOf(ctx, todayKey())

    /** 近 days 天，按日期升序：[("2026-12-01", 25), ...] */
    fun recent(ctx: Context, days: Int): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>(days)
        for (i in days - 1 downTo 0) {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_MONTH, -i)
            val d = fmt().format(c.time)
            out.add(d to minutesOf(ctx, d))
        }
        return out
    }

    fun totalLast(ctx: Context, days: Int): Int = recent(ctx, days).sumOf { it.second }
}

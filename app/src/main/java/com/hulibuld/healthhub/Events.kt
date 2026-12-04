package com.hulibuld.healthhub

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/**
 * 使用时长 / 待机停留时长统计（按天）。
 * 停得越久，成长加成越高、触发事件越频繁、好事概率越大。
 */
object Engagement {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("engage", Context.MODE_PRIVATE)

    fun ensureDay(ctx: Context) {
        val t = FocusStore.todayKey()
        val s = sp(ctx)
        if (s.getString("date", "") != t) {
            s.edit().putString("date", t)
                .putInt("activeSec", 0).putInt("focusSec", 0)
                .putFloat("lastW", 0f).putInt("consecBad", 0).putInt("dayCount", 0).apply()
        }
    }

    fun addActive(ctx: Context, sec: Int) {
        if (sec <= 0) return
        ensureDay(ctx); val s = sp(ctx)
        s.edit().putInt("activeSec", s.getInt("activeSec", 0) + sec).apply()
    }

    fun addFocus(ctx: Context, sec: Int) {
        if (sec <= 0) return
        ensureDay(ctx); val s = sp(ctx)
        s.edit().putInt("focusSec", s.getInt("focusSec", 0) + sec).apply()
    }

    fun secs(ctx: Context): Pair<Int, Int> {
        ensureDay(ctx); val s = sp(ctx)
        return s.getInt("activeSec", 0) to s.getInt("focusSec", 0)
    }
}

data class EventOption(val label: String, val delta: Int, val result: String)
data class GameEvent(val iconKey: String, val title: String, val desc: String, val good: Boolean, val options: List<EventOption>)

/** 事件图标：用 Material 矢量图标，稳定、跨机型一致。 */
object EventIcons {
    fun of(key: String): ImageVector = when (key) {
        "inspire" -> Icons.Filled.Bolt
        "persist" -> Icons.Filled.FitnessCenter
        "early" -> Icons.Filled.Bedtime
        "praise" -> Icons.Filled.ThumbUp
        "goal" -> Icons.Filled.Flag
        "sit" -> Icons.Filled.AccessTime
        "night" -> Icons.Filled.NightsStay
        "down" -> Icons.Filled.TrendingDown
        "distract" -> Icons.Filled.Smartphone
        "rest" -> Icons.Filled.Spa
        "work" -> Icons.Filled.Work
        "friend" -> Icons.Filled.Groups
        "merchant" -> Icons.Filled.Storefront
        "secret" -> Icons.Filled.Explore
        "reward" -> Icons.Filled.EmojiEvents
        else -> Icons.Filled.Star
    }
}

object Events {

    private val goodPool = listOf(
        GameEvent("inspire", "灵感时刻", "你在专注里进入了心流，再冲一段？", true,
            listOf(EventOption("再专注 15 分钟", 12, "又推进了一截"), EventOption("先歇一会", 4, "见好就收"))),
        GameEvent("secret", "发现一处秘境", "前面像是没走过的路，进去淬炼一下？", true,
            listOf(EventOption("进去", 18, "淬炼有成，收获不小"), EventOption("下次再说", 3, "稳妥为上"))),
        GameEvent("merchant", "路边货郎", "货郎说积分能换点好东西，换不换？", true,
            listOf(EventOption("换一份能量", 10, "提神醒脑"), EventOption("算了", 2, "省着点"))),
        GameEvent("praise", "被人看见", "有人注意到你今天的坚持，给你点了个赞。", true,
            listOf(EventOption("收下这份肯定", 8, "心里一暖"), EventOption("继续低调", 5, "继续走"))),
        GameEvent("early", "早睡红利", "昨晚睡得踏实，今晚怎么安排？", true,
            listOf(EventOption("继续早睡", 12, "养回状态"), EventOption("放纵一晚", -5, "明天可能困"))),
        GameEvent("goal", "小小突破", "状态在线，突破了一个小目标。", true,
            listOf(EventOption("乘胜追击", 14, "劲头更足"), EventOption("稳一稳", 6, "不冒进")))
    )

    private val badPool = listOf(
        GameEvent("sit", "久坐提醒", "你坐着太久了，起来动一动？", false,
            listOf(EventOption("起来走 3 分钟", 6, "气血顺了"), EventOption("继续坐着", -10, "腰更僵"))),
        GameEvent("night", "熬夜账单", "作息有点乱，今晚补不补？", false,
            listOf(EventOption("今晚补觉", 4, "缓回来一些"), EventOption("继续熬", -12, "越熬越虚"))),
        GameEvent("down", "状态回落", "今天状态偏平，调不调整？", false,
            listOf(EventOption("喝口水歇 5 分钟", 3, "回点神"), EventOption("硬扛", -8, "更疲惫"))),
        GameEvent("distract", "分心一刻", "注意力被带走了一会儿。", false,
            listOf(EventOption("收心继续", 2, "拉回来"), EventOption("再刷一会儿", -9, "更散")))
    )

    private fun sp(ctx: Context) = ctx.getSharedPreferences("engage", Context.MODE_PRIVATE)

    fun maybeTrigger(ctx: Context, prefs: Prefs): GameEvent? {
        Engagement.ensureDay(ctx)
        val s = sp(ctx)
        val (_, f) = Engagement.secs(ctx)
        // 只有真的在待机专注里待过才有事件；单纯开着 App 不算
        if (f < 90) return null
        val count = s.getInt("dayCount", 0)
        if (count >= 4) return null
        var thr = s.getFloat("thr", 0f)
        if (thr <= 0f) { thr = (6 + Random.nextInt(5)).toFloat(); s.edit().putFloat("thr", thr).apply() }
        val weighted = (f / 60.0) * 2.0
        val last = s.getFloat("lastW", 0f)
        if (weighted - last < thr) return null
        s.edit().putFloat("lastW", weighted.toFloat()).putFloat("thr", (6 + Random.nextInt(6)).toFloat()).apply()

        val consec = s.getInt("consecBad", 0)
        val goodProb = (0.5 + weighted * 0.004).coerceAtMost(0.8)
        var ev = EventGen.next(ctx, prefs)
        // 保底：连续 3 个坏事件后，下一个必为好事
        if (consec >= 3 && (ev == null || !ev.good)) ev = goodPool.random()
        if (ev == null) ev = if (Random.nextDouble() < goodProb) goodPool.random() else badPool.random()

        s.edit().putInt("consecBad", if (ev.good) 0 else consec + 1).putInt("dayCount", count + 1).apply()
        return ev
    }

    /** 用户选定后结算成长值。 */
    fun resolve(ctx: Context, delta: Int) {
        val g = ctx.getSharedPreferences("growth", Context.MODE_PRIVATE)
        val today = FocusStore.todayKey()
        var v = if (g.getString("eventXpDate", "") == today) g.getLong("eventXp", 0L) else 0L
        v += delta
        g.edit().putString("eventXpDate", today).putLong("eventXp", v).apply()
    }
}

/**
 * 结合用户近况生成个性化事件（需已配 Key）。
 * 省 token：一批生成 4 条缓存复用；最多 6 小时生成一次；提示词与输出都压到最短。
 */
object EventGen {
    private const val SYS = "你是生活事件生成器。只输出JSON数组，不解释。"
    private fun sp(ctx: Context) = ctx.getSharedPreferences("events2", Context.MODE_PRIVATE)

    fun next(ctx: Context, prefs: Prefs): GameEvent? {
        if (prefs.apiKey.isBlank()) return null
        val s = sp(ctx)
        val arr = try { JSONArray(s.getString("cache", "[]")) } catch (e: Exception) { JSONArray() }
        if (arr.length() > 0) {
            val first = arr.optJSONObject(0) ?: return null
            val rest = JSONArray(); for (i in 1 until arr.length()) rest.put(arr.get(i))
            s.edit().putString("cache", rest.toString()).apply()
            return fromJson(first)
        }
        val now = System.currentTimeMillis()
        if (now - s.getLong("lastGen", 0L) < 6 * 3600_000L) return null
        s.edit().putLong("lastGen", now).apply()

        val digest = digest(prefs)
        val txt = try {
            ChatApi.quick(prefs, SYS, userPrompt(digest), 260)
        } catch (e: Exception) { return null }
        val list = parse(txt)
        if (list.isEmpty()) return null
        val rest = JSONArray(); for (i in 1 until list.size) rest.put(toJson(list[i]))
        s.edit().putString("cache", rest.toString()).apply()
        return list[0]
    }

    private fun digest(prefs: Prefs): String {
        val tasks = prefs.tasks().take(4).joinToString("、") { it.title }
        val chat = prefs.chatDigest.take(60)
        return buildString {
            append(prefs.name)
            if (tasks.isNotBlank()) { append("；在做："); append(tasks) }
            if (chat.isNotBlank()) { append("；最近说："); append(chat) }
        }.take(180)
    }

    private fun userPrompt(d: String): String =
        d + "\n--\n按此近况生成2件生活小事（一件带好坏两选一，一件普通）。只输出JSON数组，元素{i,t,d,g,o}：" +
            "i取自[inspire,persist,early,praise,goal,sit,night,down,distract,rest,work,friend,merchant,secret,reward]，" +
            "t≤6字，d≤18字，g=1好/0坏；o为两项[{l:选项≤5字,dd:整数-12~15,r:结果≤12字}]。不要多余文字。"

    private fun parse(txt: String): List<GameEvent> {
        val start = txt.indexOf('['); val end = txt.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val out = mutableListOf<GameEvent>()
        try {
            val arr = JSONArray(txt.substring(start, end + 1))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ev = fromJson(o) ?: continue
                if (ev.options.size >= 1) out.add(ev)
            }
        } catch (_: Exception) { }
        return out
    }

    private fun fromJson(o: JSONObject): GameEvent? {
        val title = o.optString("t", "").ifBlank { return null }
        val opts = mutableListOf<EventOption>()
        val oa = o.optJSONArray("o") ?: JSONArray()
        for (j in 0 until oa.length()) {
            val oo = oa.optJSONObject(j) ?: continue
            opts.add(EventOption(oo.optString("l", "好"), oo.optInt("dd", 0), oo.optString("r", "")))
        }
        if (opts.isEmpty()) opts.add(EventOption("知道了", 0, ""))
        val goodV = o.opt("g")
        val good = when (goodV) { is Boolean -> goodV; is Number -> goodV.toInt() != 0; else -> true }
        return GameEvent(o.optString("i", "reward"), title, o.optString("d", ""), good, opts)
    }

    private fun toJson(ev: GameEvent): JSONObject {
        val oa = JSONArray()
        ev.options.forEach { oa.put(JSONObject().put("l", it.label).put("dd", it.delta).put("r", it.result)) }
        return JSONObject().put("i", ev.iconKey).put("t", ev.title).put("d", ev.desc)
            .put("g", if (ev.good) 1 else 0).put("o", oa)
    }
}

/** 事件弹窗：Material 3 规范。选完在同一张卡切到「结果态」，约 1.8 秒后自动关。 */
@Composable
fun EventDialog(ev: GameEvent, onPick: (EventOption) -> Unit) {
    var result by remember { mutableStateOf<EventOption?>(null) }
    var done by remember { mutableStateOf(false) }
    fun finish() { val r = result ?: return; if (!done) { done = true; onPick(r) } }
    LaunchedEffect(result) { if (result != null) { kotlinx.coroutines.delay(1800); finish() } }

    Dialog(onDismissRequest = { if (result == null) result = ev.options.first() else finish() }) {
        var appear by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { appear = true }
        val sc by animateFloatAsState(
            if (appear) 1f else 0.82f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "pop"
        )
        val accent = if (ev.good) Color(0xFF3E6BFF) else Color(0xFFFF7A45)
        val accent2 = if (ev.good) Color(0xFF2AD1C9) else Color(0xFFFFB020)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 24.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp)
                .graphicsLayer { scaleX = sc; scaleY = sc; alpha = sc }
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val r = result
                if (r == null) {
                    // —— 选择态 ——
                    Box(
                        Modifier.size(64.dp).clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(accent, accent2))),
                        contentAlignment = Alignment.Center
                    ) { Icon(EventIcons.of(ev.iconKey), null, Modifier.size(32.dp), tint = Color.White) }
                    Spacer(Modifier.height(16.dp))
                    Text(ev.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    if (ev.desc.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(ev.desc, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(20.dp))
                    ev.options.forEachIndexed { i, opt ->
                        val label = "${opt.label}　${if (opt.delta >= 0) "+" else ""}${opt.delta}"
                        if (i == 0) {
                            Button(onClick = { result = opt }, modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text(label, fontSize = 15.sp) }
                        } else {
                            OutlinedButton(onClick = { result = opt }, modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(14.dp)) { Text(label, fontSize = 15.sp) }
                        }
                        if (i < ev.options.size - 1) Spacer(Modifier.height(8.dp))
                    }
                } else {
                    // —— 结果态 ——
                    val good = r.delta >= 0
                    Box(
                        Modifier.size(64.dp).clip(CircleShape)
                            .background(if (good) Color(0xFF30B15A) else Color(0xFFFF7A45)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (good) Icons.Filled.CheckCircle else Icons.Filled.Info, null, Modifier.size(34.dp), tint = Color.White)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(if (good) "已记录" else "注意了", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(r.result.ifBlank { ev.title }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text("${if (r.delta >= 0) "+" else ""}${r.delta} 成长值", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                        color = if (good) Color(0xFF30B15A) else Color(0xFFFF453A))
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp)) { Text("完成", fontSize = 15.sp) }
                }
            }
        }
    }
}

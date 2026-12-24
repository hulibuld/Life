package com.hulibuld.healthhub.data.remote.xiaomi;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 小米运动健康（Mi Fitness）云端直连：登录 + RC4 签名请求 + 拉数 + 聚合。
 * 纯 JVM 实现（不依赖 Android SDK），可在桌面 JDK 上直接跑通验证，
 * 原生直接调用（MainActivity 内协程执行）。
 *
 * 协议移植自 dsh-mihealthlink 的 mi_fitness_data_bridge（Python）。
 */
public class XiaomiCloud {

    static final String LOGIN_PREFIX = "&&&START&&&";
    static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Mobile";

    /* ---------------- 会话 ---------------- */
    public static class Session {
        public String cookies = "";
        public byte[] ssecurity;
        public String userId;
        public String passToken;
        public String region;
    }

    /* ---------------- 对外入口 ---------------- */
    /** 同步最近 days 天，返回 JSON：{ok, msg, userId, passToken, counts, snapshot} */
    public static String sync(String userId, String passToken, String region, int days) {
        try {
            if (region == null || region.isEmpty()) region = "cn";
            Session s = login(userId, passToken, region);
            String snap = buildSnapshot(s, days);
            StringBuilder out = new StringBuilder();
            out.append("{\"ok\":true,\"userId\":").append(jstr(s.userId))
               .append(",\"passToken\":").append(jstr(s.passToken))
               .append(",\"snapshot\":").append(snap).append("}");
            return out.toString();
        } catch (Throwable e) {
            String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return "{\"ok\":false,\"msg\":" + jstr(m) + "}";
        }
    }

    /* ---------------- 登录 ---------------- */
    public static Session login(String userId, String passToken, String region) throws Exception {
        Session s = new Session();
        s.region = region;
        String loginUrl = "https://account.xiaomi.com/pass/serviceLogin?_json=true&sid=miothealth";
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Cookie", "userId=" + userId + "; passToken=" + passToken);
        h.put("User-Agent", UA);
        HttpResp r = httpGet(loginUrl, h, false);
        String text = r.body;
        if (!text.startsWith(LOGIN_PREFIX)) throw new Exception("小米登录返回异常（可能 token 过期）");
        Object parsed = Json.parse(text.substring(LOGIN_PREFIX.length()));
        if (!(parsed instanceof Map)) throw new Exception("小米登录返回格式错误");
        Map<?, ?> p = (Map<?, ?>) parsed;
        String newPass = str(p.get("passToken"));
        String newUser = str(p.get("userId"));
        String ssecB64 = str(p.get("ssecurity"));
        String location = str(p.get("location"));
        if (newPass == null || newUser == null || ssecB64 == null || location == null || location.isEmpty())
            throw new Exception("小米登录缺少必要字段（token 可能已失效，请重新登录）");
        if (!location.startsWith("https://") || !(host(location).endsWith("xiaomi.com") || host(location).endsWith("mi.com")))
            throw new Exception("登录跳转地址不可信");
        s.ssecurity = Base64.getDecoder().decode(ssecB64);
        s.userId = newUser;
        s.passToken = newPass;

        // 跟随 location 拿 serviceToken cookie（不自动跳转）
        HttpResp redir = httpGet(location, null, false);
        StringBuilder ck = new StringBuilder();
        boolean hasService = false;
        for (Map.Entry<String, List<String>> e : redir.headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie")) {
                for (String v : e.getValue()) {
                    String first = v.split(";", 2)[0];
                    if (first.startsWith("serviceToken=") && first.length() > "serviceToken=".length()) hasService = true;
                    if (ck.length() > 0) ck.append("; ");
                    ck.append(first);
                }
            }
        }
        if (!hasService) throw new Exception("登录未拿到 serviceToken（token 可能无效）");
        s.cookies = ck.toString();
        return s;
    }

    /* ---------------- 签名请求 ---------------- */
    static Map<String, Object> signedPost(Session s, String baseUrl, String apiPath, Map<String, Object> payload) throws Exception {
        String dataJson = Json.write(payload);
        byte[] nonce = genNonce();
        byte[] signedNonce = sha256(concat(s.ssecurity, nonce));

        Map<String, String> form = new LinkedHashMap<>();
        form.put("data", dataJson);
        form.put("rc4_hash__", genSignature("POST", apiPath, form, signedNonce));

        Map<String, String> enc = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : form.entrySet()) {
            enc.put(e.getKey(), Base64.getEncoder().encodeToString(rc4(signedNonce, e.getValue().getBytes(StandardCharsets.UTF_8))));
        }
        enc.put("signature", genSignature("POST", apiPath, enc, signedNonce));
        enc.put("_nonce", Base64.getEncoder().encodeToString(nonce));

        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : enc.entrySet()) {
            if (body.length() > 0) body.append("&");
            body.append(URLEncoder.encode(e.getKey(), "UTF-8")).append("=").append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Cookie", s.cookies);
        h.put("Content-Type", "application/x-www-form-urlencoded");
        h.put("User-Agent", UA);
        HttpResp r = httpPost(baseUrl + apiPath, h, body.toString());
        if (r.code < 200 || r.code >= 300) {
            if (r.code == 401 || r.code == 403) throw new Exception("认证失败(" + r.code + ")，请重新登录");
            throw new Exception("请求失败 HTTP " + r.code);
        }
        byte[] plain = rc4(signedNonce, Base64.getDecoder().decode(r.body.trim()));
        Object o = Json.parse(new String(plain, StandardCharsets.UTF_8));
        if (!(o instanceof Map)) throw new Exception("响应格式错误");
        Map<?, ?> body2 = (Map<?, ?>) o;
        Object code = body2.get("code");
        long codeN = toLong(code, -1);
        if (codeN != 0) {
            String msg = str(body2.get("message"));
            if (codeN == 401 || codeN == 70016 || (msg != null && msg.toLowerCase().contains("auth")))
                throw new Exception("认证失败，请重新登录小米账号");
            throw new Exception("小米返回错误：" + (msg == null ? String.valueOf(codeN) : msg));
        }
        Object result = body2.get("result");
        return result instanceof Map ? (Map<String, Object>) result : new LinkedHashMap<>();
    }

    static List<Map<String, Object>> fetchKey(Session s, String key, long startSec, long endSec) throws Exception {
        String baseUrl = "cn".equals(s.region) || s.region.isEmpty() ? "https://hlth.io.mi.com" : "https://" + s.region + ".hlth.io.mi.com";
        List<Map<String, Object>> out = new ArrayList<>();
        String nextKey = null;
        int guard = 0;
        while (true) {
            if (++guard > 200) break;
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("start_time", startSec);
            payload.put("end_time", endSec);
            payload.put("key", key);
            if (nextKey != null) payload.put("next_key", nextKey);
            Map<String, Object> result = signedPost(s, baseUrl, "/app/v1/data/get_fitness_data_by_time", payload);
            Object dl = result.get("data_list");
            if (dl instanceof List) {
                for (Object it : (List<?>) dl) if (it instanceof Map) out.add((Map<String, Object>) it);
            }
            boolean hasMore = truthy(result.get("has_more"));
            String nk = str(result.get("next_key"));
            if (!hasMore || nk == null || nk.isEmpty()) break;
            nextKey = nk;
        }
        return out;
    }

    /* ---------------- 聚合为快照 ---------------- */
    static String buildSnapshot(Session s, int days) throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(Math.max(1, days) - 1);
        long startSec = start.atStartOfDay().toEpochSecond(ZoneOffset.ofHours(8));
        long endSec = today.atTime(23, 59, 59).toEpochSecond(ZoneOffset.ofHours(8));

        // 按日期聚合
        TreeMap<String, DayAgg> byDate = new TreeMap<>();

        // steps（按分钟去重取最大再日汇总）
        try {
            List<Map<String, Object>> items = fetchKey(s, "steps", startSec, endSec);
            Map<String, Map<String, long[]>> perMin = new LinkedHashMap<>(); // date -> hm -> [steps, dist, cal]
            for (Map<String, Object> it : items) {
                try {
                    Map<?, ?> v = asMap(it.get("value"));
                    long t = toLong(it.get("time"), 0);
                    int zoff = (int) toLong(it.get("zone_offset"), 28800);
                    if (t <= 0 || v == null) continue;
                    OffsetDateTime dt = Instant.ofEpochSecond(t).atOffset(ZoneOffset.ofTotalSeconds(zoff));
                    String d = dt.toLocalDate().toString();
                    String hm = String.format("%02d:%02d", dt.getHour(), dt.getMinute());
                    long steps = toLong(v.get("steps"), 0);
                    long dist = toLong(v.get("distance"), 0);
                    long cal = toLong(v.get("calories"), 0);
                    Map<String, long[]> m = perMin.computeIfAbsent(d, k -> new LinkedHashMap<>());
                    long[] cur = m.get(hm);
                    if (cur == null || steps > cur[0]) m.put(hm, new long[]{steps, dist, cal});
                } catch (Exception ignore) {}
            }
            for (Map.Entry<String, Map<String, long[]>> e : perMin.entrySet()) {
                long steps = 0, dist = 0, cal = 0;
                for (long[] v : e.getValue().values()) { steps += v[0]; dist += v[1]; cal += v[2]; }
                DayAgg a = byDate.computeIfAbsent(e.getKey(), k -> new DayAgg());
                a.steps = steps; a.dist = dist; a.activeKcal = cal;
            }
        } catch (Exception ignore) {}

        // sleep（取当天主睡：最长一段）
        try {
            List<Map<String, Object>> items = fetchKey(s, "sleep", startSec, endSec);
            Map<String, Map<?, ?>> mainSleep = new LinkedHashMap<>();
            Map<String, Long> mainDur = new LinkedHashMap<>();
            for (Map<String, Object> it : items) {
                Map<?, ?> v = asMap(it.get("value"));
                if (v == null) continue;
                long bedtime = toLong(v.get("bedtime"), 0);
                long wake = toLong(v.get("device_wake_up_time"), 0);
                if (wake <= 0) wake = toLong(it.get("time"), 0);
                if (bedtime <= 0 || wake <= bedtime) continue;
                long durMin = (wake - bedtime) / 60;
                if (durMin < 20) continue;
                int zoff = (int) toLong(it.get("zone_offset"), 28800);
                String d = Instant.ofEpochSecond(bedtime).atOffset(ZoneOffset.ofTotalSeconds(zoff)).toLocalDate().toString();
                Long prev = mainDur.get(d);
                if (prev == null || durMin > prev) { mainDur.put(d, durMin); mainSleep.put(d, v); }
            }
            for (Map.Entry<String, Long> e : mainDur.entrySet()) {
                Map<?, ?> v = mainSleep.get(e.getKey());
                long dur = e.getValue();
                long deep = toLong(v.get("sleep_deep_duration"), 0);
                long light = toLong(v.get("sleep_light_duration"), 0);
                long rem = toLong(v.get("sleep_rem_duration"), 0);
                long awake = toLong(v.get("sleep_awake_duration"), 0);
                double deepRatio = dur > 0 ? Math.min(1.0, (double) deep / dur) : 0;
                int score = (int) Math.round(Math.min(100, (Math.min(1.0, (double) dur / 480.0) * 70) + deepRatio * 30));
                DayAgg a = byDate.computeIfAbsent(e.getKey(), k -> new DayAgg());
                a.sleepMin = dur; a.deep = deep; a.light = light; a.rem = rem; a.awake = awake; a.sleepScore = score;
                a.hrAvgSleep = toLong(v.get("avg_hr"), 0);
            }
        } catch (Exception ignore) {}

        // heart_rate（日聚合）
        try {
            List<Map<String, Object>> items = fetchKey(s, "heart_rate", startSec, endSec);
            Map<String, long[]> agg = new LinkedHashMap<>(); // date -> [sum,min,max,count]
            for (Map<String, Object> it : items) {
                Map<?, ?> v = asMap(it.get("value"));
                if (v == null) continue;
                long bpm = toLong(v.get("bpm"), 0);
                if (bpm <= 0) continue;
                long t = toLong(it.get("time"), 0);
                int zoff = (int) toLong(it.get("zone_offset"), 28800);
                String d = Instant.ofEpochSecond(t).atOffset(ZoneOffset.ofTotalSeconds(zoff)).toLocalDate().toString();
                long[] a = agg.computeIfAbsent(d, k -> new long[]{0, Long.MAX_VALUE, 0, 0});
                a[0] += bpm; if (bpm < a[1]) a[1] = bpm; if (bpm > a[2]) a[2] = bpm; a[3]++;
            }
            for (Map.Entry<String, long[]> e : agg.entrySet()) {
                long[] a = e.getValue();
                DayAgg da = byDate.computeIfAbsent(e.getKey(), k -> new DayAgg());
                da.hrAvg = a[3] > 0 ? Math.round((double) a[0] / a[3]) : 0;
                da.hrMin = a[1] == Long.MAX_VALUE ? 0 : a[1];
                da.hrMax = a[2];
            }
        } catch (Exception ignore) {}

        // stress
        try {
            List<Map<String, Object>> items = fetchKey(s, "stress", startSec, endSec);
            Map<String, long[]> agg = new LinkedHashMap<>();
            for (Map<String, Object> it : items) {
                Map<?, ?> v = asMap(it.get("value"));
                if (v == null) continue;
                long sv = toLong(v.get("stress"), 0);
                long t = toLong(it.get("time"), 0);
                int zoff = (int) toLong(it.get("zone_offset"), 28800);
                String d = Instant.ofEpochSecond(t).atOffset(ZoneOffset.ofTotalSeconds(zoff)).toLocalDate().toString();
                long[] a = agg.computeIfAbsent(d, k -> new long[]{0, 0}); a[0] += sv; a[1]++;
            }
            for (Map.Entry<String, long[]> e : agg.entrySet()) {
                long[] a = e.getValue();
                DayAgg da = byDate.computeIfAbsent(e.getKey(), k -> new DayAgg());
                da.stress = a[1] > 0 ? Math.round((double) a[0] / a[1]) : 0;
            }
        } catch (Exception ignore) {}

        // spo2
        try {
            List<Map<String, Object>> items = fetchKey(s, "spo2", startSec, endSec);
            Map<String, long[]> agg = new LinkedHashMap<>();
            for (Map<String, Object> it : items) {
                Map<?, ?> v = asMap(it.get("value"));
                if (v == null) continue;
                long sv = toLong(v.get("spo2"), 0);
                long t = toLong(it.get("time"), 0);
                int zoff = (int) toLong(it.get("zone_offset"), 28800);
                String d = Instant.ofEpochSecond(t).atOffset(ZoneOffset.ofTotalSeconds(zoff)).toLocalDate().toString();
                long[] a = agg.computeIfAbsent(d, k -> new long[]{0, 0}); a[0] += sv; a[1]++;
            }
            for (Map.Entry<String, long[]> e : agg.entrySet()) {
                long[] a = e.getValue();
                DayAgg da = byDate.computeIfAbsent(e.getKey(), k -> new DayAgg());
                da.spo2 = a[1] > 0 ? Math.round((double) a[0] / a[1]) : 0;
            }
        } catch (Exception ignore) {}

        // weight / body（有测量才更新）
        StringBuilder body = new StringBuilder("[");
        boolean bodyHas = false;
        double latestWeight = 0;
        try {
            List<Map<String, Object>> items = fetchKey(s, "weight", startSec, endSec);
            for (Map<String, Object> it : items) {
                Map<?, ?> v = asMap(it.get("value"));
                if (v == null) continue;
                double w = toDbl(v.get("weight"), 0);
                if (w <= 0) continue;
                long t = toLong(it.get("time"), 0);
                int zoff = (int) toLong(it.get("zone_offset"), 28800);
                String d = Instant.ofEpochSecond(t).atOffset(ZoneOffset.ofTotalSeconds(zoff)).toLocalDate().toString();
                if (bodyHas) body.append(",");
                bodyHas = true;
                latestWeight = w;
                body.append("{\"date\":").append(jstr(d)).append(",\"weight\":").append(num(w))
                    .append(",\"bmi\":").append(num(toDbl(v.get("bmi"), 0)))
                    .append(",\"fat\":").append(num(toDbl(v.get("body_fat"), 0)))
                    .append(",\"muscle\":").append(num(toDbl(v.get("muscle"), 0)))
                    .append(",\"water\":").append(num(toDbl(v.get("water"), 0)))
                    .append(",\"visceral\":").append(num(toDbl(v.get("visceral_fat"), 0)))
                    .append(",\"bmr\":").append((long) toDbl(v.get("bmr"), 0)).append("}");
            }
        } catch (Exception ignore) {}
        body.append("]");

        // 组装 timeline
        StringBuilder tl = new StringBuilder("[");
        boolean first = true;
        for (Map.Entry<String, DayAgg> e : byDate.entrySet()) {
            DayAgg a = e.getValue();
            if (a.isEmpty()) continue;
            if (!first) tl.append(",");
            first = false;
            tl.append("{\"date\":").append(jstr(e.getKey()));
            field(tl, "steps", a.steps);
            field(tl, "dist", a.dist);
            field(tl, "active_kcal", a.activeKcal);
            field(tl, "sleep_min", a.sleepMin);
            field(tl, "sleep_score", a.sleepScore);
            field(tl, "deep", a.deep);
            field(tl, "light", a.light);
            field(tl, "rem", a.rem);
            field(tl, "hr_avg", a.hrAvg);
            field(tl, "hr_min", a.hrMin);
            field(tl, "hr_max", a.hrMax);
            field(tl, "spo2", a.spo2);
            field(tl, "stress", a.stress);
            tl.append("}");
        }
        tl.append("]");

        int activityDays = 0, sleepSessions = 0, hrDays = 0;
        for (DayAgg a : byDate.values()) { if (a.steps > 0) activityDays++; if (a.sleepMin > 0) sleepSessions++; if (a.hrAvg > 0) hrDays++; }

        StringBuilder snap = new StringBuilder();
        snap.append("{\"generated_at\":").append(jstr(Instant.now().toString()))
            .append(",\"source\":\"Mi Fitness (cn) · 端上实时同步\"")
            .append(",\"user\":{\"region\":").append(jstr(s.region)).append("}")
            .append(",\"range\":{\"start\":").append(jstr(byDate.isEmpty() ? null : byDate.firstKey()))
            .append(",\"end\":").append(jstr(byDate.isEmpty() ? null : byDate.lastKey())).append("}")
            .append(",\"counts\":{\"activity_days\":").append(activityDays)
            .append(",\"sleep_sessions\":").append(sleepSessions)
            .append(",\"workouts\":0,\"body_measurements\":").append(bodyHas ? "1" : "0")
            .append(",\"hr_days\":").append(hrDays).append("}")
            .append(",\"latest\":{\"weight\":").append(latestWeight > 0 ? num(latestWeight) : "null").append("}")
            .append(",\"timeline\":").append(tl)
            .append(",\"workouts\":[]")
            .append(",\"body\":").append(body)
            .append("}");
        return snap.toString();
    }

    static class DayAgg {
        long steps = 0, dist = 0, activeKcal = 0;
        long sleepMin = 0; Integer sleepScore = null; long deep = 0, light = 0, rem = 0, awake = 0;
        long hrAvg = 0, hrMin = 0, hrMax = 0, hrAvgSleep = 0;
        long spo2 = 0, stress = -1;
        boolean isEmpty() { return steps == 0 && sleepMin == 0 && hrAvg == 0 && spo2 == 0 && stress < 0 && activeKcal == 0; }
    }

    static void field(StringBuilder b, String k, long v) { if (v > 0) b.append(",\"").append(k).append("\":").append(v); }
    static void field(StringBuilder b, String k, Integer v) { if (v != null) b.append(",\"").append(k).append("\":").append(v.intValue()); }

    /* ---------------- 加密原语 ---------------- */
    static byte[] rc4(byte[] key, byte[] data) {
        int[] s = new int[256];
        for (int i = 0; i < 256; i++) s[i] = i;
        int j = 0;
        for (int i = 0; i < 256; i++) {
            j = (j + s[i] + (key[i % key.length] & 0xff)) & 0xff;
            int t = s[i]; s[i] = s[j]; s[j] = t;
        }
        int i = 0; j = 0;
        byte[] out = new byte[data.length];
        for (int k = 0; k < 1024; k++) { i = (i + 1) & 0xff; j = (j + s[i]) & 0xff; int t = s[i]; s[i] = s[j]; s[j] = t; }
        for (int n = 0; n < data.length; n++) {
            i = (i + 1) & 0xff; j = (j + s[i]) & 0xff; int t = s[i]; s[i] = s[j]; s[j] = t;
            int kk = s[(s[i] + s[j]) & 0xff];
            out[n] = (byte) (data[n] ^ kk);
        }
        return out;
    }

    static byte[] sha256(byte[] b) throws Exception { return MessageDigest.getInstance("SHA-256").digest(b); }
    static byte[] sha1(byte[] b) throws Exception { return MessageDigest.getInstance("SHA-1").digest(b); }

    static byte[] genNonce() {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce); // first 8 random
        long minute = System.currentTimeMillis() / 1000 / 60;
        nonce[8] = (byte) ((minute >> 24) & 0xff);
        nonce[9] = (byte) ((minute >> 16) & 0xff);
        nonce[10] = (byte) ((minute >> 8) & 0xff);
        nonce[11] = (byte) (minute & 0xff);
        return nonce;
    }

    static String genSignature(String method, String path, Map<String, String> values, byte[] signedNonce) throws Exception {
        StringBuilder base = new StringBuilder();
        base.append(method).append("&").append(path).append("&data=").append(values.get("data"));
        if (values.containsKey("rc4_hash__")) base.append("&rc4_hash__=").append(values.get("rc4_hash__"));
        base.append("&").append(Base64.getEncoder().encodeToString(signedNonce));
        return Base64.getEncoder().encodeToString(sha1(base.toString().getBytes(StandardCharsets.UTF_8)));
    }

    static byte[] concat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    /* ---------------- HTTP ---------------- */
    static class HttpResp { int code; Map<String, List<String>> headers; String body; }

    static HttpResp httpGet(String url, Map<String, String> headers, boolean follow) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("GET");
        c.setInstanceFollowRedirects(follow);
        c.setConnectTimeout(20000);
        c.setReadTimeout(40000);
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        HttpResp r = new HttpResp();
        r.code = c.getResponseCode();
        r.headers = c.getHeaderFields();
        InputStream is = (r.code >= 200 && r.code < 300) ? c.getInputStream() : c.getErrorStream();
        r.body = readAll(is);
        return r;
    }

    static HttpResp httpPost(String url, Map<String, String> headers, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(40000);
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
        HttpResp r = new HttpResp();
        r.code = c.getResponseCode();
        r.headers = c.getHeaderFields();
        InputStream is = (r.code >= 200 && r.code < 300) ? c.getInputStream() : c.getErrorStream();
        r.body = readAll(is);
        return r;
    }

    static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    /* ---------------- 小工具 ---------------- */
    static String host(String url) {
        try { return new URL(url).getHost().toLowerCase(); } catch (Exception e) { return ""; }
    }

    static boolean truthy(Object o) {
        if (o == null) return false;
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return ((Number) o).longValue() != 0;
        return "true".equals(String.valueOf(o));
    }

    @SuppressWarnings("unchecked")
    static Map<?, ?> asMap(Object o) {
        if (o instanceof Map) return (Map<?, ?>) o;
        if (o instanceof String) {
            try { Object p = Json.parse((String) o); if (p instanceof Map) return (Map<?, ?>) p; } catch (Exception e) { }
        }
        return null;
    }

    static String str(Object o) { return o == null ? null : String.valueOf(o); }

    static long toLong(Object o, long def) {
        if (o == null) return def;
        if (o instanceof Number) return ((Number) o).longValue();
        try { return (long) Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    static double toDbl(Object o, double def) {
        if (o == null) return def;
        if (o instanceof Number) return ((Number) o).doubleValue();
        try { return Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    static String num(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d)) return String.valueOf((long) d);
        return String.valueOf(d);
    }

    // JSON 字符串转义
    static String jstr(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        b.append("\"");
        return b.toString();
    }

    /* ---------------- 迷你 JSON（读写，无依赖） ---------------- */
    static class Json {
        static Object parse(String s) { P p = new P(s); Object o = p.val(); return o; }

        static String write(Object o) { StringBuilder b = new StringBuilder(); w(o, b); return b.toString(); }

        static void w(Object o, StringBuilder b) {
            if (o == null) { b.append("null"); return; }
            if (o instanceof String) { b.append(jstr((String) o)); return; }
            if (o instanceof Number || o instanceof Boolean) { b.append(o.toString()); return; }
            if (o instanceof Map) {
                b.append("{");
                boolean f = true;
                for (Object e0 : ((Map<?, ?>) o).entrySet()) {
                    Map.Entry<?, ?> e = (Map.Entry<?, ?>) e0;
                    if (!f) b.append(",");
                    f = false;
                    b.append(jstr(String.valueOf(e.getKey()))).append(":");
                    w(e.getValue(), b);
                }
                b.append("}");
                return;
            }
            if (o instanceof List) {
                b.append("[");
                boolean f = true;
                for (Object x : (List<?>) o) { if (!f) b.append(","); f = false; w(x, b); }
                b.append("]");
                return;
            }
            b.append(jstr(String.valueOf(o)));
        }

        static class P {
            String s; int i;
            P(String s) { this.s = s; this.i = 0; }
            void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
            Object val() {
                ws();
                char c = s.charAt(i);
                if (c == '{') return obj();
                if (c == '[') return arr();
                if (c == '"') return str();
                if (c == 't') { i += 4; return Boolean.TRUE; }
                if (c == 'f') { i += 5; return Boolean.FALSE; }
                if (c == 'n') { i += 4; return null; }
                return num();
            }
            Map<String, Object> obj() {
                Map<String, Object> m = new LinkedHashMap<>();
                i++; ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws(); String k = str(); ws(); i++; // skip ':'
                    m.put(k, val()); ws();
                    char c = s.charAt(i);
                    if (c == ',') { i++; continue; }
                    if (c == '}') { i++; break; }
                }
                return m;
            }
            List<Object> arr() {
                List<Object> l = new ArrayList<>();
                i++; ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    l.add(val()); ws();
                    char c = s.charAt(i);
                    if (c == ',') { i++; continue; }
                    if (c == ']') { i++; break; }
                }
                return l;
            }
            String str() {
                StringBuilder b = new StringBuilder();
                i++; // opening quote
                while (i < s.length()) {
                    char c = s.charAt(i++);
                    if (c == '"') break;
                    if (c == '\\') {
                        char e = s.charAt(i++);
                        switch (e) {
                            case 'n': b.append('\n'); break;
                            case 't': b.append('\t'); break;
                            case 'r': b.append('\r'); break;
                            case 'b': b.append('\b'); break;
                            case 'f': b.append('\f'); break;
                            case '/': b.append('/'); break;
                            case '"': b.append('"'); break;
                            case '\\': b.append('\\'); break;
                            case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                            default: b.append(e);
                        }
                    } else b.append(c);
                }
                return b.toString();
            }
            Object num() {
                int st = i;
                while (i < s.length()) {
                    char c = s.charAt(i);
                    if (c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E' || (c >= '0' && c <= '9')) i++; else break;
                }
                String t = s.substring(st, i);
                if (t.indexOf('.') < 0 && t.indexOf('e') < 0 && t.indexOf('E') < 0) {
                    try { return Long.parseLong(t); } catch (Exception e) { return Double.parseDouble(t); }
                }
                return Double.parseDouble(t);
            }
        }
    }
}

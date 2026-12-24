package com.hulibuld.healthhub.data.remote.health

import android.content.Context
import com.hulibuld.healthhub.core.result.AppError
import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.core.security.SecureVault
import com.hulibuld.healthhub.data.local.BodyMetricEntity
import com.hulibuld.healthhub.data.local.DailyHealthEntity
import com.hulibuld.healthhub.data.local.WorkoutEntity
import com.hulibuld.healthhub.data.remote.xiaomi.XiaomiCloud
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

data class HealthSyncSnapshot(
    val daily: List<DailyHealthEntity> = emptyList(),
    val workouts: List<WorkoutEntity> = emptyList(),
    val bodyMetrics: List<BodyMetricEntity> = emptyList(),
    val rotatedPassToken: String? = null
)

interface HealthDataSource {
    val sourceId: String
    suspend fun sync(days: Int = 14): AppResult<HealthSyncSnapshot>
}

class XiaomiCloudDataSource(
    private val secureVault: SecureVault
) : HealthDataSource {
    override val sourceId: String = "xiaomi_cloud"

    override suspend fun sync(days: Int): AppResult<HealthSyncSnapshot> = withContext(Dispatchers.IO) {
        val uid = secureVault.getMiUid()
        val pass = secureVault.getMiPass()
        if (uid.isBlank() || pass.isBlank()) {
            return@withContext AppResult.Failure(AppError.AuthRequired("请先在「设置 → 小米同步」绑定小米账号"))
        }
        try {
            val raw = XiaomiCloud.sync(uid, pass, "cn", days)
            val root = JSONObject(raw)
            if (root.has("error") && !root.isNull("error")) {
                return@withContext AppResult.Failure(AppError.Network(root.optString("error", "小米云端同步失败")))
            }
            val rotated = root.optString("newPassToken", "").takeIf { it.isNotBlank() }
            if (rotated != null) {
                secureVault.setMiPass(rotated)
            }
            AppResult.Success(SnapshotParser.parse(root, sourceId, rotated))
        } catch (e: Exception) {
            AppResult.Failure(AppError.Network(e.message ?: "小米云同步异常", e))
        }
    }
}

class LocalAssetSnapshotSource(
    private val context: Context
) : HealthDataSource {
    override val sourceId: String = "snapshot"

    override suspend fun sync(days: Int): AppResult<HealthSyncSnapshot> = withContext(Dispatchers.IO) {
        try {
            val raw = context.assets.open("health_snapshot.json").bufferedReader().use { it.readText() }
            val root = JSONObject(raw)
            AppResult.Success(SnapshotParser.parse(root, sourceId, null))
        } catch (e: Exception) {
            AppResult.Failure(AppError.Protocol("内置示例快照读取失败: ${e.message}"))
        }
    }
}

object SnapshotParser {
    fun parse(root: JSONObject, source: String, rotatedPassToken: String?): HealthSyncSnapshot {
        val dailyList = mutableListOf<DailyHealthEntity>()
        val tl = root.optJSONArray("timeline")
        if (tl != null) {
            for (i in 0 until tl.length()) {
                val o = tl.optJSONObject(i) ?: continue
                val date = o.optString("date", "").trim()
                if (date.length < 10) continue
                dailyList += DailyHealthEntity(
                    dateKey = date.take(10),
                    steps = o.optInt("steps", 0),
                    distanceMeters = o.optInt("dist", 0),
                    activeCalories = o.optInt("active_kcal", 0),
                    activeMinutes = o.optInt("active_min", 0),
                    restingHeartRate = optNullableInt(o, "hr_avg") ?: optNullableInt(o, "hr_min"),
                    avgHeartRate = optNullableInt(o, "hr_avg"),
                    minHeartRate = optNullableInt(o, "hr_min"),
                    maxHeartRate = optNullableInt(o, "hr_max"),
                    spo2Avg = optNullableFloat(o, "spo2"),
                    stressAvg = optNullableInt(o, "stress"),
                    sleepTotalMinutes = o.optInt("sleep_min", 0),
                    sleepDeepMinutes = o.optInt("deep", 0),
                    sleepLightMinutes = o.optInt("light", 0),
                    sleepRemMinutes = o.optInt("rem", 0),
                    sleepScore = optNullableInt(o, "sleep_score"),
                    bedtimeMinuteOfDay = optNullableInt(o, "asleep_min"),
                    source = source,
                    syncedAtEpochMs = System.currentTimeMillis()
                )
            }
        }

        val workouts = mutableListOf<WorkoutEntity>()
        val wArr = root.optJSONArray("workouts")
        if (wArr != null) {
            for (i in 0 until wArr.length()) {
                val o = wArr.optJSONObject(i) ?: continue
                val date = o.optString("date", "").take(10)
                val type = o.optString("type", "workout")
                val mins = o.optInt("min", 0)
                val dist = o.optInt("dist", 0)
                val epoch = runCatching {
                    LocalDate.parse(date).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrDefault(System.currentTimeMillis())
                workouts += WorkoutEntity(
                    id = "${date}_${type}_${mins}_${dist}",
                    dateKey = date,
                    sportType = type,
                    startTimeEpochMs = epoch + i * 1000L,
                    durationSeconds = mins * 60,
                    distanceMeters = dist,
                    calories = o.optInt("kcal", 0),
                    avgHeartRate = optNullableInt(o, "hr"),
                    maxHeartRate = optNullableInt(o, "maxhr"),
                    source = source
                )
            }
        }

        val bodyMetrics = mutableListOf<BodyMetricEntity>()
        val bArr = root.optJSONArray("body")
        if (bArr != null) {
            for (i in 0 until bArr.length()) {
                val o = bArr.optJSONObject(i) ?: continue
                val date = o.optString("date", "").take(10)
                val w = optNullableFloat(o, "weight") ?: continue
                val epoch = runCatching {
                    LocalDate.parse(date).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrDefault(System.currentTimeMillis())
                bodyMetrics += BodyMetricEntity(
                    dateKey = date,
                    measuredAtEpochMs = epoch,
                    weightKg = w,
                    bmi = optNullableFloat(o, "bmi"),
                    isManual = false,
                    source = source
                )
            }
        }

        return HealthSyncSnapshot(
            daily = dailyList,
            workouts = workouts,
            bodyMetrics = bodyMetrics,
            rotatedPassToken = rotatedPassToken
        )
    }

    private fun optNullableInt(o: JSONObject, key: String): Int? {
        if (!o.has(key) || o.isNull(key)) return null
        val v = o.optDouble(key, Double.NaN)
        return if (v.isNaN() || v <= 0.0) null else v.toInt()
    }

    private fun optNullableFloat(o: JSONObject, key: String): Float? {
        if (!o.has(key) || o.isNull(key)) return null
        val v = o.optDouble(key, Double.NaN)
        return if (v.isNaN() || v <= 0.0) null else v.toFloat()
    }
}

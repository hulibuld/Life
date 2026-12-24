package com.hulibuld.healthhub.domain.tools

import com.hulibuld.healthhub.core.result.AppError
import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.data.local.HabitEntity
import com.hulibuld.healthhub.data.local.TaskEntity
import com.hulibuld.healthhub.data.remote.llm.ToolCall
import com.hulibuld.healthhub.data.remote.llm.ToolDefinition
import com.hulibuld.healthhub.data.repository.FocusRepository
import com.hulibuld.healthhub.data.repository.HabitRepository
import com.hulibuld.healthhub.data.repository.HealthRepository
import com.hulibuld.healthhub.data.repository.TaskRepository
import com.hulibuld.healthhub.domain.engine.MicroProgressEngine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.UUID

@Serializable
data class CoachProposal(
    val id: String = UUID.randomUUID().toString(),
    val actionType: String, // task | habit | goal | reminder
    val title: String,
    val detail: String,
    val payloadJson: String
)

class CoachTools(
    private val healthRepo: HealthRepository,
    private val habitRepo: HabitRepository,
    private val taskRepo: TaskRepository,
    private val focusRepo: FocusRepository,
    private val json: Json
) {
    val definitions: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "get_health_summary",
            description = "读取用户最近7-14天的真实睡眠、步数、静息心率、压力、血氧、喝水与体重数据。回答任何健康问题前必须先调用。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("days", buildJsonObject { put("type", "integer"); put("description", "查询天数，默认7") })
                })
            }
        ),
        ToolDefinition(
            name = "get_micro_progress",
            description = "读取系统计算的隐性微进步（心率趋势、入睡时间变化、专注增长及跨维度相关性）。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {})
            }
        ),
        ToolDefinition(
            name = "get_habits_and_focus",
            description = "读取当前活跃习惯的强度分、连击数，以及今日/近7天专注时长与未完成待办。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {})
            }
        ),
        ToolDefinition(
            name = "propose_task",
            description = "向用户提议新增一条今日待办（可选带闹钟提醒时间HH:mm）。不会直接修改数据，会生成待用户点击采纳的审批卡。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("title", buildJsonObject { put("type", "string"); put("description", "待办标题") })
                    put("reminder_time", buildJsonObject { put("type", "string"); put("description", "可选提醒时间 HH:mm") })
                })
                put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("title")) })
            }
        ),
        ToolDefinition(
            name = "propose_habit",
            description = "向用户提议新建一个习惯（支持养成/戒除/计量与低电量保底目标）。会生成审批卡等用户确认。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("name", buildJsonObject { put("type", "string") })
                    put("type", buildJsonObject { put("type", "string"); put("description", "BUILD/QUIT/MEASURE") })
                    put("target_val", buildJsonObject { put("type", "number") })
                    put("min_target_val", buildJsonObject { put("type", "number"); put("description", "低电量保底值") })
                    put("unit", buildJsonObject { put("type", "string") })
                })
                put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("name")) })
            }
        )
    )

    suspend fun execute(
        call: ToolCall,
        onProposalGenerated: (CoachProposal) -> Unit
    ): AppResult<String> = try {
        val args = runCatching { json.parseToJsonElement(call.argumentsJson).jsonObject }.getOrDefault(buildJsonObject {})
        when (call.name) {
            "get_health_summary" -> {
                val days = (args["days"]?.jsonPrimitive?.intOrNull ?: 7).coerceIn(1, 30)
                val rows = healthRepo.getRecentHealth(days)
                val weights = healthRepo.getRecentWeights(7)
                val out = buildJsonObject {
                    put("days_returned", rows.size)
                    put("latest_weight_kg", weights.firstOrNull()?.weightKg)
                    put("records", buildJsonArray {
                        rows.forEach { d ->
                            add(buildJsonObject {
                                put("date", d.dateKey)
                                put("steps", d.steps)
                                put("sleep_min", d.sleepTotalMinutes)
                                put("sleep_score", d.sleepScore)
                                put("deep_min", d.sleepDeepMinutes)
                                put("resting_hr", d.restingHeartRate)
                                put("stress", d.stressAvg)
                                put("spo2", d.spo2Avg)
                                put("water_ml", d.waterMl)
                                put("mood", d.moodRating)
                            })
                        }
                    })
                }
                AppResult.Success(out.toString())
            }
            "get_micro_progress" -> {
                val bio = healthRepo.buildBiometricsHistory(30)
                val insights = MicroProgressEngine.detectTrends(bio, LocalDate.now())
                val out = buildJsonObject {
                    put("count", insights.size)
                    put("insights", buildJsonArray {
                        insights.forEach { i ->
                            add(buildJsonObject {
                                put("title", i.title)
                                put("detail", i.detail)
                                put("positive", i.isPositive)
                            })
                        }
                    })
                }
                AppResult.Success(out.toString())
            }
            "get_habits_and_focus" -> {
                val habits = habitRepo.getHabitsWithStats()
                val tasks = taskRepo.getOpenTasks()
                val focus7d = focusRepo.getFocusMinutesLastDays(7)
                val todayFocus = focusRepo.getTodayFocusMinutes()
                val out = buildJsonObject {
                    put("today_focus_min", todayFocus)
                    put("last_7d_focus_min", focus7d)
                    put("open_tasks", buildJsonArray {
                        tasks.take(12).forEach { t ->
                            add(buildJsonObject {
                                put("title", t.title)
                                put("reminder", t.reminderTime)
                            })
                        }
                    })
                    put("habits", buildJsonArray {
                        habits.forEach { (h, s) ->
                            add(buildJsonObject {
                                put("name", h.name)
                                put("strength_pct", s.strengthPercent.toInt())
                                put("streak", s.currentStreak)
                                put("today_status", s.todayStatus.name)
                            })
                        }
                    })
                }
                AppResult.Success(out.toString())
            }
            "propose_task" -> {
                val title = args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) {
                    AppResult.Failure(AppError.ToolExecution(call.name, "缺少待办标题"))
                } else {
                    val rem = args["reminder_time"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    val proposal = CoachProposal(
                        actionType = "task",
                        title = "新增待办：$title",
                        detail = if (rem != null) "今日待办 · 提醒时间 $rem" else "加入今日待办清单",
                        payloadJson = buildJsonObject {
                            put("title", title)
                            if (rem != null) put("reminder_time", rem)
                        }.toString()
                    )
                    onProposalGenerated(proposal)
                    AppResult.Success("""{"status":"proposal_card_created","note":"已向用户展示审批卡片，等待用户确认"}""")
                }
            }
            "propose_habit" -> {
                val name = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isBlank()) {
                    AppResult.Failure(AppError.ToolExecution(call.name, "缺少习惯名称"))
                } else {
                    val type = args["type"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "BUILD"
                    val target = args["target_val"]?.jsonPrimitive?.doubleOrNull ?: 1.0
                    val minTarget = args["min_target_val"]?.jsonPrimitive?.doubleOrNull
                    val unit = args["unit"]?.jsonPrimitive?.contentOrNull ?: "次"
                    val proposal = CoachProposal(
                        actionType = "habit",
                        title = "新建习惯：$name",
                        detail = "目标 $target $unit" + (minTarget?.let { " · 低电量保底 $it $unit" } ?: ""),
                        payloadJson = buildJsonObject {
                            put("name", name)
                            put("type", type)
                            put("target_val", target)
                            if (minTarget != null) put("min_target_val", minTarget)
                            put("unit", unit)
                        }.toString()
                    )
                    onProposalGenerated(proposal)
                    AppResult.Success("""{"status":"proposal_card_created","note":"已向用户展示新建习惯审批卡，等待用户确认"}""")
                }
            }
            else -> AppResult.Failure(AppError.ToolExecution(call.name, "未知工具"))
        }
    } catch (e: Exception) {
        AppResult.Failure(AppError.ToolExecution(call.name, e.message ?: "执行异常"))
    }

    suspend fun applyProposal(proposal: CoachProposal): Result<String> = runCatching {
        val obj = json.parseToJsonElement(proposal.payloadJson).jsonObject
        when (proposal.actionType) {
            "task" -> {
                val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val rem = obj["reminder_time"]?.jsonPrimitive?.contentOrNull
                taskRepo.addTask(title, rem)
                "已添加到待办：$title"
            }
            "habit" -> {
                val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "BUILD"
                val target = obj["target_val"]?.jsonPrimitive?.doubleOrNull ?: 1.0
                val minTarget = obj["min_target_val"]?.jsonPrimitive?.doubleOrNull
                val unit = obj["unit"]?.jsonPrimitive?.contentOrNull ?: "次"
                habitRepo.createHabit(
                    HabitEntity(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        type = type,
                        targetVal = target,
                        minTargetVal = minTarget,
                        unit = unit,
                        startDateKey = LocalDate.now().toString()
                    )
                )
                "已创建习惯：$name"
            }
            else -> "已应用提案"
        }
    }

    fun encodeProposal(p: CoachProposal): String = json.encodeToString(p)
    fun decodeProposal(raw: String): CoachProposal? = runCatching { json.decodeFromString<CoachProposal>(raw) }.getOrNull()

    fun labelOf(name: String): String = when (name) {
        "get_health_summary" -> "健康数据"
        "get_micro_progress" -> "微进步与规律"
        "get_habits_and_focus" -> "习惯与专注"
        "propose_task" -> "待办提案"
        "propose_habit" -> "习惯提案"
        else -> name
    }
}

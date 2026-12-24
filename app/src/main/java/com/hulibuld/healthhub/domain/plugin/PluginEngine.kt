package com.hulibuld.healthhub.domain.plugin

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PluginManifest(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val author: String = "Life 社区",
    val description: String = "",
    val theme: PluginThemeSpec? = null,
    val statusCards: List<PluginStatusCardSpec> = emptyList(),
    val encounters: List<PluginEncounterSpec> = emptyList(),
    val templates: List<PluginTemplateSpec> = emptyList(),
    val coachSkills: List<PluginCoachSkillSpec> = emptyList()
)

@Serializable
data class PluginThemeSpec(
    val primaryHex: String,
    val surfaceTintHex: String? = null,
    val accentHex: String? = null,
    val titlePrefix: String? = null
)

@Serializable
data class PluginStatusCardSpec(
    val id: String,
    val title: String,
    val subtitleTemplate: String, // Supports {steps}, {sleepH}, {focusMin}, {readiness}, {habitRate}
    val metricKey: String = "readiness",
    val maxVal: Double = 100.0
)

@Serializable
data class PluginEncounterOption(
    val label: String,
    val outcomeText: String,
    val tag: String = ""
)

@Serializable
data class PluginEncounterSpec(
    val id: String,
    val title: String,
    val prompt: String,
    val options: List<PluginEncounterOption>
)

@Serializable
data class PluginTemplateSpec(
    val id: String,
    val name: String,
    val description: String = "",
    val habits: List<PluginHabitSeed> = emptyList(),
    val tasks: List<String> = emptyList()
)

@Serializable
data class PluginHabitSeed(
    val name: String,
    val type: String = "BUILD",
    val targetVal: Double = 1.0,
    val minTargetVal: Double? = null,
    val unit: String = "次"
)

@Serializable
data class PluginCoachSkillSpec(
    val id: String,
    val label: String,
    val promptAppend: String,
    val quickPrompt: String
)

object PluginEngine {
    fun parseManifest(json: Json, raw: String): Result<PluginManifest> = runCatching {
        val m = json.decodeFromString<PluginManifest>(raw)
        require(m.id.isNotBlank() && m.name.isNotBlank()) { "插件缺少 id 或 name" }
        m
    }

    fun renderTemplate(
        template: String,
        steps: Int,
        sleepMin: Int,
        focusMin: Int,
        readiness: Int,
        habitRatePercent: Int
    ): String {
        val sleepH = "%.1f".format(sleepMin / 60.0)
        return template
            .replace("{steps}", steps.toString())
            .replace("{sleepH}", sleepH)
            .replace("{focusMin}", focusMin.toString())
            .replace("{readiness}", readiness.toString())
            .replace("{habitRate}", "$habitRatePercent%")
    }

    /** Built-in optional plugins in Workshop (NOT installed in default mode). */
    val builtInCatalog: List<PluginManifest> = listOf(
        PluginManifest(
            id = "cultivation-realm",
            name = "修真境界与主动奇遇",
            version = "2.0.0",
            author = "Life 工坊",
            description = "可选扩展：安装后为状态页增加水墨暖金皮肤预览、修真境界卡片与主动点开的每日奇遇（绝不强制弹窗）。卸载即恢复极简模式。",
            theme = PluginThemeSpec(
                primaryHex = "#8C6239",
                surfaceTintHex = "#F7F2EA",
                accentHex = "#C28B4E",
                titlePrefix = "道途 · "
            ),
            statusCards = listOf(
                PluginStatusCardSpec(
                    id = "realm_card",
                    title = "今日吐纳修为",
                    subtitleTemplate = "道心就绪 {readiness} · 吐纳专注 {focusMin} 分 · 御风 {steps} 步 · 养神 {sleepH} 时",
                    metricKey = "readiness",
                    maxVal = 100.0
                )
            ),
            encounters = listOf(
                PluginEncounterSpec(
                    id = "enc_secret_scroll",
                    title = "偶得残卷",
                    prompt = "整理案头时翻出一页旧笔记，上面记着一套短时高效专注法，要趁手试一轮吗？",
                    options = listOf(
                        PluginEncounterOption("立即静心 25 分钟", "气息沉定，心流进度精进一分。", "专注"),
                        PluginEncounterOption("先收进锦囊", "留待精力更充沛时再参悟。", "从容")
                    )
                ),
                PluginEncounterSpec(
                    id = "enc_night_breeze",
                    title = "子夜清风",
                    prompt = "夜色渐深，心念却仍想再刷一会儿手机。此刻道心微动，如何抉择？",
                    options = listOf(
                        PluginEncounterOption("合目养神早睡", "次日神识清明，恢复事半功倍。", "恢复"),
                        PluginEncounterOption("再看十分钟就收", "虽有小耗，记得明早启用保底节奏。", "提醒")
                    )
                )
            ),
            coachSkills = listOf(
                PluginCoachSkillSpec(
                    id = "skill_dao",
                    label = "修真复盘口吻",
                    promptAppend = "用户安装了修真插件，回复时可适度用克制的修真意象（如养神、吐纳、道心）解读真实健康数据，但不得编造任何数字。",
                    quickPrompt = "以道途复盘的口吻，结合我近7天睡眠和专注数据，看看今天该如何安排吐纳与休养？"
                )
            )
        ),
        PluginManifest(
            id = "kaoyan-rhythm",
            name = "考研 / 科研深度节奏包",
            version = "2.0.0",
            author = "Life 工坊",
            description = "一键导入高频深度阅读、早睡保底与文献复盘习惯模板，并附带 AI 科研节奏教练技能。",
            templates = listOf(
                PluginTemplateSpec(
                    id = "tpl_research",
                    name = "科研/考研稳态模板",
                    description = "含低电量保底目标，防止熬夜后全线崩盘",
                    habits = listOf(
                        PluginHabitSeed("深度文献/专业课专注", "MEASURE", targetVal = 90.0, minTargetVal = 25.0, unit = "分钟"),
                        PluginHabitSeed("23:30 前放下手机", "BUILD", targetVal = 1.0, minTargetVal = 1.0, unit = "次"),
                        PluginHabitSeed("快走或拉伸", "MEASURE", targetVal = 30.0, minTargetVal = 10.0, unit = "分钟")
                    ),
                    tasks = listOf("整理今日核心阅读笔记 3 条", "睡前同步手环并复盘明日 1 件要事")
                )
            ),
            coachSkills = listOf(
                PluginCoachSkillSpec(
                    id = "skill_study",
                    label = "科研精力配速",
                    promptAppend = "结合用户近7天恢复度与专注时长，优先给出可执行的高/低负荷学习配速建议。",
                    quickPrompt = "根据我最近的睡眠和专注数据，帮我安排今天的高效学习时段，并直接给出可采纳的待办提案。"
                )
            )
        )
    )
}

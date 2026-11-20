package com.group26.aicooking.voice

import java.util.Locale

enum class CookingVoiceIntent { NEXT, PREVIOUS, COMPLETE, REPEAT, EXPLAIN, CONFIRM, CANCEL }

/** 完整口令匹配；疑问句、否定句和复合句继续交给原有问答流程。 */
fun parseCookingVoiceIntent(text: String, confirmation: Boolean = false): CookingVoiceIntent? {
    // 语音转写可能把单独的“下一步”或“确认”标为疑问句。
    if (text.any { it == '?' || it == '？' } && text.any { it in '\u4e00'..'\u9fff' }) return null
    fun String.trimPunctuation() = trim { !it.isLetterOrDigit() }
    var normalized = text.replace('’', '\'').replace('‘', '\'').lowercase(Locale.ROOT)
        .trimPunctuation().replace(Regex("\\s+"), " ")
    normalized = normalized.removePrefix("please ").removeSuffix(" please").trimPunctuation()
    return if (confirmation) when (normalized) {
        "yes", "confirm", "yes confirm", "yes continue", "确认", "确定" -> CookingVoiceIntent.CONFIRM
        "no", "cancel", "no cancel", "取消" -> CookingVoiceIntent.CANCEL
        else -> null
    } else when (normalized) {
        "next", "next step", "go to the next step", "下一步", "进入下一步" -> CookingVoiceIntent.NEXT
        "previous step", "go back", "go to the previous step", "上一步", "返回上一步" -> CookingVoiceIntent.PREVIOUS
        "done", "i'm done", "i am done", "i have finished this step", "i have completed this step",
        "complete this step", "完成这一步", "这一步做完了" -> CookingVoiceIntent.COMPLETE
        "repeat", "repeat this step", "repeat the current step", "read the current step",
        "重复这一步", "再读一遍", "朗读这一步" -> CookingVoiceIntent.REPEAT
        "explain", "explain this step", "explain the current step", "解释这一步" -> CookingVoiceIntent.EXPLAIN
        else -> null
    }
}

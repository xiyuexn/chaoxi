package com.xiyue.aichatpractice

internal sealed interface ImagePlan {
    data class Ready(val prompt: String) : ImagePlan
    data object AskCount : ImagePlan
    data class Clarify(val message: String) : ImagePlan
}

/** Pure local routing. Supply the active conversation in chronological order, before this turn. */
internal object ImageRequest {
    private const val POLITE = "(?:请|麻烦|劳驾|拜托|要不(?:你)?|那就|就|可以|能不能|能否|你能不能|你能|你|帮我|给我|替我|为我)"
    private const val REFER = "(?:按照|根据|依据|参照|参考|结合|综合|照着|按|照|用)"
    private const val IMAGE = "(?:图片|图像|插画|照片|海报|头像|壁纸|封面|表情包|[Ll][Oo][Gg][Oo]|图(?!表|标|形|解|纸|书))"
    private val diagram = Regex("(?:流程图|图表|示意图|函数图|架构图|关系图|思维导图)")
    private const val QTY = "(?:[0-9０-９]+|[一二两三四五六七八九十]+)?\\s*(?:张|幅|个)?"
    private const val ACTION = "(?:(?:生成|制作|做|出)\\s*$QTY\\s*[^，,。！？!?]{0,40}$IMAGE|(?:画|绘制)\\s*(?!(?:流程图|图表|示意图|函数图|架构图|关系图))(?:(?:[0-9０-９]+|[一二两三四五六七八九十]+)\\s*[只个张幅座棵条片匹朵间栋辆位对]\\s*[^，,。！？!?]{0,40}|$QTY\\s*$IMAGE|[^，,。！？!?]{1,30})|生图)"
    private val lead = Regex("^(?:$POLITE\\s*[,，]?\\s*){0,5}")
    private val directAction = Regex("^$ACTION")
    private val referencedAction = Regex("""^($REFER\s*[^，,。！？!?]{1,60}?)[，,]?\s*(?:$POLITE\s*){0,3}$ACTION""")
    private val explanatory = Regex("(?:是什么意思|什么意思|是什么|规则|说明|教程|方法|怎么(?:使用|实现|生成|画|绘制|做)|如何(?:使用|实现|生成|画|绘制|做)|为什么|能告诉我.*(?:规则|说明|教程|能力|限制)|可以(?:生成|画|绘制)吗|能不能(?:生成|画|绘制)|能否(?:生成|画|绘制))")
    private val discussion = Regex("(?:规则|说明|教程|功能|能力|限制|按钮|接口|API|代码|算法|模型|用法|怎么用|如何用|能做什么|支持什么|的意思|的例子|的提示词|这句话|这个词|这几个字|这条指令|多少钱|收费吗|付费吗)", RegexOption.IGNORE_CASE)
    private val noGeneration = Regex("(?:不要|不用|不必|无需|别|先别|不想|暂不|不需要|停止|取消)\\s*(?:帮我|给我|你)?\\s*(?:生成|生图|出图|画|绘制|做图|制作(?:图片|图像))")
    private val quotes = Regex("“[^”]*”|「[^」]*」|『[^』]*』|‘[^’]*’|\"[^\"]*\"|`[^`]*`")
    private const val RECENT = "(?:最近|前面|上面|之前|刚才|刚刚)(?:的)?\\s*(?:我(?:说的|发的|的)?)?"
    private const val UNIT = "(?:条|个)(?:用户)?(?:消息|要求|内容|描述|问题|提示词|需求)?"
    private val counted = Regex("(?:$RECENT|前)([0-9０-９]+|[一二两三四五六七八九十百千零〇]+)\\s*$UNIT")
    private val vagueCount = Regex("$RECENT(?:这)?(?:几|多|数|若干)\\s*$UNIT")
    private val previous = Regex("(?:上一条|上一个|前一条|前一个|刚才那条|刚才那个|之前那条|之前那个|上面那条|上面那个|上一次)(?:用户)?(?:消息|要求|内容|描述|问题|提示词|需求)?")
    private val unspecifiedHistory = Regex("$REFER\\s*(?:上文|上下文|历史(?:消息|记录)?|聊天记录|(?:之前|上面|前面|刚才|刚刚|前边)(?:的|我说的|我发的)?(?:全部|所有|这些|那些)?(?:消息|要求|内容|描述|对话|聊天|提示词|需求)|(?:我的|我说的|我刚才说的)(?:要求|需求|描述|内容))")
    private val previousExample = Regex("""^$REFER\s*(?:我的要求|我(?:刚才|刚刚|之前)的要求|我刚才说的)\s*(?:$POLITE\s*){0,3}$ACTION\s*(?:吧|一下|呢|可以吗|好吗)?[。！？!?]*$""")
    private val trailingReference = Regex("(?:^|[，,。；;\\s])$REFER[^。！？!?]*")
    private const val VISUAL = "(?:不一样|不同|全新|类似|同款|相似|水彩风格|水彩风|水彩|油画|写实|动漫|素描|国风|横版|竖版|横屏|竖屏|红色|蓝色|粉色|更明亮|更自然|更真实|更梦幻)"
    private val followUp = Regex("""(?:请|麻烦|帮我|给我|为我|那就){0,2}(?:(?:再|重新|继续)(?:给我|帮我|为我)?(?:生成|来|画|出|做)|换)(?:一|1)?[张幅](?:$VISUAL(?:一点|一些)?的?)?(?:图|图片|图像)?(?:吧|呀|啊|啦)?(?:[，,](?:这次)?(?:要|用|换成|改成)?$VISUAL(?:一点|一些)?的?(?:吧|呀)?)?[。！!]*""")
    private val spaces = Regex("""\s+""")
    private val followUpWithoutAgain = Regex("""(?:请|麻烦|帮我|给我|为我){0,2}(?:生成|画)(?:一|1)?[张幅]${VISUAL}的?(?:吧|呀|啊)?[。！!]*""")
    private fun isFollowUp(text: String) = followUp.matches(text.replace(spaces, "")) || followUpWithoutAgain.matches(text.replace(spaces, ""))
    private val newSubject = Regex("""再(?:帮我|给我|为我)?生成(?:一|1)?[张幅][^，,。！？!?]{1,40}的$IMAGE(?:吧|呀|啊)?[。！!]*""")

    fun plan(text: String, history: List<ChatMessage>, countOverride: Int? = null): ImagePlan? {
        val current = text.trim()
        if (current.isEmpty() || current.first() in "“「『‘\"`") return null
        val unquoted = quotes.replace(current, "")
        if (noGeneration.containsMatchIn(unquoted) || explanatory.containsMatchIn(unquoted) || diagram.containsMatchIn(unquoted)) return null
        val command = unquoted.removePrefix(lead.find(unquoted)?.value.orEmpty()).trimStart()
        val direct = directAction.find(command)
        val referenced = referencedAction.find(command)
        if (direct == null && referenced == null) {
            if (isFollowUp(current)) {
                val previousPrompt = previousSuccessfulPrompt(history) ?: return null
                return ImagePlan.Ready(previousPrompt + "\n\n" + current)
            }
            if (newSubject.matches(current) && !discussion.containsMatchIn(current) && current == unquoted) {
                return ImagePlan.Ready(current)
            }
            return null
        }
        val ending = command.substring((referenced ?: direct!!).range.last + 1).trim()
        if (discussion.containsMatchIn(ending)) return null
        if (ending.matches(Regex("(?:吗|么|可以吗|能吗|行吗|可不可以)[？?]?"))) return null

        val context = referenced?.groupValues?.get(1) ?: trailingReference.find(ending)?.value.orEmpty()
        val users by lazy { history.filter { it.fromUser && !it.displayOnly } }
        val explicitCount = counted.find(context)
        if (explicitCount != null) {
            val count = parseCount(explicitCount.groupValues[1])
                ?: return ImagePlan.Clarify("请明确你想引用的最近用户消息条数。")
            return recent(users, count)
        }
        if (vagueCount.containsMatchIn(context)) return recent(users, countOverride ?: return ImagePlan.AskCount)
        if (previous.containsMatchIn(context) || previousExample.matches(command)) return recent(users, 1)
        if (unspecifiedHistory.containsMatchIn(context)) return ImagePlan.Clarify("请说明要引用上一条，还是最近几条用户消息。")
        return ImagePlan.Ready(current)
    }

    private fun previousSuccessfulPrompt(history: List<ChatMessage>): String? {
        val turns = history.asReversed().asSequence().filterNot { it.displayOnly }.iterator()
        val changes = mutableListOf<String>()
        while (turns.hasNext()) {
            val result = turns.next()
            if (result.fromUser || result.generatedImagePath.isNullOrBlank() || !turns.hasNext()) return null
            val request = turns.next()
            if (!request.fromUser || request.text.isBlank()) return null
            val text = request.text.trim()
            if (isFollowUp(text)) {
                changes.add(text)
                continue
            }
            // A standalone request must resolve without borrowing unrelated conversation text.
            val base = plan(text, emptyList()) as? ImagePlan.Ready ?: return null
            return (listOf(base.prompt) + changes.asReversed()).joinToString("\n\n")
        }
        return null
    }

    private fun recent(users: List<ChatMessage>, count: Int): ImagePlan {
        if (count <= 0) return ImagePlan.Clarify("引用条数需要大于 0。")
        if (users.size < count) return ImagePlan.Clarify("这段对话里只有 ${users.size} 条用户消息，少于你指定的 $count 条。")
        val selected = users.takeLast(count)
        if (selected.any { it.text.isBlank() }) return ImagePlan.Clarify("指定的用户消息里有一条没有文字，请补充对应的图片描述。")
        return ImagePlan.Ready(selected.joinToString("\n\n") { it.text.trim() })
    }

    private fun parseCount(raw: String): Int? {
        val normalized = raw.map { if (it in '０'..'９') ('0' + (it - '０')) else it }.joinToString("")
        normalized.toIntOrNull()?.let { return it.takeIf { n -> n > 0 } }
        val digits = mapOf('一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        if (raw == "十") return 10
        if (!Regex("[一二两三四五六七八九]?十[一二三四五六七八九]?").matches(raw)) return raw.singleOrNull()?.let(digits::get)
        val ten = raw.indexOf('十')
        val tens = if (ten == 0) 1 else digits.getValue(raw[0])
        val ones = if (ten == raw.lastIndex) 0 else digits.getValue(raw.last())
        return tens * 10 + ones
    }
}

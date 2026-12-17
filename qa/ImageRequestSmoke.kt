package com.xiyue.aichatpractice

// Standalone JVM smoke for ImageRequest.kt. Compile this file together with ImageRequest.kt only.
internal data class ChatMessage(
    val text: String,
    val fromUser: Boolean,
    val displayOnly: Boolean = false,
    val generatedImagePath: String? = null
)

private fun expect(label: String, actual: ImagePlan?, predicate: (ImagePlan?) -> Boolean) {
    check(predicate(actual)) { "$label failed: $actual" }
}

fun main() {
    val history = listOf(
        ChatMessage("第一条用户要求", fromUser = true),
        ChatMessage("助手回复", fromUser = false),
        ChatMessage("仅展示文本", fromUser = true, displayOnly = true),
        ChatMessage("第二条用户要求", fromUser = true)
    )

    expect("ordinary chat", ImageRequest.plan("今天天气怎么样", history)) { it == null }
    expect("rule question", ImageRequest.plan("能告诉我生成图片规则吗？", history)) { it == null }
    expect("negation", ImageRequest.plan("不要帮我生成图片", history)) { it == null }
    expect("quoted discussion", ImageRequest.plan("“生成一张图片”是什么意思", history)) { it == null }

    expect("current text", ImageRequest.plan("生成一张月下鲸鱼的图片", history)) {
        it == ImagePlan.Ready("生成一张月下鲸鱼的图片")
    }

    expect("previous example", ImageRequest.plan("要不你按照我的要求生成个图吧", history)) {
        it == ImagePlan.Ready("第二条用户要求")
    }

    expect("explicit previous", ImageRequest.plan("按照上一条用户要求生成一张图", history)) {
        it == ImagePlan.Ready("第二条用户要求")
    }

    expect("explicit recent count", ImageRequest.plan("按照最近两条用户消息生成一张图", history)) {
        it == ImagePlan.Ready("第一条用户要求\n\n第二条用户要求")
    }

    expect("unclear count", ImageRequest.plan("按照最近几条用户消息生成一张图", history)) {
        it == ImagePlan.AskCount
    }

    expect("count override", ImageRequest.plan("按照最近几条用户消息生成一张图", history, countOverride = 2)) {
        it == ImagePlan.Ready("第一条用户要求\n\n第二条用户要求")
    }

    expect("missing context", ImageRequest.plan("按照最近三条用户消息生成一张图", history)) {
        it is ImagePlan.Clarify
    }

    val successfulFlowerImage = listOf(
        ChatMessage("为我生成一张花的图片", fromUser = true),
        ChatMessage("已生成图片", fromUser = false, generatedImagePath = "generated.jpg")
    )
    expect("generated-image follow-up", ImageRequest.plan("再给我生成一张不一样的吧", successfulFlowerImage)) {
        it == ImagePlan.Ready("为我生成一张花的图片\n\n再给我生成一张不一样的吧")
    }
    expect("follow-up after failed generation", ImageRequest.plan("再给我生成一张不一样的吧", history)) {
        it == null
    }
    expect("follow-up rule question", ImageRequest.plan("再给我生成一张不一样的吧是什么意思？", successfulFlowerImage)) {
        it == null
    }
    expect("follow-up negation", ImageRequest.plan("先别再给我生成一张不一样的", successfulFlowerImage)) {
        it == null
    }
    expect("follow-up after unrelated latest user message", ImageRequest.plan(
        "再给我生成一张不一样的吧",
        successfulFlowerImage + ChatMessage("谢谢", fromUser = true)
    )) { it == null }

    val image = successfulFlowerImage.last()
    val chain = successfulFlowerImage + ChatMessage("再来一张水彩的", true) + image
    expect("third image", ImageRequest.plan("再来一张", chain)) {
        it is ImagePlan.Ready && "花" in it.prompt && "水彩" in it.prompt
    }
    val cat = "再给我生成一张猫的图片"
    expect("new subject", ImageRequest.plan(cat, chain)) { it == ImagePlan.Ready(cat) }
    expect("new subject follow-up", ImageRequest.plan("换一张", chain + ChatMessage(cat, true) + image)) {
        it == ImagePlan.Ready("$cat\n\n换一张")
    }
    expect("new subject with variation", ImageRequest.plan("给我生成一张不一样的图片", successfulFlowerImage)) {
        it == ImagePlan.Ready("给我生成一张不一样的图片")
    }
    for (text in listOf("给我生成一张不一样的吧", "再来一张", "再画一张吧", "换一张", "再来一张，这次用水彩", "再给我生成一张不一样的图片")) {
        expect(text, ImageRequest.plan(text, successfulFlowerImage)) { it is ImagePlan.Ready && "花" in it.prompt && text in it.prompt }
    }
    for (text in listOf("再来一张多少钱？", "再生成一张表格", "别再生成了", "怎么生成的", "再来一张的提示词", "继续", "再来一张“不要生成”", "再给我生成一张猫的图片要收费吗？")) {
        expect(text, ImageRequest.plan(text, chain)) { it == null }
    }
    for (reply in listOf(ChatMessage("已取消图片生成", false), ChatMessage("生成失败", false),
        ChatMessage("已生成图片", false), image.copy(generatedImagePath = ""), image.copy(fromUser = true))) {
        expect("invalid result $reply", ImageRequest.plan("再来一张", chain + ChatMessage(cat, true) + reply)) { it == null }
    }
    expect("empty conversation", ImageRequest.plan("再来一张", emptyList())) { it == null }
    expect("unrelated source", ImageRequest.plan("再来一张", listOf(ChatMessage("普通聊天", true), image))) { it == null }
    println("ImageRequest smoke: OK")
}

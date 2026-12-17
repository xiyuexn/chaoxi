package com.xiyue.aichatpractice

private fun checkCase(name: String, condition: Boolean) {
    check(condition) { "FAILED: $name" }
}

fun main() {
    val first = Conversation(
        id = "custom-1",
        messages = listOf(ChatMessage("C1", true), ChatMessage("local-image", false, generatedImagePath = "local.jpg")),
        updatedAt = 1L,
        providerId = "provider",
        useDeepSeek = false
    )
    val second = Conversation(
        id = "deepseek-1",
        messages = listOf(ChatMessage("D1", true)),
        updatedAt = 2L,
        useDeepSeek = true
    )
    val third = Conversation(
        id = "custom-2",
        messages = listOf(ChatMessage("C2", true)),
        updatedAt = 3L,
        providerId = "provider",
        useDeepSeek = false
    )
    val history = ConversationHistory(listOf(first, second, third), selectedId = second.id)

    val onlyOne = ConversationHistory(history.customConversations().filter { it.id == first.id }, null)
    val oneJson = ChatHistory.encodeBackup(onlyOne, customOnly = false)
    checkCase("single selected conversation", oneJson.contains("custom-1") && !oneJson.contains("deepseek-1") && !oneJson.contains("custom-2"))
    checkCase("private generated image path scrubbed", !oneJson.contains("local.jpg"))

    val multiple = ConversationHistory(history.customConversations().filter { it.id in setOf(first.id, third.id) }, null)
    val multipleJson = ChatHistory.encodeBackup(multiple, customOnly = false)
    checkCase("multiple selected conversations", multipleJson.contains("custom-1") && multipleJson.contains("custom-2") && !multipleJson.contains("deepseek-1"))

    val allCustomJson = ChatHistory.encodeBackup(history, customOnly = true)
    checkCase("export all custom excludes DeepSeek", allCustomJson.contains("custom-1") && allCustomJson.contains("custom-2") && !allCustomJson.contains("deepseek-1"))
    checkCase("export has no selected conversation ID", !allCustomJson.contains("selectedId\":\"deepseek-1"))
    println("History export smoke: OK (5 assertions)")
}

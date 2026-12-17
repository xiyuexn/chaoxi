package com.xiyue.aichatpractice

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.Base64
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

private class Probe : ByteArrayOutputStream() {
    var closed = false
    override fun close() { closed = true }
}

private fun generate(format: String, text: String): ByteArray {
    val stream = Probe()
    DocumentOutput.write(format, text, stream)
    check(!stream.closed && stream.size() > 0)
    return stream.toByteArray()
}

private fun inspect(bytes: ByteArray): Map<String, String> {
    val parts = linkedMapOf<String, String>()
    ZipInputStream(bytes.inputStream()).use { zip ->
        while (true) {
            val name = zip.nextEntry?.name ?: break
            check(parts.put(name, zip.readBytes().decodeToString()) == null)
        }
    }
    check(parts.keys.containsAll(listOf("[Content_Types].xml", "_rels/.rels")))
    val parser = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
    for ((name, xml) in parts) {
        val doc = parser.parse(xml.byteInputStream())
        val relationships = doc.getElementsByTagNameNS("*", "Relationship")
        val ids = mutableSetOf<String>()
        repeat(relationships.length) { i ->
            val attrs = relationships.item(i).attributes
            check(ids.add(attrs.getNamedItem("Id").nodeValue))
            val base = name.substringBeforeLast("_rels/")
            val part = URI("/$base").resolve(attrs.getNamedItem("Target").nodeValue).path.removePrefix("/")
            check(part in parts) { "Missing $part in $name" }
        }
    }
    return parts
}

private fun reject(format: String, text: String) {
    val stream = Probe()
    check(runCatching { DocumentOutput.write(format, text, stream) }.exceptionOrNull() is IllegalArgumentException)
    check(!stream.closed && stream.size() == 0)
}

private fun rejectCode(text: String) {
    check(!DocumentOutput.isDocumentBody(text))
    for (format in listOf("docx", "xlsx", "pptx", "pdf")) reject(format, text)
}

fun main(args: Array<String>) {
    val requests = mapOf("生成Word文档" to "docx", "请导出 Excel" to "xlsx", "帮我做PPT" to "pptx",
        "把这份Word转为PDF" to "pdf", "如何制作PPT" to null, "不要生成 PDF" to null,
        "写一个PPT大纲" to null, "生成PDF和Word" to null, "总结这个PDF" to null)
    requests.forEach { (text, expected) -> check(DocumentOutput.format(text) == expected) { text } }
    val title = "中文🐋 & <测试>"
    val cases = mapOf("docx" to "$title\r\n第二段", "xlsx" to "标题\t说明\n$title\t=1+1",
        "pptx" to "$title\n第一项\n---\n第二页\n第二项")
    for ((format, text) in cases) {
        val bytes = generate(format, text)
        val parts = inspect(bytes)
        check(parts.values.any { "中文🐋 &amp; &lt;测试&gt;" in it })
        when (format) {
            "docx" -> check("第二段" in parts.getValue("word/document.xml"))
            "xlsx" -> check(parts.getValue("xl/worksheets/sheet1.xml").let { "=1+1" in it && "<f>" !in it })
            "pptx" -> check("第二项" in parts.getValue("ppt/slides/slide2.xml"))
        }
        inspect(generate(format, "内容\u0000\ud800\uffff"))
        val broken = object : java.io.OutputStream() {
            var closed = false
            override fun write(b: Int) { throw IOException("full") }
            override fun close() { closed = true }
        }
        check(runCatching { DocumentOutput.write(format, text, broken) }.exceptionOrNull() is IOException)
        check(!broken.closed)
        if ("--base64" in args) println("$format:${Base64.getEncoder().encodeToString(bytes)}")
        else println("PASS $format ${parts.size} parts, ${bytes.size} bytes")
    }
    for (format in cases.keys + "pdf") {
        rejectCode("以下是生成文档的脚本：\n```python\nfrom docx import Document\n```")
        rejectCode("from docx import Document\ndoc = Document()\ndoc.save('report.docx')")
        rejectCode("import openpyxl\nwb = openpyxl.Workbook()\nwb.save('report.xlsx')")
        check(format in DocumentOutput.instruction(format))
        reject(format, " \n\t")
        reject(format, "x".repeat(100_001))
        reject(format, "x\n".repeat(5001))
    }
    reject("invalid", title)
    reject("xlsx", "x\t".repeat(256))
    reject("xlsx", "x".repeat(32768))
    reject("pptx", "---")
    reject("pptx", "x\n---\n".repeat(81))
    if ("--base64" !in args) println("PASS 9 intents, invalid input, limits, XML, relationships and stream ownership")
}

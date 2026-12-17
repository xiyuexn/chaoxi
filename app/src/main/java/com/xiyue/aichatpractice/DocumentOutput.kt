package com.xiyue.aichatpractice

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object DocumentOutput {
    private val kinds = mapOf(
        "docx" to Regex("(?<![a-z])(?:docx?|word)(?![a-z])"),
        "xlsx" to Regex("(?<![a-z])(?:xlsx?|excel)(?![a-z])|电子表格|工作簿"),
        "pptx" to Regex("(?<![a-z])(?:pptx?|powerpoint)(?![a-z])|幻灯片|演示文稿"),
        "pdf" to Regex("(?<![a-z])pdf(?![a-z])")
    )
    private val quoted = Regex("“[^”]*”|「[^」]*」|『[^』]*』|\"[^\"]*\"|`[^`]*`")
    private val exclude = Regex(
        "不要|不必|不想|不用|无需|不需要|不生成|不做|不导出|不允许|不能|暂不|禁止|取消|别(?:再|给|帮|做|生成|制作|导出|写|发|转)|只(?:要|需|给我)?(?:文字|文本|内容|大纲|正文)|" +
            "怎么|如何|为什么|是什么|什么意思|教我|讨论|聊聊|讲讲|教程|步骤|方法|代码|脚本|提示词|功能|支持|能否|能不能|[吗么][？?。!！]?$|" +
            "(?:pptx?|幻灯片|演示文稿|word|excel|pdf|文档|表格)(?:的)?(?:大纲|思路|文案|讲稿)"
    )
    private val action = Regex("^(?:请|麻烦|帮我|帮忙|替我|给我|为我|直接|再|你|并|然后|最后){0,5}(?:制作|生成|创建|新建|做|写|导出|输出|保存|另存|整理成|整理为|转成|转为|转换成|转换为|制成|提供|来)|^(?:请)?(?:给我|发我|我想要|我需要)(?:一|1)?(?:份|个|张)")
    private val convert = Regex("做成|制成|生成|制作|导出|输出为|另存为|保存为|整理成|整理为|转成|转为|转换成|转换为")
    private val reference = Regex("^(?:请|帮我|给我|麻烦|为我){0,3}(?:把|将|用|根据|参考|按|结合|基于|总结|概括|分析|提取|整理)")
    private val existing = Regex("^(?:一下)?(?:这|那|刚才|已有|上传)|的(?:摘要|总结|概括|分析|解读|内容|要点|读后感|说明)")

    fun format(text: String): String? {
        if (text.length > 32_768) return null
        val request = quoted.replace(text, "").lowercase().replace(Regex("[ \\t]+"), "")
        if (exclude.containsMatchIn(request)) return null
        val results = mutableSetOf<String>()
        for (clause in request.split(Regex("[，,。；;！!？?\\n]"))) {
            val direct = action.find(clause)
            val start = when {
                direct != null -> direct.range.last + 1
                reference.containsMatchIn(clause) -> convert.find(clause)?.range?.last?.plus(1) ?: continue
                else -> continue
            }
            val target = clause.drop(start).substringBefore('：').substringBefore(':').take(96)
            if (existing.containsMatchIn(target)) continue
            val explicit = kinds.filterValues { it.containsMatchIn(target) }.keys
            when {
                explicit.isNotEmpty() -> results.addAll(explicit)
                "文档" in target -> results.add("docx")
                "表格" in target && Regex("文件|下载|附件|发给我|发我|导出|保存").containsMatchIn(request) -> results.add("xlsx")
            }
        }
        return results.singleOrNull()
    }

    private val generatedCode = Regex(
        "(?is)(?:```|~~~)|^\\s*#!|\\b(?:from\\s+(?:docx|openpyxl|pptx)|import\\s+(?:docx|openpyxl|pptx)|Document\\s*\\(|Workbook\\s*\\(|Presentation\\s*\\(|add_paragraph\\s*\\(|add_table\\s*\\(|save\\s*\\()|(?:python|node)\\s+\\S+\\.(?:py|js|mjs)\\b"
    )

    fun isDocumentBody(text: String): Boolean = text.isNotBlank() && !generatedCode.containsMatchIn(text)

    fun instruction(format: String): String = "你只负责撰写最终正文，潮汐会在手机本地把它制作成 $format 文件并提供保存按钮。直接输出读者应在文件里看到的内容。不要输出生成文件的脚本、命令、代码围栏、下载链接或交付说明。" + when (format) {
        "docx", "pdf" -> "直接输出完整纯文本正文，标题独占一行，各段用换行分开。"
        "xlsx" -> "输出纯 TSV，首行列名，每行一条记录，用真实制表符（Tab）分列，空值留空，各行列数一致。单元格按文本写入，不用公式。"
        "pptx" -> "每张幻灯片第一行是短标题，接下来每行一个要点，建议不超过六行、每行不超过30字。相邻幻灯片之间用独占一行的 --- 分隔。"
        else -> throw IllegalArgumentException("不支持的文档格式")
    }

    fun write(format: String, body: String, output: OutputStream) {
        require(format in setOf("docx", "xlsx", "pptx", "pdf")) { "不支持的文档格式" }
        require(body.length <= 100_000) { "文档过长，请分批生成" }
        require(isDocumentBody(body)) { "模型返回了脚本或代码，而不是文档正文；未生成文件，请修改请求后重试。" }
        val text = body.replace("\r\n", "\n").replace('\r', '\n')
            .filter { it == '\n' || it == '\t' || it in ' '..'\ufffd' }.trim('\n')
        require(text.isNotBlank()) { "文档内容为空" }
        require(text.count { it == '\n' } < 5000) { "文档行数过多" }
        if (format == "pdf") return pdf(text, output)
        val files = Package()
        when (format) {
            "docx" -> files.word(text)
            "xlsx" -> files.sheet(text)
            "pptx" -> files.deck(text)
            else -> throw IllegalArgumentException("不支持的文档格式")
        }
        files.writeTo(output)
    }

    private fun pdf(text: String, output: OutputStream) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 515)
            .setLineSpacing(4f, 1f).build()
        val document = PdfDocument()
        try {
            var line = 0
            var number = 0
            while (line < layout.lineCount) {
                require(++number <= 100) { "PDF 超过 100 页，请分批生成" }
                val top = layout.getLineTop(line)
                do { line++ } while (line < layout.lineCount && layout.getLineBottom(line) - top <= 762)
                val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
                try {
                    page.canvas.apply {
                        translate(40f, 40f - top)
                        clipRect(0, top, 515, layout.getLineTop(line))
                        layout.draw(this)
                    }
                } finally {
                    document.finishPage(page)
                }
            }
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    private const val NS = "http://schemas.openxmlformats.org"
    private const val REL = "$NS/officeDocument/2006/relationships"
    private const val DRAW = "$NS/drawingml/2006/main"
    private const val PPT = "xmlns:p=\"$NS/presentationml/2006/main\" xmlns:a=\"$DRAW\" xmlns:r=\"$REL\""
    private const val TREE = """<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>"""
    private fun xml(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private class Package {
        private val entries = linkedMapOf<String, String>()
        private val types = StringBuilder()

        fun part(path: String, type: String, data: String) {
            if (entries.isEmpty()) links("_rels/.rels", listOf("officeDocument" to path))
            types.append("""<Override PartName="/$path" ContentType="application/vnd.openxmlformats-officedocument.$type+xml"/>""")
            entries[path] = data
        }

        fun links(path: String, targets: List<Pair<String, String>>) {
            entries[path] = buildString {
                append("""<Relationships xmlns="$NS/package/2006/relationships">""")
                targets.forEachIndexed { i, (type, target) ->
                    append("""<Relationship Id="rId${i + 1}" Type="$REL/$type" Target="$target"/>""")
                }
                append("</Relationships>")
            }
        }

        fun writeTo(output: OutputStream) {
            entries["[Content_Types].xml"] = """<Types xmlns="$NS/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>$types</Types>"""
            // Closing the ZIP releases its deflater, but the caller owns the destination.
            val borrowed = object : OutputStream() {
                override fun write(b: Int) = output.write(b)
                override fun write(b: ByteArray, off: Int, len: Int) = output.write(b, off, len)
                override fun flush() = output.flush()
            }
            ZipOutputStream(borrowed.buffered()).use { zip ->
                entries.forEach { (path, data) ->
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(data.toByteArray())
                    zip.closeEntry()
                }
            }
        }
    }

    private fun Package.word(text: String) {
        part("word/document.xml", "wordprocessingml.document.main", buildString {
            append("""<w:document xmlns:w="$NS/wordprocessingml/2006/main"><w:body>""")
            text.lineSequence().forEach { line ->
                val content = xml(line).replace("\t", """</w:t><w:tab/><w:t xml:space="preserve">""")
                append("""<w:p><w:r><w:t xml:space="preserve">$content</w:t></w:r></w:p>""")
            }
            append("</w:body></w:document>")
        })
    }

    private fun Package.sheet(text: String) {
        val ns = "$NS/spreadsheetml/2006/main"
        part("xl/workbook.xml", "spreadsheetml.sheet.main", """<workbook xmlns="$ns" xmlns:r="$REL"><sheets><sheet name="数据" sheetId="1" r:id="rId1"/></sheets></workbook>""")
        links("xl/_rels/workbook.xml.rels", listOf("worksheet" to "worksheets/sheet1.xml"))
        require(text.count { it == '\t' || it == '\n' } < 20_000) { "表格超过 20000 格" }
        part("xl/worksheets/sheet1.xml", "spreadsheetml.worksheet", buildString {
            append("""<worksheet xmlns="$ns"><sheetFormatPr defaultColWidth="22" defaultRowHeight="18"/><sheetData>""")
            text.lineSequence().forEachIndexed { row, line ->
                append("""<row r="${row + 1}">""")
                line.split('\t', limit = 257).forEachIndexed { col, value ->
                    require(col < 256 && value.length <= 32767) { "表格列数或单元格内容超限" }
                    val name = (if (col < 26) "" else ('A' + (col / 26 - 1)).toString()) + ('A' + col % 26)
                    append("""<c r="$name${row + 1}" t="inlineStr"><is><t xml:space="preserve">${xml(value)}</t></is></c>""")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        })
    }

    private fun Package.deck(text: String) {
        val slides = text.split(Regex("(?m)^[ \\t]*---[ \\t]*$"))
            .map { it.trim() }.filter { it.isNotEmpty() }
        require(slides.size in 1..80) { "幻灯片为空或超过 80 页" }
        val ids = slides.indices.joinToString("") { """<p:sldId id="${256 + it}" r:id="rId${it + 2}"/>""" }
        part("ppt/presentation.xml", "presentationml.presentation.main", """
            <p:presentation $PPT><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>
            <p:sldIdLst>$ids</p:sldIdLst><p:sldSz cx="12192000" cy="6858000" type="screen16x9"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
        links("ppt/_rels/presentation.xml.rels", listOf("slideMaster" to "slideMasters/slideMaster1.xml") +
            slides.indices.map { "slide" to "slides/slide${it + 1}.xml" })
        part("ppt/slideMasters/slideMaster1.xml", "presentationml.slideMaster", """
            <p:sldMaster $PPT><p:cSld>$TREE</p:spTree></p:cSld>
            <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
            <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst></p:sldMaster>""")
        val layout = "slideLayout" to "../slideLayouts/slideLayout1.xml"
        links("ppt/slideMasters/_rels/slideMaster1.xml.rels", listOf(layout, "theme" to "../theme/theme1.xml"))
        part("ppt/slideLayouts/slideLayout1.xml", "presentationml.slideLayout", """<p:sldLayout $PPT type="blank" preserve="1"><p:cSld name="空白">$TREE</p:spTree></p:cSld></p:sldLayout>""")
        links("ppt/slideLayouts/_rels/slideLayout1.xml.rels", listOf("slideMaster" to "../slideMasters/slideMaster1.xml"))
        part("ppt/theme/theme1.xml", "theme", theme())
        slides.forEachIndexed { i, slide ->
            val lines = slide.lines().filter { it.isNotBlank() }
            require(slide.length <= 1000 && lines.size <= 20) { "第 ${i + 1} 页内容太多，请拆页" }
            val paragraphs = lines.mapIndexed { index, line ->
                val style = if (index == 0) "sz=\"3200\" b=\"1\"" else "sz=\"2000\""
                """<a:p><a:pPr><a:spcAft><a:spcPts val="800"/></a:spcAft></a:pPr><a:r><a:rPr lang="zh-CN" $style><a:solidFill><a:srgbClr val="163647"/></a:solidFill></a:rPr><a:t>${xml(line)}</a:t></a:r></a:p>"""
            }.joinToString("")
            part("ppt/slides/slide${i + 1}.xml", "presentationml.slide", """
                <p:sld $PPT><p:cSld>$TREE<p:sp><p:nvSpPr><p:cNvPr id="2" name="正文"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
                <p:spPr><a:xfrm><a:off x="635000" y="508000"/><a:ext cx="10922000" cy="5842000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>
                <p:txBody><a:bodyPr wrap="square"><a:normAutofit/></a:bodyPr><a:lstStyle/>$paragraphs</p:txBody></p:sp></p:spTree></p:cSld></p:sld>""")
            links("ppt/slides/_rels/slide${i + 1}.xml.rels", listOf(layout))
        }
    }

    private fun theme(): String {
        val names = "dk1 lt1 dk2 lt2 accent1 accent2 accent3 accent4 accent5 accent6 hlink folHlink".split(' ')
        val colors = "163647 FFFFFF 245468 F3F7FA 008587 366CA4 CC7A45 93529B 517948 995465 005AAA 703080".split(' ')
        val palette = names.zip(colors).joinToString("") { (key, value) -> """<a:$key><a:srgbClr val="$value"/></a:$key>""" }
        val fonts = """<a:latin typeface="Arial"/><a:ea typeface="Microsoft YaHei"/><a:cs typeface="Arial"/>"""
        val fill = """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>"""
        val lines = """<a:ln w="12700">$fill</a:ln>""".repeat(3)
        val effects = "<a:effectStyle><a:effectLst/></a:effectStyle>".repeat(3)
        return """<a:theme xmlns:a="$DRAW" name="潮汐"><a:themeElements><a:clrScheme name="潮汐">$palette</a:clrScheme>
            <a:fontScheme name="潮汐"><a:majorFont>$fonts</a:majorFont><a:minorFont>$fonts</a:minorFont></a:fontScheme>
            <a:fmtScheme name="潮汐"><a:fillStyleLst>${fill.repeat(3)}</a:fillStyleLst><a:lnStyleLst>$lines</a:lnStyleLst>
            <a:effectStyleLst>$effects</a:effectStyleLst><a:bgFillStyleLst>${fill.repeat(3)}</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"""
    }
}

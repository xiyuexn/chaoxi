package com.xiyue.aichatpractice

import java.io.File
import java.io.StringReader
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.*
import org.xml.sax.helpers.DefaultHandler

internal object DocumentInput {
    fun extract(file: File, name: String): String {
        require(file.length() in 1..20L*1024*1024) { "本地读取限 20 MiB，文件不能为空。" }
        val ext=name.substringAfterLast('.').lowercase()
        val out=StringBuilder()
        fun put(s:String) { require(s.length<=120000-out.length) { "请拆分文件，提取文字超过 12 万字符。" }; out.append(s) }
        var valid=false
        fun text(s:String) { put(s); if(s.isNotBlank()) valid=true }
        try {
            when(ext) {
                "txt","csv","md" -> {
                    require(file.length()<=360003)
                    val b=file.readBytes()
                    val utf16=b.size>=2 && (java.nio.ByteBuffer.wrap(b).short.toInt() and 65535) in listOf(65534,65279)
                    val s=(if(utf16) Charsets.UTF_16 else Charsets.UTF_8).newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString().removePrefix("\uFEFF")
                    require('\u0000' !in s); text(s)
                }
                "pdf" -> {
                    require(android.os.Build.VERSION.SDK_INT>=35) { "本机读取 PDF 需要 Android 15。" }
                    val fd=android.os.ParcelFileDescriptor.open(file,android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                    fd.use { android.graphics.pdf.PdfRenderer(it).use { pdf ->
                        require(pdf.pageCount<=200) { "PDF 超过 200 页。" }
                        repeat(pdf.pageCount) { n -> pdf.openPage(n).use { page ->
                            put("【第 ${n+1} 页】\n")
                            val blocks=page.textContents
                            if(blocks.none { it.text.isNotBlank() }) put("（未提取到文字）\n")
                            blocks.forEach { text(it.text); put("\n") }
                        } }
                    } }
                }
                "docx","pptx","xlsx" -> ZipFile(file).use { zip ->
                    require(zip.size()<=2048 && zip.getEntry("[Content_Types].xml")!=null)
                    var budget=16*1024*1024
                    var nodes=400000
                    val factory=SAXParserFactory.newInstance().apply { isNamespaceAware=true }
                    fun parse(path:String,start:(String,Attributes)->Unit={_,_->},end:(String,String)->Unit) {
                        val e=requireNotNull(zip.getEntry(path))
                        require(e.size in 1L..minOf(budget,4194304).toLong()) { "文档结构过大，请拆分。" }
                        budget-=e.size.toInt()
                        val bytes=ByteArray(e.size.toInt())
                        zip.getInputStream(e).use { java.io.DataInputStream(it).readFully(bytes); require(it.read()==-1) }
                        val raw=bytes.decodeToString(throwOnInvalidSequence=true).removePrefix("\uFEFF")
                        require("<!DOCTYPE" !in raw && "<!ENTITY" !in raw && '\u0000' !in raw)
                        factory.newSAXParser().parse(InputSource(StringReader(raw)),object:DefaultHandler(){
                            var depth=0
                            val value=StringBuilder()
                            override fun resolveEntity(publicId:String?,systemId:String?):InputSource=throw SAXException()
                            override fun startElement(uri:String,local:String,q:String,a:Attributes){
                                require(++depth<=96 && --nodes>=0); value.clear(); start(local,a)
                            }
                            override fun characters(c:CharArray,i:Int,n:Int){ value.append(c,i,n) }
                            override fun endElement(uri:String,local:String,q:String){ depth--;end(local,value.toString());value.clear() }
                        })
                    }
                    fun paragraphs(path:String) = parse(path) { tag,v -> when(tag){
                        "t" -> text(v)
                        "p","br","tr" -> put("\n")
                        "tab","tc" -> put("\t")
                    } }
                    if(ext=="docx") paragraphs("word/document.xml") else {
                        val sheet=ext=="xlsx"
                        val dir=if(sheet) "xl" else "ppt"
                        val main=if(sheet) "workbook" else "presentation"
                        val targets=mutableMapOf<String,String>()
                        parse("$dir/_rels/$main.xml.rels",{tag,a -> if(tag=="Relationship" && a.getValue("TargetMode")!="External") {
                            val t=a.getValue("Target"); targets[a.getValue("Id")]=if(t.startsWith('/')) t.drop(1) else "$dir/$t"
                        } }) {_,_->}
                        val parts=mutableListOf<Pair<String,String>>()
                        parse("$dir/$main.xml",{tag,a -> if(tag==if(sheet) "sheet" else "sldId") {
                            val i=(0 until a.length).first { a.getLocalName(it)=="id" && a.getURI(it).endsWith("/relationships") }
                            val path=targets.getValue(a.getValue(i)); require(path.startsWith(if(sheet) "xl/worksheets/" else "ppt/slides/") && parts.size<512)
                            parts.add(a.getValue("name").orEmpty() to path)
                        } }) {_,_->}
                        val shared=mutableListOf<String>()
                        val item=StringBuilder()
                        if(sheet && zip.getEntry("xl/sharedStrings.xml")!=null) parse("xl/sharedStrings.xml"){tag,v->
                            if(tag=="t") item.append(v)
                            if(tag=="si"){shared.add(item.toString());item.clear()}
                        }
                        parts.forEachIndexed { i,(title,path) ->
                            if(!sheet){ put("【幻灯片 ${i+1}】\n"); paragraphs(path) } else {
                                put("【工作表：$title】\n")
                                var type="";var ref="";var formula=""
                                parse(path,{tag,a -> if(tag=="c"){type=a.getValue("t").orEmpty();ref=a.getValue("r").orEmpty();item.clear();formula=""} }) { tag,v ->
                                    when(tag){
                                        "t","v" -> item.append(v)
                                        "f" -> formula=v
                                        "c" -> {
                                            val raw=item.toString()
                                            put("$ref="); text(when {
                                                type=="s" -> shared[raw.toInt()]
                                                raw.isEmpty() && formula.isNotEmpty() -> "=$formula"
                                                type=="b" -> if(raw=="1") "TRUE" else "FALSE"
                                                else -> raw
                                            });put("\t")
                                        }
                                        "row" -> put("\n")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> error("unsupported")
            }
        } catch(e:Exception) { throw IllegalArgumentException("请检查文档是否损坏、加密、格式不符或过大；文本请使用 UTF-8。",e) }
        require(valid) { "未提取到文字，扫描件请先做文字识别。" }
        return out.toString()
    }
}

# 潮汐 · Chaoxi

![潮汐图标](app/src/main/res/drawable-nodpi/assistant_portrait.jpg)

**一款自备 API Key 的开源 Android AI 助手。**  
用 Kotlin 与 Jetpack Compose 编写，把聊天、文件、文档和图片生成放进同一个对话。

- 当前源码版本：**1.2.2**（versionCode 21）
- 系统要求：Android 8.0+（minSdk 26，targetSdk 35）
- 开源许可：MIT
- 公开源码包：[潮汐-1.2.2-公开源码.zip](<dist/潮汐-1.2.2-公开源码.zip>)
- 发布页：[v1.2.2](https://github.com/xiyuexn/chaoxi/releases/tag/v1.2.2)

> 潮汐不内置任何 API Key。请准备自己的模型服务凭证，并遵守相应平台的使用条款；调用 API 可能产生费用。

## 它能做什么

### 对话与模型

- **DeepSeek 官方 API**：填写自己的 DeepSeek API Key 即可聊天。
- **自定义供应商**：支持 DeepSeek、OpenAI、Anthropic 三种协议，可配置服务地址、模型和对应的 API Key，按需切换不同服务。
- **普通模式 / 自定义模式**：普通模式使用官方服务；自定义模式按“供应商优先”的设置使用所选供应商、协议和模型。
- **深度思考与联网搜索**：可请求模型返回思考过程，并使用带来源的智能搜索。联网搜索目前只支持 DeepSeek 官方接口；其他供应商是否支持，以该供应商为准。
- **个性化**：自定义模式可填写人设；还可选择浅色、深色或跟随系统主题，调整回复语言、字号和聊天背景。

### 消息、文件与文档

- **对话附件**：可在消息中附带文档。DeepSeek 官方接口会直接上传并解析 Word、PPT、Excel、PDF 等文档；使用其他供应商时，潮汐会先在手机上提取文字，只发送提取的文本和文件名。支持 DOCX、XLSX、PPTX、TXT、MD、CSV 和 PDF（本机 PDF 提取需要 Android 15 或更高版本）。
- **生成可保存的文档**：模型负责正文，潮汐在手机本地生成 Word（DOCX）、Excel（XLSX）、PowerPoint（PPTX）或 PDF 文件，再由你选择保存位置。
- **导入 DeepSeek 对话**：支持导入 DeepSeek 官方手机端导出的 v3 ZIP 对话包，并追加到本机历史；重复导入同一文件会自动跳过。
- **导出聊天记录**：可以导出单段对话或全部历史。导出内容不包含生成的原图文件。

### 图片与视频

- **Seedream 文生图**：使用火山方舟（字节跳动）的 Seedream 服务，图片生成 API Key 与聊天 API Key 分开保存。只有你明确要求生成图片时才会发起请求。
- **续图**：同一会话成功出图后，可以说“再来一张”，沿用上一轮主题继续生成。
- **看图与保存**：点开生成图片可双指缩放、放大后拖动；点缩略图右下角的下载按钮可保存原图到系统相册。
- **文生视频（实验性）**：源码中有视频生成入口和视频供应商设置，但尚未完成完整实测，不能保证成功出片。提交前请核对模型与费用；停止等待不代表取消云端任务。

### 隐私与数据

- API Key 在手机上加密保存，聊天记录和附件也只保存在当前设备。
- 发布包不包含 API Key、签名密钥、历史归档、APK、构建缓存或本机的 `local.properties`。

## 仓库内容

- `app/src/`：AndroidManifest、Kotlin 源码、界面与图标资源，以及随包附带的许可文件。
- `app/build.gradle`、`settings.gradle`、`gradle.properties`：项目构建配置。
- `docs/api-tutorial.md`：如何申请 DeepSeek 和火山方舟 API Key，以及怎么在潮汐里使用。
- `qa/`：文档输出、历史导出、图片请求和 Seedream 传输的冒烟测试源码。
- `dist/`：公开源码包压缩文件。
- `README-1.2.2.txt`：源码包说明。
- `LICENSE.txt`：MIT 许可证。

> 为保证公开仓库不暴露作者本机环境，公开版剔除了两篇含本机路径的内部研究笔记；应用源码、构建配置与其余文件未改动。

## 版本与构建

当前是 **1.2.2 源码快照**，打包日期为 2026-12-18。本次发布只做打包和一致性校验，**没有重新编译**，仓库也不包含 APK 或 Gradle Wrapper。

源码声明的工具链为 JDK 17、Android SDK 35、Android Gradle Plugin 8.7.3 与 Kotlin 2.0.21。若要在本地构建，请准备兼容的 Gradle 环境（开发环境使用 Gradle 8.9），在 Android Studio 中打开仓库根目录，完成 Gradle Sync 后编译 `app`。

## 开源许可

项目以 [MIT License](LICENSE.txt) 开源。界面图标和运行时第三方组件的许可原文位于 `app/src/main/assets/licenses/`。

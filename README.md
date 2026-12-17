![潮汐 Chaoxi · Android AI 助手，纸船驶向海边的灯塔](docs/assets/chaoxi.jpg)

# 潮汐 · Chaoxi

**把一份草稿发给你选的模型，和它一起修改，再把定稿存成手机上的文件。** 潮汐是一个开源 Android AI 客户端，可直连 DeepSeek，也能切换到你配置的服务。想给文档配图，可以在同一段对话里单独调用 Seedream。

[下载 v1.2.2 源码 ZIP](https://github.com/xiyuexn/chaoxi/releases/download/v1.2.2/Chaoxi-1.2.2-public-source.zip) · [构建与安装](docs/build.md) · [配置 API](docs/api-tutorial.md) · [发布说明](https://github.com/xiyuexn/chaoxi/releases/tag/v1.2.2)

> **下载前请看：** v1.2.2 提供源码，没有可直接安装的 APK。运行需要 Android 8.0 或更高版本。编译不需要密钥；使用在线功能需要自备对应服务的 API Key，服务商可能按用量收费。

## 试一次：从读书会草稿到海报

新建会话，依次发送下面三条消息。前两步用聊天服务，第三步需要单独配置火山方舟。

1. **检查草稿**　「周六傍晚在白塔下办海边读书会，大家带一本喜欢的书。这份通知还缺什么？」
2. **保存定稿**　「请生成一份 Word 通知，补充集合时间为周六 17:30，地点是白塔下。」模型写好正文后，点保存，选择文件夹。
3. **配一张图**　「生成一张读书会海报，傍晚的海边、白色灯塔、一本摊开的书，顶部留白。」预览满意后，点缩略图右下角下载原图。

想换画风？在成功出图的会话里接着发「再来一张，换成水彩风」。潮汐会沿用之前的文字描述重新生成，不是直接修改上一张原图。

## 怎么选服务

| 你想做的事 | 在潮汐里怎么做 |
| --- | --- |
| 聊天、深度思考、查找带来源的回答 | 直连 DeepSeek。智能搜索仅对官方接口开放，深度思考开关只用于 DeepSeek 协议。 |
| 切换模型或服务商 | 在「数据管理」中添加 DeepSeek、OpenAI 或 Anthropic 协议的供应商，选好模型，打开「优先启用供应商」。 |
| 改变回答风格 | 在「通用设置」选择自定义模式，设置人格与聊天背景，再新建会话。换风格不等于换服务商。 |
| 阅读文件 | 点回形针选择附件。官方接口上传原件；其他接口接收手机提取的文字和文件名。[查看格式、限制和费用](docs/api-tutorial.md#attachments) |
| 生成办公文件 | 指定一种格式：Word、Excel、PowerPoint 或 PDF。模型生成内容，手机生成文件。Excel 单元格按文本写入。 |
| 生成图片或保存问答 | 生图使用火山方舟 Seedream；回复下方的转发按钮则把这次问答保存为图片，不需要生图服务。 |
| 迁移聊天记录 | 可导入 DeepSeek 官方手机端 v3 ZIP，或导出潮汐对话为 JSON。两种格式不能互换，生成的原图和文档要另存。 |

在「通用设置」里还可以调整回复语言、字号，选择浅色、深色或跟随系统。点开生成的图片可以双指缩放，放大后可拖动查看细节。

**文生视频仍在实验中。** v1.2.2 有视频供应商配置和提交确认界面，尚未完成真实出片验证。停止等待不代表云端任务已经取消。

## 发送前，先看数据会去哪里

密钥在设备上加密保存，调用时会发给对应服务做身份验证。聊天记录保存在手机上，但请求会携带消息及相关上下文。**切换供应商后，如果不想把旧对话带给新服务，请新建会话。** [查看附件、密钥与历史记录说明](docs/api-tutorial.md#privacy)

## 开发与反馈

使用 Kotlin、Jetpack Compose 和 Material 3 开发。可从 [应用入口](app/src/main/java/com/xiyue/aichatpractice/MainActivity.kt)、[供应商选择](app/src/main/java/com/xiyue/aichatpractice/CustomProviderClient.kt) 或 [文档生成](app/src/main/java/com/xiyue/aichatpractice/DocumentOutput.kt) 开始阅读。构建环境、源码包校验值与 [四组离线测试](docs/build.md#checks) 见构建指南。

[反馈问题](https://github.com/xiyuexn/chaoxi/issues/new) 时，请写明 Android 版本、潮汐版本、所选协议、操作步骤和错误提示。请先遮住密钥、个人信息和私人对话，不要附上完整聊天备份。

项目采用 [MIT 许可](LICENSE.txt)。图标和第三方组件的许可见 [许可目录](app/src/main/assets/licenses/)。封面为 AI 辅助创作的项目插画，不是应用截图。

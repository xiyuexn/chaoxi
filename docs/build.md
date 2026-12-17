# 从源码构建潮汐 1.2.2

[返回首页](../README.md) · [安装后配置 API](api-tutorial.md)

本页以 **Android 8.0+、应用版本 1.2.2（versionCode 21）** 为准。源码不含安装包、作者签名密钥、API Key 或 Gradle Wrapper。构建不需要开通任何模型服务。

## 1. 取得源码

可以下载 [Release 的公开源码包](https://github.com/xiyuexn/chaoxi/releases/download/v1.2.2/Chaoxi-1.2.2-public-source.zip) 或 [仓库内的同一份 ZIP](../dist/潮汐-1.2.2-公开源码.zip)。两者均为 178,691 字节，SHA-256 为：

```text
1a9c9d1f7204bcc3cd399aa951285f288af45d5063157d8143a68428fd8a23e0
```

Windows PowerShell 可用 `Get-FileHash .\Chaoxi-1.2.2-public-source.zip -Algorithm SHA256` 校验。GitHub 自动生成的 **Source code (zip)** 是另一份仓库归档，不适用这个指纹。

解压后进入包含 `settings.gradle` 的目录。发布包内的教程保留了发布时的内容，关于密钥和上传行为请以[主分支的使用指南](https://github.com/xiyuexn/chaoxi/blob/main/docs/api-tutorial.md)为准。也可以直接克隆发布标签：

```sh
git clone --branch v1.2.2 --depth 1 https://github.com/xiyuexn/chaoxi.git
cd chaoxi
```

## 2. 准备工具链

| 工具 | 本版使用的版本 |
| --- | --- |
| JDK / Gradle | JDK 17、Gradle 8.9（单独安装） |
| Android SDK | Platform 35、Build Tools 34.0.0；安装到设备时另需 Platform Tools |
| 构建插件 | Android Gradle Plugin 8.7.3、Kotlin 与 Compose 插件 2.0.21，由 Gradle 解析 |

让 `JAVA_HOME` 指向 JDK 17，`ANDROID_HOME` 指向 SDK 根目录，将 Gradle 的 `bin` 加入 `PATH`。运行 `gradle --version` 确认版本。也可以在 Android Studio 中打开项目根目录，选择本机 Gradle 8.9 和 JDK 17，再同步项目。不要提交本机的 `local.properties`。

## 3. 编译与安装

```sh
gradle :app:assembleDebug
```

首次构建通常需要联网下载插件和依赖。若已有完整缓存，可用 `gradle --offline :app:assembleDebug`。看到 `BUILD SUCCESSFUL` 后，调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。

将 SDK 的 `platform-tools` 加入 `PATH`，在测试机上启用 USB 调试并授权电脑，再运行：

```sh
adb devices
adb install app/build/outputs/apk/debug/app-debug.apk
```

如果手机已有相同包名 `com.xiyue.aichatpractice` 但签名不同的应用，不能直接覆盖安装。**先用模拟器或另一台测试机，不要为覆盖安装贸然卸载旧版。** 卸载可能清除对话与本机文件。

<a id="checks"></a>

## 验证范围

从上述公开 ZIP 解压后，在 Windows 上用已有依赖缓存完成了调试构建。用 `aapt dump badging` 核对包名、版本和 SDK，用 `apksigner verify --verbose` 验证了调试签名。此结果只说明源码可以构建，不代表真机或付费服务已经实测。

[qa](../qa/) 下的四个测试是独立程序，不会随 `assembleDebug` 自动执行：

| 测试 | 离线检查内容 |
| --- | --- |
| [ImageRequestSmoke](../qa/ImageRequestSmoke.kt) | 区分讨论、否定、实际生图指令和续图。测试自带简化的 `ChatMessage`，与 `ImageRequest.kt` 单独编译。 |
| [DocumentOutputSmoke](../qa/DocumentOutputSmoke.kt) | 文档意图、DOCX/XLSX/PPTX 内部结构及异常输入，不覆盖 Android 的 PDF 实际绘制。 |
| [HistoryExportSmoke](../qa/HistoryExportSmoke.kt) | 选定对话、过滤范围及导出时移除本机图片路径。 |
| [SeedreamTransportSmoke](../qa/SeedreamTransportSmoke.java) | 模拟断线、HTTP 403 和成功响应，不向平台发送请求。 |

想先跑一个不需要 Android 设备的测试？安装 Kotlin 2.0.21 命令行编译器，在项目根目录执行：

```sh
kotlinc app/src/main/java/com/xiyue/aichatpractice/ImageRequest.kt qa/ImageRequestSmoke.kt -include-runtime -d image-check.jar
java -jar image-check.jar
```

成功时输出 `ImageRequest smoke: OK`。生成的 JAR 仅用于本机检查，不要提交。

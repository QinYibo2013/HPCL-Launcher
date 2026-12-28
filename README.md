<p align="center">
  <img src="config/launcher/hpcl-logo-96.png" width="80" height="80" alt="HPCL">
</p>

<h1 align="center">HPCL Launcher</h1>

<p align="center">
  <a href="https://github.com/QinYibo2013/HPCL-Launcher/releases">下载与更新说明</a> ·
  <a href="#quick-start">快速开始</a> ·
  <a href="#credentials">登录与下载源</a> ·
  <a href="#build">从源码构建</a> ·
  <a href="https://github.com/KJLLin/HPCL-Launcher">上游项目</a>
</p>

HPCL 是一款独立的 Minecraft: Java Edition 启动器。它基于 [HMCL](https://github.com/HMCL-dev/HMCL) [3.17.3](https://github.com/HMCL-dev/HMCL/commit/b81196481bdbc4d1efe5c7dcb5fe5ab0dc35d6ce)，使用 JavaFX 构建界面，交互设计参考 [PCL2](https://github.com/Meloong-Git/PCL)。这里是 [KJLLin/HPCL-Launcher](https://github.com/KJLLin/HPCL-Launcher) 的协作 fork，由 [QinYibo2013](https://github.com/QinYibo2013) 维护。

> **选择下载版本**　请认准标题中的版本号和代码提交。标有 `Ownership Review` 的独立送审包仅供审核，与本分支的功能和账户规则不同。

## main 开发构建 · 单文件游戏

主程序与标准模式使用同一份启动器代码。兼容模式在导出时使用同一套实例解析、类路径排序和 JVM 参数生成逻辑，运行时由原生外壳选择 Java、校验文件并直接启动游戏。详见[内核同步记录](docs/HMCL-AUTOMATION.md)。

1. 用新版启动器重新导出。原来的游戏 EXE 内含旧程序，不会自动更新。在「版本管理 → 管理 → 打包为单个文件」默认选中「Windows 兼容模式（独立直启）」。标准模式仍会打开 HPCL。
2. 勾选「在包内添加对应版本的 Java」后，启动器查找已校验的 Temurin 压缩包，必要时从 Adoptium 下载 Windows x64 发行包并校验 SHA-256。为避免复制个人证书和设置，不会直接复制已安装的 Java 目录。请保留发行包许可证。
3. 兼容 EXE 每次打开都显示本地用户名窗口，自动检查包内或本机 Java。手动模式可选择 java.exe 或 javaw.exe。启动时直接运行游戏主类，不会回退到 HPCL。游戏文件与 Windows 依赖必须完整，Java 本身仍须支持目标系统。

从源码编译需要 MinGW-w64、CMake、Ninja 和 Python 3，执行 `./gradlew :HMCL:makeDeb -PbuildCompat=true`。详见[构建工作流](.github/workflows/direct.yml)。

## HPCL-3.17.2 · 协作版预发布（旧版）

**[下载 JAR](https://github.com/QinYibo2013/HPCL-Launcher/releases/download/HPCL-3.17.2/HPCL-3.17.2.jar)** · [Windows EXE](https://github.com/QinYibo2013/HPCL-Launcher/releases/download/HPCL-3.17.2/HPCL-3.17.2.exe) · [全部平台、更新说明和校验值](https://github.com/QinYibo2013/HPCL-Launcher/releases/tag/HPCL-3.17.2)

推荐使用带 JavaFX 的 Java 21，最低 Java 17。发布包已内置微软登录所需的 HPCL 公共客户端 ID，无需自己申请或填写。首次登录仍需在微软官方页面授权，游戏所有权由 Minecraft 服务验证。CurseForge 需要单独配置。

此旧预发布版仅接入 HMCL 3.17.3 的游戏启动、实例清单解析和部分网络处理，该标签不包含 main 的完整迁移。Windows 兼容模式会先检查 Java，再准备游戏文件。进入「版本管理 → 管理 → 打包为单个文件」可选择模式、图标与便携 Java。Windows 7、10、11 真机与实际游戏启动仍待验证。

协作版请从上方链接更新。内置更新检查仍指向 KJLLin 上游。

[查看此版本源码](https://github.com/QinYibo2013/HPCL-Launcher/tree/HPCL-3.17.2) · [内核迁移记录](https://github.com/QinYibo2013/HPCL-Launcher/blob/HPCL-3.17.2/docs/HMCL-SYNC.md) · [上游自动检查说明](docs/HMCL-AUTOMATION.md)

<a id="quick-start"></a>

## 快速开始

1. 安装 **Java 17 或更高版本**，推荐使用带 JavaFX 的 Java 21。启动器使用的 Java 和游戏实例需要的 Java 可以不同。
2. 打开[本仓库的发布页](https://github.com/QinYibo2013/HPCL-Launcher/releases)，按平台选择一个文件。首次使用建议放在单独的可写目录中，升级前请备份存档。
3. 打开启动器，在首页选择账户，在「下载」中安装游戏版本和所需的加载器，再回到首页选择实例并点击「开始游戏」。

| 文件 | 适用平台 | 使用方式 |
| --- | --- | --- |
| `HPCL-*.jar` | Windows、macOS、Linux | 在文件所在目录运行 `java -jar "文件名.jar"`，替换为实际文件名 |
| `HPCL-*.exe` | Windows | 双击启动 |
| `HPCL-*.sh` | Linux、macOS | 为脚本添加执行权限后运行 |
| `HPCL-*.deb` | Debian、Ubuntu | 使用系统软件安装器安装 |

**如何核对下载文件？** 将计算结果与同一版本发布说明末尾的 SHA-256 对照。Windows PowerShell 使用 `Get-FileHash .\文件名.jar -Algorithm SHA256`，macOS 使用 `shasum -a 256 文件名.jar`，Linux 使用 `sha256sum 文件名.jar`。源码可在发布页的 Source code 中下载。

## 常用功能

| 想做什么 | 在哪里操作 |
| --- | --- |
| 安装游戏和模组 | 在「下载」选择 Minecraft 版本和 Forge、NeoForge、Fabric 等加载器，或搜索模组、整合包和资源包 |
| 查看下载进度 | 有任务时点击右下角的下载悬浮按钮，查看速度、剩余文件、分项状态或取消任务 |
| 导出整合包 | 打开「版本管理 → 管理 → 导出整合包」，按向导选择格式和内容 |
| 制作单文件实例 | 选择「版本管理 → 管理 → 打包为单个文件」，勾选要分享的内容，生成 Windows EXE |
| 导出含存档的 ZIP | 在单文件打包页勾选「单人游戏存档（导出 ZIP）」，选择一个存档，输出格式会切换为 ZIP |
| 管理 Java 和外观 | 在设置中管理运行时、主题、启动器字体和日志字体 |

需要随包提供运行时时，请使用允许再分发且与目标环境兼容的 Windows 便携 Java。**发布前请检查授权和隐私**，尤其是模组、资源包、截图、存档和服务器地址。实例包不授予游戏所有权，也不应包含登录令牌。

## 账户与登录

- 本地账户和外置认证账户沿用各自的启动流程，不会获得微软正版身份。服务器仍可要求正版验证。
- 微软账户需要完成官方授权和 Minecraft 服务验证。头像缓存仅用于显示，不能替代身份验证。

<a id="credentials"></a>

## 登录与下载源

使用上方预发布包时，无需设置微软登录环境变量。下表适用于自行构建或需要覆盖默认配置的用户。缺少 CurseForge 配置时仍可使用 Modrinth。

| 功能 | 运行时配置 | 自行构建 |
| --- | --- | --- |
| 微软登录 | 环境变量 `HPCL_MICROSOFT_CLIENT_ID` | `HPCL_BUILD_MICROSOFT_CLIENT_ID` 或用 `HPCL_MICROSOFT_CLIENT_ID_FILE` 指向仓库外的文件 |
| CurseForge | JVM 属性 `hmcl.curseforge.apikey` | `CURSEFORGE_API_KEY`，仅用于获准的构建 |

自行注册应用时，请在 [Microsoft Entra](https://entra.microsoft.com/) 注册桌面公共客户端，配置 `http://localhost/auth-response` 回调。如使用设备代码登录，请启用公共客户端流。应用需获准访问 Minecraft Java 服务，详见 [Minecraft Java 应用审核](https://aka.ms/mce-reviewappid)。登录时只在微软官方页面完成授权。CurseForge 的 API 访问请参阅 [开发者控制台](https://console.curseforge.com/)。

客户端 ID 是公开标识，可从构建产物中读取。请勿使用第三方应用标识、添加客户端密钥，或把令牌、密钥和账户文件提交到仓库。**构建时写入的 API Key 同样可以从包中提取**，切勿将包含私人密钥的构建公开分发。

<a id="auto-update"></a>

## 更新来源

此分支的[内置更新检查](HMCL/src/main/java/org/jackhuang/hmcl/upgrade/HPCLUpdateManager.java)仍读取 **KJLLin 的上游发布页**。稳定通道排除预发布版，测试通道也会检查预发布版。若要保留本 fork 的功能，请在「设置 → 全局设置 → 更新」中核对更新方式，手动从[本仓库的 Releases](https://github.com/QinYibo2013/HPCL-Launcher/releases) 获取对应文件。

<a id="build"></a>

## 从源码构建

`main` 和预发布版的开发进度不同。要构建 HPCL-3.17.2，请检出同名标签。包含 Windows 兼容外壳的构建需要 MinGW-w64、CMake 和 Ninja，具体参数见[该版本构建工作流](https://github.com/QinYibo2013/HPCL-Launcher/blob/HPCL-3.17.2/.github/workflows/publish-3172.yml)。自行构建时请提供获准使用的应用配置。

使用带 JavaFX 的 JDK 21（例如 Zulu FX 或 Liberica Full）。仓库自带 Gradle Wrapper。Windows 下可将 `./gradlew` 替换为 `.\gradlew.bat`。

```bash
git clone --branch HPCL-3.17.2 https://github.com/QinYibo2013/HPCL-Launcher.git
cd HPCL-Launcher

# 只构建可运行的 JAR
./gradlew :HMCL:shadowJar -PbuildCompat=true

# 同时生成 JAR、EXE、SH 和 DEB
./gradlew :HMCL:makeDeb -PbuildCompat=true

# 校验翻译并运行项目构建与测试
./gradlew :HMCL:checkTranslations build
```

输出目录为 `HMCL/build/libs/`。未设置构建编号时，可通过 `GITHUB_SHA` 传入当前提交的完整哈希，生成带短提交号的开发版。版本前缀见 [config/project.properties](config/project.properties)，打包任务见 [HMCL/build.gradle.kts](HMCL/build.gradle.kts)。

| 目录 | 内容 |
| --- | --- |
| [HMCL](HMCL) | 启动器界面、账户管理、下载和导出流程 |
| [HMCLCore](HMCLCore) | 版本解析、认证、下载与游戏启动逻辑 |
| [HMCLBoot](HMCLBoot) | 启动引导 |
| [config/launcher](config/launcher) | 启动器图标与 Windows 启动程序 |

请及时安装 Java 安全更新。项目内的 [Base64 解码兼容处理](HMCLCore/src/main/java/org/jackhuang/hmcl/util/Base64Utils.java) 不能代替运行时安全补丁。反馈问题时请附启动器版本、系统、Java 版本和复现步骤，并先从日志中移除令牌、邮箱、私人路径和服务器地址。

## 致谢与许可

感谢 [KJLLin](https://github.com/KJLLin/HPCL-Launcher)、[HMCL 开发团队](https://github.com/HMCL-dev/HMCL)、[PCL2](https://github.com/Meloong-Git/PCL) 及所有贡献者。界面使用 [JavaFX](https://openjfx.io/)、[JFoenix](https://github.com/sshahine/JFoenix) 和 [fxsvgimage](https://github.com/Glavo/fxsvgimage) 等开源项目。

本项目按 [GNU GPL v3.0](LICENSE) 分发。来自 HMCL 的代码另有[上游许可与附加条款](docs/HMCL-LICENSE.txt)。再分发时请保留版权与许可声明，并按许可证提供对应源码。

Minecraft 是 Mojang Studios 的商标。HPCL 是独立社区项目，与 Mojang Studios、Microsoft 无隶属或背书关系，也不代表 HMCL 或 PCL2 官方。请使用合法取得的游戏及资源。

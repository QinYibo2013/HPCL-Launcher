# HPCL Launcher · Ownership Review / 正版验证送审版

[中文](#中文) · [English](#english)

## 中文

HPCL 是基于 HMCL 的开源 Minecraft: Java Edition 第三方启动器，提供游戏版本、实例、模组和 Java 运行时管理。本分支由 HPCL 的共同开发者之一维护；[共同开发的项目仓库](https://github.com/KJLLin/HPCL-Launcher)与本 fork 属于同一个项目。HPCL 与 Mojang Studios 或 Microsoft 无官方关系，未获其背书。启动器 JAR 不捆绑 Minecraft 游戏本体。

### 送审版与普通版的区别

- 本分支和它对应的 JAR 是此次 AppID 申请的送审对象。其他分支和历史构建不等同于送审版，可能仍含离线登录和独立实例导出。
- 所有地区与语言执行同一规则：每次通过 HPCL 启动游戏前，必须通过 Microsoft 登录，并由 Minecraft 服务在线确认该账号拥有 Java 版。离线账号、外置认证、跳过验证、启动脚本和独立游戏 EXE/ZIP 导出在送审版中不可用。普通整合包导出仍可用。
- Microsoft 设备码登录在 Microsoft 页面完成，HPCL 不要求输入 Microsoft 密码。启动器使用该用户的令牌向 Microsoft、Xbox 和 Minecraft 官方服务完成认证、检查 Java 版授权和核对玩家档案。网络出错、缺少授权或验证失败时均不启动；旧凭据不能替代在线验证。登录会话保存在本地，以便重新验证。
- 送审版默认使用独立的 `.hpcl-review` 工作区配置和 `.minecraft-review` 本地游戏目录。不自动迁移已有账号，也不会自动更新到其他渠道。建议把 JAR 放在独立的测试文件夹中运行。

### 运行与验证

1. 从 [GitHub Releases](https://github.com/QinYibo2013/HPCL-Launcher/releases) 下载标为 **Ownership Review** 的 JAR；不要使用普通版资产。需要 Java 17+，推荐 Java 21。运行 `java -jar HPCL-Ownership-Review-<提交号>.jar`。
2. 点击「正版」或「登录」，按说明前往 Microsoft 页面。应用不会要求你把账号密码或验证码提交给 HPCL。
3. 安装或选中一个普通 Java 版实例并点击「启动」。使用已拥有 Java 版的账号应能通过验证；换用没有 Java 版的账号，或断网、接口拒绝时，不应启动。
4. **授权状态：** AppID 尚未获准访问 Minecraft 服务时，真实账号的端到端测试无法完成。开发测试用模拟响应验证了相关分支；模拟仅在测试代码中，不包含在发行 JAR 中。

构建：使用自带 JavaFX 的 JDK 21，例如 Zulu FX。本次申请的公开 Entra「应用程序（客户端）ID」固定在 [config/review-app-id.txt](config/review-app-id.txt)。运行 `./gradlew :HMCLCore:test :HMCL:test :HMCL:jar`。Entra 注册需支持个人 Microsoft 账号并启用公共客户端流。不要提供客户端机密。ID 写入发行 JAR，运行时不能换成别人的 ID。

## English

HPCL is an independent, open-source launcher for Minecraft: Java Edition based on HMCL. It manages game installations, instances, mods, and Java runtimes. This fork and the [jointly maintained upstream project](https://github.com/KJLLin/HPCL-Launcher) are part of the same project. HPCL is not affiliated with or endorsed by Mojang Studios or Microsoft. The launcher JAR does not bundle the Minecraft game.

### Scope of this build

- This branch and its matching JAR are the distribution identified for this AppID review. Other branches and historical builds are separate from this review build and may still contain offline sign-in or standalone instance export.
- Before each gameplay launch, HPCL requires Microsoft sign-in and an online check confirming that the signed-in account has a Minecraft: Java Edition entitlement. The same rule applies regardless of locale or region. Offline accounts, external authentication, skip-on-error, launch-script export, and standalone game EXE/ZIP export are unavailable here. Standard modpack export is still available.
- Device-code sign-in takes place on Microsoft's website. HPCL does not ask for Microsoft passwords. It exchanges user tokens with the official Microsoft, Xbox, and Minecraft services, checks the Java Edition entitlement, and verifies the game profile. Missing entitlement, service denial, or a network failure blocks launch; a cached session does not substitute for the online check. Session credentials are stored locally so the launcher can revalidate later.
- By default the review build uses separate local `.hpcl-review` settings and a `.minecraft-review` game directory. It does not automatically migrate existing accounts or update to another distribution. Start it from a dedicated test folder.

### Run and verify

1. Download the JAR marked **Ownership Review** from [GitHub Releases](https://github.com/QinYibo2013/HPCL-Launcher/releases). Run `java -jar HPCL-Ownership-Review-<commit>.jar` with Java 17 or later (Java 21 recommended).
2. Select Microsoft sign-in and complete it on Microsoft's website. Do not give a password or verification code to HPCL.
3. Select or install a standard Java Edition instance and launch it. A verified Java Edition owner should be able to launch. A non-owner, an offline user, or a failed API request should not launch the game.
4. **API access status:** Live end-to-end verification requires the submitted AppID to be allowed by Minecraft Services. Before approval, automated tests use simulated responses. The release JAR contains no simulated authorization or override.

Build with a JavaFX-enabled JDK 21 such as Zulu FX. The public Entra **Application (client) ID** for this review is pinned in [config/review-app-id.txt](config/review-app-id.txt). Run `./gradlew :HMCLCore:test :HMCL:test :HMCL:jar`. Register a public client for personal Microsoft accounts and enable public client flows. Do not use a client secret. The ID is embedded at build time and not replaceable at runtime.

## License / 许可

[GNU GPL version 3](LICENSE). Minecraft and related marks belong to their respective owners.
Related documentation: [Minecraft Java Edition Game Service API review](https://help.minecraft.net/hc/en-us/articles/16254801392141) · [Microsoft desktop public-client registration](https://learn.microsoft.com/en-us/entra/identity-platform/scenario-desktop-app-registration).

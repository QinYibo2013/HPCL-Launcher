这版将微软登录配置内置到启动器，更新了游戏启动和实例解析流程，也调整了 Windows 兼容模式准备 Java 的顺序。

## 更新内容

- **微软登录**　已内置 HPCL 自有的公共客户端 ID，无需手动填写。首次使用请在微软官方页面完成授权。保留本地账户和外置认证。
- **游戏启动**　接入 HMCL 3.17.3 的 GameInstance、实例清单和 DefaultLauncher，更新 JVM 参数生成、加载器类路径和快速加入服务器的处理。
- **Windows 兼容模式**　先准备并探测 Java，再释放游戏文件。保留自定义图标、便携 Java 和输入用户名后单击启动的流程。
- **内核维护**　基线仍为 HMCL 3.16.4。仓库与安装器等模块仍在迁移，[查看迁移范围](https://github.com/QinYibo2013/HPCL-Launcher/blob/HPCL-3.17.2.1/docs/HMCL-SYNC.md)。

## 下载与校验

推荐使用带 JavaFX 的 Java 21，启动器最低要求 Java 17。Windows 可下载 EXE，macOS 和 Linux 可下载 JAR，Linux 也可选择 SH 或 DEB。附件均为启动器，不包含游戏。

本次为协作版预发布。未实测真实微软账户登录、Minecraft 和模组加载器启动，以及 Windows 7、10、11 真机兼容性。内置更新检查仍指向 KJLLin 上游，请从本仓库手动更新协作版。

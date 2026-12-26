# Windows 兼容模式开发说明

基线为 [KJLLin/HPCL-Launcher v3.17.1.4](https://github.com/KJLLin/HPCL-Launcher/tree/15de5dbb24e59de98b437a0f36fb68b4fefad0a9)。此补丁未发布。

## 旧系统失败的可能原因

原版 instance-bootstrap.exe 对应的 Git blob 为 4c2cf71d54e97199f4eb31b1e44fd19b6a508eb3。相同字节的本地副本含 Go 1.24.6 版本标记。[Go 1.21 发布说明](https://go.dev/doc/go1.21#ports)已将最低支持系统提高至 Windows 10 或 Server 2016。只检查 PE 的静态导入表不足以判断兼容性。

[Go 1.24.6 Windows 运行时](https://github.com/golang/go/blob/go1.24.6/src/runtime/os_windows.go)会动态解析 bcryptprimitives.dll 的 ProcessPrng，readRandom 再通过 stdcall2 调用。旧系统缺失目标入口时，空地址调用符合 PC=0 和 runtime.asmstdcall 的表现。用户没有提供崩溃转储或模块加载记录，不能据此锁定唯一故障函数。兼容包采用独立 C++ 进程入口，不会先执行 Go 引导。

## 维护者构建

在 Ubuntu 上使用 MSVCRT 目标的 x86_64 MinGW-w64、CMake、Ninja、Python 3、带 JavaFX 的 JDK 和仓库提供的 Gradle Wrapper。在仓库根目录运行以下命令。

```sh
sudo apt-get update
sudo apt-get install -y g++-mingw-w64-x86-64-posix cmake ninja-build
./gradlew :HMCL:compileCompat -PbuildCompat=true
./gradlew :HMCL:test --tests '*CompatPackageTest' -PbuildCompat=true
./gradlew build :HMCL:makeDeb -PbuildCompat=true
```

外壳及导入表报告位于 HMCL/build/win7-bootstrap。CI 应当在同一构建中把 hpcl-compat.exe 装入 JAR 的 assets/ 目录。构建会阻止已知高版本 API 和额外运行库直接导入，仍需人工对照 Windows 7 的实际导出表。请核对 GUI 子系统、AMD64、MSVCRT、系统 DLL 列表及全部导入函数。普通用户只需要含该资源的 HPCL，无需安装编译器。

在 macOS、Linux 或 Windows 上复用自己验证过的预构建外壳时可传入绝对路径。Windows 使用 gradlew.bat。

```sh
./gradlew :HMCL:shadowJar -PhpclCompatExe=/absolute/path/to/hpcl-compat.exe
```

未提供以上任何参数的普通源码构建保留标准模式。此时尝试兼容打包会得到缺少资源提示。未附预编译的二进制文件。按原仓库保护配置注入获准的 Microsoft 公共客户端 ID。不要添加密钥、刷新令牌、个人账户文件或开发机日志。不使用其他启动器的客户端 ID。

## 运行方式与限制

1. 原生窗口先显示名称、Minecraft 版本与加载器。用户名须为 3 至 16 个 ASCII 字母、数字或下划线。仅在勾选记住选项并按开始时写入当前用户 HKCU 的 Software/HPCL/Compat 子项。取消不启动。HPCL 使用 OfflineAccountFactory 按名称计算 UUID。微软、外置账户由 HPCL 在该包隔离的配置中选择或登录。首次添加外置账户后可能还要手动启动。未配置微软客户端 ID 时终止该选择。
2. 外壳逐项验证并释放到当前用户 LocalAppData/HPCL/Compat 下，缓存目录由清单摘要确定。缓存存在时读回校验，不再重复释放整个包。缓存损坏时停止，建议先备份存档和设置，再移动损坏项。不要删除整个目录。只在同目录临时文件完整且校验通过后提交，拒绝现有不匹配文件和重解析点。校验能发现损坏，不能证明 EXE 来源可信。
3. 搜索 Windows x64 Java，并用实际探测进程检查版本、架构、构建和供应商，每次探测限时 10 秒。Java 17+ 用来运行包内 HPCL，游戏最低版本优先读取元数据。最终游戏 JVM 仍由 InstanceJava 与 JavaManager 判断。若只有游戏 Java 8 而没有可以运行 HPCL 的 17+，启动会被阻止。即使能显示窗口，Windows 7 上也必须另外确认 JavaFX 和底层图形依赖。
4. 仍使用 Modrinth 安装任务及 HPCL 的登录、依赖、游戏进度和崩溃处理。启动窗口仅跟踪原生步骤和启动器进程，未将所有后续错误回传为统一的原生窗口。原生日志 compat.log 只写运行计时与退出码。界面详情含本机路径，分享前请自行检查。任意第三方模组日志均不在此日志保证范围内。
5. 继续复用原有文件白名单、资源链接及单人存档 ZIP。不会直接复制整个游戏目录或自动重分发官方核心、库和资源。没有新增通用 Config 导出。只传递经过严格筛选的内存、GC、窗口大小、全屏与演示参数，其他参数整组省略。原生窗口尝试加载不超过 1 MiB 的实例 PNG，资源管理器仍显示 HPCL 图标。使用干净的获准再分发的 Windows Java；自定义模组、存档、截图及运行时不保证没有嵌入私人信息，分发者仍须检查。
6. 使用 64 位偏移，外层文件顺序为 PE、原始载荷、清单、清单的 SHA-256、8 字节大端清单长度及 HPCLW71!。清单限制 16 MiB。嵌套 mrpack 解压与声明的下载大小合计限制 64 GiB，Java 发行版沿用原有 1 GiB 限制。仍受 Windows 加载器、MAX_PATH、NTFS 可用空间及原导出器限制。FAT32 无法存储超过 4 GiB 的文件。磁盘预检覆盖外层缓存，不预留所有联网下载空间。

## 测试记录

| 层级 | 已执行 | 仍需验证 |
|---|---|---|
| 源码 | 对照标签核对 9 个原文件 Git blob，JDK 21 以 Java 17 语法解析 8 个 Java 源文件 | 完整 Gradle 构建和 JUnit、原标准模式 |
| Java 写入 | 单独执行流式写入方法，独立解析三种策略的模拟载荷、中文字段、参数、偏移和 SHA-256。13 个非法路径被拒绝，三组私密或不安全参数被滤除 | 实际 JAR 导出、存档 ZIP、超大真实包 |
| 原生外壳 | 源码静态核对，构建脚本和 CI 配置语法检查 | C++ 编译、最终 PE 导入表、DPI、浅深色、重复释放及中断恢复 |
| 系统 | 无 Windows 实测结果 | Windows 7 SP1、8、8.1、10、11 的 x64 系统分别记录 |
| Java 和游戏 | 未联调 | 无 Java、包内与本机、手选、无法运行和超时，Forge 1.20.1 实际进入游戏 |
| 账户 | 沿用原代码路径，未进行真实授权 | 两次更名后核对名称和 UUID，测试微软所有权及资料、外置认证和取消 |

## Windows 验收

先在隔离的 NTFS 测试目录运行下列命令。大文件测试需要额外磁盘空间。脚本只用合成数据测试 Windows 能否映射 PE、显示窗口、拒绝非法名称并取消。它不会运行游戏，也不能代替现代或旧系统的实机测试。

```powershell
python config/instance/win7/smoke.py HMCL/build/win7-bootstrap/hpcl-compat.exe --large
```

随后从真实 JAR 的版本管理页分别导出标准模式、兼容模式及携带存档的 ZIP。使用中文、空格、& 和括号路径，先断网检查 Java 缺失提示，再联网对比所选 Java、加载器要求及实际游戏进程。两次启动间修改选项和存档，核对内容没有被替换。中断写入再启动，分别测试磁盘不足、单字节损坏、缺少依赖、取消和游戏异常退出。使用真实显卡驱动进入 Forge 1.20.1，记录操作系统构建、JVM 完整版本及每一步结果，不能据 CI 或其他 Windows 版本推断通过。

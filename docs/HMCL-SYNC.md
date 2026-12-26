# HMCL 维护记录

本分支的稳定内核基线为 [3.16.4](https://github.com/HMCL-dev/HMCL/tree/fbcc17472f08e877d60d6b715734e8054e9e61ee)，移植目标为 [3.17.3](https://github.com/HMCL-dev/HMCL/tree/b81196481bdbc4d1efe5c7dcb5fe5ab0dc35d6ce)。未完成全量迁移。HPCL 应用版本由原 Gradle 流程生成。

## win-core 开发更新

- 将游戏实例清单、补丁、组件分析、Quick Play 服务器参数、启动类路径及 JVM 参数生成迁入 3.17.3 的启动链。LaunchGameInstance 在启动时保留 HPCL 实例隔离、原生库补丁与 Windows 中文路径处理。旧版 Version 仍由安装和编辑流程使用。
- 迁移 WebURL 请求、查询参数处理、文本编码检测与安全写入。保留 HPCL 的微软账户所有权及资料校验，未引入其他启动器的应用身份。
- 兼容外壳先校验便携 Java，再探测运行环境，最后准备游戏和启动文件。Windows 7、真实游戏、各加载器和在线授权未在本次构建中测试。
- win-core.yml 从 HPCL_BUILD_MICROSOFT_CLIENT_ID 读取应用标识，未设置时使用本项目固定审核提交中的公开注册信息。构建会检查打包后的值，不保存客户端密钥。桌面公共应用标识能从成品读取。
- 自动检查已部署至 main，参见 [运行记录](https://github.com/QinYibo2013/HPCL-Launcher/actions/runs/51933695239)。日常审查不自动合并或发布。

## 此前移植

- 更新 Windows、Linux、macOS 系统、内存、显卡和 CPU 检测，更新 AMD 及 Mac 型号数据。
- 使用上游游戏 JAR 识别、客户端摘要及版本别名表。保留实例目录及旧版 Version 合并规则。原流程已将补丁库排在父版本前面。
- 使用上游原生库映射并对常用平台应用替换规则，保留用户禁用选项。引入上游 TLS 证书信任防护。
- 更新任务失败处理，保留 HPCL 的网络取消逻辑。接入 CommonMark 依赖。保留原有认证、头像缓存、资源下载、游戏管理、打包和更新渠道。
- HMCLBoot 与原有基准比较，3.17.3 的差异为文件头，不为此替换文件。Java 源码目标仍为 17。

## 待人工适配

实例启动使用新版接口。完整的仓库快照和草稿写入、加载器安装器、DownloadCandidates、账户存储、崩溃分析及整合包管理还有旧接口调用。需完成这些迁移后才能切换完整内核基线。

## 运维

配置位于 config/hmcl-core.json。version 和 baselineSha 表示完整基线。reviewedSha 表示上次评估的源提交，不能视为完整移植。syncedAt 与 lastSuccessfulSync 只记录已验证的移植。保留原许可证、版权及上游来源。

在干净检出执行 python3 tools/hmcl_sync.py 生成 hmcl-report.md，脚本不会写入现有分支。加 --prepare 时仅在临时检出中暂存上游改动。通过 --commit 指定最新稳定版中的某个完整提交 SHA 作为本轮终点。分叉、冲突、删除、配置改动及受保护模块保留在报告中。候选范围只含符合规则的 Java 源文件。严禁自动接受依赖或认证变更。

工作流需经人工审核进入默认分支后才能每日运行或从 Actions 手动触发。仓库需允许 Actions 创建 PR。自动化在无写权限的作业中验证编译和测试，独立作业重建同一候选并核验 Git tree 后仅推送新分支和创建草稿 PR。已有分支不强推。不发布、不合并。审核人须确认测试报告和遗留项后更新记录并移除 candidate；完整基线仅在完成迁移时更新。

## 本轮源文件范围

- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/ByteArrayKey.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/DigestUtils.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/StringUtils.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/io/TLSSecurity.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/OperatingSystem.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/SystemInfo.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/CentralProcessor.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/DeviceInfo.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/FastFetchUtils.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/GraphicsCard.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/HardwareDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/HardwareVendor.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/PageFileConfiguration.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/hardware/PhysicalMemoryStatus.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/linux/LinuxArmSoCModel.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/linux/LinuxCPUDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/linux/LinuxGPUDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/linux/LinuxHardwareDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/macos/LibSystem.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/macos/MacDeviceInfo.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/macos/MacModel.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/macos/MacOSCPUDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/macos/MacOSHardwareDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/Advapi32.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/Gdi32.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/IPropertyStore.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/Kernel32.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/Psapi.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/Shell32.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/User32.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WinConstants.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WinReg.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WinTypes.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WindowsCPUDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WindowsGPUDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WindowsHardwareDetector.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/platform/windows/WindowsShellLink.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/versioning/GameVersionNumber.java`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/util/versioning/JarVersionDetector.java`
- `HMCLCore/src/main/resources/assets/game/client-sha1.csv`
- `HMCLCore/src/main/resources/assets/game/version-alias.csv`
- `HMCLCore/src/main/resources/assets/game/versions.txt`
- `HMCLCore/src/main/resources/assets/platform/amdgpu.ids`
- `HMCLCore/src/main/resources/assets/platform/mac-models.csv`
- `HMCLCore/src/main/java/org/jackhuang/hmcl/task/AsyncTaskExecutor.java`
- `HMCL/src/main/java/org/jackhuang/hmcl/Launcher.java`
- `HMCL/src/main/java/org/jackhuang/hmcl/util/NativePatcher.java`
- `HMCL/src/main/resources/assets/natives.json`

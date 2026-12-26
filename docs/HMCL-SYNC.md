# HMCL 维护记录

本分支的稳定内核基线为 [3.16.4](https://github.com/HMCL-dev/HMCL/tree/fbcc17472f08e877d60d6b715734e8054e9e61ee)，移植目标为 [3.17.3](https://github.com/HMCL-dev/HMCL/tree/b81196481bdbc4d1efe5c7dcb5fe5ab0dc35d6ce)。未完成全量迁移。HPCL 应用版本由原 Gradle 流程生成。

## 本次移植

- 更新 Windows、Linux、macOS 系统、内存、显卡和 CPU 检测，更新 AMD 及 Mac 型号数据。
- 使用上游游戏 JAR 识别、客户端摘要及版本别名表。保留实例目录及旧版 Version 合并规则。原流程已将补丁库排在父版本前面。
- 使用上游原生库映射并对常用平台应用替换规则，保留用户禁用选项。引入上游 TLS 证书信任防护。
- 更新任务失败处理，保留 HPCL 的网络取消逻辑。接入 CommonMark 依赖。保留原有认证、头像缓存、资源下载、游戏管理、打包和更新渠道。
- HMCLBoot 与原有基准比较，3.17.3 的差异为文件头，不为此替换文件。Java 源码目标仍为 17。

## 待人工适配

HMCL 3.17.3 将 Version 与仓库相关 API 更换为 GameInstance、GameInstanceManifest、草稿和快照。下载源、模组加载器和整合包依赖这一套接口。直接替换还会移除旧事件总线、LibraryAnalyzer 及部分下载器，导致 HPCL 的主页、导出和安装入口无法编译。未导入这些破坏性变更。WebURL、DownloadCandidates、账户存储及新版登录流程也需独立迁移验证。开发分支以报告形式跟踪。不得据此宣称已获得所有上游修复。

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

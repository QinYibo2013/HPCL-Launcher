# HMCL 上游检查

在 Actions 选择 HMCL upstream check，可手动运行。定时检查为每日 UTC 03:18，开发分支只出报告。运行记录中的 hmcl-report 提供中文提交和文件清单。无差异时不提交。

[HMCL 3.17.3](https://github.com/HMCL-dev/HMCL/commit/b81196481bdbc4d1efe5c7dcb5fe5ab0dc35d6ce) 的实例快照、清单解析、下载候选、组件安装、账户、资源与启动逻辑已接入。HPCL 继续使用原有设置文件、头像缓存、所有权校验、下载取消、MultiMC 导出、界面和更新服务。HMCLBoot 保持 Java 8 引导目标，启动器主体最低 Java 17。构建从 config/hmcl-core.json 读内核版本和提交，独立于 HPCL 版本。

标准导出内嵌当前启动器和整合包。兼容导出使用 HPCLD03 清单，导出时调用 LaunchManifestNormalizer 和 DefaultLauncher，写入游戏主类、JVM 和游戏参数、Windows 库、运行时限制和调优选项。目标机器根据探测到的 Java 和内存选择参数。兼容外壳没有桌面启动器回退。打包需使用 -PbuildCompat=true 重建外壳。旧 EXE 仍由原外壳解析。

上游涉及启动、下载、Java 或加载器时，检查报告列出 EXE 适配点。候选编译会重建原生外壳，使用 config/instance/win7/Fixture.java 比较原版、Fabric 和 Forge 模拟清单，核对标准包内嵌的启动器以及直接启动参数。真实游戏、在线账户以及旧版 Windows 仍需单独验证。

仅考虑稳定版中未在本地修改的核心 Java 文件，保留定制模块、界面、品牌、更新渠道和依赖，冲突留在报告中。只读作业先编译。写入作业仅对默认分支的手动或定时运行开放，复算 Git 树，确认默认分支未变化，创建新分支和草稿 PR，不自动合并或发布。仓库须允许 GitHub Actions 创建 PR。

合并前检查 candidate.files 和 unresolved，确认机器无法判断的依赖与行为差异。在下一轮中已合并的 candidate.source 作为比较起点。完成整版验证前不要提升 version 或 baselineSha。仅审阅指定区间可执行 python3 tools/hmcl_sync.py --commit <完整上游提交号>。

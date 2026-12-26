# HMCL 上游检查

在 Actions 选择 HMCL upstream check，可手动运行。定时检查为每日 UTC 03:18，开发分支只出报告。运行记录中的 hmcl-report 提供中文提交和文件清单。无差异时不提交。

config/hmcl-core.json 的 baselineSha 表示内核基线，reviewedSha 仅表示已审阅的上游范围。3.17.3 的人工适配在 win-core 单独进行，不随本工作流部署进入 main。不要把 reviewedSha 当成已集成的版本。

仅考虑稳定版中未在本地修改的核心 Java 文件，保留定制模块、界面、品牌、更新渠道和依赖，冲突留在报告中。只读作业先编译。写入作业仅对默认分支的手动或定时运行开放，复算 Git 树，确认默认分支未变化，创建新分支和草稿 PR，不自动合并或发布。仓库须允许 GitHub Actions 创建 PR。

合并前检查 candidate.files 和 unresolved，确认机器无法判断的依赖与行为差异。在下一轮中已合并的 candidate.source 作为比较起点。完成整版验证前不要提升 version 或 baselineSha。仅审阅指定区间可执行 python3 tools/hmcl_sync.py --commit <完整上游提交号>。

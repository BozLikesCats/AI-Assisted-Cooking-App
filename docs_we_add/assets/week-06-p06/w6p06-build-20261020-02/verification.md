# W6 P06 第二阶段构建验证

2026-10-20，JDK 17，Android 工程 `app/`。构建进程显式 `THEMEALDB_LIVE_TESTS=false`，未修改全局环境。

执行：`gradlew.bat --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug`。

结果：BUILD SUCCESSFUL in 2m 16s；79 tasks，22 executed、57 up-to-date。两个 APK 成功；对应 SHA256 见 apk-hashes.json。

本次 JVM 报告：50 项总计，38 项实际执行通过、12 项真实 API 用例因开关关闭而跳过，失败 0、错误 0。包含 12 项原有状态、9 项检查交接、8 项视觉状态、9 项远程数据固定样例测试。报告 XML 原样保存。

Lint 分析任务实际执行；最终报告内容未变，报告任务显示 UP-TO-DATE。报告为 0 errors、19 warnings，均为版本建议，不宣称更新依赖已完成。

本次改动包括大字体 Review 浮动标签、确认/纠正弹层 Insets 与滚动、整理中固定场景、真实布局模式记录、M3 验证及准确的子控件滚动。设备与人工看图结果见各 runId；构建/JVM 通过不代表 M1～M5 或整周验收完成。

# 核心路径构建/单元测试证据（中间版本）

2026-10-20，在 `Group_26/app` 使用 JDK 17.0.16、Gradle 8.13；仅当前命令进程设 `THEMEALDB_LIVE_TESTS=false`。

实际命令：`gradlew.bat --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug`。

本轮最终工具输出：`BUILD SUCCESSFUL in 1m 51s`，79 actionable tasks（20 executed, 59 up-to-date）。`testDebugUnitTest` 和 `lintDebug` 本轮实际执行；不是把 UP-TO-DATE 当作重新通过。

- JVM XML 合计 42 项：30 实际执行并通过，12 项 TheMealDbLiveApiTest 跳过，失败/错误均 0。
- Lint XML：0 错误，19 条已固定依赖的新版本建议；未升级依赖或屏蔽检查。
- debug 与 androidTest APK 构建成功。
- 目录中 XML 从本轮 build 输出复制，保留原始报告；此文为结果摘要，不是伪造的完整终端日志。

前两次失败已处理：公共 ErrorState 新参数需同步旧 HomeScreen 调用；Review 路由应收集 StateFlow 而非在 composition 中直接取 value。设备截图发现的浅色系统栏图标问题也在最后一次构建前修正。

这是 W6-01～05 最小路径的中间证据，不证明尚未实现的视觉面板、完整样例或最终布局矩阵通过。最终交付前必须针对最终版本重新收集相应证据。

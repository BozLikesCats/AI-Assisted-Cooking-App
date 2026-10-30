# 第二阶段改动后的冗余清理记录

日期：2026-10-30。Git 基线：main / 37d6b38ac82672a430308cb2800f1301489be1b2。

## 范围与比较基准

本次检查覆盖清理前的 140 个 Kotlin 源文件（主代码、单元测试、设备测试）、10 个 Python 文件（app/tools 与 gateway）及 3 个 Gradle Kotlin 脚本。核实了调用点、接口实现、框架回调、隐式操作符、序列化和测试入口；没有仅因文本引用次数少就删除声明。

清理开始时，工作区已包含未提交的第二阶段实现和其他既有资料。本文的“清理前行号”以该工作区副本为准，不是以 HEAD 内容为准。独立副本与 153 个代码文件的 SHA-256 保存在构建报告目录，cleanup-only.diff 仅展示这次清理产生的差异。

本次变更涉及 13 个既有代码文件，新增 1 个仅供 androidTest 使用的公共辅助文件，共整理 24 处冗余。清理独立差异为增加 218 行、删除 280 行，净减少 62 行（含调用点替换和公共测试工具）。未增加业务功能、修改业务规则或删除完整功能；没有执行提交、推送或发布。

## 全部清理项

“当前位置”指合并后的调用点、保留包装或所在文件起始位置。已删除代码的原位置列在第三列，方便结合清理前副本复核。

| 编号 | 文件与当前位置 | 清理前行号 | 冗余原因 | 处理 |
|---:|---|---|---|---|
| 1 | [AlphaCookingUiTest.kt:84](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/AlphaCookingUiTest.kt:84) | 85 | 固定烹饪页的两步滚动操作与其他界面测试重复。 | 保留原单参数包装，复用 scrollToNode，路由仍为 cooking-screen。 |
| 2 | [AlphaCookingUiTest.kt:87](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/AlphaCookingUiTest.kt:87) | 89 | 隐藏键盘、清除焦点及等待空闲三个动作与其他测试重复。 | 删除本地 hideKeyboard，调用共享扩展；动作顺序不变。 |
| 3 | [AlphaCookingUiTest.kt:1](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/AlphaCookingUiTest.kt:1) | 5 | 键盘辅助函数移出本文件后，此导入不再使用。 | 删除 InputMethodManager 导入；共享文件保留所需导入。 |
| 4 | [AlphaRecipeFlowUiTest.kt:29](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/AlphaRecipeFlowUiTest.kt:29) | 22 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 5 | [AlphaRecipeFlowUiTest.kt:30](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/AlphaRecipeFlowUiTest.kt:30) | 26 | 隐藏键盘、清除焦点及等待空闲三个动作与其他测试重复。 | 删除本地 hideKeyboard，调用共享扩展；动作顺序不变。 |
| 6 | [AlphaRecipeFlowUiTest.kt:1](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/AlphaRecipeFlowUiTest.kt:1) | 3 | 键盘辅助函数移出本文件后，此导入不再使用。 | 删除 InputMethodManager 导入；共享文件保留所需导入。 |
| 7 | [CookingTimerUiTest.kt:52](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/CookingTimerUiTest.kt:52) | 28 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 8 | [CookingVoiceUiTest.kt:126](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/CookingVoiceUiTest.kt:126) | 121 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 9 | [CookingVoiceUiTest.kt:129](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/CookingVoiceUiTest.kt:129) | 140 | 隐藏键盘、清除焦点及等待空闲三个动作与其他测试重复。 | 删除本地 hideKeyboard，调用共享扩展；动作顺序不变。 |
| 10 | [DirectModelUiTest.kt:100](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/DirectModelUiTest.kt:100) | 99 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 11 | [DirectModelUiTest.kt:103](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/DirectModelUiTest.kt:103) | 103 | 隐藏键盘、清除焦点及等待空闲三个动作与其他测试重复。 | 删除本地 hideKeyboard，调用共享扩展；动作顺序不变。 |
| 12 | [DirectModelUiTest.kt:1](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/DirectModelUiTest.kt:1) | 4 | 键盘辅助函数移出本文件后，此导入不再使用。 | 删除 InputMethodManager 导入；共享文件保留所需导入。 |
| 13 | [IngredientsRecommendationUiTest.kt:72](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/IngredientsRecommendationUiTest.kt:72) | 59 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 14 | [PreferenceFilteringUiTest.kt:63](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/PreferenceFilteringUiTest.kt:63) | 59 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 15 | [PreferencesPersistenceUiTest.kt:81](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/PreferencesPersistenceUiTest.kt:81) | 75 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 16 | [PrototypeUiTest.kt:54](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/PrototypeUiTest.kt:54) | 55 | 滚动主体与其他测试重复，但前后等待有独立用途。 | 只合并两步滚动；保留菜谱等待及滚动后 waitForIdle。 |
| 17 | [PrototypeUiTest.kt:125](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/PrototypeUiTest.kt:125) | 64 | 隐藏键盘、清除焦点及等待空闲三个动作与其他测试重复。 | 删除本地 hideKeyboard，调用共享扩展；动作顺序不变。 |
| 18 | [PrototypeUiTest.kt:1](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/PrototypeUiTest.kt:1) | 5 | 键盘辅助函数移出本文件后，此导入不再使用。 | 删除 InputMethodManager 导入；共享文件保留所需导入。 |
| 19 | [RecipeCoverageUiTest.kt:84](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/RecipeCoverageUiTest.kt:84) | 83 | 两步滚动实现相同，分别重复维护没有必要。 | 删除本地 scroll，原调用直接复用 ComposeTestRule.scrollToNode。 |
| 20 | [RecipeViewModel.kt:236](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/main/java/com/group26/aicooking/ui/recipe/RecipeViewModel.kt:236) | 110 | 私有 displayRecipe 仅转调既有 RecipePreview.toDisplayRecipe，没有独立转换逻辑。 | 删除包装函数，4 处 map 改为引用既有扩展。 |
| 21 | [VerifiedRecipeData.kt:55](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/main/java/com/group26/aicooking/data/remote/themealdb/VerifiedRecipeData.kt:55) | 55（Sweet） | 单个固定口味先建 List 再 associateWith，仅增加中间集合。 | 直接 mapOf 固定键与原事实值；不更改任何证据或记录。 |
| 22 | [VerifiedRecipeData.kt:67](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/main/java/com/group26/aicooking/data/remote/themealdb/VerifiedRecipeData.kt:67) | 68（Spicy） | 单个固定口味先建 List 再 associateWith，仅增加中间集合。 | 直接 mapOf 固定键与原事实值；不更改任何证据或记录。 |
| 23 | [VerifiedRecipeData.kt:78](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/main/java/com/group26/aicooking/data/remote/themealdb/VerifiedRecipeData.kt:78) | 80（Sour） | 单个固定口味先建 List 再 associateWith，仅增加中间集合。 | 直接 mapOf 固定键与原事实值；不更改任何证据或记录。 |
| 24 | [check_process_restore.py:41](/C:/Users/38268/Documents/GitHub/Group_26/app/tools/check_process_restore.py:41) | 41 | attempt 仅被循环赋值，循环体从未读取它。 | 改用 _；迭代次数、重试间隔和脚本行为不变。 |

公共实现：[UiTestActions.kt:11](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/UiTestActions.kt:11) 定义两步滚动；[UiTestActions.kt:17](/C:/Users/38268/Documents/GitHub/Group_26/app/app/src/androidTest/java/com/group26/aicooking/UiTestActions.kt:17) 定义隐藏键盘、清除焦点及等待空闲。它们均为 internal 测试扩展，不进入正式应用。

## 行为边界和保留项

- CookingTimerUiTest 的键盘操作没有 waitForIdle，与其他五处不同，原样保留。
- PrototypeUiTest 保留滚动前的菜谱就绪等待和滚动后的 waitForIdle；AlphaCookingUiTest 保留固定 cooking-screen 的单参数包装。
- Components.kt:15–16 的 getValue/setValue 由第 158 行的委托属性隐式调用，属于必需导入，保留。
- Android 语音监听回调、OkHttp 回调、operator plus、Room/序列化字段和接口实现不是安全可删的未引用代码，保留。
- 正式与内存仓库、不同页面操作接口、独立测试替身有各自职责，未合并。没有发现其他能够确定安全删除的业务方法或具名导入。
- 四处 InputMethodManager 导入在抽取前是有效的，抽取后才成为无用导入；没有将其误报为原有问题。

## 验证

1. 10 个改动过的界面测试完成机械反向对照：除公共辅助函数抽取及调用形式外，测试断言、字符串、其他代码和额外等待均一致。
2. 所有 20 道菜的完整编译后事实记录清理前后逐字节一致（14532 字节；SHA-256 f2e633e701b5b1345a0044f8bdb444bf32b7d8b624d8121962d659ebfa8ac92d）。
3. 10 个 Python 文件语法解析通过；改动脚本的 AST 除未使用的绑定名称 attempt 改成 _ 外完全相同。
4. 离线单元测试 283 项：268 通过、15 项在线测试按关闭配置跳过、0 失败。应用 APK、测试 APK 与 lintDebug 构建通过；lint 0 错误、10 项已有依赖版本提示。首轮发现的新测试辅助函数接收类型过窄已修正，原始编译失败日志保留；没有修改断言解决编译问题。
5. 在专用 Group26PreferencesStage1 / emulator-5580 / Android 16 / API 36 / x86_64 模拟器运行默认隔离设备测试（飞行模式开启，未开启 onlineRecipes）：85 项中 82 通过、3 项在线用例按默认配置跳过、0 失败，耗时 576.024 秒。测试进程退出码为 0，且已逐项核对 instrumentation 状态；没有把最终正常的 INSTRUMENTATION_CODE: -1 当作失败。218 个本轮截图及元数据文件已归档，专用模拟器已关闭。

未发起真实 TheMealDB 验收、模型、麦克风或账户服务调用；未用历史在线验收替代本轮验证。

## 可复核证据

原始报告位于 app/app/build/reports/redundancy-cleanup-stage2/（构建产物，不提交临时日志）：

- before-source-hashes.json、before/、cleanup-only.diff：清理前代码及本轮独立差异。
- cleanup-items.json：24 项清理的原位置、当前位置和类型。
- source-equivalence.json、ui-roundtrip-equivalence.json、coverage-records-before.txt、coverage-records-after.txt：字段和测试主体对照。
- named-import-scan.json：具名导入候选及隐式操作符保留理由。
- offline-build.txt、offline-build-initial-type-error.txt、build-results.json：构建、测试和 lint 证据。
- device-tests.txt、device-info.json、device-screenshots.tar、device-evidence-manifest.json：本轮设备原始输出及截图归档。
- verification.json：源码与 APK 身份、85 项设备用例状态及全部验证汇总。

清理前已有的第二阶段说明、其他未提交资料及第一阶段证据均保留。没有通过更新菜谱数据、关闭断言或跳过额外用例来取得通过结果。

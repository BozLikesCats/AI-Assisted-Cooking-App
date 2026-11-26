# 本次搜索临时口味验收记录

2026 年 11 月 26 日完成临时口味的 Android 界面、搜索行为、AI 契约及后端校验。用户可以确认或修改本次想吃的甜、咸、酸、辣，清除后恢复长期口味；单独确认保存后才写入账号偏好。

## 源码与构建

- 基线为 `5a157a5551cc7a8802352a4ec3dd358b9c8e6525`，本轮在前一轮收藏、浏览排序与推荐理由变更之上开发，源码保存在本地工作区，未提交或推送。
- 源码版本为 `0.2.2-internal`，`versionCode=4`。
- Debug APK：`app/app/build/outputs/apk/debug/app-debug.apk`。
- APK SHA-256：`990C62196BB4566EE6A97287A6C5EE532C45E1C6E3CA588DB7B5F3B6C654D300`。
- 测试 APK：`app/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`。
- 构建环境为 JDK 17、Android SDK 36 与本机离线 Gradle 缓存。

## 已实现行为

1. AI 草稿增加规范口味名称及当前描述原话。确认页显示提取口味和出处，允许选择多种口味、取消选择及清除。手动选菜也可进入本次口味编辑。
2. 本次口味在候选筛选之前移除长期口味的硬筛选作用，之后依据已核对的菜谱口味软排序，其他长期条件继续生效。排序仍先比较缺失食材数和命中数，再比较有效口味、收藏及最近浏览；打乱仍只处理推荐条件相同的候选。
3. 搜索键区分临时口味和长期口味模式。即使二者都选择辣，也会从长期硬筛选切换为本次软排序。分批合并、信号更新及理由使用相同有效口味。
4. 清除本次口味时使旧结果失效；已完成或进行中的搜索重新计算并恢复长期规则。离开当前选菜流程沿用既有生命周期清除临时条件；打开并返回相关菜谱详情保留当前上下文。
5. 推荐卡片显示中英文实际理由，例如「符合本次口味 · 辣」。匹配依据来自菜谱已有的口味核对资料。
6. 「保存为长期口味」另弹确认框，取消保持长期设置；确认仅合并口味字段到最新账号偏好，保留其他设置及偏好编辑页已有的未保存修改。保存失败可重试。

## AI 新旧契约

- `recipe-discovery-v1` 和 `recipe-discovery-v1-bilingual` 继续保留原有四字段形状，不接受新增的 flavors 字段。
- `recipe-discovery-v2` 及其双语版本增加 `flavors: [{name, quote}]`。支持 Sweet、Salty、Sour、Spicy，最多四项且不可重复。两端都核对原话来自当前描述、长度限制、对应口味词及否定表达。
- 不支持的口味、否定口味、温度等由提示词要求保留在 `unapplied`，交给用户查看和调整；不会把它们自动转换成肯定口味。
- 正式账号 AI 请求使用 v2。旧服务端返回 422 时客户端自动回退 v1，同一 AccountApi 实例后续使用旧契约。新解析器接受旧回复并将缺省口味视为空，用户仍可手动选择本次口味。

## 实测结果

| 验证 | 结果 | 覆盖 |
| --- | --- | --- |
| Debug 与 Android 测试 APK 离线构建 | 通过 | 当前工作区源码 |
| 针对性 JVM | 42 项通过 | IngredientsRecommendationStateTest 19、PreferencesPersistenceTest 11、TemporaryFlavorContractTest 3、RecommendationSignalsTest 2、StartupRecommendationTest 7 |
| 后端 unittest discover | 60 项通过 | v2 载荷与原话校验、旧契约形状、双语端点和现有后端回归；provider 使用 MockTransport |
| Android 界面最终组合 | 8 项通过 | TemporaryFlavorsUiTest 2、LocalizedCookingActionsUiTest 3、PersonalizedRecommendationUiTest 3 |

临时口味用例将长期口味设为甜，分别以中英文固定回复提取「想吃辣一点」。验证原话展示、清除草稿后重选、确认搜索、辣味排序与理由、长期值保持、清除恢复甜味、再次编辑、取消长期保存及确认保存。另有 JVM 用例验证长期和临时同为辣仍切换硬筛选与软排序、原话不符或否定表达拒绝、旧服务器自动回退、保存失败重试和保留未保存偏好草稿。

Android 环境为 `Medium_Phone` 的 Android 16 / API 36、x86_64，只读无窗口模拟器。测试通过正式 CookingApp 导航和真实 ViewModel，AI 与菜谱使用固定数据，偏好使用内存仓储。双语组件测试在独立 ComponentActivity 中设置资源语言，避免系统语言切换触发的 Activity 重建竞态；这些测试覆盖界面内容，不作为系统语言设置流程的验收。

## 复验入口与证据

从 `app` 目录使用 `--offline` 执行 `:app:assembleDebug`、`:app:assembleDebugAndroidTest` 和以下五个类的 `:app:testDebugUnitTest --tests`：

- `com.group26.aicooking.IngredientsRecommendationStateTest`
- `com.group26.aicooking.PreferencesPersistenceTest`
- `com.group26.aicooking.TemporaryFlavorContractTest`
- `com.group26.aicooking.RecommendationSignalsTest`
- `com.group26.aicooking.StartupRecommendationTest`

测试 APK 安装后，用 `am instrument -w -e class` 指定上述三个 Android 测试类，runner 为 `com.group26.aicooking.test/com.group26.aicooking.IsolatedTestRunner`。使用相同 APK 直接运行 instrumentation，沿用本机离线环境的验证方式。

- `app/app/build/test-results/testDebugUnitTest` 保存 JVM XML。
- `app/app/build/temporary-flavors-instrumentation.txt` 保存最终 `OK (8 tests)`。
- `app/app/build/temporary-flavor-evidence` 保存中英文确认页和结果页 PNG，已检查口味选项、原话与条件操作布局。
- 后端在 `backend` 目录使用 Python 3.14、已有 `build/bilingual-test-deps` 和 `python -B -m unittest discover`，允许本机回环套接字以运行 FastAPI TestClient。

## 目标环境与后续范围

本轮没有真实模型调用、生产部署、签名发布或 GitHub 推送。自动提取口味在目标环境启用前需部署支持 v2 的后端并单独验证实际模型表现；旧服务端回退只提供原有 AI 提取和手动本次口味。长期保存复用既有账号偏好仓储，本轮未重做两设备真实账号同步验收。

[六项功能路线图](https://chatgpt.com/space/page_617b5f7f326481918abebbc877e92d66) 已将阶段 1 标为已实现。优先消耗食材、排除指定食材、少结果调整建议、保存常用搜索条件和少推荐反馈仍为后续阶段。

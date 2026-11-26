# 个性化推荐与正式理由验收记录

本轮实现手动与 AI 选菜结果、首页启动建议的收藏及浏览历史排序，以及中英文正式推荐理由。用户确认的规则为打开菜谱详情形成浏览，历史按账号跨设备同步，收藏优先、最近浏览其次，打乱仅作用于推荐条件相同的菜谱。

## 源码与构建

- 基线提交为 `5a157a5551cc7a8802352a4ec3dd358b9c8e6525`，本轮变更位于工作区。
- 源码版本为 `0.2.2-internal`，`versionCode` 为 `4`，账号同步协议升级为 `4`。
- Debug APK 为 `app/app/build/outputs/apk/debug/app-debug.apk`。
- SHA-256 为 `6C01BBF452E22B5F119799114E266FB20F1F42A350DCB4E8C10D3EEDF3D06A7C`。
- 测试 APK 为 `app/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`。
- 构建使用本机 JDK 17、Android SDK 36 和已有离线 Gradle 缓存。

## 已实现行为

- 正式详情和个人菜谱详情成功显示后记录浏览，同一导航访问复用访问身份与原始时间。界面重组和返回原详情保持同次访问，返回列表再进入形成新访问。详情加载状态绑定当前导航访问，账号仓储绑定当前账号。
- 浏览摘要复用账号 records 和持久 outbox。客户端取远端与全部待同步值的最大浏览时间，后端执行相同合并，重复操作保持幂等。
- 新后端通过 `/health` 声明同步能力，对旧客户端过滤浏览历史。旧后端环境下浏览记录保留待同步，现有收藏及偏好继续同步，超过一批历史记录仍能发送其他类型。
- 选菜结果保留原有筛选、缺失数、命中数和口味规则，再使用收藏及最近浏览。批次合并和账号信号更新采用相同规则，资料不足区继续保留核对状态。
- 启动建议在原有偏好和时段候选中应用收藏及浏览信号，同等候选随机选择，保留换一道、唯一候选回退及关闭状态。
- 正式理由显示真实命中食材、已核对口味、收藏和浏览事实。无收藏或浏览信号的启动建议仍解释同等候选随机选择或当前偏好匹配。

## 实测结果

| 验证 | 结果 | 覆盖 |
| --- | --- | --- |
| 离线 Debug 与 Android 测试 APK 构建 | 通过 | 当前工作区源码 |
| 针对性 JVM 测试 | 35 项通过 | IngredientsRecommendationStateTest 17、StartupRecommendationTest 7、RecommendationSignalsTest 2、FavoritesTest 8、AccountScopeTest 1 |
| 后端 unittest discover | 58 项通过 | 浏览摘要迟到合并、重复操作、账号隔离、旧协议过滤及现有后端回归 |
| Android 16 代表性组合 | 30 项通过 | AccountStorageTest 8、AccountRuntimeTest 11、PersonalizedRecommendationUiTest 3、StartupRecommendationUiTest 3、BilingualUiTest 2、LocalizedCookingActionsUiTest 3 |
| 推荐理由补充后的界面复验 | 6 项通过 | 最新 APK 上 PersonalizedRecommendationUiTest 与 StartupRecommendationUiTest |

完整 30 项组合通过后，补充了无历史启动理由和明确的理由文字颜色，并对受影响的 6 项界面流程复验。后端与账号同步逻辑保持上述已验证实现，最新 35 项 JVM 结果对应当前源码。

Android 环境为 `Medium_Phone` 的 Android 16 / API 36、x86_64 只读无窗口模拟器。界面与账号测试使用固定数据、内存或独立命名数据库及拦截器双客户端，未接入真实账号。两端离线合并用例验证较旧记录迟到上传后仍保留较新的浏览时间，旧后端用例包含 105 条待同步历史。

## 验证入口与环境恢复

从 `app` 目录运行 `assembleDebug`、`assembleDebugAndroidTest` 和五个相关类的 `testDebugUnitTest`，均使用 `--offline`。Android 测试 APK 通过原生 `am instrument` 及 `IsolatedTestRunner` 运行，结果位于以下构建文件。

- `app/app/build/personalized-instrumentation-final.txt` 记录完整 30 项组合。
- `app/app/build/personalized-ui-final.txt` 记录最新界面复验。
- `app/app/build/test-results/testDebugUnitTest` 保存 JVM XML 结果。
- `app/app/build/personalized-evidence` 保存中英文理由截图。

本机默认 `python` 指向不可用的 Windows 别名。后端验证使用已安装的 Python 3.14 与已有 `backend/build/bilingual-test-deps`，执行 `python -B -m unittest discover`。FastAPI TestClient 的回环套接字需要在允许本机回环的工具权限环境运行。

离线 `connectedDebugAndroidTest` 缺少已缓存的 UTP 运行插件，因此使用已经构建的相同 APK 直接运行 Android instrumentation。修正了协议升级后的测试期望，并让启动推荐异步测试使用真实超时，避免虚拟测试时钟抢先结束真实计算线程。

## 目标环境启用与后续范围

线上跨设备启用仍需部署支持浏览历史和同步 v4 的后端，再以实际目标环境复验。当前交付为客户端及后端源码、Debug APK 和隔离验证结果。现有签名发布包与线上服务版本需在发布时分别核对。

浏览排序采用设备记录的近似时间。后端限制异常未来时间，设备时钟过慢仍可能影响离线浏览的实际先后。

临时口味、优先消耗、排除食材、少结果调整建议、保存常用搜索条件及少推荐反馈已写入六项后续路线图，其功能实现按后续阶段推进。

## 同日后续开发

临时口味随后已完成开发与固定数据验证，见[临时口味验收记录](temporary-flavors-verification-2026-11-26.md)。上文 APK 哈希和测试数量保留为本轮原始快照，最新 APK、实现范围与结果以临时口味记录为准，其余五项继续按路线图推进。

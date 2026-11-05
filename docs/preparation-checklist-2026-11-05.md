# 开做前的备菜检查表

基线：`main / 089a7281a59f803f2df6a386026aeb9961708d03`。本次 Git 交付提交信息：`Check List`；上传结果以远端提交记录为准。

## 使用流程

正式 App 的 Browse、Ingredients、收藏和启动推荐统一使用：

`Recipe details → Recipe check → Preparation checklist → Cooking`

审核页的新提交按钮为 `Continue to preparation`；已接受的烹饪会话继续使用 `Continue cooking`。进入备菜页不会建立或替换烹饪会话，也不会取消正在运行的旧计时器。原型展示的独立交接与烹饪页的 Restart 保持原有流程。

- **Ingredients**：立即按审核快照的原始顺序显示食材和用量。同名多行保留不同身份，空名称跳过，空用量显示 `Amount not specified`。只允许勾选，不在这里修改菜谱。
- **Preparation tasks / Equipment**：AI 建议及用户添加的事项；空分组不显示。每项可勾选、编辑和删除，整行可点击，并提供 Ready / Not ready 无障碍状态。
- **Add task**：添加准备或厨具事项，文字须为 1–200 字符。修改已经勾选的事项后恢复未完成；没有实际文字变化时保留勾选。
- **View source**：AI 项目显示 `AI suggested`；编辑后标为 `Edited by you`，仍能查看原始建议、引用及对应审核步骤。
- **Start cooking**：全部完成且 AI 正常结束时直接交接。否则明确提示剩余数量及 AI 状态，用户可选 `Keep preparing` 或 `Start anyway`。存在旧会话时仍需通过原有替换确认；取消会保留检查表和旧会话。
- 底部添加和开始操作保持可达，正文滚动；大字体时底部按钮分行显示。成功交接后从返回栈移除备菜入口。

清单调整不写回菜谱、收藏或正式步骤。Shopping 的已购买状态不等于已备好，不同步或合并购物清单数据。

## 会话和请求身份

Activity 持有 `PreparationChecklistViewModel`，只维护当前一份 `ReviewedRecipePreview.previewId` 对应的清单，不使用 Room 或 SavedStateHandle 持久化清单。

同一提交重复进入、旋转、短暂后台、返回审核但不修改，保留勾选、编辑和同一次 AI 请求。修改步骤、提醒条件或切换菜谱会产生新提交；旧请求取消，旧回包被请求 ID、提交 ID 和 AiTask generation 共同拒绝。配置监听比较实际配置 revision，Activity 重建时同一 revision 不会误取消请求。

进程结束后不恢复旧清单。Navigation 若恢复旧路由且内存快照已丢失，使用现有过期页面，要求重新选择菜谱。自动化测试覆盖“路由恢复而会话数据丢失”，不把 Activity 重建等同于真实系统杀进程验收。

审核提交时冻结原始菜谱和来源元数据；AI 使用的正式步骤则是用户本次审核后的内容。现有 `CookingViewModel.acceptPreview()` 和计时器规则没有修改。开始交接时取消未完成的备菜生成；取消替换后仍可继续手工备菜，剩余补发机会按原清单计数，不重置次数。

## AI 契约

- 操作：`prepareChecklist`；提示词版本：`prep-checklist-v1`。
- 复用 Settings 的模型与临时凭据、原有 HTTP 传输和配置 revision 防护；不新增服务、依赖或凭据存储。
- 发给模型的数据仅含 `title`、`ingredients[{id,name,amount}]`、当前 `steps[{id,instruction}]`、`previewId`、`sourceVersion`、`draftRevision`。不包含原始全文、已删步骤、聊天记录或购物清单。
- 输出严格 JSON，根字段仅 `tasks`；成功空结果为 `{"tasks":[]}`。

输出示例（仅为固定测试数据）：

```json
{
  "tasks": [{
    "group": "PREPARATION",
    "action": "CUT",
    "text": "Chop the onion",
    "ingredientIds": ["ingredient:0"],
    "sources": [{"stepId": "current-step-id", "quote": "Chop the onion."}]
  }]
}
```

允许动作只有 `WASH`、`PEEL`、`CUT`、`GRATE`、`MEASURE`、`READY_TOOL`。`READY_TOOL` 必须位于 `EQUIPMENT`，其他动作必须位于 `PREPARATION` 并关联至少一行食材。厨具可以没有关联食材，但也必须有真实步骤引用。提示词排除加热、预煮、预热、浸泡、腌制等待以及依赖前序烹饪完成的动作；不推断未明示的数量、时长或器具。

整批校验：最多 30 项，每项非空且不超过 200 字符；ID 必须属于当前快照；引用必须为对应当前步骤中的非空原文；未知字段、错误类型、非法动作、非法引用、截断 JSON 或超过上限均失败，不截断。相同分组、关联食材集合和规范化文字的重复项去重。引用存在只证明出处存在，不证明模型理解正确，因此保留建议标识和人工编辑。

请求最多 30 秒、4096 输出 tokens；完整请求和响应各不超过 256 KiB。禁止重定向、自动重试和自动重放。同一清单最多一次首次请求加一次用户主动补发；成功后没有再生成入口。生成中不能重复提交。

未配置或本地检测凭据已过期时不发送、不消耗次数，显示 Settings 入口；配置完成返回后由用户主动生成。配置改变取消在途请求，不自动补发。断网、超时、401、429、5xx 或非法回复保留已勾选食材和手动事项，允许用户手工完成并明确确认开始。

`AiGatewayClient` 默认新操作为明确不支持，兼容既有替身。`FixedAiGatewayClient` 默认返回空建议，新测试可注入成功、延迟和失败结果。正式 App 始终经过备菜页，测试也通过真实路由，无功能绕过开关。

## 代码范围

- `app/app/src/main/java/com/group26/aicooking/ui/preparation/`：检查表状态、会话管理、交互页面。
- `ai/PreparationChecklistContract.kt`：请求内容、提示词、返回类型及引用校验。
- `ai/AiContracts.kt`、`AiTask.kt`、`AiGatewayClient.kt`、`AiResponseParser.kt`、`DirectModelAiClient.kt`：新操作分发及复用传输。
- `ui/CookingApp.kt`、`ui/review/RecipeReviewScreen.kt`、`RecipeReviewViewModel.kt`：新路由、冻结提交、共享交接及保留待提交快照的取消替换方式。
- `AppDependencies.kt`：固定测试建议注入。
- 新增 `PreparationChecklistTest`、`PreparationDirectIntegrationTest`、`PreparationChecklistUiTest`；原有正式流程测试增加真实备菜操作，原型及无效审核测试保留原有断言。

目录 JSON、数据库版本、Shopping 规则及生产语音、计时器代码未修改。开始工作时已有的 102 个非本轮文件已单独记录 SHA-256，交付前再次核对。

## 人工验收阶段

按阶段推进，上一阶段确认后再进行下一阶段：

1. 基础体验：食材、勾选、增删改、来源查看、未完成提醒和进入烹饪。
2. 生命周期与旧会话：旋转、导航、修改审核后重建、取消替换保留进度及计时器；补充实际系统杀进程恢复验证。
3. 真实 AI：另行明确模型、请求次数、预算和停止条件后，验证实际生成质量、引用和范围。离线固定返回不计为真实模型验收。
4. 真机：实际网络、长清单、2 倍字体及手持操作体验。

自动化记录和独立模拟器截图见下方验证记录；人工和真实服务验收尚未进行。

## 验证记录

环境：Windows、JDK 17.0.12、Android 16 / API 36；独立只读模拟器 `emulator-5582`，开启飞行模式。用户原有的 `emulator-5554` 未安装测试包或改动配置。所有真实服务测试开关关闭；HTTP 集成测试使用终止请求链的内存拦截器，禁止 DNS 和 socket，不读取真实凭据。

从 `Group_26/app` 执行：

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:THEMEALDB_LIVE_TESTS='false'
$env:CUISINE_LIVE_TESTS='false'
$env:PANTRY_LIVE_TESTS='false'
$env:PREFERENCE_DATA_LIVE_TESTS='false'
$env:RECIPE_COVERAGE_LIVE_TESTS='false'
.\gradlew.bat --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

| 验证项 | 结果与边界 |
|---|---|
| JVM | 360 项：345 通过、15 项真实服务测试按开关跳过、0 失败；新增备菜状态/规则 9 项、直连接口集成 7 项均通过 |
| 构建 | Debug APK 和 Android 测试 APK 构建成功 |
| Lint | 0 错误；保留现有 54 项 Warning、2 项 Hint |
| 模拟器界面 | 按每个用例及布局的最终结果计，73 项通过、3 项按条件跳过、0 未解决失败 |
| 跳过的界面场景 | 原有在线计时器测试，以及需要独立进程测试阶段参数的启动推荐、Shopping 强停测试；不算本次通过 |
| 布局 | 手机 1080×1920 / 420 dpi / 1 倍字体；同尺寸 2 倍字体；横屏 1920×1080 / 420 dpi；平板 2560×1600 / 320 dpi |
| 已有工作保护 | 原有 102 个非本轮文件的 SHA-256 均未变化 |
| 真实模型 | 未调用，未验收；实际建议质量和语义范围尚未验证 |
| 真机/人工分阶段验收 | 尚未进行；模拟器和路由状态丢失测试不能替代真机、真实网络或系统杀进程验收 |

界面回归涉及备菜、Settings、烹饪问答、语音确认、计时器、收藏快照、Ingredients、偏好、启动推荐和 Shopping，另补充审核编辑、原型交接失败、替换取消及 Restart。测试没有给正式流程增加绕过开关。

初次回归发现的失败和复测均保留在证据中：补齐横屏首次访问菜谱的滚动；等待文本框焦点/输入连接稳定后注入测试文字；对 420 dpi 下 `48 dp` 浮点相减得到 `47.999985 dp` 的断言增加 `0.01 dp` 容差，同时保留实际可见高度检查。生产语音、计时器和 Restart 代码未因此修改。汇总按“用例 + 布局”的最新结果去重，不把失败重跑重复计为通过项。

证据：

- [机器可读验证记录](evidence/preparation-checklist-20261105/verification.json)、[界面用例最终结果与对应日志](evidence/preparation-checklist-20261105/ui-latest-results.json)、[交付构建日志](evidence/preparation-checklist-20261105/build-delivery.txt)。验证记录中的 Git 状态保留为离线验证结束时的历史状态，当前交付状态以仓库及远端提交记录为准。
- [食材与进度](evidence/preparation-checklist-20261105/preparation-phone-ingredients.png)、[AI 编辑与来源](evidence/preparation-checklist-20261105/preparation-phone-source.png)。
- [2 倍字体](evidence/preparation-checklist-20261105/preparation-font2-long-ingredient.png)、[未完成确认](evidence/preparation-checklist-20261105/preparation-font2-start-confirmation.png)、[横屏](evidence/preparation-checklist-20261105/preparation-landscape-long-ingredient.png)、[平板](evidence/preparation-checklist-20261105/preparation-tablet-long-ingredient.png)。

截图全部使用独立固定菜谱和建议，不代表真实模型输出。

| 交付状态 | 当前结论 |
|---|---|
| 代码完成 | 是 |
| 离线验证完成 | 是，范围和跳过项如上 |
| 真实模型验收完成 | 否，待单独确认调用范围与预算 |
| 真机验收完成 | 否，待后续按阶段操作 |
| Git 提交、上传 | 使用 `Check List` 交付，结果以远端提交记录为准 |

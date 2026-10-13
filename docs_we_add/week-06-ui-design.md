# 第 6 周：界面原型、交互与交接

实施日期：2026-10-13。对应负责人：胡倬旭 Hu Zhuoxu，按用户确认的分工，由 Codex 辅助实施。本文记录可运行的 UI 原型；团队成员的代码理解、人工审查和后续真实服务接入仍须分别完成。

## 1. 本周交付范围

已完成五类页面中的六个界面、导航、公共组件和固定数据交互，并补齐运行这些界面所需的 Android 工程。完整的三人周任务见 [第 6–15 周开发计划](development-plan.md)，打开和运行方法见 [工程说明](../app/APP_README.md)。

| 本周已实现 | 后续接入 |
|---|---|
| 四道固定样例菜谱、名称搜索、分类、详情 | TheMealDB、真实图片、数据补全与缓存 |
| 偏好选择、清空、会话内保存反馈 | Room、偏好实际影响推荐、收藏 |
| 食材标签、校验、按样例食材名称匹配 | AI 食材提取、真实候选、组合偏好排序 |
| 当前步骤、解释/重复预设回答、确认前进/后退 | 有上下文的真实 AI 问答、应用业务状态机 |
| 静态计时状态与条件确认、手动模拟结束 | 真实倒计时、系统闹钟、后台/锁屏播报 |
| 语音入口与未接入提示、文字和按钮后备 | 麦克风权限、STT、TTS、通知权限 |

所有页面使用英文并标明 `Week 06 prototype · Sample data`；对话气泡标明 `PRESET DEMO`。样例时间和食谱仅供验证 UI，不代表已经核实的真实菜谱或 AI 输出。普通导航与旋转保留 ViewModel 状态；进程结束后内存状态会丢失。

需求关联：F01、F03、F07、F09 提供样例交互；F02、F04–F06、F08 提供入口和状态演示，不能据此认定完整功能通过。F10 持久化未实现。课程四个方面中，本周覆盖输入校验、样例筛选处理与界面输出；存储目前只有内存，正式数据存储仍在后续计划内。

## 2. 页面草图与视觉规则

以下是结构草图；后面的截图来自实际 Android 模拟器运行，两者用途不同。

![六个页面的结构草图](assets/week-06/wireframes.svg)

- 浅色 Material 3，绿色主色、奶油色背景；标题使用衬线字体，操作和正文使用清晰的无衬线字体。
- 首页、菜谱和偏好使用底部导航；详情、食材和烹饪使用顶部返回入口。
- `ScreenList` 为所有页面提供可滚动内容，平板上内容居中，最大宽度 760 dp；不强行把手机内容拉满平板宽度。
- 主按钮最小高度 52 dp、次按钮 48 dp；标签允许换行，偏好标签使用 FlowRow。
- Scaffold 处理系统栏和输入法边距。输入区可滚动，避免把烹饪操作固定在键盘后面。
- 菜谱插画由 Compose Canvas 绘制；没有下载照片或复制候选项目的素材。

## 3. 导航与菜谱 ID

```mermaid
flowchart TD
    H[Home / home] <--> R[Recipes / recipes]
    H <--> P[Preferences / preferences]
    R <--> P
    H --> I[What can I cook? / whatcanicook]
    H --> D[Recipe details / recipe/recipeId]
    R --> D
    I --> D
    D --> C[Cooking / cooking/recipeId]
    C -->|Back| D
    D -->|Back| Origin[原来的列表或首页]
    I -->|Back| H
```

实际路由参数写法是 `recipe/{recipeId}` 与 `cooking/{recipeId}`。首页卡片、搜索结果和食材推荐均传递同一个稳定 ID；详情的 Start cooking 选中该菜谱并携带 ID 导航。切换不同菜谱会清除旧演示会话；重新进入同一道菜保留当前演示进度。

底部导航采用 `launchSingleTop`、保存/恢复导航状态，避免反复堆叠相同根页面。详情和烹饪沿返回栈返回来源页；返回不等于完成当前步骤。测试覆盖顶部返回与 Android 系统返回。

## 4. 按钮 → 事件 → 页面变化

导航事件由页面回调交给 `CookingApp`，业务演示事件由对应 ViewModel 接收；没有 Composable 直接调用网络。

| 页面 / 操作 | 事件或回调 | 可见结果及限制 |
|---|---|---|
| Home：Browse recipes | 导航 `recipes` | 打开样例菜谱列表 |
| Home：What can I cook? | 导航 `whatcanicook` | 打开食材输入 |
| 首页、列表、推荐：点击菜谱 | `onRecipe(recipe)` | 按菜谱 ID 打开详情 |
| Recipes：输入名称 | `RecipeEvent.Search` | 大小写不敏感的名称包含搜索，与分类同时生效 |
| Recipes：分类标签 | `RecipeEvent.SelectCategory` | 切换分类；All 取消分类限制 |
| Recipes：Preview loading error | `RecipeEvent.PreviewError` | 取消当前加载并显示失败状态 |
| Recipes：Try again | `RecipeEvent.Retry` | 显示加载，再恢复样例；未匹配时显示空结果 |
| Details：Start cooking | `CookingEvent.SelectRecipe` + 导航 | 进入同一道菜的步骤；不自动启动计时 |
| Preferences：时间选项 | `PreferencesEvent.SelectTime` | 单选时间档位，只修改草稿 |
| Preferences：口味、饮食、菜系 | `PreferencesEvent.Toggle` | 多选/取消选中，只修改草稿 |
| Preferences：Clear selections | `PreferencesEvent.Reset` | 清空草稿，提示再 Save 应用；未自动覆写已保存值 |
| Preferences：Save preferences | `PreferencesEvent.Save` | 保存到本次应用会话，显示明确的非持久化反馈 |
| Ingredients：输入文字 | `IngredientsEvent.Input` | 更新输入框 |
| Ingredients：Add ingredient / 键盘 Done | `IngredientsEvent.Add` | 去首尾空格、合并空白、转小写、校验后增加标签 |
| Ingredients：样例食材 | `IngredientsEvent.AddSuggestion` | 同样经过校验并增加标签 |
| Ingredients：点击标签删除 | `IngredientsEvent.Remove` | 删除标签，清空旧推荐结果 |
| Ingredients：Find sample recipes | `IngredientsEvent.Find` | 按匹配食材数量排序四道样例，允许部分匹配；不是 AI 推荐 |
| Ingredients：Use voice | `IngredientsEvent.Voice` | 显示尚未接入，继续使用文字 |
| Cooking：Explain step | `CookingEvent.Explain` | 添加当前步骤的预设解释，步骤和计时状态不变 |
| Cooking：Repeat instruction | `CookingEvent.Repeat` | 添加当前指令，步骤和计时状态不变 |
| Cooking：输入 / Send | `Question` / `Send` | 添加问题和预设可用性说明，不推进步骤；空输入不可发送 |
| Cooking：Use voice | `CookingEvent.Voice` | 显示未接入状态 |
| Cooking：Complete step / Previous step | `Next` / `Previous` | 先显示确认框；首步无 Previous |
| Cooking：Finish cooking | `CookingEvent.Next`（最后一步） | 显示最后一步完成确认，确认后展示完成页 |
| 确认框：Cancel / 返回 / 点击外部 | `CookingEvent.Dismiss` | 关闭确认框，步骤与计时状态不变 |
| 确认框：Confirm | `CookingEvent.Confirm` | 执行待确认动作并清除它；重复确认没有额外效果 |
| Cooking：Confirm timer condition | `CookingEvent.StartTimer` | 显示当前步骤开始条件；不能因展示指令而自动启动 |
| 计时确认：Yes, preview timer | `CookingEvent.Confirm` | 静态状态从 WAITING 变为 ACTIVE，没有真实倒计时 |
| Cooking：Preview timer ending | `CookingEvent.PreviewTimerEnd` | 变为 FINISHED，追加预设提醒和下一条指令；当前步骤不变 |
| Cooking：Restart walkthrough | `CookingEvent.Restart` | 回到当前菜谱首步，清空演示对话与计时 |

食材输入拒绝空白、重复名称、超过 40 字符的名称和超过 12 个标签；无食材或无样例数据时 Find 按钮不可用。新增/删除食材后必须重新 Find，避免旧结果冒充当前结果。活动演示计时期间切换步骤，确认框明确提示取消当前演示计时。

## 5. 公共组件和状态边界

源码位置：`app/app/src/main/java/com/group26/aicooking/`。

| 位置 | 交付内容 |
|---|---|
| `ui/CookingApp.kt` | 公共 Scaffold、顶部栏、底部导航、六条路由、生命周期感知的状态收集 |
| `ui/components/Components.kt` | ScreenList、PageHeading、DemoBanner、Notice、RecipeCard、RecipeArtwork、主/次按钮、确认框、加载/空/错误组件 |
| `ui/components/InteractionComponents.kt` | RecipeSearchField、PreferenceOption、IngredientTag、StepCard、TimerStatusCard、ChatBubble |
| `ui/home` | HomeScreen |
| `ui/recipe` | RecipeScreen、RecipeDetailScreen、RecipeUiState / RecipeEvent / RecipeViewModel |
| `ui/preferences` | PreferencesScreen、PreferencesUiState / PreferencesEvent / PreferencesViewModel |
| `ui/whatcanicook` | WhatCanICookScreen、IngredientsUiState / IngredientsEvent / IngredientsViewModel |
| `ui/cooking` | CookingScreen、CookingUiState / CookingEvent / CookingViewModel |
| `domain/model` | Recipe、Ingredient、Step 最小样例模型 |
| `domain/repository` | RecipeDataSource 可替换数据接口 |
| `data/demo` | DemoRecipeDataSource 与四道固定菜谱 |
| `ai`、`voice`、`util` | 后续实现边界说明，未伪造服务实现 |

RecipeCard 在首页、菜谱和推荐中复用；PreferenceOption 在分类和偏好中复用；按钮、提示和状态组件由多页复用。步骤、计时和气泡组件从页面中提取，接收数据与回调，不自行修改烹饪状态。四个 ViewModel 使用只读 StateFlow 向界面公开状态，作用域为 Activity，保留旋转和导航期间的内容。

## 6. 张博与曹翔的交接清单

### 张博：数据和业务逻辑

当前数据入口：

```kotlin
interface RecipeDataSource {
    suspend fun getRecipes(): List<Recipe>
}
```

固定 ID：`demo-tomato-soup`、`demo-lemon-chicken`、`demo-mushroom-pasta`、`demo-egg-toast`。后续真实 ID 由 Repository 统一提供，页面通过 ID 选择菜谱，不按名称或列表下标关联。

- 提供名称搜索、分类、详情的异步接口和统一结果/错误类型；当前 getRecipes 只支持样例集，不应在真实接入时下载全部远程菜谱再筛选。
- 映射 Recipe 的标题、分类、菜系、说明、食材用量和步骤；生产模型还需原文、来源、可选图片、未知值和 AI estimated 标识。当前非空演示字段不代表远程 API 保证存在。
- 与曹翔确定 PreparedRecipe、用户修改结果和会话快照。计时秒数与开始条件必须属于具体步骤，不能把样例 300 秒当通用默认值。
- 提供偏好/收藏 Room 读写 Flow、食材匹配结果及推荐依据；替换内存保存和四道样例的名称匹配。
- 用正式 `HandleCookingActionUseCase` 和唯一会话状态替换 CookingViewModel 的演示状态转换，负责幂等确认、真实计时、持久化和取消规则。页面不直接持有系统闹钟。

### 曹翔：问答、语音与播报

- `Question` + `Send` → 后续 `askCooking(context, text)`；上下文包含菜谱/会话 ID、步骤 ID、菜谱快照、当前计时状态和必要历史。请求应带标识，避免旧回答覆盖新会话。
- `Explain`、`Repeat` → 当前步骤解释/重复，必须保留步骤和计时；默认不返回能直接执行的“下一步”动作。
- `Voice` → 后续按键触发识别；转写填入输入框并交给同一事件路径，权限拒绝/识别失败保留文字输入。
- AI `message + action` → 先验证 JSON 和会话，再交由业务状态机执行/确认；不能让 AI 直接写 `stepIndex` 或启动闹钟。
- 回答和指令 → TextToSpeechManager；当前 ChatBubble 的 `PRESET DEMO` 应仅在真实调用接通后替换，播报忙碌/停止/失败状态交给 UI。
- 到时提醒 → 使用张博提供的持久化提醒和下一条指令，脱离在线 AI；不因播报推进步骤。本周 PreviewTimerEnd 只是演示事件。

普通搜索不等待 AI；进入烹饪前的整理检查页、估算信息和编辑功能按第 7 周计划接入。本次未创建冒充已可调用的 AI/语音服务。

## 7. 构建与验证记录

测试日期为 2026-10-13，使用本机已有 JDK 17、SDK 36 和两台运行中的 Android 16 模拟器。依赖版本固定于 `app/gradle/libs.versions.toml`，无私有 API 密钥或麦克风/网络/闹钟权限。

从 Android 工程根目录 `app/` 运行：

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
python tools/verify_ui.py --adb "<SDK>/platform-tools/adb.exe" --device emulator-5554 --output ../docs_we_add/assets/week-06/phone --large-font
python tools/verify_ui.py --adb "<SDK>/platform-tools/adb.exe" --device emulator-5556 --output ../docs_we_add/assets/week-06/tablet
```

验证结果和原始报告索引见 [verification.json](assets/week-06/verification.json)。设备脚本在结束时恢复原来的字体和软键盘设置，保留测试截图；运行方法见工程说明。

| 检查 | 覆盖内容 |
|---|---|
| Debug 构建与 Lint | APK 和测试 APK 可生成；Lint 为 0 个错误、9 条依赖升级建议 |
| 12 项状态单元测试 | 搜索/分类、加载取消与重试、食材增删校验、偏好草稿/保存、问答不推进、确认幂等、计时条件/到期、换菜重置、完成与重启 |
| 手机：130% 字体，4 项 UI 测试 | 搜索到详情和烹饪、取消/确认、计时演示、偏好保存、食材推荐、空/错误、返回、旋转、输入和发送可达 |
| 平板：标准字体，4 项 UI 测试 | 同一套流程与布局走查；居中内容适配平板 |
| 手机：标准字体，先前 3 项 UI 测试 | 保留基础界面截图；后续新增的第 4 项输入检查以上两次运行结果为准 |

单元测试源码见 `PrototypeStateTest.kt`；设备测试源码见 `PrototypeUiTest.kt`，均在应用模块的标准测试目录内。原始 Gradle 报告在被忽略的 `app/app/build/` 中；持久保存的测试 XML、Lint 文本和设备运行日志在本页证据目录。

实际检查范围：Android 36 手机和平板模拟器、横竖屏、130% 字体、当前模拟器输入法状态下的输入框和 Send 可达性。截图中输入法可能呈现紧凑工具栏；没有据此宣称所有输入法/全尺寸键盘均通过。尚未验证真实手机、API 26 运行、200% 字体、TalkBack、进程死亡恢复或未接入服务。

## 8. 实际截图

原始 PNG 直接来自模拟器截图接口，未裁剪、合成或修饰。手机和平板目录均含文件尺寸清单 `manifest.json`。

| 首页 | 搜索 | 详情 |
|---|---|---|
| ![手机首页](assets/week-06/phone/01-home-standard.png) | ![搜索结果](assets/week-06/phone/02-recipes-standard.png) | ![菜谱详情](assets/week-06/phone/03-recipe-detail-standard.png) |

| 烹饪 | 偏好 | 食材 |
|---|---|---|
| ![烹饪步骤](assets/week-06/phone/04-cooking-standard.png) | ![偏好选择](assets/week-06/phone/06-preferences-standard.png) | ![食材输入](assets/week-06/phone/07-ingredients-standard.png) |

其他检查：

- [计时开始条件确认](assets/week-06/phone/05-timer-confirmation-large-font.png)
- [130% 字体下的烹饪输入](assets/week-06/phone/13-cooking-keyboard-large-font.png)
- [横屏搜索](assets/week-06/phone/12-landscape-large-font.png)
- [空结果](assets/week-06/phone/09-empty-state-large-font.png) 与 [错误重试](assets/week-06/phone/10-error-state-large-font.png)
- [平板首页](assets/week-06/tablet/01-home-standard.png) 与 [平板输入区](assets/week-06/tablet/13-cooking-keyboard-standard.png)
- 原始设备日志：[手机大字体](assets/week-06/phone/instrumentation-large-font.txt)、[平板](assets/week-06/tablet/instrumentation-standard.txt)、[先前手机标准字体](assets/week-06/phone/instrumentation-standard.txt)。

## 9. 真实贡献与后续使用

本次实现是用户明确授权的胡倬旭第 6 周 UI 工作及必要工程支撑，由 Codex 辅助生成、修改和验证；没有把张博、曹翔的 API/AI/语音任务登记为完成，没有生成虚构提交或代写教师反馈。贡献、周报、技术决策和需求基线已同步；候选开源项目未复制使用，依赖说明见 [THIRD_PARTY.md](../app/THIRD_PARTY.md)。

接下来团队应阅读并理解代码，按已保存计划实现各自接口，再替换固定数据与预设状态。代码和材料目前保存在工作区，尚未提交或推送到 GitHub。

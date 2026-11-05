# 备菜检查表与 Shopping 联动

基线：`main / f5c0e95`（`Check List`）。本次交付使用提交信息 `Shopping connection`，包含 Shopping 联动、入口卡片及已有食材禁选。

各阶段验证记录保留运行时的历史状态，其中“未提交或上传”为当时记录；当前 Git 交付结果以远端提交记录为准。

## 用户操作

1. 菜谱详情 → `Review & start` → `Continue to preparation`。
2. 在 `Ingredients` 标题下点击带购物车图标的 `Add missing ingredients` 卡片，副文案为 `Select items to add to Shopping`。
3. 选择真正需要购买的食材，点击 `Add selected (N)`。默认没有选中项目，已经标记准备完成的食材不会列入候选；Shopping 中已有的原料保留显示，但整行和复选框灰显禁用。
4. 添加成功后仍在备菜页，通过提示中的 `View shopping` 进入购物清单；页面左上角返回或系统返回可回到同一份备菜表。

未勾选“Ready”可能表示食材尚未洗切，因此不会直接把所有未完成项目视为缺货。用户手动选择缺失项；AI 事项、厨具和自定义准备事项不进入食材购买选择。

## 数据规则

- 菜谱详情的 `Add to shopping list` 继续添加全部食材，备菜入口只添加选中的原始食材行。
- 使用当前审核快照中的食材名称、用量及菜品来源，不重新查询目录。空名称跳过，空用量显示 `Amount not specified`。
- 尚未加入 Shopping 的同名多行可分别选择。稳定购物条目 ID 在筛选前生成，与详情页和 Ingredients 入口一致；详情页继续补齐全部食材，备菜窗口只允许选择购物清单中尚不存在的原料。
- 复用现有菜品分区、共有原料分区及可识别用量叠加。反复点击不会重复增加同一来源行，也不会覆盖用户在 Shopping 编辑过的名称和用量。
- 按稳定来源 ID 优先匹配，或按 Shopping 现有的同名归并规则（忽略大小写和多余空格）判断是否已存在；来源行在 Shopping 中重命名后也会保持禁用。
- Shopping 的 `To buy` 和 `Purchased` 中已有的原料都不可选择。移除 `Already in shopping list`、`Purchased in shopping list` 等额外提示文字，仅显示名称及用量。
- 原料后来加入 Shopping 时，窗口中对应的旧选择会被清除，提交时也会按最新列表排除这些原料。若从 Shopping 删除该原料，对应行恢复可选，但不会自动恢复之前的勾选。
- 已有 Shopping 项目的购买状态、名称及用量保持原样；备菜窗口不再提供已购项目重新转为待购的确认。需要调整购买状态时，在 Shopping 中操作。
- 加入购物清单、标记已购买和标记备菜完成相互独立；不会自动勾选 Ready，也不会因备菜完成而自动删除购物需求。

选择窗口由现有 Activity 级备菜 ViewModel 保存，旋转不丢失有效选择；新审核提交或正式开始烹饪会清除该窗口状态。暂时查看 Shopping 不取消备菜 AI 请求，也不更换烹饪会话或计时器。

购物写入沿用现有仓库事务、忙碌防重入和失败重试。失败提示的 Retry 使用冻结的食材列表；用户之后修改选择或切换菜谱不会改变这次重试的写入内容。

本功能离线工作，不调用 AI，不新增第三方依赖，不修改 Room 表结构或数据库版本。

入口卡片使用浅绿色背景、细边框、圆角、左侧购物车及右侧箭头，整张卡片可点击。标题和说明自然换行，保持原有的不可用状态及无障碍按钮语义。下方为首次联动实现的验证记录；卡片样式更新的截图及验证记录见 `evidence/preparation-shopping-card-20261105/`。

卡片更新已通过 7 项独立模拟器检查（手机联动 4 项，2 倍字体、横屏、平板各 1 项）；Debug 与测试 APK 构建成功，Lint 0 错误，保留原有 54 项 Warning 和 2 项 Hint。本次为界面展示调整，复用已有联动测试，没有重复运行 JVM 测试。125 个其他既有文件的 SHA-256 未变化，未调用真实服务，未进行真机验收或 Git 提交上传。

[手机效果](evidence/preparation-shopping-card-20261105/preparation-shopping-card-phone-entry.png)、[2 倍字体](evidence/preparation-shopping-card-20261105/preparation-shopping-card-font2-entry.png)、[横屏](evidence/preparation-shopping-card-20261105/preparation-shopping-card-landscape-entry.png)、[平板](evidence/preparation-shopping-card-20261105/preparation-shopping-card-tablet-entry.png)、[卡片验证记录](evidence/preparation-shopping-card-20261105/verification.json)。

## 已有原料禁选更新

最新规则为上方“数据规则”所述的直接灰显禁用，替代首次实现的状态提示及已购重开确认。提交前再次读取最新购物列表进行过滤；购物清单观察器会清除已经失效的旧选择，已有条目的名称、用量和购买状态均不改动。

验证：JVM 367 项（352 通过、15 项真实服务测试跳过，0 失败）；独立模拟器界面 14 项全部通过，包括已有原料点击无效、同名原料及重命名来源匹配、待购/已购禁用、动态选择清理、删除后恢复可选、旋转、原有备菜流程及 2 倍字体/横屏/平板。Debug 和测试 APK 构建成功，Lint 0 错误（保留 54 项 Warning、2 项 Hint）。其他 133 个既有文件的 SHA-256 未变化；未调用真实服务，未进行真机验收或 Git 提交上传。

[禁用效果](evidence/preparation-shopping-disabled-20261105/preparation-shopping-disabled-phone-disabled.png)、[验证记录](evidence/preparation-shopping-disabled-20261105/verification.json)、[构建记录](evidence/preparation-shopping-disabled-20261105/build.txt)。早期截图与测试记录保留为历史证据，不代表当前选择窗口的规则。

## 首次实现的历史验证

从 `Group_26/app` 使用 JDK 17 和全部真实服务测试开关关闭的环境运行：

```powershell
.\gradlew.bat --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

新增 `PreparationShoppingTest`、`PreparationShoppingUiTest`，并在 `ShoppingStorageTest` 中验证已购重开及数据库重新打开后的结果。覆盖原始行选择、同名行、已有修改保留、去重、共有分组、失败冻结重试、旋转、后台、备菜页与 Shopping 往返、AI 在途请求继续及长清单操作。

结果：

| 检查 | 结果 |
|---|---|
| JVM | 366 项：351 通过、15 项真实服务测试跳过，0 失败；新增联动测试 6 项全部通过 |
| 构建 | Debug APK、Android 测试 APK 构建成功 |
| Lint | 0 错误，保留原有 54 项 Warning 和 2 项 Hint |
| 独立模拟器 | 按“用例 + 布局”最终结果计 24 项通过、1 项按条件跳过、0 未解决失败 |
| 跳过项 | 原有 Shopping 强停恢复测试需要独立阶段参数，本次未运行，不计作通过 |
| 布局 | 手机 1080×1920 / 420 dpi；同尺寸 2 倍字体；横屏 1920×1080 / 420 dpi；平板 2560×1600 / 320 dpi |
| 已有工作保护 | 原有 102 个非本轮文件 SHA-256 均未变化 |
| 真机 | 未验收；本轮全部使用 Android 16 / API 36 独立只读模拟器 |
| 服务与 Git | 无真实服务调用，未提交或上传本轮修改 |

首轮界面测试有两处测试断言错误：把 `Add selected (1)` 按完整文本 `1` 匹配。修正为完整按钮文字后复测通过，没有因此修改生产逻辑；原始运行记录保留，最终汇总按同一用例与布局的最新结果去重。

证据：[验证汇总](evidence/preparation-shopping-20261105/verification.json)、[界面结果及对应日志](evidence/preparation-shopping-20261105/ui-latest-results.json)、[构建记录](evidence/preparation-shopping-20261105/build-final.txt)。所有图片使用固定菜谱和离线数据，用户原有的 `emulator-5554` 未安装测试包或改动配置。

- [备菜页入口](evidence/preparation-shopping-20261105/preparation-shopping-phone-entry.png)
- [选择缺失食材](evidence/preparation-shopping-20261105/preparation-shopping-phone-selection.png)
- [Shopping 与返回入口](evidence/preparation-shopping-20261105/preparation-shopping-phone-shopping.png)
- [已购食材重开确认](evidence/preparation-shopping-20261105/preparation-shopping-phone-purchased-confirmation.png)
- [2 倍字体](evidence/preparation-shopping-20261105/preparation-shopping-font2-long-selection.png)、[横屏](evidence/preparation-shopping-20261105/preparation-shopping-landscape-long-selection.png)、[平板](evidence/preparation-shopping-20261105/preparation-shopping-tablet-long-selection.png)

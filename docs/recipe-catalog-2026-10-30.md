# 全目录菜谱偏好补充（2026-10-30）

## 范围与来源

从项目使用的 TheMealDB V1 开发接口获取当前可访问目录：26 个首字母查询、14 个分类索引、菜系/分类列表，以及 3 个字母查询未覆盖的详情，共 45 个只读 JSON 请求。按 ID 去重后 **793 道**；分类索引也有 793 个 ID，缺失详情为 0。这里只声明本次接口可访问且经索引交叉核对的目录，不声明覆盖服务商未公开的内容或未来新增菜谱。

- 来源：[TheMealDB API](https://www.themealdb.com/api.php)。保留每道菜的原始食材、步骤、分类、图片地址、出版来源。
- 快照：`app/app/src/main/resources/themealdb/catalog.json`，包含获取时间及每条原始响应数据。
- 每道菜的最终属性与缺失原因：[793 条属性明细](data/recipe-attributes-2026-10-30.json)。该文件与正式筛选器生成的验收报告逐条一致。
- 用户后续授权扩充菜系，并允许标明估计的时间和口味参与筛选。时间档位、口味、饮食要求未增加选项。
- “类型”按 Preferences 的 Vegetarian、Halal-friendly、High protein、Low calorie 处理；原始 Beef、Dessert 等分类仍单独保留，用于 Browse 的分类搜索。

## 属性与筛选规则

| 属性 | 补充方式 | 筛选行为 |
|---|---|---|
| 时间 | 17 道保留此前逐条核实的总耗时；776 道按步骤中的时长、准备过程及烹饪方法估计档位 | 四个档位互斥；估计值显示 Estimated，不伪造精确分钟 |
| 菜系 | 用 API 的国家—菜系对应表统一原始国家名、菜系名及仅有国家字段的记录 | 63 个实际菜系，加保留的 Mediterranean，共 64 个选项；多选取并集 |
| 饮食类型 | 复用正式筛选器逐项判断四种要求；分别记录符合、不符合、无法判断 | 所选要求全部通过才进入匹配列表；高蛋白仍需每份 ≥20g，低热量仍需每份 ≤400 kcal |
| 口味 | 保留已核实证据；根据标题、食材和做法补充明确标为估计的 Sweet/Salty/Sour/Spicy | 至少符合一种所选口味才匹配；已完成评估且不符合的菜谱被排除 |

时间统计：Under 10 min 5 道，10–30 min 169 道，30–60 min 240 道，Over 1 hour 379 道。30 分钟归入 30–60 min，60 分钟也归入该档。估计包括明确要求的静置、浸泡等等待；储存保质期不计入。步骤并行、每批次数、可选步骤和设备差异仍可能影响实际时间，档位估计不能用于决定食物是否熟透或直接启动计时器。

国家名称如 India、United States、France、Netherlands 分别映射为 Indian、American、French、Dutch。190 道原菜系字段为空的记录使用其国家字段映射。Mediterranean 仅匹配来源明确写出该词的菜谱；不会把所有地中海沿岸国家菜谱强行归为该菜系。

五道菜没有足够依据归入现有四种口味，保留空口味集合并排除于有口味要求的匹配结果：Mustard champ、Migas、Ugali、Garlicky prawns with sherry、Achiote Oil。空集合表示没有可标注的现有口味，不添加第五种口味，不强制归为咸味。

营养数据仍仅 8 道有完整已核实的每份数据。当前饮食规则的正向匹配为 Vegetarian 87 道、Halal-friendly 146 道、High protein 5 道、Low calorie 3 道；这些集合可重叠。其余每道菜都有判断状态及缺失原因，**没有将缺失营养、复合酱料或未知食材默认为符合**。已补充常见单一植物食材名称；未指定的油、提取物、泡打粉、糕点及复合酱料保持保守判断。

## 应用行为

正式依赖使用 CatalogRecipeDataSource 的本地目录快照。Browse、Ingredients 及详情共享同一批食材、属性与原始步骤；搜索无需模型或网络，图片与可选 AI 功能仍按原配置联网。界面明确显示快照日期。“Recheck catalogue”重新检查当前快照，不宣称刷新了远端数据。

正式目录会自动检查全部候选，移除原来只检查前 60 道的限制。内部仍每批 20 道，以便取消和响应页面操作。旧远端数据源及隔离测试仍保留有界请求行为。新增菜系提供搜索框与展开按钮，已保存的新增菜系也能恢复。数据库 schema 不变；新增元信息是带默认值的 JSON 字段，兼容旧快照。

结果页使用更直接的文案：Recipes for you（为你找到的菜谱）、Matches your preferences（符合偏好）、Missing information（信息不足）。信息不足的分组仅在有菜谱时显示；卡片和详情直接列出缺失信息，不再显示 Needs confirmation。Browse 与 Ingredients 的分组用语保持一致。

## 可重复更新与验证

在 `app` 目录中运行：

```powershell
.\tools\fetch_recipe_catalog.ps1 -OutputDirectory '.\app\build\reports\catalog-enrichment-YYYYMMDD'
node .\tools\package_recipe_catalog.cjs .\app\build\reports\catalog-enrichment-YYYYMMDD
```

每次使用新输出目录，避免复用旧下载；采集失败时不产出完整目录文件。打包会校验目录完整性并更新菜系选项。随后执行 `CatalogRecipeDataSourceTest` 与完整离线测试，核对报告，再更新快照日期说明与本文的统计。`CatalogRecipeDataSourceTest` 将每道菜的最终时间、证据类型、菜系、原始分类、饮食标签、四项饮食判定及口味写入 `app/app/build/reports/catalog-enrichment-20261030/attributes.json`。

验证覆盖：793 个 ID 唯一、选项合法、四个时间档位完整且互斥、估计来源标记、原有核实数据保留、口味 OR 与饮食 AND 规则、保存后重筛选、食材查询超过 60 道仍完整检查、详情采用同一份已评估数据，以及过夜/分数小时/储存期/无现有口味的边界情况。新增 CatalogPreferencesUiTest 验证真实目录的保存、菜系搜索、估计标签、Activity 重建与全量食材查询。

验收记录：272 项离线单元测试通过，15 项按开关跳过的在线测试；Lint 为 0 错误、3 项依赖版本提示。目录功能的 15 项设备测试中，首次 14 项通过，1 项因测试定位器同时匹配菜系输入框和复选项失败；限定为复选项后，该组 2 项复跑全部通过。补充等待渲染后，确认了详情中的估计时间、口味和来源标记。

后续简化结果文案后，应用与测试 APK 再次编译成功，Lint 通过；本次设备复测时专用模拟器已经离线，因此未完成这次文案改动后的设备回归。此前设备测试结果对应文案改动前的版本。

# 第二阶段：偏好判断数据覆盖与验收记录

日期：2026-10-30。实施基线：37d6b38（Update）。本记录对应工作区实现，源码身份及测试原始日志保存在构建报告目录。

## 交付范围与计数

总计 20 道，保留原 5 道、新增 15 道；有效总耗时由 2 道增至 **17 道**，完整每份营养由 2 道增至 **8 道**，明确口味证据由 4 道增至 **5 道**。补充数据版本为 2026-10-30.1。

计数表示字段可用于判断，明确不符合也属于可判断；不是匹配推荐数，不是全目录覆盖率。原有 5 道的内容指纹及既有有效数值未改变。所有记录重新按真实详情核验；只使用能对应的字段，不从原料计算营养或推断口味。

## 冻结清单与来源

下面的时间取自出版页明确的 totalTime。鸡肉热锅以已煮熟鸡肉开始；Bubble & Squeak 以已煮熟的土豆及蔬菜剩菜开始，不包括这些原料的前次烹饪。条件在应用详情的来源说明中保留。

| ID | 菜谱／数据源菜系 | 总耗时 min | 每份 kcal／蛋白质 g／整份配方份数 | 明确口味 | 事实来源 |
|---|---|---:|---|---|---|
| themealdb-52855 | Banana Pancakes／United States | 10 | 243／9／2 | Sweet | [出版页](https://www.bbcgoodfood.com/recipes/banana-pancakes)；[口味](https://www.themealdb.com/meal/52855) |
| themealdb-52959 | Baked salmon with fennel & tomatoes／British | 45 | 398／37／2 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/baked-salmon-fennel-tomatoes) |
| themealdb-52771 | Spicy Arrabiata Penne／Italian | 待确认 | 未继承 | Spicy | [TheMealDB](https://www.themealdb.com/meal/52771) |
| themealdb-52949 | Sweet and Sour Pork／Chinese | 待确认 | 未继承 | Sweet, Sour | [TheMealDB](https://www.themealdb.com/meal/52949) |
| themealdb-52954 | Hot and Sour Soup／Chinese | 待确认 | 未继承 | Sour | [TheMealDB](https://www.themealdb.com/meal/52954) |
| themealdb-52835 | Fettucine alfredo／Italian | 25 | 898／23／3 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/fettucine-alfredo) |
| themealdb-52837 | Pilchard puttanesca／Italian | 20 | 510／28／4 | Spicy | [出版页](https://www.bbcgoodfood.com/recipes/pilchard-puttanesca) |
| themealdb-52838 | Venetian Duck Ragu／Italian | 165 | 505／30／6 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/venetian-duck-ragu) |
| themealdb-52839 | Chilli prawn linguine／Italian | 35 | 237／14／6 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/chilli-prawn-linguine) |
| themealdb-52842 | Broccoli & Stilton soup／British | 45 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/broccoli-stilton-soup) |
| themealdb-52844 | Lasagne／Italian | 75 | 844／37／6 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/classic-lasagne) |
| themealdb-52846 | Chicken & mushroom Hotpot／British | 60 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/chicken-mushroom-hot-pot) |
| themealdb-52848 | Bean & Sausage Hotpot／British | 45 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/bean-sausage-hotpot) |
| themealdb-52864 | Mushroom & Chestnut Rotolo／British | 100 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/mushroom-chestnut-rotolo) |
| themealdb-52866 | Squash linguine／Italian | 65 | 441／12／4 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/creamy-squash-linguine) |
| themealdb-52867 | Vegetarian Chilli／British | 32 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/veggie-chilli) |
| themealdb-52884 | Lancashire hotpot／British | 120 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/lancashire-hotpot) |
| themealdb-52885 |  Bubble & Squeak／British | 30 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/bubble-squeak) |
| themealdb-52893 | Apple & Blackberry Crumble／British | 35 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/apple-blackberry-crumble) |
| themealdb-52960 | Salmon Avocado Salad／British | 18 | 未继承 | 无明确证据 | [出版页](https://www.bbcgoodfood.com/recipes/salmon-avocado-cucumber-salad) |

所有来源核验日为 2026-10-30。20 条指纹保存在 VerifiedRecipeData 的对应 Entry 中，真实详情采集身份另在构建报告的 frozen-manifest.json 中记录；本地测试快照与事实表使用相同的 ID 集合。

真实时间分布为 Under 10 min：0 道、10–30 min：4 道、30–60 min：8 道、Over 1 hour：5 道；其余 3 道没有可靠总耗时。没有为填满时间档位估算时长。按“10–30 min + High protein + Spicy”查询，已知符合项为 Alfredo 与 Pilchard；Browse 把有明确 Spicy 证据的 Pilchard 放在前面，Ingredients 输入 butter、olive oil 后仍优先把缺少食材较少的 Alfredo 放在前面。

## 逐条对应说明、份量与缺口

- **themealdb-52855**：Original fact record rechecked against the publisher; fingerprint unchanged. 2 pancakes with half the listed pecans and raspberries
- **themealdb-52959**：Original fact record rechecked against the publisher; fingerprint unchanged. Half the recipe, including one 175g salmon fillet; extra sides excluded
- **themealdb-52771**：Original explicit title/tag flavor evidence rechecked; fingerprint unchanged. No verified total time or complete per-serving nutrition.
- **themealdb-52949**：Original explicit title/tag flavor evidence rechecked; fingerprint unchanged. No verified total time or complete per-serving nutrition.
- **themealdb-52954**：Original explicit title/tag flavor evidence rechecked; fingerprint unchanged. No verified total time or complete per-serving nutrition.
- **themealdb-52835**：Clotted cream, butter, cornflour, parmesan and 250g pasta amounts match; source permits parsley garnish. One third of the recipe; optional parsley garnish.
- **themealdb-52837**：Method matches including the pilchards and their tomato sauce; 300g pasta, 425g pilchards and 70g olives match. One quarter of the pasta, pilchards and sauce; source parmesan garnish.
- **themealdb-52838**：Four duck legs, 250ml wine, 800g tomatoes and 600g pasta match; the method makes stock from the cube. No extra waiting stage. One sixth of the duck ragu and 600g pasta recipe; source parmesan garnish.
- **themealdb-52839**：280g pasta, 24 prawns, peas and dressing match. The method uses lime dressing; the source clarifies juice as well as zest. One sixth of the recipe with lime dressing; source serving accompaniments are not separately estimated.
- **themealdb-52842**：Same soup method and quantities; TheMealDB selects the vegetable-stock option explicitly allowed by the publisher. Nutrition withheld: publisher permits alternative stocks/blue cheese and does not specify the nutritional variant.
- **themealdb-52844**：Amounts match the publisher, including 500g fresh lasagne, 400ml creme fraiche and 500g beef; the full method matches. One sixth of the lasagne made with the listed bacon, beef, creme fraiche and cheeses.
- **themealdb-52846**：Full hot-pot method matches; publisher total starts with cooked chicken, as explicitly required in the TheMealDB method. Nutrition withheld: TheMealDB lists sweetcorn while the publisher uses a variable mixed-vegetable handful.
- **themealdb-52848**：Full sausage-hotpot method and its cooking stages match. Nutrition withheld: one jar of sauce has no size and cannot be matched to the publisher homemade sauce quantity.
- **themealdb-52864**：Full rotolo method matches, including mushroom soaking, cooking and assembly; source specifies vegan ingredients. Nutrition withheld: olive oil is present in the method but its total amount is omitted from the TheMealDB ingredient table; vegan qualifications are also absent there.
- **themealdb-52866**：350g squash, 350g linguine, three garlic cloves and 3 tbsp oil match; full method matches. One quarter of the linguine and squash recipe with sage.
- **themealdb-52867**：Full vegetable-chilli method matches; ingredients use ready-roasted vegetables and ready-to-eat grain pouch. Nutrition withheld: TheMealDB does not specify that the kidney beans include the publisher chilli sauce.
- **themealdb-52884**：Lamb, kidney, potato and other quantities match. The source explicitly permits butter and chicken stock, as selected in TheMealDB. Nutrition withheld: publisher nutrition does not identify its fat/stock alternative.
- **themealdb-52885**：Same pan method; publisher total starts with cooked leftover potatoes and sprouts/cabbage, not their prior cooking. Nutrition withheld: fat and vegetable alternatives and unspecified cooked ingredient state prevent exact nutritional correspondence.
- **themealdb-52893**：The crumble preparation and timed cooking stages match. Only total time is retained; the 5g berry discrepancy does not alter the published method. Nutrition withheld: TheMealDB has 120g blackberries; publisher has 115g. Ice cream is an unquantified accompaniment.
- **themealdb-52960**：Full salad/frying method matches; 400g salmon, avocado and cucumber preparation match. Nutrition withheld: TheMealDB specifies spinach while the publisher uses mixed salad leaves.

Pilchard puttanesca 新增 Spicy 的依据是出版方明确的 Spicy tomato pasta 分类；不是从辣椒成分推断。Salty 仍没有足够证据，未强行添加。

候选替换记录：Spinach & Ricotta Cannelloni 的 TheMealDB 表中为 Cannellini Beans，而出版页为 cannelloni，且番茄数量不同；不纳入。Creamy Tomato Soup 的番茄数量及份量说明不能对应；Vegetarian Casserole 的油量缺单位；Turkey Meatloaf 的酱料用量不能对应。这些候选未加入正式表，也未为凑数量继承字段。

## 食材名称审查

审查快照中的 119 个原始名称（保留来源大小写）。未识别名称由 59 个降至 6 个；原始分类及扩充后分类分别保存在 ingredient-before.tsv、ingredient-after.tsv，逐项差异为 ingredient-audit.json。

明确的单一植物食材按原名补充，乳制品、鱼及拼写别名复用既有类别。Pasta 类名称保留可能含蛋的歧义；Fennel、Starch 保留根茎相关规则下的歧义；Hotsauce 按复合酱料处理。不会因能识别名称而提供素食、宗教或营养认证。

### 本轮修改的名称及分类

| 名称 | 之前（recognized／groups／uncertain） | 之后 |
|---|---|---|
| Avocado | false / [] / [] | true / [] / [] |
| Banana | false / [] / [] | true / [] / [] |
| Basil Leaves | false / [] / [] | true / [] / [] |
| Bay Leaves | false / [] / [] | true / [] / [] |
| Black Olives | false / [] / [] | true / [] / [] |
| Blackberries | false / [] / [] | true / [] / [] |
| Braeburn Apples | false / [] / [] | true / [] / [] |
| Broccoli | false / [] / [] | true / [] / [] |
| Brussels Sprouts | false / [] / [] | true / [] / [] |
| Celery | false / [] / [] | true / [] / [] |
| Challots | false / [] / [] | true / [ROOT_VEGETABLE] / [] |
| Cherry Tomatoes | false / [] / [] | true / [] / [] |
| Chestnuts | false / [] / [] | true / [] / [] |
| Chopped Tomatoes | false / [] / [] | true / [] / [] |
| Cinnamon | false / [] / [] | true / [] / [] |
| Coriander | false / [] / [] | true / [] / [] |
| Corn Flour | false / [] / [] | true / [] / [] |
| Cornstarch | false / [] / [] | true / [] / [] |
| Creme Fraiche | false / [] / [] | true / [DAIRY, PROTEIN_SOURCE] / [] |
| Cucumber | false / [] / [] | true / [] / [] |
| Fennel | false / [] / [] | true / [] / [ROOT_VEGETABLE] |
| Fettuccine | false / [] / [] | true / [] / [EGG] |
| Fromage Frais | false / [] / [] | true / [DAIRY, PROTEIN_SOURCE] / [] |
| Hotsauce | false / [] / [] | true / [] / [LAND_MEAT, PORK, FISH, DAIRY, ADDED_SUGAR, ALCOHOL] |
| Lasagne Sheets | false / [] / [] | true / [] / [EGG] |
| Lettuce | false / [] / [] | true / [] / [] |
| Lime | false / [] / [] | true / [] / [] |
| Linguine Pasta | false / [] / [] | true / [] / [EGG] |
| Mint | false / [] / [] | true / [] / [] |
| Mustard Powder | false / [] / [] | true / [] / [] |
| Nutmeg | false / [] / [] | true / [] / [] |
| Paccheri Pasta | false / [] / [] | true / [] / [EGG] |
| Parmigiano-Reggiano | false / [] / [] | true / [DAIRY, PROTEIN_SOURCE] / [] |
| Parsley | false / [] / [] | true / [] / [] |
| Pecan Nuts | false / [] / [] | true / [PROTEIN_SOURCE] / [] |
| Pilchards | false / [] / [] | true / [FISH, PROTEIN_SOURCE] / [KOSHER_FISH] |
| Plain Flour | false / [] / [] | true / [] / [] |
| Rapeseed Oil | false / [] / [] | true / [] / [] |
| Raspberries | false / [] / [] | true / [] / [] |
| Red Chilli | false / [] / [] | true / [] / [] |
| Rosemary | false / [] / [] | true / [] / [] |
| Sage | false / [] / [] | true / [] / [] |
| Spaghetti | false / [] / [] | true / [] / [EGG] |
| Starch | false / [] / [] | true / [] / [ROOT_VEGETABLE] |
| Sweetcorn | false / [] / [] | true / [] / [] |
| Tomato Puree | false / [] / [] | true / [] / [] |
| Truffle Oil | false / [] / [] | true / [] / [] |
| Wild Mushrooms | false / [] / [] | true / [] / [] |
| Wood Ear Mushrooms | false / [] / [] | true / [] / [] |
| basil | false / [] / [] | true / [] / [] |
| chopped tomatoes | false / [] / [] | true / [] / [] |
| penne rigate | false / [] / [] | true / [] / [EGG] |
| red chilli flakes | false / [] / [] | true / [] / [] |

仍未识别的名称为 Baking Powder、Breadcrumbs、English Mustard、Mixed Grain、Oil、Roasted Vegetables；它们缺少足够的载体、配方或原料类型信息。本轮不将其加入无风险名单。通用 sauce、stock、seasoning 及明确猪肉、鱼肉、酒精冲突保留原处理。

## 接线、兼容及真实服务边界

正式数据仍只通过 TheMealDB 适配器的真实详情路径绑定。候选预览不根据 ID 提前附加事实；指纹或补充版本过期时按既有规则失效；无网络不返回固定快照。没有修改筛选阈值、排序、20/60 批量界限、4 个详情并发或偏好保存／恢复时机。

未新增依赖或 Room 迁移，没有重写收藏及偏好数据。旧快照仍可解码，但旧补充版本不再用于判断。Android 设备测试通过测试资产配置共享同一份 JVM 快照；正式应用不包含这份测试资产。

资料核验发现：TheMealDB 的菜系列表包含 Indian，但 filter.php?a=Indian 当前返回空结果。此差异按实际结果保留；没有映射为其他菜系，也没有把空结果替换成样例。Mediterranean 的处理未改。新增 15 道主要覆盖实际有数据的 Italian 和 British；原有 Chinese 及其他地区记录保留。

## 验收结果

- 最终离线构建：testDebugUnitTest、assembleDebug、assembleDebugAndroidTest、lintDebug 均通过；283 项中 268 项通过、15 项在线用例默认跳过、0 失败及错误。
- Lint：0 错误、10 条既有依赖更新警告；未增加依赖。
- 相关设备回归：57 项中 **56 项通过、1 项在线用例跳过、0 失败**，覆盖新增数据页面、偏好筛选、食材推荐、偏好恢复、Room 和原型。
- 最终名称歧义判断收窄为完整名称后：全部单元测试再次通过；最终 APK 的新增核心页面 **3/3 复核通过**。目标菜谱 119 个名称的分类结果保持一致，显式 vegan 限定词另有回归断言。57 项运行与最终 3 项复核分别保留构建及运行身份，不混称为同一 APK 的一次运行。
- 首轮设备检查的 57 项中有 2 项新增测试定位失败（54 通过、1 跳过）；原因是对合并语义的卡片直接查找子标签。改为先定位卡片、再在未合并语义树执行原营养及口味断言；没有修改业务 UI 或删除断言。首轮日志保留。
- 真实 TheMealDB 验收：独立用例 1/1 通过，实际 **28 次 JSON GET**，硬上限 32 次；20 道指纹均匹配，新增记录均可从现有菜系列表定位，详情缓存复查无额外请求。菜系返回 Italian 21、Indian 0、Chinese 27、British 60。没有请求图片或模型；所有在线开关在离线回归中关闭。
- 设备：专用 Group26PreferencesStage1，emulator-5580，Android API 36，x86_64，1080×2400、420dpi，SwiftShader；飞行模式且 Wi-Fi 关闭。原有日常模拟器及其数据库未启动或清理。
- 三种新增页面截图已经目视检查：真实字段覆盖统计、新营养与口味、失效事实不再显示营养；测试快照只存在于设备测试 APK，不在正式 APK 中。
- Room schema、数据库版本和依赖未改变；指纹算法及 enrich 行为与基线保持一致，原有 102 个工作区文件内容予以保留，技术决策仅追加本阶段内容。
- 本轮未提交、推送或发布；未做真实模型、麦克风或语音效果验收。

原始日志和截图位于 app/app/build/reports/preference-coverage-stage2。主要记录为 offline-release-check.txt、device-tests-final.txt、device-release-check.txt、coverage-stage2-live-20261030-01/result.json 及 verification.json。受测来源值、内容指纹及补充版本在真实验收后未变；最终收窄只涉及食材完整名称判断，并由离线测试和最终核心页面复核覆盖。

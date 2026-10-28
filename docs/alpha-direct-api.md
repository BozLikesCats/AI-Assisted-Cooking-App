# Alpha：App 直连模型 API

正式 AI 链路：Android App → 阿里云百炼 Chat Completions API → Android App。
无需启动项目的 Python 网关、隧道或自建服务器。旧 gateway 代码、客户端和验收资料保留用于追溯，不参与正式调用；旧生产网关设备验收已停用。

## 当前范围

- 已接入：当前步骤文字问答 askCooking，包含现有菜谱、步骤、计时快照和最近 6 条消息。
- 原有语音输入和手动朗读继续使用；本次没有新增自动语音提交或自动播报。
- 食材提取、AI 步骤整理在本次 Alpha 直连版本中明确返回“不支持此操作”，可继续手动录入食材并检查原始菜谱。不会回退服务器或假回答。
- 完整上下文／记忆模块留到 Beta；图片／视频分析留到后续。

## 手机配置

1. 在可信电脑上按官方文档签发北京地域的临时 Key。长期 Key 留在电脑上，不进入手机、APK、仓库或聊天。
2. 保留签发响应的 token 和 expires_at，不向日志、截图或评审材料粘贴真实凭据。
3. Settings 填写：
   - Beijing API Base URL：默认 https://dashscope.aliyuncs.com/compatible-mode/v1/，也支持北京业务空间官方专属域名。
   - Model：默认 qwen3.8-flash，需具备对应账户、地域的访问权限。
   - Temporary API key：st- 开头的临时 Key。
   - Key expiry：签发返回的 expires_at，单位为 Unix 秒。
4. 保存仅校验格式，Ready to try 不代表网络验证通过。配置只留在进程内存中，进程重启后需重新填写。
5. 临时 Key 最长有效 30 分钟。过期后在可信电脑重新签发；手机不会自动续期。

签发权限继承自长期 Key。有效期不是费用或调用次数上限。真实调用前仍须确认模型、次数、额度和停止条件；历史耗尽轮次不构成新的调用授权。

官方资料：[HTTP 接口](https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions)、[临时 Key](https://help.aliyun.com/zh/model-studio/generate-temporary-api-key)。

## 请求与保护

生产实现 DirectModelAiClient 使用 POST chat/completions。AiGatewayClient 接口名仅为兼容页面，不代表经由网关。

- stream=false，enable_thinking=false，preserve_thinking=false，max_tokens=1024，JSON Object 输出。
- 提示词版本 alpha-direct-ask-v1。模型仅返回 message 和 proposedAction:null；请求身份由 App 关联，实际模型与 Token 用量来自供应商响应。
- 总期限最多 30 秒；完整请求／响应各最多 256 KiB，超限拒绝，不静默截断。错误响应同样在 Retrofit 缓冲前限长。
- 禁止自动重试和跳转；请求体标记为 one-shot，阻止 OkHttp 对 `503 + Retry-After: 0` 的自动重放。复用 AiTask 的至多一次手动重试、取消和过期回答保护。
- 改配置清除等待与重试，旧配置响应不能被接受。
- AI 不启动计时或切换步骤；手动重试保留原请求的计时快照。
- 鉴权、限流、无效 JSON、未完整生成或携带动作的响应不会自动重发或执行动作。
- 发送后失败及等待中的主动取消／离页中断，提示请求可能已到达服务、可能产生用量；不把失败解释为零用量。配置或输入在本地被拒绝时不附加这项提示。错误码和人工重试资格保持不变。

## 验证边界

DirectModelAiClientTest 使用本地 OkHttp 拦截器验证请求与响应，不打开 socket，不读取或签发真实密钥，不调用模型。
已有状态／计时测试继续覆盖取消、重试与过期回答。固定依赖设备测试不证明真实 ASR／TTS 或真实模型效果。
构建与测试结果以本次交付说明为准；历史网关验收不是直连实测结果。

### 2026-10-28 本次离线检查

- JDK 17、Gradle 8.13，使用 --offline；THEMEALDB_LIVE_TESTS=false。
- testDebugUnitTest：191 项记录，179 通过、12 项在线测试跳过，0 失败／错误；新增直连测试 14/14 通过。
- lintDebug：0 错误、10 条警告；assembleDebug 和 assembleDebugAndroidTest 均成功。
- 正式 APK SHA-256：e7ba792ccfdd716fa1c83df9f3eb933f899d483d547717f9aefa86db77d6037a。
- 检查中将已有两处检索用例测试适配到生产 RecipeDataSource，修复原有的单测编译类型不匹配；未修改对应生产检索逻辑。
- 本轮真实模型调用 0 次，未生成临时 Key；未启动模拟器或运行实体设备语音验证。设备测试 APK 的构建成功不代表设备执行通过。
- 原有四份已修改文档逐一核对 SHA-256 未变；未提交或推送代码。

### 2026-10-28 后续获授权的单次真实验证

可信电脑临时 Key 签发成功；正式 App 使用北京业务空间专属域名直连 `qwen3.8-flash`，1 次当前步骤文字问答得到 `ACCEPTED`，耗时 3030 ms，Token 用量 1114 + 47。免费额度扣减 1161，与响应一致；“免费额度用完即停”已开启并复核。没有自动或手动重试，也未部署自建服务器。

正式 APK 未变，临时凭据已从 App 清理，普通隔离测试入口已恢复。截图中出现模拟器 System UI 无响应提示，因此 API 成功不代表界面稳定性已通过；真机语音、相机和记忆模块未在本轮验证。详细验收记录、原图及脱敏证据在本机单独保存，不随本次代码提交上传。

### 2026-10-28 第二阶段差额修复与离线复核

本轮基于 `main` / `94ce617fee6e5cd149d5ddd1a709fc4b47922782` 的未提交工作区。已完整阅读两份仓库外交接文件，并沿 MainActivity → 正式依赖 → Settings / CookingViewModel → AiTask → DirectModelAiClient → 解析 / 页面核对。正式链路仍为百炼直连；本地 `origin/main` 与 HEAD 一致，远端只读检查因网络错误未成功，不能据此确认远端没有更新。

已存在并复用的实现：内存配置的保存／清空、未配置和过期拦截、官方地址／模型／有效期校验、请求快照与短历史、响应限长与严格解析、配置 revision 与页面／会话／步骤失效保护、一次人工重试、手动操作回退。原生语音仍是转写到输入框后手动发送、手动朗读；未改变交互。

本轮只修复两处有复现证据的问题：

- `DirectModelAiClient.kt`：OkHttp 4.12 即使关闭连接失败重试，仍可能在 `503 + Retry-After: 0` 时重发 POST。请求体现标记为 `isOneShot=true`，每次人工提交独立创建请求，人工重试策略不变。回归直接执行该版本的重试拦截器，末端使用内存响应，修复前请求计数为 2，修复后为 1；没有 DNS、socket 或真实供应商调用。
- `ModelApiSettings.kt`：临时 Key 原校验接受非 ASCII 字符，保存后才在 HTTP 请求头构造时失败。现保存时要求 `st-` 前缀及非空、可打印 ASCII、无空白的 Key；错误输入保留旧配置，不回显凭据。

`DirectModelAiClientTest.kt` 新增 3 个用例，并扩充原有 Key 与配置变化用例，覆盖真实重试策略、超时／主动取消、无效模型、保存／清空 revision、换 Key 和清空后拒收旧回答。重试策略测试使用当前依赖的 OkHttp 内部测试入口；以后升级 OkHttp 时需复核该用例，不因此增加生产依赖。

本轮实际验证（JDK **17.0.12**、Gradle **8.13**、AGP **8.11.1**、Kotlin **2.1.20**）：

- 修复前：直连 17 项中 2 项按预期失败，分别复现无效 Key 被接受和自动重发两次。
- 修复后定向回归：DirectModelAiClientTest、AlphaCookingAiTest、AiW6Test、CookingTimerTest，共 **49/49** 通过，其中直连 **17/17**。
- 标准命令：`gradlew.bat --offline :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain`；仅在测试子进程设置 `JAVA_HOME`、`THEMEALDB_LIVE_TESTS=false`、空 `DASHSCOPE_API_KEY`，未修改用户持久环境。
- 标准检查成功：单测 **194 项记录，182 通过，12 项在线测试跳过，0 失败／错误**；Lint **0 错误、10 条依赖版本提示**；Debug APK 和默认隔离 AndroidTest APK 构建成功。Lint 分析已运行，报告任务复用内容未变的缓存报告；这不是历史隔离提交快照的 3 条警告记录。
- 原有 **102 个未提交文件 SHA-256 全部不变**；新生成的 Room schema 单独保存在本机 build 证据目录，未混入源码改动。未暂存、提交或推送。
- 本机日志、修复前失败报告及收据位于 `app/app/build/stage2-review-20261028/`，属于忽略的构建目录。未签发临时 Key，真实模型调用 **0 次**；未启动设备、执行设备 UI 测试或验证真实语音。

阶段判断：本轮第二阶段已发现的缺口已修复，必要第三阶段离线验证完成；未发现需要重写客户端或配置页面的依据。设备 UI、真实网络／模型错误及完整语音体验仍不在本轮证据内，不能宣称整个 Alpha 验收完成。第一阶段独立样例包／冻结清单仍属后续文档收尾，不阻塞本轮。

第五阶段建议的最小范围（尚未实现）：在烹饪页由用户触发一轮录音，最终文本按录音轮次只提交一次；只对同一会话／步骤下新接受的 requestId 播报一次。复用原生录音与 TTS 的互斥和停止能力，补齐取消、配置变化、换步骤、离页时对录音／请求／播报的统一失效；失败保留文字、按钮和人工重试，不自动重新监听。先用重复回调、迟到回答和 TTS 回调替身做离线验证，再安排用户参与的设备麦克风／朗读检查。改变自动提交／播报交互须在下一阶段明确；若测试需要新临时 Key 或真实模型请求，须另行明确模型、范围、签发数、调用数、预算和停止条件。

### 2026-10-29 第二阶段集成与离线页面验收

本轮落实已批准的第二阶段后续计划。开始时保留上轮 one-shot 请求体和 ASCII 临时 Key 校验修复，记录全部 106 个既有未提交文件的哈希及本机备份。远端只读 `ls-remote` 检查成功，远端 main、HEAD 均为 `94ce617fee6e5cd149d5ddd1a709fc4b47922782`；没有拉取或合并。

生产代码只增补发送后失败、等待中取消／离页的统一用量提示，位置为 `DirectModelAiClient` 和 `AiTask`。超时不重复附加提示，供应商原始错误与凭据不进入提示；本地未配置、过期、输入无效不被描述成已调用。保留所有现有错误码、一次人工重试、步骤确认、计时和语音语义。先用两个失败回归复现提示缺口，再修改实现。

覆盖矩阵（所有新增模型响应与 Key 均为合成材料）：

| 验证层 | 本轮范围 | 结果及边界 |
| --- | --- | --- |
| 源码核对 | MainActivity / production 依赖、共享 Settings、CookingApp revision 监听、ViewModel / AiTask / 直连解析 | 默认隔离入口、公开接口、提示词版本、工具链及依赖保持不变 |
| 直连单测 | `DirectModelAiClientTest`：原 17 项，加拒答／工具／函数／用量／答案长度边界和提示脱敏 | **19/19**；无用量保持未知，不补 0；继续覆盖真实 OkHttp 4.12 的 503 重放策略 |
| ViewModel 组合单测 | `DirectCookingIntegrationTest`：真实 ViewModel → AiTask → DirectModelAiClient → 内存 HTTP 响应 → 解析 | **6/6**；输入／短历史、计时、零次本地拦截、两次重试上限、新草稿、换配置、取消／离页／换步骤 |
| 离线正式页面 | `DirectModelUiTest`：真实 CookingApp、共享 Settings 和直连客户端；菜谱／语音／相机显式本地替身 | **8/8** 最终通过，详见下面执行记录；不是另一个业务 AI 客户端替身 |
| 已有 Settings 页面 | `PrototypeUiTest#settingsSaveValidateAndClearWithoutShowingDeveloperForms` | **1/1**；保存、校验、清空与 Key 遮挡；保存不发送请求 |
| 真实供应商 | 本轮未验证 | **0 次调用、0 次签发**；上方 10 月 28 日历史单次验证不充当本轮证据 |
| 真实音频／相机 | 本轮未验证 | 设备测试使用固定替身，不代表真实 ASR、TTS、麦克风或相机通过 |

页面用例覆盖：Settings 保存到菜谱确认及回答；未配置／过期时保留手动操作；401、429、503、畸形 JSON 提示及重试资格；503 后一次人工重试（总传输 2 次、快照不变、身份更新）；等待时禁止重复发送、取消保留新草稿和运行计时；共享配置 revision 使等待失效、Settings 清空后本地拒绝；离页／换步骤拒收迟到结果；失败不覆盖新问题、不保留旧重试。传输拦截器从不调用下游网络链，未脚本化请求使测试失败，额外 DNS guard 禁止联网。

实际执行：

- JDK **17.0.12**、Gradle **8.13**、AGP **8.11.1**、Kotlin **2.1.20**；只在子进程设置 JDK、`THEMEALDB_LIVE_TESTS=false`、空 `DASHSCOPE_API_KEY`。
- 定向单测 **57/57**：原 49 项，加上述 2 项直连边界测试和 6 项组合测试。
- 标准命令同上：**202 项单测记录，190 通过、12 项在线测试跳过、0 失败／错误**；Lint **0 错误、10 条依赖版本提示**；两类 APK 构建成功。
- 设备：已有 **Medium_Phone / emulator-5554**，Android **16 / API 36**，Emulator **37.1.11.0**，默认 **1080 × 2400 / 420 dpi**。使用 SwiftShader 冷启动，确认 ADB `device`、`sys.boot_completed=1` 后执行；没有 Wipe Data 或删除快照。
- 使用默认 `IsolatedTestRunner`，仅筛选新直连页面组与上列 Settings 方法，共 9 项。首轮 6 项通过、3 项失败：新增测试错误地把计时对话框按钮定位为 `Confirm`；核对正式页面后改为实际的 `Start timer`，没有修改计时业务。重新构建 AndroidTest APK 并运行 Lint 后，仅补跑这 3 项，**3/3 通过**；因此 9 项均有最终通过记录，并非宣称首轮全部通过。
- 截图已导出并检查回答、错误和配置页：英文与暖白／绿色界面保留，Key 遮挡，错误没有原始响应体。截图及旁注均属于合成离线材料。
- 除本轮允许修改的 3 个既有未提交文件（直连客户端、其测试、本文）外，其余 **103 个既有未提交文件哈希未变**，包括上轮 `ModelApiSettings` 修复。新 Room schema 另存 build 证据目录，不纳入源码；暂存区为空，无提交或推送。

复现设备筛选（先完成标准构建并安装两个 APK；不会启用旧网关验收入口）：

```powershell
adb -s emulator-5554 shell am instrument -w -r -e class 'com.group26.aicooking.DirectModelUiTest,com.group26.aicooking.PrototypeUiTest#settingsSaveValidateAndClearWithoutShowingDeveloperForms' -e runId stage2-direct-offline-20261029 com.group26.aicooking.test/com.group26.aicooking.IsolatedTestRunner
```

本机证据位于 `app/app/build/stage2-integration-20261029/`：`verification-receipt.json` 汇总文件哈希、设备、用例和验证边界；`before-hints.*` 保留修改前失败；`standard.log` 和 `standard-results.json` 保留标准结果；`device-run1.log` / `device-run2.log` 保留首轮及修正后补跑；`screenshots/` 保留合成截图。该目录被 Git 忽略，不随源码提交。

阶段结论：本计划范围内第二阶段缺口已完成并通过离线集成与所选页面验收，可以交接第五阶段。下一阶段仍须明确一次录音只提交一次、同一会话／步骤的新回答只播报一次、停止与迟到回调处理，并保留失败后的文字和人工操作；本轮没有提前实施自动提交／播报。完整记忆仍留到 Beta，第一阶段独立 JSON 样例包仍为非阻塞文档收尾。真实供应商稳定性和真实音频体验不在本轮通过范围内。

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
- 禁止自动重试和跳转，复用 AiTask 的至多一次手动重试、取消和过期回答保护。
- 改配置清除等待与重试，旧配置响应不能被接受。
- AI 不启动计时或切换步骤；手动重试保留原请求的计时快照。
- 鉴权、限流、无效 JSON、未完整生成或携带动作的响应不会自动重发或执行动作。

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

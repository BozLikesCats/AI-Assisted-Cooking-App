# Group 26 网关在线部署记录

核对日期：2026-10-24，Asia/Shanghai。本次已完成常驻服务、HTTPS 路径接入、持久账本迁移和无模型公网检查。当前运行模式为 **`closed-no-model`**，真实模型尚未开放；没有把部署授权扩展成新的调用授权。

## 实际部署

| 项目 | 实际结果 |
| --- | --- |
| App 基础地址 | `https://bind.bestpresentapp.cn/group26-ai/` |
| 健康检查 | `https://bind.bestpresentapp.cn/group26-ai/health` |
| 问答路径 | `POST /group26-ai/v1/ai/askCooking`，由代理剥离前缀后交给既有接口 |
| 主机 | `49.233.83.5`，Ubuntu 26.04 LTS，x86_64 |
| 运行环境 | Python 3.14.4，Caddy 2.11.7；项目固定依赖安装成功，`pip check` 无冲突 |
| 独立服务 | `group26-gateway.service`，专用用户 `group26-gateway`，active / running / enabled |
| 监听 | 仅 `127.0.0.1:18026`；一个 Uvicorn worker，没有 reload、访问日志或代理重试 |
| 部署时源码基线 | `main@2f8cd74`，包含队友 UI 更新；另加部署当时未提交的关闭模式和部署配置。后续提交不改写本次部署包的历史校验值 |
| 源码包 SHA-256 | `635f7da2f510dae56bc1fe986306978857a5ac9330c940ce4064129f99c300b4` |
| 发布目录 | `/opt/group26-gateway/releases/20261024-635f7da2/` |
| 当前发布链接 | `/opt/group26-gateway/current` |
| 虚拟环境 | `/opt/group26-gateway/venv/`，未修改服务器全局 Python 依赖 |
| 调用账本 | `/var/lib/group26-gateway/calls.sqlite3`，服务用户所有，权限 0600 |
| 历史首轮标记 | `/var/lib/group26-gateway/first-live-attempt.json`，权限 0400；旧脚本的标记路径链接到此文件 |

服务器原有 `bestpresent-binding.service`、8080 后端和 Caddy 保持运行。原 `/health` 与首页的状态及响应正文哈希在上线前后完全一致。Caddy 仅新增 `/group26-ai/*` 处理块，保留原站点其余字节，并在该块关闭访问日志；原证书沿用且通过客户端验证。

原 Caddy 配置在 `/etc/caddy/Caddyfile.group26-backup-20261024`。候选配置校验成功后才平滑重载；部署操作包含健康检查失败时恢复配置的处理。未重启整台服务器，也未修改防火墙或购买资源。

## 实际验证与边界

| 检查 | 本次结果 |
| --- | --- |
| Ubuntu 上网关离线测试 | 26 项通过；假凭据、MockTransport，无模型调用 |
| 已安装源码与提示词 | 发布包中 17 个文件的 SHA-256 全部匹配 |
| 公网 HTTPS 健康 | 200，`status=ok`、`mode=closed-no-model`、`ledgerReady=false` |
| 未授权问答 | 401；没有上游发送 |
| `/docs`、`/openapi.json`、`/admin/stop` | 均为 404；未提供公网管理接口 |
| 未实现的 `prepareRecipe` | 404，未冒充可用能力 |
| 服务重启 | 重启后恢复公网健康；SQLite 文件哈希不变 |
| 账本迁移 | SQLite `quick_check=ok`；原真实轮次仍 COMPLETE，used=4 / max=4，没有未完成占用 |
| 历史单次脚本 | 在请求前拒绝重跑，已消耗标记不因迁移恢复 |
| 原 Windows 文件 | 调用账本和历史首轮标记保持不变 |
| 原 BestPresent | 健康和首页响应不变，服务仍 active |
| 新增真实模型调用 | **0 次**；没有上传供应商 Key |

`enabled` 表示已配置开机启动；本次验证了服务进程重启，没有重启整台主机。未把服务器连通性扩写为正式 App 新地址端到端通过，也未执行实体设备语音验收。10 月 23 日正式 App 四状态真实结果仍以当时版本的独立记录为准。

机器可读证据：[verification.json](../gateway/evidence/online-deployment-20261024/verification.json)；服务与重启输出在同目录。私有迁移备份、SSH 密钥及完整 Caddy 备份在本机 `gateway/.local/deployment-20261024/`，均被 Git 忽略。源码包在 `gateway/build/deployment-20261024/`；源代码包不包含账本或凭据，账本和历史标记另经 SSH 传输。

## 当前如何使用

App Settings 的 Server address 可填写上面的 **基础地址**，不要填写 `/health` 或完整问答路径。地址与访问码仍只保存在 App 进程内，`Configured` 不表示模型已经开放。当前关闭模式只用于部署验证，不会返回假模型回答；未授权发送会失败。

若要恢复真实问答，仍需明确新轮次的模型、地域、问题与菜谱范围、最大次数、有效免费额度及保护开关、额外预算和失败即停条件，并完成服务端密钥配置、独立访问码的私下交付及 App 联调。不得复用已耗尽的四次轮次。

现有账本继续限于四状态、固定英文问题、120 秒测试计时及同一接受快照/步骤。它还不是通用聊天额度策略；日常问答开放需要另行确定范围与限额。此次未更改公开问答协议、提示词、计时业务或客户端配置保存方式。

## 维护与回滚

在服务器管理员终端执行：

```bash
sudo systemctl status group26-gateway --no-pager
sudo systemctl restart group26-gateway
sudo systemctl stop group26-gateway
sudo systemctl start group26-gateway
```

以上重启不会重新授权真实调用。账本查询/停止继续使用服务器本机 `control.py`，指定 `/var/lib/group26-gateway/calls.sqlite3`，以服务用户或管理员权限执行。没有公网额度清零或管理入口。

后续发布和回滚不得覆盖、删除或重新初始化账本。新的发布目录也必须把旧单次脚本的首轮标记链接到持久标记。回滚代理前先检查 Caddy 是否有后续改动，只移除本次路由或在确认无后续改动时使用备份，避免覆盖其他服务的新配置。

官方配置依据：[Caddy 路径前缀处理](https://caddyserver.com/docs/caddyfile/directives/handle_path)、[关闭匹配路径访问日志](https://caddyserver.com/docs/caddyfile/directives/log_skip)。

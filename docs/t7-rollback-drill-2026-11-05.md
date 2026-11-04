# T7 回滚演练记录 · 2026-11-05（Z10 第一批 · monitoring）

> 演练人：zcode（夜班）。纪律：岸亭仓库本地 commit 不推；脚本 `docs/t7-rollback-drill.sh`。

## 前置事实
- 运行代码：~/dock main（retire 机制随 0d422c1 W8 摘入已在跑）——hub-slim 分支的平行线（04 个提交）不另部署。
- 三条路由仓库内零调用方（依赖矩阵 §：探针直发 mini :17891 不进 hub；/metrics 疑外部抓取——access 日志无抓取方记录）。

## 演练步骤与结果（真机 :17890）
| 步骤 | 动作 | 证据 |
|---|---|---|
| 0 | 翻 `retire.monitoring: true` + kickstart | /health 200；/metrics 404、/v1/telemetry 404、/v1/power 404；**/v1/snapshot 200（永不退役）、/v1/companion/memory 200（companion 面不受影响）** |
| 1 | 翻回 `false`（一键恢复 0.9.0） | /health 200；**/metrics 200** |
| 2 | 再翻 `true`（恢复退役态） | /health 200；**/metrics 404**；/v1/snapshot 200；companion 200 |

- 最终态：`retire.monitoring: true`（第一批退役生效）；k20 屏走 dsh :3090 直链，与 hub monitoring 面无关联（协议层面 snapshot/health 永不退役 + 真 HTTP 三测钉死）。
- 每次翻转 = hub.yaml 单键改动 + `launchctl kickstart -k` 重启，秒级窗口，companion 语音面重启后即恢复。

## 脚本
`docs/t7-rollback-drill.sh monitoring`（本次演练步骤 1/2 为手工执行同流程；脚本随后按实录修复 `local` 初始化与 token 预取，未再跑通验证——下次演练首跑即验）。

# 岸亭（K20 app）功能逻辑复核与目标规划

> 复核对象：Mac `/Users/weiekko/dock/android`，包名 `cn.weiekko.dock`，v0.9.0（versionCode 28），main 分支 `f3dea05`。
> 规模：Kotlin 主源 12,752 行 / 71 文件（另有 33 个单测文件）。Compose + OkHttp + sherpa-onnx + MLKit。
> 配套：Mac 侧驱动插件 `dsh-shorekeeper-k20`（4.3k 行 TS），协议 `docs/lan-protocol.md` + `plugins/dsh-shorekeeper-k20/docs/protocol-addendum.md`。
> **2026-11-28 变更**：相机在场（含在家/离家上报）、媒体磁贴（含通知监听与 F35 通知镜像）已整体移除。

---

## 一、现状：一条主链 + 两条旁路

**主链**：`Hub(:17890) ←长轮询 snapshot→ 手机` 是唯一数据面；手机不直连米家/Ollama/TTS。

**两条旁路**（各自独立，互不知情）：

| 旁路 | 端口/通道 | 认证 | 作用 |
|---|---|---|---|
| 背景服务 `BackgroundServer` | 手机 `:17920` | 独立 cookie（`/api/login`） | 壁纸/视频上传、`/api/layout` 只读 |
| 语音 `WakeWordService` | 本地麦克风 + Hub HTTP | Hub Bearer | 唤醒→ASR→`/v1/companion/chat`→字幕+本地播报 |

### 1.1 进程与生命周期

| 组件 | 类型 | 关键点 |
|---|---|---|
| `MainActivity` | Activity | `singleTop` + `showWhenLocked` + `turnScreenOn` + `sensorLandscape`，锁屏上直接可见 |
| `HubWatchService` | 前台服务 dataSync | Hub 不可达时每 5–120 s 探活，一旦通就 `wakeIntent` 拉起 Activity 后自杀 |
| `WakeWordService` | 前台服务 microphone | KWS 常驻，ASR 后台线程装载 |
| `DockDeviceAdmin` | DeviceAdminReceiver | 仅用于 `lockNow`，不改密码不擦数据 |

### 1.2 数据面：轮询参数（`DockViewModel` 常量）

| 场景 | 间隔 |
|---|---|
| 长轮询（Hub 有 `seq`） | `waitSec=25`，两次最小间隔 800 ms |
| 无 `seq` 的旧 Hub | 20 s 轮询 |
| PC 在线（有实时数据） | 3 s |
| 失败重试 | 2 s |
| 卡死看门狗 | 60 s 无成功快照即重建轮询 |
| 断开重连 | 5–120 s（用户可调），退避 |

消费的路由共 5 条：`/v1/snapshot`、`/v1/companion/{chat,stop,announce,memory}`（另有 `/health`、`:17891` Mini CPU 第二行）。

### 1.3 界面层

- **模块目录 9 槽位**（`data/Modules.kt`）：Clock、Pc、Win×3、Device×2、Weather、Indoor。加一类磁贴只改两处：目录登记 + `HomeScreen` 渲染分支。
- **布局模型**：0..1 归一化矩形，DataStore 持久化，`snapshot.phone.layout.rev` 只增才套用；支持拖拽/缩放/显隐/边框。
- **无网即预览**：未配 Hub 时用 `DemoSnapshot` 本地演示数据，功能可点。
- **防烧屏**（`ui/BurnGuard.kt`）：时钟每 5 min ±2 px；静止 30 min 整层挪 2–3 px 四角循环；23:00–07:00 压到 40% 亮度。编辑态全停。

### 1.4 语音链（最复杂的一段）

```
KWS「小岸」(sherpa zipformer)
  → MicGate 自适应门（说话=底噪×14 夹 0.020–0.060；插话=×30 夹 0.110–0.200）
  → 流式 ASR（zipformer transducer + 热词 modified_beam_search）
  → UtteranceGate（静音 1 s / 最短 1.5 s）
  → POST /v1/companion/chat（阻塞，等全文）
  → 字幕上屏 + CompanionVoice 本地播报 + 打开免唤醒窗
```

配套机制：`ConversationWindow`（问句 15 s / 陈述 8 s）、插话打断（800 ms 持续人声 + 先 `POST /v1/companion/stop`）、`EchoGuard`（她说话时不开窗）、问句末尾自动再听 2.4 s、声纹认人（CAM++ 28 MB）、`HelmLatency` 全链路打点。

### 1.5 电源

- **熄屏三条互不相干的路径**：① `DockPower.dimForHubSleep` 背光压 0（不锁屏，防 MIUI 杀进程）；② `ScreenCommand.LockNow` 消费 `snapshot.lock`，设备管理员真锁屏；③ 拔充电即锁屏（设备管理员）。
- **亮屏**：`HubWatchService` 拉起 → `DockPower.wake`（3 s wake lock + `setTurnScreenOn`）；起床闹钟 `rampForAlarm` 0.03→1 模拟日出。
- **在家/离家**：默认网络回调记 Wi-Fi 断点 + 轮询采样；`home` 边沿 + 15 min 心跳；`away` 需 Wi-Fi 断满 10 min；Hub 挂掉不算离家。

### 1.6 与 Mac 侧插件的契约现状

| 通道 | 状态 |
|---|---|
| `snapshot.phone`（外观/布局/天气下发） | ✅ 已消费，rev 闸门 |
| `snapshot.lock`（`/v1/lock`） | ✅ 已消费，`requested_at` 去重 |
| `snapshot.caption`（`/v1/caption`） | ❌ **未实现**：`HubModels.Snapshot` 里没有该字段，屏上只有 companion 流程的本地字幕 |
| 背景上传 | ⚠️ 两套认证（Hub Bearer / cookie），插件代持 cookie 转发 |

---

## 二、现状问题（按严重度）

| # | 问题 | 影响 |
|---|---|---|
| P0-1 | **没有任何 USB 侧判定**。全仓无 `usb/uac2/udc/gadget` 代码 | PC 关机不会熄屏、开机不会亮屏，只能靠 Hub 事件或人手动；「电脑开关机联动」无从落地 |
| P0-2 | **熄屏逻辑三套并存**（压黑 / lockNow / 拔电锁屏），无统一策略 | 行为不可预测：有时只是变暗，有时真锁，恢复路径各不相同 |
| P0-3 | **字幕无 Hub 入口** | 守岸人在 dsh 侧说话，屏上不出字，只能等手机自己那轮对话 |
| P1-1 | 认证双体系（Bearer / cookie） | 背景服务是第二套凭据面，插件必须代持 cookie |
| P1-2 | 单 Hub 单点，Hub 一挂只剩预览 | 本机已有能力（时钟/布局/防烧屏）但语音、设备、天气全停 |
| P1-3 | 无麦克风上行 | 手机麦克风只能服务本机 ASR，不能给 PC 用 |
| P2-1 | 长轮询 25 s 在 Doze 下会被掐 | 已由看门狗兜底，但唤醒延迟偶发 1–2 s |

---

## 三、目标逻辑：四层 + 一个状态机

**原则：本地能算的一律不问网络；USB 能给信号的不走 HTTP。**

```
L3  agent 面   dsh 工具 → /v1/caption /v1/lock /v1/phone/layout
L2  局域网面   Hub :17890 长轮询 snapshot（唯一主数据面，Bearer 单认证）
L1  USB 面     UDC 枚举状态 → PC 开关机；UAC2 → 麦克风上行（按需）
L0  本地面     时钟 / 布局 / 防烧屏 / 背光 / 锁屏（零网络依赖）
```

### 3.1 新增 L1：USB 是屏幕联动的判定源

判定不用 VBUS（主板 S5 常开 5 V，区分不了关机与开机），用 **UDC 枚举状态**：

| `/sys/class/udc/*/state` | 含义 | 动作 |
|---|---|---|
| `configured` | PC 已枚举（开机且驱动在） | 亮屏 + 恢复亮度（`BRIGHTNESS_OVERRIDE_NONE`）+ 轮询回正常频率 |
| `powered` / `not attached` | PC 关机或线拔了 | 熄屏（统一走 `ScreenPolicy`，默认 lockNow）+ 轮询降到 60 s |

收益：Windows 端零代码、不受关机竞态影响、比任何应用层协议都可靠。

### 3.2 统一 `ScreenPolicy`

把现有三条路径收敛为一个入口，输入是「原因」，输出是「亮度 + 是否锁屏」：

| 原因 | 亮度 | 锁屏 |
|---|---|---|
| PC 关机（USB 掉） | 0 | 是（设备管理员激活时） |
| Hub 休眠 | 0（仅压黑） | 否（保进程） |
| `snapshot.lock` 请求 | 0 | 是 |
| 拔充电 | 0 | 是 |
| 唤醒词 / 人回座 / PC 开机 | 恢复 | 否 |

优先级：`PC 关机` 与 `lock` > `hubSleep`；任何「亮」的输入都清掉最高优先级的暗条件。

### 3.3 补齐字幕：`snapshot.caption`

`HubModels.Snapshot` 加 `caption: Caption?`（`text` + `at`），`HomeOverlays` 复用现有 companion 字幕样式渲染；`at` 做去重，`{"clear":true}` 或超时清空。改动量小，是当前性价比最高的一块。

### 3.4 认证收敛

背景服务加一条：`Authorization: Bearer <hub token>` 与现有 cookie 二选一。插件不再需要代持 cookie，浏览器也能直接带 token 打开 `:17920`。

### 3.5 麦克风上行（L1 延伸，独立排期）

`uac2.0` gadget 已在内核里；采集 PCM 变 `RUNNING` 才启动 `tinycap`，空闲零采集（不打扰唤醒词）。本地 RMS 出电平条，满足「只在安卓端显示」。**前置条件：USB 供电必须先修好**（实测 4.55 V / 500 mA，净放电）。

---

## 四、改造清单

| 阶段 | 内容 | 验收 |
|---|---|---|
| **S1** | `power/UsbLink.kt` 读 UDC 状态（1 s 轮询或 `inotify` 等价物）+ `ScreenPolicy` 统一入口 | 关 PC → 手机 3 s 内熄屏；开 PC → 亮屏；拔线同样熄屏 |
| **S2** | `snapshot.caption` 消费 + 字幕覆盖层 | dsh `POST /v1/caption` 后 1 s 内屏上出字；`clear` 即消失 |
| **S3** | 背景服务接受 Bearer | curl 带 token 可 `GET /api/backgrounds`，插件去掉 cookie 代持 |
| **S4** | L0 自治兜底：Hub 不可达时时钟/布局/防烧屏照常，并在屏角标「离线」 | 拔 Hub 网线 10 min，主屏仍正常走时 |
| **S5** | UAC2 麦克风 + 本地电平条（依赖供电修复） | Windows 录音机出现该设备；说话有波形；空闲无占用 |

依赖关系：S1 独立可做；S2 需要 dsh 插件侧 `/v1/caption` 已落地（已实现）；S3 只需改 `BackgroundServer` 鉴权分支；S5 阻塞于供电。

---

## 五、风险与前提

1. **MIUI 覆盖 gadget 配置**：手动挂的 `uac2.0` 在重新插拔后会被 `UsbDeviceManager` 重置，需幂等重挂；切换瞬间 ADB 会断，需 WiFi adb 后路。
2. **USB 口供电不足**（P0 阻塞 S5）：换主板后置口或带源 hub，否则插着做音频等于加速掉电。
3. **S5 依赖 root**（Magisk 已在）：`/config/usb_gadget` 与 `tinymix` 都要 su。
4. **长轮询与 Doze**：S1 加入 USB 判定后，PC 关机期间可以把轮询降到 60 s，反而省电；不要为此引入 FCM 之类的外网依赖。
5. **字幕与本地字幕会打架**：`snapshot.caption` 与 companion 流程字幕需明确优先级（建议：Hub 字幕优先，本地对话期间让位）。

---

## 六、一句话总结

现状是「一块靠 Hub 长轮询驱动的 Compose 摆件 + 四条互不相通的旁路」；目标把它收敛成 **本地自治（L0）+ USB 判定（L1）+ 单一 Hub 数据面（L2）+ agent 工具面（L3）**。最高优先级是先补 USB 判定与统一 `ScreenPolicy`，其次是字幕入口——这两块拿掉，「电脑开机亮屏、关机熄屏」就成立了。

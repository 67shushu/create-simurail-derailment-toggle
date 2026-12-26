# Create Simurail: Derailment Toggle

[![GitHub Release](https://img.shields.io/badge/GitHub-Releases-blue?logo=github)](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
[![Public Beta](https://img.shields.io/badge/Beta-v2.0.0--beta--17-orange?logo=github)](https://github.com/67shushu/create-simurail-derailment-toggle/releases/tag/v2.0.0-beta-17)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-00AF5C?logo=modrinth)](https://modrinth.com/mod/90e00fDC)
[![CurseForge](https://img.shields.io/badge/CurseForge-Download-F16436?logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)

**A physics control, driving HUD & Schedule Autopilot companion addon for Create Simurail (Minecraft 1.21.1 / NeoForge).**  
Control curve/slope speed derailments per world, boost wheel-rail traction against slipping, view a real-time cab HUD with ahead hazard alerts, and run Create-style **Train Schedule Autopilot** with Blaze Burner drivers, A* switch navigation, signal compliance, and smooth braking curves.

## Download / 下载地址

- **GitHub Public Beta (`v2.0.0-beta-17`)**: [`simurail_derail_toggle-2.0.0-beta-17.jar`](https://github.com/67shushu/create-simurail-derailment-toggle/releases/download/v2.0.0-beta-17/simurail_derail_toggle-2.0.0-beta-17.jar)
- **GitHub Latest Stable (`v1.9.9`)**: [`simurail_derail_toggle-1.9.9.jar`](https://github.com/67shushu/create-simurail-derailment-toggle/releases/download/v1.9.9/simurail_derail_toggle-1.9.9.jar) · [All Releases](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
- **Modrinth**: https://modrinth.com/mod/90e00fDC
- **CurseForge**: https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle

> **Note (`v2.0.0-beta-17`)**: This is an open public beta build of the upcoming v2.0 Autopilot update. It may still contain edge-case pathfinding, physics braking, or HUD bugs—feedback and bug reports on GitHub Issues are always welcome!

---

## Why Use This Mod?

**Create Simurail** brings awesome real-time physics trains to Create, but high-speed testing, heavy freight, and automated layouts often run into friction: trains launch off tight curves, spin wheels on steep grades, lack a cab speedometer/hazard HUD, and cannot natively execute Create Train Schedules automatically.

This addon fixes those friction points cleanly while keeping physical derailments on broken or missing tracks intact.

---

## Key Features (`v2.0.0-beta-17`)

- **Schedule Autopilot Console & Blaze Burner Driver (`v2.0.0-beta-17`)**
  - Craft/place the **Autopilot Console** block on your Simurail physics train alongside a **Blaze Burner** driver (`BlazeBurnerBlock` / `LitBlazeBurnerBlock`), then right-click the console with a bound Create **Train Schedule** (right-click again to pause/resume manual driving).
  - **A* Switch & Dynamic Bypass Routing**: Automatically navigates switches to reach the scheduled station, respects one-way station arrows, and re-routes around blocked tracks or occupied/red signals when an alternate bypass siding exists.
  - **Physical Signal, Obstacle & Station Braking**: Automatically stops cleanly for red/occupied signals and track obstacles ahead, slows smoothly into stations (`60 / 90 / 120 / 200 / Full` cruise speed selector), and simulates emergency **brake overheat warnings & derailments** at excessive speeds.
  - **Automatic Force-Loading**: Optionally keeps Autopilot bogey chunks force-loaded so distant trains do not freeze mid-route (`simurailAutopilotForceLoad`).
- **Speed Derailment Toggle & Custom Tolerance (`∞ / 2x / 3x / 5x`)**
  - Disables curve & vertical-slope speed derailment by default (`simurailSpeedDerailment`), while keeping real physical derailments on broken or missing tracks.
  - Optionally switch tolerance to **`2x`**, **`3x`**, or **`5x`** vanilla speed limits (`simurailDerailTolerance`).
- **Rail Adhesion / Anti-Slip (`1x / 2x / 3x / 5x / ∞`)**
  - Scale wheel-rail traction (`simurailAdhesionPercent`) so heavy trains and steep grades accelerate and brake smoothly without spinning out—or disable wheel slip completely.
- **Own-Train Driving HUD + Speed-Tiered Ahead Alerts (`120m -> 900m`)**
  - Shows live speed (`km/h` or `m/s`), upcoming curve/slope safe speed limit, ahead broken track/buffer alerts, red/occupied signals, next station distance, plus an extra live **Autopilot status row** (`Cruising / Approaching / Red Signal / Docked / Obstacle / Brake Overheat`).
  - Dynamically scales lookahead distance from **`120m`** up to **`900m`**, stays locked onto the train you are riding/driving even near other trains, and fades smoothly when leaving the train (`default: 12 blocks`).
- **Create-Style Control Menu & Draggable HUD**
  - Adds a `20x20` powered-rail icon button next to **Options** on the `ESC` pause screen (automatically avoiding Create's goggles button) plus **Adjust Driving HUD Position** and optional toggle hotkey.
- **All 145 Languages Built In**
  - Ships in a single unified package covering all **145 built-in Minecraft 1.21.1 languages**.

---

## Gamerules Reference

| Gamerule | Default | Description |
| :--- | :---: | :--- |
| `simurailSpeedDerailment` | `false` | `false` = speed derailment protected; `true` = vanilla speed derailment |
| `simurailDerailTolerance` | `0` | `0` = `∞` immunity; positive `%` scales curve/slope speed limits (e.g. `200` = `2x`) |
| `simurailAdhesionPercent` | `100` | `100` = vanilla grip; `200/300/500` = boosted grip; `0` = no wheel slip |
| `simurailAutopilotEnabled` | `true` | Master toggle enabling or disabling Schedule Autopilot consoles |
| `simurailAutopilotCruiseKmh` | `120` | Default Autopilot cruise speed limit (`60 / 90 / 120 / 200`, `0` = Full Speed) |
| `simurailAutopilotForceLoad` | `true` | Allow Autopilot trains to automatically keep bogey chunks force-loaded |

---

## 中文介绍（Create Simurail：物理驾驶、防脱轨与时刻表自动驾驶）

**Create Simurail: Derailment Toggle** 是专为 **Create Simurail（Minecraft 1.21.1 / NeoForge）** 打造的**物理控制、驾驶 HUD 与时刻表自动驾驶辅助模组**。既解决高速弯道脱轨与重载空转痛点，也为物理列车带来机械动力原版风格的自动化运行体验。

> ⚠ **测试版提示（`v2.0.0-beta-17`）**：当前公开测试版仍在持续打磨中，自动驾驶寻路、物理刹车与极端路况下可能存在 Bug，欢迎通过 GitHub Issues 反馈；追求稳定运行手动驾驶请下载 **`v1.9.9`**。

### 核心功能一览（`v2.0.0-beta-17`）

- **时刻表自动驾驶控制台 + 烈焰人驾驶员（`v2.0.0-beta-17` 新增）**
  - 在列车车厢放置 **自动驾驶控制台（Autopilot Console）** 与机械动力原版 **烈焰人燃烧室** 驾驶员，手持写入站点的原版**列车时刻表**右键控制台即可自动发车（再次右键可暂停/恢复手动驾驶）。
  - **A* 寻路 + 道岔自动导航 + 绕行避障**：严格遵循车站单向箭头进入正确站台；遇到前方占用红灯或物理障碍且有旁路侧线时，支持自动重规划 A* 绕行路线。
  - **智能信号待避、障碍刹车与刹车过热机制**：提前识别红灯/占线信号机、前方阻挡与铁轨末端并平稳制动停靠；控制菜单可选 **`60 / 90 / 120 / 200 km/h / 全速`** 巡航档位，超高速紧急制动会触发**刹车过热警报与制动失效脱轨**提示。
  - **自动区块强加载**：自动驾驶启动后自动接管转向架区块强加载（可在控制菜单或游戏规则 `simurailAutopilotForceLoad` 开关），远距离运行不休眠卡住。
- **弯道 / 坡道超速防脱轨开关 + 容差倍率（`∞ / 2x / 3x / 5x`）**
  - 默认关闭弯道与坡道超速飞出（断轨、车挡或缺轨依然真实物理脱轨），也可切换为原版 **`2x / 3x / 5x`** 限速容差。
- **轮轨防打滑 / 抓地力增强（`1x / 2x / 3x / 5x / 无打滑`）**
  - 一键放大轮轨最大黏着抓地力或关闭空转打滑，专治超重编组与大坡道打滑刹不住。
- **本车专属驾驶 HUD + 速度阶梯前瞻预警（`120m ~ 900m`）**
  - 实时显示时速（`km/h` / `m/s`）、弯道限速与距离、前方断轨/车挡、红灯信号机、下一站名与距离，以及**自动驾驶实时状态行**（巡航中 / 弯道减速 / 正在进站 / 红灯待避 / 停靠倒计时 / 障碍停车 / 刹车过热）。
  - 锁定本车不串看旁车，随车速自动切换 **`120m ~ 900m`** 探测距离，下车离开后平滑淡出。
- **机械动力同款菜单 + 可拖拽 HUD 定位 + 145 种语言合一**
  - 按 `ESC` 在「选项」左侧内置 `20×20` 动力铁轨小按钮打开统一控制菜单；支持自由拖拽调整 HUD 位置，单一包直接内置 Minecraft 1.21.1 全量 **145 种语言**。

---

## Requirements / 前置要求

- Minecraft `1.21.1` + NeoForge (`21.1+`)
- [Create](https://modrinth.com/mod/create)
- [Create Simurail](https://modrinth.com/mod/create-simurail) (`0.1+`) & Sable

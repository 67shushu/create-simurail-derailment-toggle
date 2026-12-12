# Create Simurail: Derailment Toggle

[![GitHub Release](https://img.shields.io/badge/GitHub-Releases-blue?logo=github)](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-00AF5C?logo=modrinth)](https://modrinth.com/mod/90e00fDC)
[![CurseForge](https://img.shields.io/badge/CurseForge-Download-F16436?logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)

**A physics & driving companion addon for Create Simurail (Minecraft 1.21.1 / NeoForge).**  
Control curve/slope speed derailments per world, boost wheel-rail grip against slipping, and get a sleek real-time driving HUD with ahead curve, red signal, track-break, and station distance alerts—all without breaking track discontinuities or realistic crashes.

## Download / 下载地址

- **GitHub Releases (Latest v1.9.9)**: [`simurail_derail_toggle-1.9.9.jar`](https://github.com/67shushu/create-simurail-derailment-toggle/releases/download/v1.9.9/simurail_derail_toggle-1.9.9.jar) · [All Releases](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
- **Modrinth**: https://modrinth.com/mod/90e00fDC
- **CurseForge**: https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle

---

## Why Use This Mod?

**Create Simurail** brings awesome real-time physics trains to Create, but testing high-speed routes, heavy freight, or tight layouts often hits friction: trains fly off subtle curves, spin wheels on steep grades, or lack a live cab speedometer and upcoming hazard view.

This addon fixes those friction points cleanly while keeping real derailments on broken or missing tracks intact.

---

## Key Features (v1.9.9)

- **Speed Derailment Toggle & Custom Tolerance (`∞ / 2x / 3x / 5x`)**
  - Disables curve & vertical-slope speed derailment by default (per world via `/gamerule simurailSpeedDerailment`), while keeping real physical derailments on broken or missing tracks.
  - Prefer a middle ground? Switch tolerance to **`2x`**, **`3x`**, or **`5x`** vanilla speed limits (`simurailDerailTolerance`) instead of full immunity (`∞`).
- **Rail Adhesion / Anti-Slip (`1x / 2x / 3x / 5x / ∞`)**
  - Scale wheel-rail traction (`simurailAdhesionPercent`) so heavy trains and steep grades accelerate and brake smoothly without spinning out—or turn off wheel slip completely.
- **Minimal Driving HUD + Speed-Tiered Ahead Alerts (`120m -> 900m`)**
  - Live speed (`km/h` or `m/s`) and upcoming curve/slope safe speed limit with distance (`Ahead Curve 72 km/h (185m)`).
  - Real-time `TrackGraph` forward scanning (even when Simurail's default `probeDistance` is `0`) for:
    - **Broken tracks / rail ends / buffers**
    - **Red or occupied signals**
    - **Next station name & distance**
  - Dynamically scales lookahead distance from **`120m`** up to **`900m`** across speed tiers so high-speed runs keep 8–12+ seconds of clear warning, and fades out smoothly when you walk away from the train (`default: 12 blocks`).
- **Create-Style Control Menu & Draggable HUD**
  - Adds a clean `20x20` powered-rail icon button next to **Options** on the `ESC` pause screen (automatically avoiding Create's goggles button) to open the unified physics control screen, plus an optional in-game silent **Toggle Hotkey**.
  - Built-in **Adjust Driving HUD Position** screen lets you drag the HUD anywhere or snap to 6 screen anchors (`Top/Bottom` × `Left/Center/Right`).
  - NeoForge Mod Config lets you customize icon anchor, pixel offsets, proximity fade range, and overspeed warning thresholds.
- **All 145 Languages Built In**
  - Ships in a single unified package covering all **145 built-in Minecraft 1.21.1 languages**.

---

## Gamerules Reference

| Gamerule | Default | Description |
| :--- | :---: | :--- |
| `simurailSpeedDerailment` | `false` | `false` = speed derailment protected; `true` = vanilla speed derailment |
| `simurailDerailTolerance` | `0` | `0` = `∞` immunity; positive `%` scales curve/slope speed limits (e.g. `200` = `2x`) |
| `simurailAdhesionPercent` | `100` | `100` = vanilla grip; `200/300/500` = boosted grip; `0` = no wheel slip |

---

## Road to v2.0.0 (Coming Soon)

> **v2.0.0 Preview**: Native **Create-style Train Schedule Autopilot & Precision Station Docking** for Create Simurail physics trains—featuring automatic switch navigation, signal compliance, smooth physics braking curves, and upcoming bogey angular-limit expansion for extra-long single-car builds!

---

## 中文介绍（Create Simurail：物理驾驶与防脱轨辅助）

**Create Simurail: Derailment Toggle** 是专为 **Create Simurail（Minecraft 1.21.1 / NeoForge）** 打造的轻量级**物理控制与驾驶辅助附属模组**。既解决高速测试与重载爬坡的痛点，又保留断轨、无轨等真实物理掉落反馈。

### 核心功能一览（v1.9.9）

- **弯道 / 坡道超速防脱轨开关 + 容差倍率（`∞ / 2x / 3x / 5x`）**
  - 进入存档默认关闭弯道与坡道超速飞出（通过原版游戏规则按存档独立保存；真断轨或道岔尽头依然会物理脱轨）。
  - 想兼顾速度与刺激感？可随时切换为原版 **`2x / 3x / 5x` 弯道限速**，或完全免疫（`∞`）。
- **轮轨防打滑 / 抓地力增强（`1x / 2x / 3x / 5x / 无打滑`）**
  - 一键提高轮轨最大黏着抓地力或彻底禁用空转打滑，专治超重编组和大坡道起步空转、下坡刹不住。
- **极简驾驶 HUD 仪表 + 按速度阶梯前瞻预警（`120m ~ 900m`）**
  - 在画面轻量显示**实时时速**（`km/h` 或 `m/s` 随时切换）、**前方弯道安全限速与弯道距离**。
  - 顺着列车行驶方向自动扫描前方 `TrackGraph` 路网（转向架不用调参数即可生效），提前提示：
    - ⚠ **前方断轨 / 铁轨尽头 / 车挡距离**
    - 🔴 **前方红灯或占线信号机距离**
    - 🚉 **下一站站名与进站距离**
  - **速度阶梯动态前瞻**：车速越快探测越远（`120m / 240m / 420m / 640m / 900m` 五档自动切换），飙到三百码以上依然留足 8~12 秒看清前方车站与弯道；下车离开列车周围（默认 `12` 格）后 HUD 自动平滑淡出隐藏。
- **机械动力同款快捷入口 + 可拖拽 HUD 定位**
  - 按 `ESC` 在「选项」左侧内置 `20×20` 动力铁轨小按钮（自动避让机械动力护目镜按钮不重叠），点开即可打开集成控制菜单；同时支持绑定**车内快捷键**静默切换。
  - 控制菜单自带 **「调整驾驶 HUD 位置与停靠」** 界面：鼠标左键直接拖动仪表条到屏幕任意位置或一键停靠顶部/四角；模组配置页面还可自由改小按钮位置与预警阈值。
- **全语种合一（145 种语言）**
  - 单一正式包直接内置 Minecraft 1.21.1 原版全部 **145 种语言**，多人联机自动同步并校验管理员权限。

### v2.0.0 重磅预告

> 🚧 **敬请期待 `v2.0.0`**：正在筹备将机械动力原版风格的 **「时刻表自动驾驶 + 自动进站精确停靠」** 带给 Create Simurail 物理火车——支持原版时刻表绑定、沿途信号灯自动停靠待避、道岔自动导航与物理平稳刹车控制；同时将加入 **转向架转角与俯仰限制放宽**，让单节超长火车也能丝滑跑完急弯自动线！

---

## Requirements / 前置要求

- Minecraft `1.21.1` + NeoForge (`21.1+`)
- [Create](https://modrinth.com/mod/create)
- [Create Simurail](https://modrinth.com/mod/create-simurail) (`0.1+`) & Sable

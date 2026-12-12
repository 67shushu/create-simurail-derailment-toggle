# Create Simurail: Derailment Toggle

[![GitHub Release](https://img.shields.io/badge/GitHub-Releases-blue?logo=github)](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-00AF5C?logo=modrinth)](https://modrinth.com/mod/90e00fDC)
[![CurseForge](https://img.shields.io/badge/CurseForge-Download-F16436?logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)

A lightweight addon for **Create Simurail** (Minecraft 1.21.1 / NeoForge) that adds a quick toggle button and a per-world gamerule to enable or disable speed-based derailment.

## Features

- **Disable Speed Derailment by Default**: Prevents physics trains from flying off curves or slopes when exceeding track speed limits—great for creative testing and high-speed railway builds. (Trains still behave physically on broken/missing tracks.)
- **Create-Style Pause Icon & Dedicated Control Menu**: Press `ESC` to find the `20x20` powered-rail icon button next to **Options** (matching Create's button style, with automatic collision avoidance) to open a clean control screen. Also supports an in-game **Toggle Speed Derailment** hotkey with ActionBar feedback.
- **Custom Derailment Tolerance (`∞ / 2x / 3x / 5x`)**: Adjust via the control menu (or `/gamerule simurailDerailTolerance <percent>`) to scale track curve/slope speed limits by `200%`, `300%`, `500%`, or disable speed derailment completely (`∞`).
- **Rail Adhesion & Anti-Slip (`1x / 2x / 3x / 5x / ∞`)**: Boost wheel-rail traction for heavy trains & steep grades, or disable wheel slip entirely (`/gamerule simurailAdhesionPercent`).
- **Minimal Driving HUD & Tiered Ahead Alerts**: Displays live speed (`km/h` or `m/s`), upcoming curve/slope limit with distance (`Ahead Curve 72 km/h (185m)`), plus **track-end/break warnings**, **red signal alerts**, and **next station name & distance**—with speed-tiered lookahead (`120m` to `900m`) and smooth fade-out when walking away from the train.
- **Draggable HUD & Custom Icon Placement**: Drag and drop the driving HUD anywhere on screen (or snap to 6 screen anchors via the built-in position editor), and customize the `20x20` pause icon anchor (`OPTIONS_LEFT`, `OPTIONS_RIGHT`, corners, or `HIDDEN`) and overspeed HUD thresholds in Mod Menu -> Config.
- **Per-World Persistence & Multiplayer**: Stored via vanilla gamerules (`simurailSpeedDerailment`, `simurailDerailTolerance`, `simurailAdhesionPercent`) with server-side synchronization and operator permission checks.
- **Full Localization (All 145 Languages)**: Ships directly with native translations for all **145 built-in Minecraft 1.21.1 languages** (102 localization keys per language).

---

## 中文简介（可直接用于国内搬运/介绍）

**Create Simurail: 超速防脱轨开关** 是一款专为 **Create Simurail（1.21.1 NeoForge）** 打造的轻量级物理与防脱轨辅助模组：

- **下载地址**：[GitHub Releases](https://github.com/67shushu/create-simurail-derailment-toggle/releases) · [Modrinth](https://modrinth.com/mod/90e00fDC) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)
- **默认关闭超速脱轨**：在创造模式测电力、跑高速列车时再也不用担心弯道或坡道超速飞出轨道（遇到真断轨/无轨道时仍保持物理掉落）。
- **机械动力风格快捷入口 + 专属控制菜单**：按 `ESC` 在「选项」按钮旁自带 `20×20` 动力铁轨小按钮（自动避让机械动力护目镜按钮不重叠），点开即可进入独立控制面板；同时支持游戏内快捷键静默切换。
- **自定义容差倍率（`∞ / 2x / 3x / 5x`）**：可在控制菜单（或 `/gamerule simurailDerailTolerance`）设置「完全不脱轨 / 2 倍 / 3 倍 / 5 倍弯道与坡道限速」。
- **轮轨防打滑 / 抓地力增强（`1x / 2x / 3x / 5x / 无打滑`）**：可在菜单（或 `/gamerule simurailAdhesionPercent`）提升重载/爬坡抓地力，或彻底关闭打滑空转。
- **极简驾驶 HUD 仪表 & 按速度阶梯前瞻预警**：驾驶或靠近运行列车时显示实时时速（支持 `km/h` / `m/s`）与前方弯道限速及距离，并自动探测**断轨/尽头、红灯信号机、下一站名与距离**；探测距离随车速阶梯自动拓展（`120m ~ 900m`），离开列车周围后自动平滑淡出。
- **HUD 拖拽定位 & 按钮位置自定义**：支持在控制面板点击进入**可视化 HUD 位置调整界面**，鼠标按住直接拖到屏幕任意位置或一键停靠顶部/四角；也可在模组配置改暂停小按钮位置与超速阈值。
- **按存档独立保存 & 联机同步**：全部物理开关均保存在原版存档游戏规则中，支持多人服务端与管理员权限校验。
- **全语种本地化适配（145 种语言）**：正式版直接完整内置 MC 1.21.1 原版全部 **145 种游戏语言**（每语种 102 键本地化）。

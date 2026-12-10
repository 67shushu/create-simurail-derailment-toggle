# Create Simurail: Derailment Toggle

[![GitHub Release](https://img.shields.io/badge/GitHub-Releases-blue?logo=github)](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-00AF5C?logo=modrinth)](https://modrinth.com/mod/90e00fDC)
[![CurseForge](https://img.shields.io/badge/CurseForge-Download-F16436?logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)

A lightweight addon for **Create Simurail** (Minecraft 1.21.1 / NeoForge) that adds a quick toggle button and a per-world gamerule to enable or disable speed-based derailment.

## Features

- **Disable Speed Derailment by Default**: Prevents physics trains from flying off curves or slopes when exceeding track speed limits—great for creative testing and high-speed railway builds. (Trains still behave physically on broken/missing tracks.)
- **Hotkey & Pause Menu Button**: Press `ESC` and click the button (`Speed Derail: OFF / ON`) or bind an in-game **Toggle Speed Derailment** hotkey (via Controls) to switch silently with ActionBar feedback without opening the pause screen.
- **Custom Derailment Tolerance (`∞ / 2x / 3x / 5x`)**: **Shift+Click** the pause button (or `/gamerule simurailDerailTolerance <percent>`) to scale track curve/slope speed limits by `200%`, `300%`, `500%`, or disable speed derailment completely (`∞`).
- **Curve/Slope Overspeed HUD & Client Config**: Configure pause button placement (`Bottom Left`, `Bottom Right`, `Top Left`, `Top Right`, `Hidden`) and an optional **Overspeed Warning HUD** when riding near or over curve/slope speed limits in Mod Menu -> Config.
- **Per-World Persistence & Multiplayer**: Stored via vanilla gamerules (`simurailSpeedDerailment`, `simurailDerailTolerance`) with server-side synchronization and operator permission checks.
- **Localization**: Release builds (`v1.2.0+`) ship with **English & Simplified Chinese (`en_us` / `zh_cn`)**, while Beta builds (`v1.2.0-beta`) include native translations for all **145 Minecraft 1.21.1 languages** with dynamic button sizing.

---

## 中文简介（可直接用于国内搬运/介绍）

**Create Simurail: 超速防脱轨开关** 是一款专为 **Create Simurail（1.21.1 NeoForge）** 打造的轻量级辅助附属模组：

- **下载地址**：[GitHub Releases](https://github.com/67shushu/create-simurail-derailment-toggle/releases) · [Modrinth](https://modrinth.com/mod/90e00fDC) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)
- **默认关闭超速脱轨**：在创造模式测电力、跑高速列车时再也不用担心弯道或坡道超速飞出轨道（遇到真断轨/无轨道时仍保持物理掉落）。
- **快捷键 + 暂停菜单一键切换**：除了按 `ESC` 点击按钮外，还可在游戏「按键绑定」中绑定快捷键，开车时无需暂停直接静默切换（带快捷栏顶部提示）。
- **自定义容差倍率（`∞ / 2x / 3x / 5x`）**：**Shift+点击**暂停按钮（或使用 `/gamerule simurailDerailTolerance`），可在「完全不脱轨 / 2 倍 / 3 倍 / 5 倍弯道与坡道限速」间切换，想既跑得快又保留极限翻车挑战也能轻松实现。
- **弯道超速 HUD 预警 & 客户端配置**：支持在模组设置页面自定义暂停按钮位置（左下 / 右下 / 左上 / 右上 / 隐藏）与提示开关，并在乘车接近或超过弯道/坡道限速时在屏幕正下方显示超速预警 HUD（防脱轨关闭状态下显示青色安全标）。
- **按存档独立保存 & 联机同步**：状态保存在每个存档独立的原版游戏规则中，支持多人服务端与管理员权限校验。
- **多语言与版本分支**：正式版（`v1.2.0` 起）精简内置**简体中文与英文（2 种语言）**；测试版（`v1.2.0-beta`）额外包含 MC 1.21.1 原版全部 **145 种语言** 适配，且按钮宽度支持随语言自动调整。

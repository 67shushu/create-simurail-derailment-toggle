# Create Simurail: Derailment Toggle

[![GitHub Release](https://img.shields.io/badge/GitHub-Releases-blue?logo=github)](https://github.com/67shushu/create-simurail-derailment-toggle/releases)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-00AF5C?logo=modrinth)](https://modrinth.com/mod/90e00fDC)
[![CurseForge](https://img.shields.io/badge/CurseForge-Download-F16436?logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)

A lightweight addon for **Create Simurail** (Minecraft 1.21.1 / NeoForge) that adds a quick toggle button and a per-world gamerule to enable or disable speed-based derailment.

## Features

- **Disable Speed Derailment by Default**: Prevents physics trains from flying off curves or slopes when exceeding track speed limits—great for creative testing and high-speed railway builds. (Trains still behave physically on broken/missing tracks.)
- **One-Click Pause Menu Button**: Press `ESC` in-game and click the button at the bottom-left (`Speed Derail: OFF / ON`) to toggle derailment on the fly without restarting.
- **Per-World Persistence**: Stored via the vanilla gamerule `simurailSpeedDerailment` (default `false`), so your test worlds stay derail-free while your showcase/recording worlds keep realistic derailments enabled.
- **Multiplayer Ready**: Supports server-side synchronization with operator permission check (`/gamerule simurailSpeedDerailment true|false`).
- **Full Localization (145 Languages)**: Includes native translations and dynamic button sizing for all 145 Minecraft 1.21.1 languages (`v1.1.0-beta.1+`).

---

## 中文简介（可直接用于国内搬运/介绍）

**Create Simurail: 超速防脱轨开关** 是一款专为 **Create Simurail（1.21.1 NeoForge）** 打造的轻量级辅助附属模组：

- **下载地址**：[GitHub Releases](https://github.com/67shushu/create-simurail-derailment-toggle/releases) · [Modrinth](https://modrinth.com/mod/90e00fDC) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)
- **默认关闭超速脱轨**：在创造模式测电力、跑高速列车时再也不用担心弯道或坡道超速飞出轨道（遇到真断轨/无轨道时仍保持物理掉落）。
- **暂停菜单一键开关**：进入世界按 `ESC`，左下角自带 **`列车超速脱轨: 关 / 开`** 按钮，点一下实时切换，无需重启。
- **按存档独立保存**：状态保存在每个存档独立的原版游戏规则 `simurailSpeedDerailment` 中（默认 `false`），拍视频的存档可单独开启，测试存档保持关闭，互不干扰。
- **全语种本地化适配（145 种语言）**：`v1.1.0-beta.1` 起完整适配 MC 1.21.1 原版全部 145 种语言，暂停按钮宽度支持随语言自动调整。

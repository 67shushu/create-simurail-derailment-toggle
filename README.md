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
- **Bogey Turn & Pitch Angle Expansion (`1x / 1.5x / 2x / ±180°`)**: Widen or unlock bogey yaw/pitch joint limits (`/gamerule simurailBogeyAngleLimit`) so extra-long single-car trains navigate tight curves smoothly without binding.
- **Curve/Slope Overspeed HUD & Button Placement Config**: In NeoForge Mod Menu -> Config (or straight from the control screen), customize the `20x20` icon anchor (`OPTIONS_LEFT`, `OPTIONS_RIGHT`, corners, or `HIDDEN`), X/Y pixel offsets, tooltip visibility, and the optional **Overspeed Warning HUD**.
- **Per-World Persistence & Multiplayer**: Stored via vanilla gamerules (`simurailSpeedDerailment`, `simurailDerailTolerance`, `simurailAdhesionPercent`, `simurailBogeyAngleLimit`) with server-side synchronization and operator permission checks.
- **Localization**: Release builds (`v1.3.0+`) ship with **English & Simplified Chinese (`en_us` / `zh_cn`)**, while Beta builds (`v1.3.0-beta`) include translations for all **145 Minecraft 1.21.1 languages**.

---

## 中文简介（可直接用于国内搬运/介绍）

**Create Simurail: 超速防脱轨开关** 是一款专为 **Create Simurail（1.21.1 NeoForge）** 打造的轻量级物理与防脱轨辅助模组：

- **下载地址**：[GitHub Releases](https://github.com/67shushu/create-simurail-derailment-toggle/releases) · [Modrinth](https://modrinth.com/mod/90e00fDC) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/create-simurail-derailment-toggle)
- **默认关闭超速脱轨**：在创造模式测电力、跑高速列车时再也不用担心弯道或坡道超速飞出轨道（遇到真断轨/无轨道时仍保持物理掉落）。
- **机械动力风格快捷入口 + 专属控制菜单**：按 `ESC` 在「选项」按钮旁自带 `20×20` 动力铁轨小按钮（自动避让机械动力护目镜按钮不重叠），点开即可进入独立控制面板；同时支持游戏内快捷键静默切换。
- **自定义容差倍率（`∞ / 2x / 3x / 5x`）**：可在控制菜单（或 `/gamerule simurailDerailTolerance`）设置「完全不脱轨 / 2 倍 / 3 倍 / 5 倍弯道与坡道限速」。
- **轮轨防打滑 / 抓地力增强（`1x / 2x / 3x / 5x / 无打滑`）**：可在菜单（或 `/gamerule simurailAdhesionPercent`）提升重载/爬坡抓地力，或彻底关闭打滑空转。
- **转向架转角与俯仰限制放宽（`默认 / 1.5x / 2x / 无限制 ±180°`）**：可在菜单（或 `/gamerule simurailBogeyAngleLimit`）放宽或解锁转向架偏转上限，超长单节大车厢过急弯不卡死顶翻。
- **按钮位置自定义 & 弯道超速 HUD 预警**：可在模组自带配置页面（或控制菜单直接跳转）自由更改小按钮挂载锚点、像素偏移或隐藏，并可开启接近弯道坡道限速时的 HUD 预警。
- **按存档独立保存 & 联机同步**：全部 4 项物理开关均保存在原版存档游戏规则中，支持多人服务端与管理员权限校验。
- **多语言与版本分支**：正式版（`v1.3.0`）内置**简体中文与英文（2 种语言）**；测试版（`v1.3.0-beta`）额外包含 MC 1.21.1 原版全部 **145 种语言** 适配。

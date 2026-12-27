<p align="center"><img src="docs/images/logo.png" alt="Polypet" width="420"></p>

# Polypet Preview（百态 · 预览版）

一切皆插件的 Windows 桌宠。它跟着你的键盘和鼠标拍击，也能帮你暂存文件、留便签、专注计时和盯任务进度。

> 这是 Polypet 的预览版，用来展示目前的想法和效果。

<p align="center"><img src="docs/images/characters.png" alt="士小信、士小信 Neon 和软小喵" width="620"></p>
<p align="center">士小信 · 士小信 Neon · 软小喵</p>

## 功能

- **桌宠**：透明置顶，随敲击做出动作，可以拖动，位置会记住。形象随时切换。
- **资料暂存区**：把文件拖给桌宠，之后一起取出或打包成 ZIP。
- **窗口便签**：给某个窗口留言，下次切回它时自动出现。
- **专注陪伴**：倒计时或正计时，每日目标和休息提醒。
- **活动日报**：按天查看键鼠活动和专注记录，只统计次数，不记录按了什么键。
- **帮我盯一下**：监看下载、在线评测、终端命令、进程和文件，有结果时由桌宠提醒。
- **控制中心**：上面的每项功能都是插件，可以在运行时单独开关。

| 控制中心 | 资料暂存区 |
|---|---|
| ![控制中心](docs/images/control-center.png) | ![资料暂存区](docs/images/file-staging.png) |
| **活动日报** | **Neon 动作** |
| ![活动日报](docs/images/activity-report.png) | ![Neon 动作](docs/images/neon-actions.png) |

## 运行

需要 Windows 10/11、JDK 25 或更高版本、Maven 3.9 或更高版本。在仓库根目录用 PowerShell 运行：

```powershell
mvn -Pdev package
.\start-dev.ps1
```

士小信会出现在屏幕右下角，托盘里有百态图标。各项功能的用法见[使用指南](docs/使用指南.md)。

运行测试：

```powershell
mvn test
```

## 仓库结构

```
polypet-api/      插件接口与类型，插件只依赖它
polypet-kernel/   内核：加载插件，管理生命周期、服务和事件
plugins/          各个插件，每个构建成一个 jar
tools/            测试用的工具
```

技术栈：Java、JavaFX、JNA、Jackson、Maven、JUnit。

## 作者

[ZeXuanGong](https://github.com/ZeXuanGong) · [kaxaw-ch](https://github.com/kaxaw-ch) · [asssaassssa](https://github.com/asssaassssa) · [future-finder](https://github.com/future-finder)

## 致谢

- 插件框架的设计借鉴了 [Cordis](https://github.com/cordiverse/cordis) 和 [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness)（MIT）。

本仓库没有复制上述项目的代码。

## 许可

代码采用 [Apache License 2.0](LICENSE)。角色形象、Logo 和图标不在此许可范围内，见[素材说明](ASSETS-LICENSE.md)。

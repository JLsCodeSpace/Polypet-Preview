# 演示输入

测试工具，不随软件提供。它代替 `input-windows`，每 0.8 秒自动敲一次键，每次按住 0.1 秒，没有人操作键盘时也能检查桌宠的敲击动作和活动日报。

## 使用

在仓库根目录操作，先退出桌宠。

1. 打包，再把工具复制进插件目录。

   ```powershell
   mvn -Pdev package
   Copy-Item tools\input-demo\target\polypet-plugin-input-demo-0.1.0-SNAPSHOT.jar .polypet-dev\plugins\
   ```

2. 在 `.polypet-dev/polypet.json` 的 `entries` 里停用 `input`，加上 `input-demo`。两者提供同一个服务，不能同时启用。

   ```json
   { "id": "input", "plugin": "input-windows", "disabled": true },
   { "id": "input-demo", "plugin": "input-demo" }
   ```

3. 运行 `.\start-dev.ps1`。

用完后删掉复制的 JAR 和 `input-demo` 条目，把 `input` 改回启用。

自动敲击会计入活动日报。在平时使用的目录里测试时，先在日报窗口点「暂停采集」。

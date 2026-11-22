# SFish 1.2.0 自检记录

时间：2026-11-21（Asia/Shanghai）
环境：Windows 11 22631 / JDK 21.0.12 (Temurin) / JavaFX 21.0.6 / RTX 3050 Laptop

## 1. 版本清单

- 925 个版本，最新正式版 26.3。

## 2. 原版 1.20.1

- 614.2 MB、3347 个文件，约 158 秒；进入主菜单。

## 3. 模组加载器

### 版本继承

- `VersionJson.merge(parent, child)` 合并 mainClass、JVM/游戏参数、库、资源索引。
- 库按 `group:artifact:classifier` 去重，避免把 base jar 与 natives 合并掉；Forge 的 asm 版本覆盖父版本。
- `Installer.readInstalled(id)` 递归解析 `inheritsFrom`。

### Forge

- 版本：1.20.1-forge-47.4.0（官方 installer）。
- `launcher_profiles.json` 缺失时自动创建。
- 官方 installer 安装后读取生成的 JSON，再补全客户端 jar/依赖。
- 启动命令包含 `-p` 模块路径、`--launchTarget forgeclient`、FML 参数。
- 结果：进入 Forge 主菜单（Forge 47.4.0 初始化完成）。

### Fabric

- 版本：fabric-loader-0.20.1-1.20.1。
- profile JSON 获取、合并、依赖下载、客户端 jar 复制。
- 启动日志：`Loading Minecraft 1.20.1 with Fabric Loader 0.20.1`，进入主菜单。

### UI

- 版本库详情显示「安装时加载器」下拉框。
- 未安装版本：一次安装原版 + 加载器。
- 已安装原版：额外按钮「安装所选加载器」。
- 加载器版本以「模组」类型加入版本列表并自动选中。

## 4. 实例库

- 首次启动自动创建「默认实例」，指向原有 `data/game`，不移动存档。
- `data/instances/<id>/instance.json` 保存名称、版本、加载器、游戏目录。
- 新建实例默认游戏目录 `data/instances/<id>/game`，也可指定任意目录。
- 实例切换后，版本库「安装到」标签、启动、资源下载目录随之切换。
- 版本隔离：新建实例默认开启，路径 `data/instances/<id>/versions/<版本>/game`；自定义目录优先；默认实例保持 `data/game`。
- 删除实例会删除实例目录；自定义在实例目录之外的游戏目录保留。
- 实测：默认实例 + Fabric 生存实例并行显示，启动路径分别正确。

## 5. 整合包导入

### Modrinth

- 合成 `TestPack.mrpack`：`modrinth.index.json` + `dependencies.fabric-loader=0.20.1` + `overrides/config/test.txt`。
- 流程：解析 → 创建实例 → 安装 Fabric 0.20.1 → 复制 overrides。
- 结果：实例 2 个，当前实例版本 `fabric-loader-0.20.1-1.20.1`，`config/test.txt` 存在。
- 拖入 `.mrpack` / `.zip` 到主窗口会直接调用导入流程。

### CurseForge

- 合成 `manifest.json` 空包：`minecraft.version=1.20.1`、`modLoaders[0].id=fabric-0.20.1`，`files=[]`。
- 无 API Key 也能导入空文件包；`overrides/config/cf.txt` 复制成功。
- 带 `files` 的包会通过 CurseForge API 按 projectID/fileID 解析下载地址；真实 Key 未测试。

### 加载器精确版本

- `LoaderInstaller.install(type, gameVersion, loaderVersion, ...)` 已支持指定版本。
- 普通 UI 安装仍使用最新稳定/推荐版；整合包使用包内版本。

## 6. 自定义安装路径

- `SFish-Setup.exe` 启动时通过 PowerShell FolderBrowserDialog 选择目录。
- 测试环境变量 `SFISH_INSTALL_DIR=C:\Claude\SFishCustom` 跳过对话框。
- 安装到自定义目录成功：`C:\Claude\SFishCustom\SFish.exe`、`data\`、`instances\` 均在自定义目录。
- 桌面快捷方式 TargetPath 指向自定义目录。
- 升级逻辑只替换 `app`、`runtime`、`SFish.exe`，data 先备份再恢复；不删除同目录其他文件。
- 便携版数据仍保存在 exe 同级 `data\`。

## 7. Java 自动检测与补全

- 扫描范围：设置路径、启动器内置 Java、`JAVA_HOME`、PATH、`Program Files` 下 Adoptium/Java/Microsoft/Zulu/Corretto/Liberica/Semeru/GraalVM、`%LOCALAPPDATA%\Programs`、`~/.jdks`、`data/java`。
- 每个候选执行 `java -version`，等待上限 5 秒，避免异常的 java.exe 卡死启动。
- 版本策略：按 `javaVersion.majorVersion` 精确选择；1.20.5+ 用 21，声明 25 的版本必须下载 25，不能用 21 顶替；1.12 及更早优先 8。
- 下载源固定为清华 TUNA Adoptium 镜像，不再请求 GitHub / 国外源。
- 实测 Java 25：从 `mirrors.tuna.tsinghua.edu.cn/Adoptium/25/jre/x64/windows/` 下载 JRE 25.0.5，解压后 `java -version` 为 25.0.5。
- 实测无 Java 8 环境：自动请求 Adoptium API，识别 GitHub 下载源证书不兼容后切换 BellSoft Liberica CDN，下载 JRE 8 到 `data/java/temurin-8`，校验 SHA-1、解压并成功执行 `java -version`。
- 二次启动直接扫描到本地 JRE 8，不再下载。
- 设置页「自动检测」按钮在后台线程扫描，避免阻塞界面。

## 8. 微软登录

- 设备码端点与轮询已验证（`authorization_pending`）。
- 无可用真实账号，Xbox/Minecraft 换令牌与进服未端到端验证。
- `msa` 启动参数自检通过。

## 9. 资源中心

- Modrinth 搜索、版本、Sodium 下载 971,552 字节，SHA-1 通过。
- CurseForge 官方 API 已实现，需要 API Key；未做真实 Key 测试。

## 10. 打包

- 便携版：`package.bat`，jlink 含 `jdk.crypto.ec`；`jpackage.app-path` 定位数据目录。
- 单文件安装器：IExpress + 内容型 `SFish.zip` + `install.cmd` + `choose-dest.ps1` + `launch.ps1`。
- 自定义安装目录、桌面快捷方式、WMI 启动避免安装器结束子进程。
- 安装路径选择脚本使用纯 ASCII，避免 Windows PowerShell 5.1 的编码解析问题。

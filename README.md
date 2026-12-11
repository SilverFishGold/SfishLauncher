# SFish

> 蓝白风格的 Minecraft 启动器 · Java 21 + JavaFX 21

[![Release](https://img.shields.io/badge/release-0.1.0-2F6BFF?style=flat-square)](https://github.com/SilverFishGold/SfishLauncher/releases)
[![Java](https://img.shields.io/badge/Java-21-2F6BFF?style=flat-square)](https://adoptium.net/)
[![JavaFX](https://img.shields.io/badge/JavaFX-21-2F6BFF?style=flat-square)](https://openjfx.io/)
[![Windows](https://img.shields.io/badge/Windows-10%2F11-2F6BFF?style=flat-square)](#系统要求)
[![License](https://img.shields.io/badge/license-see%20notice-6B7A90?style=flat-square)](THIRD-PARTY-NOTICES.md)

SFish 是一个把 **游戏下载、实例管理、模组、整合包、联机和主题自定义** 放在一起的 Minecraft 启动器。

界面使用 JavaFX 绘制，不依赖系统浏览器；启动器自身固定 Java 21 运行时，游戏 Java 独立选择。

![SFish 主页](shots/01-home.png)

## 目录

- [功能](#功能)
- [截图](#截图)
- [下载](#下载)
- [快速开始](#快速开始)
- [个性化](#个性化)
- [内置 NeoForge](#内置-neoforge)
- [构建](#构建)
- [项目结构](#项目结构)
- [数据目录](#数据目录)
- [常见问题](#常见问题)
- [作者](#作者)

## 功能

### 游戏与加载器

- 同步 Mojang 版本清单，支持正式版 / 全部版本筛选
- 下载原版，或直接附加 **Fabric / Quilt / Forge / NeoForge**
- 一次创建「版本号 + 加载器」实例，不需要先装原版再补加载器
- 实例默认版本隔离，模组、存档和配置互不影响

### 实例管理

每个实例卡片提供：

- 启动
- 打开目录
- 编辑
- 删除
- **内容管理**：模组 / 材质包 / 光影 / 存档

内容管理支持：

- 模组启用与禁用（`.jar` ↔ `.jar.disabled`）
- 材质包、光影查看与删除
- 存档备份为 ZIP
- 删除前确认

### 模组下载

- 支持 **Modrinth** 与 **CurseForge**
- 热度排序，每页 15 个，支持翻页
- 按当前实例的基础游戏版本与加载器筛选
- 每个模组右侧的 **+** 加入待下载区
- 待下载区显示封面、文件名，可单个移除或清空
- 点「全部下载」后统一下载
- 自动递归检测 `required` 前置
- NeoForge 1.20.1 前置自动回退 `forge` 标签
- 已安装在 `mods` 的前置自动跳过

> CurseForge 未配置 API Key 时自动回退到 Modrinth 搜索，不会直接报错。

### 整合包

支持：

- Modrinth `.mrpack`
- CurseForge `.zip`
- 直接拖入启动器窗口

导入流程：

1. 读取游戏版本与加载器版本
2. 创建独立实例
3. 安装原版与加载器
4. 下载整合包文件
5. 解压 `overrides/`

整合包下载支持**断点继续**：

- 关闭启动器后重新打开会复用原实例
- 已完成文件跳过
- 未完成文件通过 `.part` + HTTP Range 继续
- 记录位于 `data/downloads/resume-import.txt`

### 陶瓦联机

侧栏 **联机**：

- 首次使用自动下载 Terracotta 组件
- 国内源优先（CNB / Gitee）
- 自动解压并启动
- 启动后按 Terracotta 窗口提示创建或加入房间

### 登录

- **Microsoft 正版登录**：设备码流程，浏览器打开 `microsoft.com/link`
- **离线登录**：按 Mojang 算法生成离线 UUID
- 只保存刷新令牌，不保存 Microsoft 密码

### Java

设置 → Java 环境：

- 自动扫描 `JAVA_HOME`、PATH、常见 JDK 目录
- 支持手动指定 `java.exe`
- 缺少 Java 时从清华 TUNA Adoptium 镜像下载

| Minecraft | Java |
|---|---|
| 1.20.5+ | 21 |
| 1.17–1.20.4 | 17 / 21 |
| 1.12 及更老 | 优先 8 |
| 26.x | 25 |

### 下载管理

点击底部进度条打开下载面板：

- 游戏 / 加载器安装进度
- 整合包下载进度
- 当前速度与文件计数
- 整合包并发 5–16 连接，游戏安装 16 线程

## 截图

| 主页 | 实例库 |
|---|---|
| ![主页](shots/01-home.png) | ![实例库](shots/02-instances.png) |

| 下载游戏 | 模组下载 |
|---|---|
| ![下载游戏](shots/03-download.png) | ![模组下载](shots/04-mods.png) |

| 设置与外观 | 陶瓦联机 |
|---|---|
| ![设置](shots/05-settings.png) | ![陶瓦联机](shots/07-multiplayer.png) |

![Microsoft 登录](shots/06-login.png)

## 下载

从 GitHub Releases 获取：

| 文件 | 说明 |
|---|---|
| `SFish-Setup.exe` | Windows 安装版，支持选择目录和卸载 |
| `SFish-portable.zip` | 便携版，解压即用 |
| `SFish-source.zip` | 源码、资源、内置 NeoForge 和截图 |

打开：

```text
https://github.com/SilverFishGold/SfishLauncher/releases
```

> 安装版会保留已有 `data` 目录；卸载可通过 Windows 控制面板完成。

## 快速开始

### 安装版

运行 `SFish-Setup.exe`：

1. 选择安装目录，默认 `%LOCALAPPDATA%\SFish`
2. 选择是否创建桌面快捷方式
3. 点击「开始安装」
4. 安装完成后自动启动

安装器会写入控制面板卸载项：

```text
SFish Launcher 0.1.0
```

卸载入口：

```text
Windows 设置 → 应用 → 已安装的应用 → SFish Launcher
```

### 便携版

解压 `SFish-portable.zip`，运行：

```text
SFish\SFish.exe
```

数据保存在 exe 同级的 `data\`。

### 源码运行

需要完整 **JDK 21**：

```bat
build.bat
run.bat
```

## 个性化

设置 → 外观：

- **主题模式**：浅色 / 深色 / 跟随系统
- **主题预设**：蓝、青、绿、紫、橙、粉
- **主题色**：任意自定义颜色
- **背景颜色**
- **背景图片**：PNG / JPG / GIF / BMP
- **背景不透明度**：20%–100%

主题色会影响：

- 主页 Hero
- Logo
- 按钮
- 侧栏选中状态
- 卡片、输入框与边框
- 深色模式的文字与面板

背景图片铺满整个窗口，侧栏和卡片半透明，可以看到背景。

## 内置 NeoForge

发行版内置：

```text
bundled/neoforge/26.3.0.115/
bundled/neoforge/47.1.106/
```

包含安装器与 `version.json` / `install_profile.json` 中的完整依赖。

安装对应版本时直接复制到 `data/libraries`，不访问 `maven.neoforged.net`。

其他 NeoForge 版本按需从 BMCLAPI 下载。

## 构建

### 系统要求

- Windows 10 / 11
- 完整 JDK 21，包含 `jmods`
- JavaFX 21 模块位于 `lib\fx`
- 打包需要 `jpackage` 与 `jlink`

### 编译运行

```bat
build.bat
run.bat
```

### 打包便携版

```bat
package.bat
```

输出：

```text
dist\SFish\SFish.exe
```

### 发布文件

```text
SFish-Setup.exe        安装版
SFish-portable.zip     便携版
SFish-source.zip       源码
```

## 项目结构

```text
SFish/
  src/sfish/
    Launcher.java        入口与崩溃日志
    SfishApp.java        JavaFX Application
    SfCli.java           命令行自检
    auth/                账号、离线登录、Microsoft 登录
    content/             Modrinth / CurseForge、前置解析、下载队列
    core/                配置、路径、LauncherService
    instance/            实例、InstanceStore、整合包
    net/                 镜像、Downloader、HttpJson
    version/             清单、版本 JSON、依赖合并
    install/             原版与加载器安装
    launch/              JVM 参数、Java 检测
    ui/                  页面、下载管理、启动动画
  resources/
    sfish.css            蓝白主题
    sfish.png            图标
    bundled/             内置 NeoForge
  lib/fx/                JavaFX 21
  installer/             安装与卸载脚本
  shots/                 README 截图
```

## 数据目录

```text
data/
  instances/                  实例配置与隔离目录
  versions/                   游戏版本
  libraries/                  依赖库
  assets/                     游戏资源
  java/                       自动下载的 Java
  logs/latest.log             运行日志
  logs/crash.log              异常日志
  downloads/resume-import.txt 未完成整合包记录
  backups/                    存档备份
  cache/                      临时解压
  sfish.properties            设置与账号
```

## 常见问题

### 启动器闪退

查看：

```text
data/logs/crash.log
```

如果文件不存在，通常是 JVM 或显卡原生问题。

### 模组封面不显示

Modrinth 部分封面是 WebP，启动器会自动转换为 PNG 加载。网络不可用时显示首字母。

### CurseForge 没有 API Key

选择 CurseForge 时会自动使用 Modrinth 结果，不影响搜索和下载。

### 安装器卡住

安装逻辑在后台执行，界面保持响应。安装器不会移动 `data`，只会替换程序文件。

### 下载速度慢

整合包支持 5–16 线程，但总速度仍受运营商、代理和镜像限速影响。

## 作者

**SilverFish**

- Bilibili：https://space.bilibili.com/1261101062
- GitHub：https://github.com/SilverFishGold
- 项目：https://github.com/SilverFishGold/SfishLauncher

如果 SFish 对你有帮助，欢迎 Star 或反馈问题。

## 第三方

- JavaFX 21.0.6：GPL v2 + Classpath Exception
- Minecraft 文件在运行时下载，不随启动器分发
- 交互参考 HMCL（GPL-3.0）

详见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

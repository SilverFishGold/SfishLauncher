# SFish

一个蓝白风格的 Minecraft 启动器，使用 Java 21 与 JavaFX 21 编写。

SFish 把「选版本、装加载器、建实例、下模组、导整合包」放在同一个界面里，并尽量把国内网络下容易卡住的下载步骤做成可恢复、可并发的过程。

![主页](shots/01-home.png)

## 截图

| 实例库 | 下载游戏 |
|---|---|
| ![实例库](shots/02-instances.png) | ![下载游戏](shots/03-download.png) |

| 模组下载 | 设置 |
|---|---|
| ![模组下载](shots/04-mods.png) | ![设置](shots/05-settings.png) |

![Microsoft 登录](shots/06-login.png)

## 能做什么

### 游戏与加载器

- 同步 Mojang 版本清单，按正式版 / 全部版本筛选
- 下载原版，或直接附加 Fabric、Quilt、Forge、NeoForge
- 一次创建「版本号 + 加载器」实例，不再先装原版再补加载器
- 实例默认版本隔离，模组、存档、配置互不污染

### 实例内容

实例卡片的「管理」按钮提供四个页面：

- **模组**：启用、禁用、打开、删除
- **材质包**：查看、打开、删除
- **光影**：查看、打开、删除
- **存档**：备份为 ZIP、打开、删除

存档备份写入 `data/backups/<实例id>/`。

### 模组

- 支持 Modrinth 与 CurseForge
- 按下载热度排序，每页 15 个，可翻页
- 按当前实例的基础游戏版本与加载器筛选
- 下载前自动解析 `required` 前置，递归补齐
- NeoForge 1.20.1 会自动回退到 `forge` 标签查找前置
- 已存在于 `mods` 的前置不会重复下载

CurseForge 需要在设置中填写 API Key。

### 整合包

支持 Modrinth `.mrpack` 和 CurseForge `.zip`，也可以把文件拖进窗口。

导入时会自动：

1. 读取游戏版本与加载器版本
2. 创建独立实例
3. 安装原版与加载器
4. 下载整合包文件
5. 解压 `overrides/`

### 断点继续

整合包下载过程中关闭启动器，下一次打开会自动继续：

- 记录写入 `data/downloads/resume-import.txt`
- 复用原实例，不重复创建
- 已完成文件按大小跳过
- 未完成文件通过 `.part` + HTTP Range 继续
- 全部完成后删除记录

### 下载管理

底部进度条可点击，打开下载面板，查看：

- 游戏 / 加载器安装进度
- 整合包下载进度
- 当前速度和文件计数

整合包下载按 5–16 个连接自适应并发；游戏安装固定 16 线程。

### Java

设置 → Java 环境：

- 自动扫描 `JAVA_HOME`、PATH、常见 JDK 目录
- 手动选择 `java.exe` 或 Java 目录
- 缺少时从清华 TUNA Adoptium 镜像下载

版本对应：

| Minecraft | Java |
|---|---|
| 1.20.5+ | 21 |
| 1.17–1.20.4 | 17 / 21 |
| 1.12 及更老 | 优先 8 |
| 26.x | 25 |

### 登录

- **Microsoft 正版登录**：设备码流程，打开 `microsoft.com/link` 输入代码
- **离线登录**：按 Mojang 算法生成离线 UUID

不保存 Microsoft 密码，只保存刷新令牌。

## 快速开始

### 安装版

运行 `SFish-Setup.exe`，选择安装目录，默认：

```text
%LOCALAPPDATA%\SFish
```

安装后桌面会生成 `SFish` 快捷方式。升级保留 `data`。

### 便携版

解压 `SFish-portable.zip`，运行：

```text
SFish\SFish.exe
```

数据在 exe 同级的 `data\`。

### 源码

需要完整 JDK 21：

```bat
build.bat
run.bat
```

## 数据目录

```text
data/
  instances/                  实例配置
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

## 打包

### 便携版

```bat
package.bat
```

输出：

```text
dist\SFish\SFish.exe
```

打包会把 `resources\bundled` 带入程序。

### 安装版

安装版由 IExpress 封装 `dist\SFish` 与安装脚本生成：

```text
SFish-Setup.exe
```

安装脚本会结束旧进程、替换 `app` / `runtime` / `SFish.exe`，保留 `data`。

### 发布文件

```text
SFish-Setup.exe        安装版
SFish-portable.zip     便携版
SFish-source.zip       源码
```

## 目录

```text
SFish/
  src/sfish/
    Launcher.java        入口
    SfishApp.java        JavaFX 应用
    SfCli.java           命令行自检
    auth/                账号与登录
    content/             资源 API、下载与前置解析
    core/                配置、路径、LauncherService
    instance/            实例与整合包
    net/                 镜像、下载器、HTTP
    version/             版本清单与 JSON
    install/             原版与加载器安装
    launch/              JVM 与 Java 管理
    ui/                  页面、下载面板、启动动画
  resources/
    sfish.css            主题
    sfish.png            图标
    bundled/             内置 NeoForge
  lib/fx/                JavaFX 21
  shots/                 截图
```

## 内置 NeoForge

发行版内置：

```text
bundled/neoforge/26.3.0.115/
bundled/neoforge/47.1.106/
```

安装对应版本时直接把安装器和依赖复制到 `data/libraries`，不访问 `maven.neoforged.net`。

其他 NeoForge 版本仍按需从 BMCLAPI 下载。

## 限制

- 仅支持 Windows。
- CurseForge 需要 API Key。
- 多线程只能提高并发，不能突破网络或镜像总带宽。
- 启动器自身固定 Java 21；游戏 Java 可独立选择。
- 删除实例不会删除自定义游戏目录中的文件。

## 第三方

- JavaFX 21.0.6：GPL v2 + Classpath Exception
- Minecraft 文件在运行时下载，不随启动器分发
- 交互参考 HMCL（GPL-3.0）

见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

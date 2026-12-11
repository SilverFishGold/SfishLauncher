# GitHub 上传报告 — SFish 0.1.0

生成时间：2026-12-11 18:59  
仓库：https://github.com/SilverFishGold/SfishLauncher

## 1. 发布资产

| 文件 | 大小 | SHA-256 |
|---|---:|---|
| `SFish-Setup.exe` | 73,781,248 B（约 70.4 MB） | `299b767eb60655d89234497e443820e0a4dc5d513f6cb018009e7c017e454847` |
| `SFish-portable.zip` | 73,711,248 B（约 70.3 MB） | `89a81ad503c9a17ed06781a4f927c711289bd8af1cf3e86bc5f49728ea85fd1e` |
| `SFish-source.zip` | 51,426,856 B（约 49.0 MB） | `4f58837f7385ea7d3bc86373bb9327b57183bfa89fec4199a20657af8198ee3a` |

## 2. 发布信息

- Tag：`v0.1.0`
- Release 标题：`SFish 0.1.0`
- 目标分支：`main`
- 附件：上述 3 个文件
- Release Notes：`RELEASE_NOTES_0.1.0.md`

## 3. 一键上传命令

需要先安装 GitHub CLI：

```powershell
winget install --id GitHub.cli
gh auth login
```

在项目根目录执行：

```powershell
cd "C:\Users\魏\Documents\deepseek-harness\default-workspace\SFish"

gh release create v0.1.0 `
  ".\SFish-Setup.exe#Windows 安装版" `
  ".\SFish-portable.zip#Windows 便携版" `
  ".\SFish-source.zip#源码与内置资源" `
  --repo SilverFishGold/SfishLauncher `
  --title "SFish 0.1.0" `
  --notes-file ".\RELEASE_NOTES_0.1.0.md"
```

如果仓库还没有推送源码：

```powershell
git init
git add .
git commit -m "SFish 0.1.0"
git branch -M main
git remote add origin https://github.com/SilverFishGold/SfishLauncher.git
git push -u origin main
```

## 4. Release Notes

```markdown
# SFish 0.1.0

蓝白风格的 Minecraft 启动器，基于 Java 21 + JavaFX 21。

## 下载

- `SFish-Setup.exe`：Windows 安装版，支持选择目录、桌面快捷方式和控制面板卸载
- `SFish-portable.zip`：便携版，解压即用
- `SFish-source.zip`：源码、资源、内置 NeoForge 与截图

## 功能

- 下载原版 / Fabric / Quilt / Forge / NeoForge
- 实例版本隔离与实例内容管理
- Modrinth 模组搜索、热度排序、每页 15 个
- 模组待下载队列、封面、自动检测 required 前置
- Modrinth / CurseForge，无 CurseForge Key 时自动回退 Modrinth
- 整合包导入与断点继续
- 陶瓦联机组件下载与启动
- 浅色 / 深色 / 跟随系统
- 主题预设、自定义主题色、背景图片与不透明度
- Microsoft 登录与离线登录
- 自定义安装目录、控制面板卸载

## 说明

- 仅支持 Windows
- 安装器会保留已有 data 目录
- Minecraft 文件在运行时下载，不随发行版分发

## 校验

SHA-256 见 GitHub Release 下方的 `GITHUB_UPLOAD_REPORT.md`。
```

## 5. 仓库资料建议

**Description**

```text
蓝白风格的 Minecraft 启动器：实例管理、模组下载、整合包、陶瓦联机与主题自定义。
```

**Topics**

```text
minecraft
minecraft-launcher
javafx
java
modrinth
curseforge
neoforge
fabric
terracotta
```

## 6. 发布前检查

- [x] 版本号统一为 `0.1.0`
- [x] `SFish-Setup.exe` 可安装
- [x] 控制面板出现 `SFish Launcher 0.1.0`
- [x] `Uninstall.cmd` 可卸载
- [x] `SFish-portable.zip` 可解压运行
- [x] `SFish-source.zip` 包含源码、资源和截图
- [x] SHA-256 已生成
- [ ] 在 GitHub Release 页面复核附件大小
- [ ] 如有需要，补充 LICENSE

## 7. 本地校验命令

```powershell
Get-FileHash .\SFish-Setup.exe -Algorithm SHA256
Get-FileHash .\SFish-portable.zip -Algorithm SHA256
Get-FileHash .\SFish-source.zip -Algorithm SHA256
```

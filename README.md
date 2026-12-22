<p align="center">
  <img src="manager/src/main/res/drawable-nodpi/ic_launcher.png" alt="MonetSU 应用图标" width="120" height="120">
</p>

<h1 align="center">MonetSU</h1>

<p align="center">
  <strong>基于 Shizuku 的 Android 授权管理器，支持无线调试、电脑 ADB 和 Root 启动，提供应用授权、ADB 插件和终端工具</strong>
</p>

<p align="center">
  <a href="https://github.com/monetcarlos2026/MonetSU"><img src="docs/badges/github.svg" alt="GitHub · monetcarlos2026/MonetSU"></a>
  <a href="LICENSE"><img src="docs/badges/license.svg" alt="License · Apache-2.0"></a>
</p>

<p align="center">
  <a href="#兼容性"><img src="docs/badges/android.svg" alt="Android 12 及以上"></a>
  <a href="#兼容性"><img src="docs/badges/api-level.svg" alt="Android API Level 31 及以上"></a>
  <a href="#兼容性"><img src="docs/badges/shizuku-api.svg" alt="兼容 Shizuku API 13.6"></a>
</p>

应用包名为 `com.monetcarlos.monetsu`。界面复用超级莫奈的玻璃按钮、开关、底栏、配色和图标。

## 使用说明

1. 安装后打开 MonetSU，选择一种启动方式。使用电脑时，在「电脑启动」里复制当前设备的命令，开启 USB 调试并在授权电脑上执行。安装路径可能随升级变化，每次升级后应重新复制。
2. 无线启动需先允许通知，在系统开发者选项中开启无线调试，选择使用配对码配对设备，在 MonetSU 通知中输入配对码。配对成功后回到首页点「启动」。

   开启「离线启动」后，通过无线调试成功启动一次即可为本次开机准备离线启动。停止服务并断开 Wi-Fi 后，可在首页点「离线启动」重新启动服务。手机重启或更新 MonetSU 后，需要再用无线调试启动一次。
3. 在需要使用服务的应用中发起请求，核对应用名称和包名后再授权。授权将允许应用使用服务的 ADB 或 Root 权限。关闭授权会停止相关应用及其远程服务，请先保存工作。
4. 在「应用」中可按授权状态筛选、查看临时授权和多选撤销。「开机启动模式」可选关闭、开机广播、预热或 Root 启动。开机广播沿用上次的启动方式。预热在首次解锁并连上 Wi-Fi 后，用已有无线配对准备离线启动。Root 启动使用已授予的 Root 权限。「掉线自动恢复」默认关闭，启用后只在 MonetSU 管理器进程仍运行时，对意外中断按原方式有限重试。手动停止会暂停本次开机期间的自动启动和恢复，手动启动服务后可恢复。
5. 「超级工具」会打开已安装的超级莫奈。没有安装时会请求浏览器打开 [Gitee 发行页](https://gitee.com/monetcarlos/super-monet-catalog/releases)，由用户自行选择版本下载。
6. 「终端工具」将 rish 和 rish_monetsu.dex 写入选定的文件夹，不覆盖同名文件。

## 日志

首页的「查看实时运行日志」显示 MonetSU 应用和服务当前进程的日志，以及保存在本机的启动、配对和恢复诊断记录。日志可按全部、警告或错误筛选，导出使用当前筛选。本机诊断可选择保留 1 天、3 天或 7 天，服务尚未连接时也可查看和导出。设置中的「实时运行日志」开关可以隐藏入口并停止记录。设置中的「闪退日志」可查看、导出、分享或清除最近一次应用崩溃记录。

## 兼容性

保留第三方客户端所需的 Binder 接口、序列化类型、参数键与客户端 Provider 约定。客户端清单中原有权限名称仅用于识别，不作为 MonetSU 授权凭据。MonetSU 使用独立授权记录。超级莫奈 2.2.23 起，配合 MonetSU 27.0.2 或更新版本可同时连接 MonetSU 和 Shizuku，并分别申请授权。只提供 Shizuku 接口的其他客户端建议只运行一个服务。

现有客户端可以继续显示其原有的服务名称。强制检查上游包名、签名或系统运行时权限的客户端可能无法使用。在设置中可切换简体中文、繁體中文、English、Türkçe、العربية、Bahasa Indonesia、Русский，或跟随系统语言。外观支持浅色、深色和跟随系统。首页状态卡显示 Android 版本、MonetSU 的 ADB 或 Root 运行权限，以及兼容的 Shizuku API 版本。

## 构建

使用 JDK 21、Android SDK 36、Build Tools 36.0.0、NDK 29.0.14206865 和 CMake 3.31.6。设置 ANDROID_HOME 或本地 sdk.dir 后在仓库根目录运行以下命令。

```sh
./gradlew :manager:assembleRelease
```

未签名 APK 位于 `manager/build/outputs/apk/release/`。用 Android SDK 的 apksigner 在本地签名。调试可单独运行 `./gradlew :manager:assembleDebug`。两种构建共享 rish 的生成路径，请分别构建。

要在发行包内附带 Shizuku 兼容插件，构建前通过环境变量提供 `MONETSU_SIGNING_STORE`、`MONETSU_SIGNING_PASSWORD` 和 `MONETSU_SIGNING_ALIAS`（默认 `monetcarlos`）。主程序与插件必须使用同一张签名证书。

## 来源与许可

MonetSU 由 MonetCarlos 维护，源码发布于 [MonetSU 官方 GitHub 仓库](https://github.com/monetcarlos2026/MonetSU)。再分发源码或 APK 时，请按适用许可证保留 [NOTICE](NOTICE) 中与所分发内容有关的署名和来源信息。

本项目独立修改自 [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku/tree/b844bc491f1790c72328e1a8e5b2349f8978f0ea)，并内含 [Shizuku-API](https://github.com/RikkaApps/Shizuku-API/tree/a27f6e4151ba7b39965ca47edb2bf0aeed7102e5) 的适配版本。界面控件来自超级莫奈 2.2.22，包含 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) 的改编代码。详见 [NOTICE](NOTICE)、[Apache 2.0](LICENSE) 和 [API 的 MIT 许可](api/LICENSE)。

### MonetSU 名称使用

依据 [Apache-2.0 第 6 条](LICENSE)，使用 MonetSU 项目名称作为第三方应用品牌须另行取得 MonetCarlos 的许可。

- 未经许可，第三方应用及衍生版本不得以 `MonetSU` 或 `MonetSU+`、`MonetSU Plus`、`MonetSU Pro` 等易混淆的变体命名，也不得将这些名称用作其包名、应用 ID 或自定义权限名称的组成部分。
- 可以合理引用 MonetSU 名称来注明源码来源、保留 [NOTICE](NOTICE) 署名或说明兼容性，例如「基于 MonetSU」或「兼容 MonetSU」。客户端可按公开接口约定引用 MonetSU 已定义的权限名称。

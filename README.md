# 咚咚解锁（DongDongUnlock）

面向 Android 掌机的防误触锁屏工具：按电源键亮屏后，连续按三次同一个支持的手柄按键，或单指在屏幕上滑动足够距离，即可解除锁屏覆盖层；默认 10 秒没有有效输入则自动息屏，时长可在应用内调整。

这不是密码锁，只用于防止设备放在包里时被误触或误按，不能保护设备数据。

> **来源与致谢**：本项目是基于 [jarman（ikanam）的 TriplePressUnlock](https://github.com/ikanam/TriplePressUnlock) 的衍生作品，三击解锁的核心实现来自原作者；本仓库在此基础上增加了媒体屏保、外观配色、备份恢复、Compose 设置页等。详见 [NOTICE](NOTICE)。

## 功能概览

- **锁屏与解锁**：无障碍锁屏浮层；手柄三击解锁（可映射按键）或触屏滑动解锁；亮屏淡入 / 自动息屏淡出；默认 10 秒熄屏，可调。
- **外观**：背景纯色预设或自定义背景图片；中央图标、提示文字、状态栏与解锁圆点的颜色、大小、不透明度；12 / 24 小时制；电池图标与电量百分比。
- **媒体屏保**：从 ES-DE 与天马G 两个媒体库读取游戏封面与视频，锁屏后轮播（Media3 ExoPlayer + TextureView）；可调平台筛选、停留时间、延迟、模糊背景填充、视频音量与安静时段；左上角显示游戏名与平台，四角可放 Logo、3D 盒封面、实体卡带等道具。
- **设置页**：纯 Jetpack Compose，四个 Tab（锁屏 / 媒体 / 行为 / 高级）；支持手柄焦点导航、中英文界面、六步新手引导、设置备份与恢复、诊断日志。
- **兼容**：`minSdk 26`、`targetSdk 36`；不联网，仅申请无障碍、存储、震动与电池优化相关权限。

## 安装

前往本仓库的 [Releases](https://github.com/yyrocg-afk/DongDongUnlock/releases) 页面下载最新的正式版 APK（`DongDongUnlock-<版本>.apk`）。

也可以通过 ADB 安装：

```sh
adb install DongDongUnlock-1.9.9.apk
```

正式版使用独立的发布签名。早期测试包签名不同，无法覆盖安装，需要先卸载旧包（旧设置不会迁移；可用应用内备份导出后再恢复）。

Android 13 及以上版本可能限制侧载应用启用无障碍权限。如果服务开关不可用，请打开应用信息，点击右上角菜单，选择“允许受限设置”，然后再进入无障碍设置。

## 首次启用

1. 打开应用，按引导完成六步设置（也可直接跳过）。
2. 将系统锁屏方式设为“无”。
3. 在无障碍设置中启用“三击解锁服务”。
4. 返回应用，点击“立即测试锁定界面”。
5. 连续按三次同一个支持的手柄按键（或滑动屏幕），确认能够解除锁定。
6. 在设备的电池或后台管理中允许该应用自动运行，不要对它进行后台冻结。

如果锁屏界面或按键监听在特定掌机固件上不工作，可先用 ADB 清空已启用的无障碍服务恢复系统操作（注意这会影响设备上其他无障碍应用）：

```sh
adb shell settings put secure enabled_accessibility_services null
```

## 构建

要求 JDK 17 与 Android SDK 36（Android Studio 或命令行 SDK 均可）：

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

发布构建（可选）在 `local.properties` 或环境变量中提供以下签名项：

```text
RELEASE_STORE_FILE
RELEASE_STORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

然后执行 `./gradlew assembleRelease`。

## 许可与第三方

- 上游 TriplePressUnlock 公开时未附带 LICENSE 文件，本项目按尊重原作者、保留署名与来源的方式分发，详见 [NOTICE](NOTICE)。
- 运行时依赖 AndroidX Media3（`androidx.media3:media3-exoplayer`，Apache License 2.0）与 Jetpack Compose / AndroidX 组件；其余为 Android 系统 API。
- 游戏封面、视频等媒体素材版权属各自权利人，不随本项目分发；测试时请使用自有的 ES-DE / 天马G 媒体库。

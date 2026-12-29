# 咚咚解锁（DongDongUnlock）

简体中文 | [English](README.en.md)

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
[![Release](https://img.shields.io/github/v/release/yyrocg-afk/DongDongUnlock)](https://github.com/yyrocg-afk/DongDongUnlock/releases)
[![Based on TriplePressUnlock](https://img.shields.io/badge/based%20on-TriplePressUnlock-blue)](https://github.com/ikanam/TriplePressUnlock)

给安卓开源掌机用的小工具。

一开始只是从 [TriplePressUnlock](https://github.com/ikanam/TriplePressUnlock) 改出来的三击解锁，后来加的东西越来越多：锁屏轮播封面和视频、改外观配色、四角摆点东西。现在主要用途其实已经不是锁屏了，而是闲下来的时候摸摸自己的掌机，看看以前攒的游戏封面和视频，然后放回抽屉继续吃灰。老玩家基本都没什么时间正经打游戏，折腾这些媒体资源本身就算一点乐趣。

如果你只是想要一个单纯的三击解锁，直接用原版 [TriplePressUnlock](https://github.com/ikanam/TriplePressUnlock) 就行，那边更纯粹。

它不是密码锁，不加密数据，也不能替代系统的 PIN 或图案锁。应用不联网、不读其他应用的界面内容，设置都只存在本机。

## 锁屏轮播演示

![锁屏媒体轮播演示：开源自制游戏 MORDOBOY GBA、Super Tilt Bro.、Miniplanets](docs/media/carousel-demo.gif)

> 演示中的游戏画面来自开源自制游戏 **MORDOBOY GBA**、**Super Tilt Bro.**、**Miniplanets**；署名与许可见 [CREDITS](CREDITS)。[查看 MP4 版](docs/media/carousel-demo.mp4)。

## 截图

| 锁屏 | 锁屏外观 |
| --- | --- |
| <img src="docs/screenshots/lock.png" width="100%"> | <img src="docs/screenshots/lock-appearance.png" width="100%"> |
| **媒体库** | **四角道具** |
| <img src="docs/screenshots/media.png" width="100%"> | <img src="docs/screenshots/corners.png" width="100%"> |
| **轮播平台** | **行为** |
| <img src="docs/screenshots/platforms.png" width="100%"> | <img src="docs/screenshots/behavior.png" width="100%"> |

## 怎么用

- 屏幕亮起时盖上一层锁屏，显示时间、电量、提示文字和三个解锁圆点。开了媒体轮播就随机放游戏封面或视频，四角可以放游戏名、Logo、3D 盒封面、卡带。
- 连续按三次同一个手柄按键解锁。A/B/X/Y、十字键、L1/R1/L2/R2、Start/Select 都可以，或者手指在屏幕上滑一段距离。
- 放着不操作的话，一段时间后自动熄屏，时间可以改。
- 解锁后回到桌面或正在运行的游戏，按键不再被拦；下次亮屏重新锁上。
- 锁屏期间音量键照常能用。

## 设备

- Android 8.0（API 26）及以上。
- 带实体手柄的安卓掌机，或普通触屏设备（用滑动解锁）。
- 媒体轮播需要本机有 ES-DE 或天马G 的媒体库。

## 安装

去 [Releases](https://github.com/yyrocg-afk/DongDongUnlock/releases) 下载最新的 `DongDongUnlock-<版本>.apk`，目前是 2.0.3。安装时允许浏览器或文件管理器"安装未知应用"。

也可以用 adb：

```sh
adb install DongDongUnlock-2.0.3.apk
```

从 2.0.2 / 2.0.1 / 2.0.0 / 1.9.9 或更早的正式版升级可以直接覆盖安装（同一把发布签名），设置会保留；旧测试包或不同签名的包需要先卸载。APK 不包含封面和视频素材，那些来自你自己的媒体库。

## 第一次使用

打开应用后有六步新手引导，跟着走一遍就行，用不上的步骤可以跳过。重点就这几项：

1. **打开无障碍服务**：系统设置里找到"咚咚解锁服务"并开启。Android 13 及以上如果开关是灰的，先去应用信息的右上角菜单里点"允许受限设置"。
2. **系统锁屏设为"无"**：系统设置 → 安全 → 屏幕锁定方式 → 无。设置页"高级 → 系统锁屏设置"可以直接跳过去。不关的话，亮屏先出现的是系统锁屏。
3. **允许后台运行**：在"高级 → 后台运行设置"里放行，再去系统的电池管理和自启动里给它留个位置。服务被系统清掉之后按键就不管用了。
4. **媒体权限和目录**（可跳过）：允许"所有文件访问"；ES-DE 默认目录是 `内部存储/ES-DE/downloaded_media`，天马G 是 `内部存储/Roms`。放的位置不一样可以在引导里手动选。
5. **手柄按键自检**：按提示依次按键，记下这台机器的真实键值，手柄上没有的键直接跳过。
6. **点左下角"立即测试"**：按三次同一个键或滑动一下，能回到桌面就配好了。

想重新跑一遍引导："高级 → 手柄 → 重新运行新手引导"。

## 设置页

四个 Tab。手柄也能操作：A 确认，B 返回，L1/R1 切换页面，L2/R2 在卡片之间移动。

- **锁屏**：预览、背景颜色或背景图、时间和电量显示、24 小时制、闲置熄屏秒数、图标和文字的大小/颜色/透明度、三击圆点的形状和颜色。
- **媒体**：媒体轮播开关、ES-DE 和天马G 目录、扫描、启动时自动扫描、平台筛选、播放图片或视频、收藏按钮、四角显示内容、停留时间、延迟、淡入淡出、保持亮屏、自动息屏、模糊背景、视频比例、音量、安静时段。
- **行为**：过渡动画开关和速度（标准/慢）、按键震动分档。
- **高级**：主题、语言、无障碍/后台运行/系统锁屏入口、诊断日志、备份与诊断、实验性（三击 START 启动游戏，测试性/实验性）、手柄按键检测和 A/B 互换、重新运行引导、关于和隐私说明。

## 媒体轮播

读取本机的 ES-DE 或天马G 媒体库，在锁屏上随机播放封面和视频。

- 默认位置：`内部存储/ES-DE/downloaded_media` 和 `内部存储/Roms`（天马G 的街机在 `Roms/Arcade/分组名/media`）。
- 到"媒体"页选好目录扫一次，再打开媒体轮播就可以。两个库可以只用其中一个，也能按平台挑。
- ES-DE 的 `gamelist.xml` 里有中文游戏名时，会优先使用中文名显示。
- 媒体素材的版权属于各自权利人，本项目不附带，也不分发。
- README 的锁屏轮播演示动图与配图使用开源自制游戏素材（见下方「演示素材」），不随 APK 分发。

## 演示素材

本项目的演示与功能展示（README 配图、动图及功能演示：`docs/media/carousel-demo.gif` / `.mp4`、`docs/screenshots/lock.png` 等）统一使用以下开源自制游戏，画面为在设备锁屏上实拍后裁剪、缩放或拼接，仅用于展示本应用功能，与原作者无隶属或背书关系；游戏本体不随本项目分发：

- **MORDOBOY GBA**（GBA，街机格斗）— © 2026 lipucka；代码 MIT License，美术 / 音乐 / 音效 CC BY 4.0；[Codeberg](https://codeberg.org/lipucka/MORDOBOY-GBA)（v1.05）
- **Super Tilt Bro.**（NES，平台格斗）— © sgadrat；WTFPL v2；[GitHub](https://github.com/sgadrat/super-tilt-bro)（v2.6）
- **Miniplanets**（Genesis / Mega Drive，3D 迷你星球平台跳跃）— © 2016, 2022 Javier Degirolmo (Sik)；zlib License；[GitHub](https://github.com/sikthehedgehog/miniplanets)（REMIX REV04）

各游戏的完整署名、许可原文位置与修改说明见 [CREDITS](CREDITS) 与 `docs/licenses/`。

## 启动游戏（测试性 / 实验性）

这是 2.0.0 新增的**测试性 / 实验性**功能，默认开启，可在"高级 → 实验性 → 三击 START 启动游戏"关闭。

- 只有锁屏轮播**停在可启动的游戏画面**，且本次三击使用的按键是 **START** 时才会尝试启动对应游戏（目前针对 ES-DE 索引到的 GBA 画面，借助 RetroArch 启动）。
- 其它按键仍按原样解锁到桌面；不在可启动画面时按 START 也只是正常解锁。
- 启动失败不影响解锁和锁屏，会给出提示后回到桌面/锁屏。
- 目前验证有限，只算实验性尝鲜，不保证各机型、各游戏都能启动；欢迎在 GitHub Issues 反馈机型与游戏情况。

## 备份与诊断

"高级 → 备份与诊断"可以导出/恢复一个 zip 备份。除了外观、行为和媒体设置，2.0.0 起备份还会包含新手引导完成状态、手柄按键映射、语言、主题、诊断日志开关和媒体收藏；导入旧版本导出的备份时，缺少的项会保持当前设置不变。备份文件只保存在你选择的位置，不会上传。

## 彩蛋

锁屏里藏了个小彩蛋。哪天闲着可以自己试着按按。

## 常见问题

**按三下手柄键没反应？**

1. 看"咚咚解锁服务"是不是还开着。
2. 看后台运行有没有被系统清掉。
3. 到"高级 → 手柄 → 重新检测手柄按键"看一下键值，再点"立即测试"。
4. 试试单指滑屏幕。
5. Android 13 及以上检查有没有开"允许受限设置"。

**某天突然不锁了？**

多半是无障碍服务被系统关了，或者应用被后台清理。重新打开无障碍服务，再把它加进电池和后台白名单。

**费电吗？**

不明显。只在亮屏、熄屏、按键、触摸这些事件上处理一点逻辑，不轮询，不联网，也不持有唤醒锁。实际耗电还是看掌机系统的后台策略。

**会联网或上传数据吗？**

不会。应用没有申请联网权限，设置、外观和媒体索引都在本机。要换机或重置前，可以在"高级 → 备份与诊断"导出备份。

**想先恢复正常操作怎么办？**

在系统无障碍设置里关掉"咚咚解锁服务"。如果界面已经不对劲、进不去设置，可以用 ADB 清空已启用的无障碍服务（会把其他无障碍应用也一起关掉）：

```sh
adb shell settings put secure enabled_accessibility_services null
```

## 从源码构建

需要 JDK 17 和 Android SDK 36：

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

打正式包需要提供签名信息，写在 `local.properties` 或环境变量里：

```text
RELEASE_STORE_FILE
RELEASE_STORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

然后运行 `./gradlew assembleRelease`。

## 致谢

感谢 Moo_ningning 的支持。

感谢 Bilibili UP 主 dobzpoq 的 Kpa 系列开源作品（KpaHome / Kpalock / Kpalog / KpaShots / KpaCapture），为咚咚解锁的防闪与时序加固提供参考与启发。

感谢 coconomo 的硬件支持和投喂。

感谢开源自制游戏 MORDOBOY GBA、Super Tilt Bro.、Miniplanets 的作者。

## 许可与第三方

- 本项目是 [jarman（ikanam）的 TriplePressUnlock](https://github.com/ikanam/TriplePressUnlock) 的衍生作品，上游的核心实现来自原作者。上游公开时没有 LICENSE 文件，本项目按保留署名和来源的方式分发，详见 [CREDITS](CREDITS) 和 [NOTICE](NOTICE)。
- 运行时依赖 AndroidX Media3（`androidx.media3:media3-exoplayer`，Apache License 2.0）、Jetpack Compose 及其他 AndroidX 组件，其余是 Android 系统 API。
- 游戏封面、视频等媒体素材的版权属于各自权利人，本项目不附带，请自备合法的 ES-DE / 天马G 媒体库。
- README 演示动图、配图与锁屏演示截图中使用的开源自制游戏素材，其署名与许可原文见 [CREDITS](CREDITS) 与 `docs/licenses/`。

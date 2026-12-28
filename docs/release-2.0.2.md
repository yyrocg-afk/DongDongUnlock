# 2.0.2 / 20002 版本说明（正式稳定版）

> 日期：2026-12-29
> 分支：`main`
> 包名：`com.dongdong.unlock` ｜ `minSdk 26` / `targetSdk 36` / `compileSdk 36`

## 一、发布决定

- 版本号升至 **2.0.2 / 20002**：`app/build.gradle` 的 `releaseVersionName` / `releaseVersionCode` 默认值改为 `2.0.2` / `20002`（环境变量覆盖逻辑保留），关于页版本回落字面量同步为 `2.0.2`。
- **正式签名**：沿用 1.9.9 / 2.0.0 / 2.0.1 的同一把 release keystore（RSA 2048，v2 + v3；证书 SHA-256 `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a`）。签名由本机 `local.properties` 注入，本文件不记录口令与 keystore 路径；`app/build.gradle` 的签名读取机制未改。
- **混淆/压缩**：保持 `minifyEnabled false`，未启用 R8 / `shrinkResources`；`applicationId` / `targetSdk` / `minSdk` 未改。
- **启动游戏**：仍为测试性 / 实验性功能，默认开启，可在「高级 → 实验性 → 三击 START 启动游戏」关闭；对外口径与 2.0.0 / 2.0.1 一致。
- **升级策略**：同签名（2.0.1 / 2.0.0 / 1.9.9 正式版 → 2.0.2）直接覆盖安装并保留设置与引导完成状态；不同签名的旧测试包 / debug 包需先卸载再安装（不保留数据）。

## 二、本版内容

相对 2.0.1 / 20001，本版为锁屏显示时序加固与发布物料更新，不改设置项与媒体功能：

- **锁屏防闪加固**：
  - 解锁 / 息屏淡出增加代际守卫，屏灭后绑定暗态布防，避免旧画面残留与过早揭幕。
  - 淡出中途断电中止、延时背景图与解锁中不揭盖；迟到 `screen_off` 未布防兜底、揭幕中断拉齐、强制揭盖收口、残余揭幕取消。
  - 迟到 `screen_off` 后的两段式淡出、三击抢跑避让；`connect-awake` 所有权只在真熄屏 / 解锁 / 重连时结束。
- **重启后首次启用背景图更可靠**：开机后存储尚未就绪导致背景图加载失败时按退避间隔重试，媒体目录挂载完成后再加载，避免首启黑底。
- **设置页调试入口**：面向调试构建新增直达设置页与诊断开关的深链入口（仅 `FLAG_DEBUGGABLE` 生效，正式版无响应）。
- **公开文档与演示素材**：公开 README 中英新增「锁屏轮播演示 / Lock-screen carousel demo」动图（MORDOBOY GBA / Super Tilt Bro. / Miniplanets 实拍）与 MP4 链接，更新锁屏演示截图 `lock.png`；`docs/licenses/` 附许可原文，CREDITS / NOTICE 同步署名与修改说明。
- **致谢**：公开 README / CREDITS 补 `dobzpoq`（Bilibili UP 主，Kpa 系列开源作品）与 `coconomo`（硬件支持和投喂）。

## 三、门禁与构建检查

固定门禁（离线 `assembleDebug testDebugUnitTest lintDebug` + 字符串校验）exit 0：

- **284 单测 / 0 failed / 0 skipped**
- **lint 0 error / 16 warning**
- **check-strings OK（323 strings × 3 locales）**
- debug APK：**14,537,275 B**，SHA-256 `8c502fe576967712c48a88790124489ba2b46217eb8d58e004e9e635087d8ee2`

## 四、正式构建与产物

- 环境：离线 `gradle assembleRelease`（JDK 17 / Gradle 9.3.1 / Android SDK 36 / build-tools 36.0.0），未联网、未刷新依赖。
- 构建产物由同一把正式 keystore、同一 alias 经 build-tools 36.0.0 `apksigner sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true` 重签，随后 `zipalign -c -p 4` 通过。

### 交付物

| 项 | 值 |
|---|---|
| 文件 | `DongDongUnlock-2.0.2.apk` |
| 版本 | **2.0.2 / 20002**（`minSdk 26`、`targetSdk 36`、`application-label: 咚咚解锁`） |
| 字节数 | **10,564,222 B** |
| SHA-256 | `4d8e55b79819d27d7bb9b4814dedde7e20fc1341f7509ea9791e61b783391196` |
| debuggable | 无（`aapt2 dump badging` 无 `application-debuggable`；安装后 `pkgFlags` 无 `DEBUGGABLE`） |
| 签名校验 | `apksigner verify --verbose --print-certs`：**Verifies**；v1 `false`、**v2 `true`**、**v3 `true`**、1 signer |
| 签名证书 DN | `CN=DongDongUnlock, OU=Release, O=DongDong, L=Local, ST=Local, C=CN` |
| 证书 SHA-256 | `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a` |
| 证书 SHA-1 / MD5 | `feb9496678c46349c53d5dbeab8df28862103787` / `01438504019a1e727b217550fd4c2fee` |
| 公钥 SHA-256 | `3bed8c459461fa9b2083413f5483f4500b9ef15e040f27cccc19271cb31e5c06` |
| 密钥算法 | RSA 2048 |

同目录随附 `DongDongUnlock-2.0.2.apk.sha256`（91 B）与 `.apk.idsig`（91,675 B，v4 sidecar，非安装必需）。

## 五、安装与核对

- KPA、KPA2、477V、一加3、vivo 五台在线设备均覆盖安装同一正式包（未卸载、未清数据）：五台 `versionName=2.0.2` / `versionCode=20002`、签名 `[d762face] version:3`、`pkgFlags` 无 `DEBUGGABLE`、机内 `base.apk` SHA-256 与交付物一致（`4d8e55b7…`）、`firstInstallTime` 保持原值。收尾全部 `keyevent 223` 息屏（KPA / KPA2 / 477V / vivo `mWakefulness=Asleep`，一加3 `Dozing` 屏幕关闭）。
- 2.0.1 正式版或更早同签名版本：直接 `adb install -r DongDongUnlock-2.0.2.apk` 覆盖升级，保留原设置、引导完成状态与媒体目录配置。
- 旧测试包 / debug 签名包：先卸载再安装（跨签名，不保留旧数据）。
- 引导完成状态、按键映射、语言、主题、诊断日志开关与媒体收藏可通过「高级 → 备份与诊断」导出/恢复。
- vivo 设备安装未知来源 APK 时若系统弹出安全守护提示，按系统提示允许本次安装。

## 六、AOT 性能对照

`cmd package compile -m speed -f` → `status=speed`，高级页滚动 `measure4.py`（LAUNCH=1、SETTLE=40s、每页 2 轮）与 2.0.1 基线同口径对照：

- **KPA**：gfx p50 5/5、p90 11/8、p99 14/12，janky 2/415（0.48%）· 1/410（0.24%）；2.0.1 基线 p50 6/6、p90 8/11、p99 13/12，janky 0.0% / 0.0%。
- **477V**：gfx p50 6/6、p90 9/10、p99 12/11，janky 10/735（1.36%）· 10/701（1.43%）；2.0.1 基线 p50 5/5、p90 9/9、p99 11/11，janky 0.95% / 1.13%。
- 结论：两机与 2.0.1 处于同一噪声范围内（2.0.2 未改设置页代码），无显著变差；477V p90 仍高于 8.33ms 单帧预算，为已知历史遗留。测后编译状态恢复 `verify`、无障碍服务开关按原值还原，设备全部息屏。

## 七、已知问题与后续

- 冷启动 / 刚亮屏时偶发的桌面窗口短暂可见问题（463–922ms；`off0.15` 710ms）纳入下一版本 2.0.3 首批修复；其余长尾残余已备案、不阻塞本次发布。
- 1280×960@120Hz 设备上设置页滚动 p90 仍略高于单帧预算，后续版本继续优化。
- 实体手柄三击 START 启动游戏整链手感未单独文字确认（触发逻辑、▶ 与虚拟机构建已验证）；启动游戏为测试性 / 实验性功能，验证有限。
- vivo 真实系统横屏旋转未单独实测；1:1 以模拟器 720×720@240dpi 结论为准。

## 八、公开库同步记录

- 公开库：`yyrocg-afk/DongDongUnlock`（独立源码快照树，非本仓库历史）
- 公开库 `main` 提交：`310fff5f2b927db48c72f5e2248099c71d7254ce`（在 `2934e78` 之上，`release: 2.0.2 / 20002`，26 文件 +3729/−120；同步 2.0.2 源码、3 语文案、测试、README 中英、CREDITS、NOTICE、`docs/media/`、`docs/licenses/`、`docs/release-2.0.2.md` 与 `docs/screenshots/lock.png`）
- tag：`v2.0.2` → `310fff5f2b927db48c72f5e2248099c71d7254ce`
- Release：`v2.0.2` —— https://github.com/yyrocg-afk/DongDongUnlock/releases/tag/v2.0.2 （已发布，非 draft、非 prerelease、Latest，2026-12-29 07:33 北京时间，标题「咚咚解锁 2.0.2」，body 为 `发布说明-2.0.2.md`）
- 资产：`DongDongUnlock-2.0.2.apk`（10,564,222 B，GitHub 摘要 `sha256:4d8e55b79819d27d7bb9b4814dedde7e20fc1341f7509ea9791e61b783391196`）、`DongDongUnlock-2.0.2.apk.sha256`（91 B）；两者 `state=uploaded`。
- 旧 Release `v2.0.1`（tag `816aef1…`）、`v2.0.0`（tag `94f7dbc…`）与 `v1.9.9`（tag `4460672…`）未改动；公开库历史未 force 改写。

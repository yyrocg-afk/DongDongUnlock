# 2.0.3 / 20003 版本说明（正式稳定版）

> 日期：2026-12-29
> 分支：`main`
> 包名：`com.dongdong.unlock` ｜ `minSdk 26` / `targetSdk 36` / `compileSdk 36`

## 一、发布决定

- 版本号升至 **2.0.3 / 20003**：`app/build.gradle` 的 `releaseVersionName` / `releaseVersionCode` 默认值改为 `2.0.3` / `20003`（环境变量覆盖逻辑保留），关于页版本回落字面量同步为 `2.0.3`。
- **正式签名**：沿用 1.9.9 / 2.0.0 / 2.0.1 / 2.0.2 的同一把 release keystore（RSA 2048，v2 + v3；证书 SHA-256 `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a`）。签名由本机 `local.properties` 注入，本文件不记录口令与 keystore 路径；`app/build.gradle` 的签名读取机制未改。
- **混淆/压缩**：保持 `minifyEnabled false`，未启用 R8 / `shrinkResources`；`applicationId` / `targetSdk` / `minSdk` 未改。
- **启动游戏**：仍为测试性 / 实验性功能，默认开启，可在「高级 → 实验性 → 三击 START 启动游戏」关闭；对外口径与 2.0.0–2.0.2 一致。
- **升级策略**：同签名（1.9.9–2.0.2 正式版 → 2.0.3）直接覆盖安装并保留设置与引导完成状态；不同签名的旧测试包 / debug 包需先卸载再安装（不保留数据）。

## 二、本版内容

相对 2.0.2 / 20002，本版为冷启动锁屏遮挡修复、设置页两项急修与锁屏服务外围结构拆分，不改设置项语义与媒体功能：

- **冷启动 / 重启后首次唤醒的锁屏遮挡修复**：
  - 锁屏服务连接后立即遮住屏幕：亮屏且无系统锁屏、外置存储已挂载时，服务连上即盖上锁屏层（启用 / 重绑服务即盖锁屏），减少先露出桌面的时间。
  - 开机后外置存储尚未就绪时仍按原有退避重试（开机自动绑定早于存储挂载保持跳过，不回归）。
  - `connect_awake` 后被真熄屏打断时，迟到的 `screen_off` 广播会重新布防，避免解锁后残留。
  - **已知行为变更**：亮屏连接即可盖锁屏；开机自动绑定早于存储挂载仍跳过并由挂载完成事件补齐。
- **设置页急修**：
  - 高级页开关切换后立即刷新显示，不再需要重新进出页面。
  - 实验性开关旁的「?」帮助入口与开关同高对齐。
  - 系统集成卡新增系统锁屏状态判定，显示「系统锁屏已关闭 / 未关闭 / 无法确认」（Android 12 可读取真实状态，其他机型按支持情况显示「无法确认」）。
- **源码结构拆分**：将锁屏服务外围视图、诊断、媒体缓存 / 屏保、游戏启动与庆祝控制等拆为 9 个同包类及连接遮挡策略类，主服务文件 7,283 → 5,295 行；纯搬家，零逻辑改动。

## 三、门禁与构建检查

固定门禁（离线 `assembleDebug testDebugUnitTest lintDebug` + 字符串校验）exit 0：

- **292 单测 / 0 failed / 0 skipped**
- **lint 0 error / 16 warning**
- **check-strings OK（324 strings × 3 locales）**
- debug APK：**14,554,159 B**，SHA-256 `f3a69bc9c9b13349b2ec00141e66e2a4ba82bd8433e22ff76a708b94391bd095`

## 四、正式构建与产物

- 环境：离线 `gradle assembleRelease`（JDK 17 / Gradle 9.3.1 / Android SDK 36 / build-tools 36.0.0），未联网、未刷新依赖。
- 构建产物由同一把正式 keystore、同一 alias 经 build-tools 36.0.0 `apksigner sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true` 重签，随后 `zipalign -c -p 4` 通过。

### 交付物

| 项 | 值 |
|---|---|
| 文件 | `DongDongUnlock-2.0.3.apk` |
| 版本 | **2.0.3 / 20003**（`minSdk 26`、`targetSdk 36`、`application-label: 咚咚解锁`） |
| 字节数 | **10,580,606 B** |
| SHA-256 | `8fe3c626aa2d581bca020fb9805c44573a87e14d3d0c9507a99584df7147038f` |
| debuggable | 无（`aapt2 dump badging` 无 `application-debuggable`；安装后 `pkgFlags` 无 `DEBUGGABLE`） |
| 签名校验 | `apksigner verify --verbose --print-certs`：**Verifies**；v1 `false`、**v2 `true`**、**v3 `true`**、1 signer |
| 签名证书 DN | `CN=DongDongUnlock, OU=Release, O=DongDong, L=Local, ST=Local, C=CN` |
| 证书 SHA-256 | `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a` |
| 证书 SHA-1 / MD5 | `feb9496678c46349c53d5dbeab8df28862103787` / `01438504019a1e727b217550fd4c2fee` |
| 公钥 SHA-256 | `3bed8c459461fa9b2083413f5483f4500b9ef15e040f27cccc19271cb31e5c06` |
| 密钥算法 | RSA 2048 |

同目录随附 `DongDongUnlock-2.0.3.apk.sha256`（91 B）与 `.apk.idsig`（91,675 B，v4 sidecar，非安装必需）。

## 五、安装与核对

- KPA、KPA2、477V、一加3、vivo 五台在线设备均覆盖安装同一正式包（未卸载、未清数据）：五台 `versionName=2.0.3` / `versionCode=20003`、签名 `[d762face] version:3`、`pkgFlags` 无 `DEBUGGABLE`、机内 `base.apk` SHA-256 与交付物一致（`8fe3c626…`）、`firstInstallTime` 保持原值（KPA `2026-12-26 15:33:14`、KPA2 `2026-12-27 05:00:51`、477V `2026-12-26 15:33:18`、一加3 `2026-12-23 20:40:50`、vivo `2026-12-23 20:41:05`）。收尾全部 `keyevent 223` 息屏（KPA / KPA2 / 477V / vivo `mWakefulness=Asleep`，一加3 `Dozing` 屏幕关闭）。
- 2.0.2 正式版或更早同签名版本：直接 `adb install -r DongDongUnlock-2.0.3.apk` 覆盖升级，保留原设置、引导完成状态与媒体目录配置。
- 旧测试包 / debug 签名包：先卸载再安装（跨签名，不保留旧数据）。
- 引导完成状态、按键映射、语言、主题、诊断日志开关与媒体收藏可通过「高级 → 备份与诊断」导出/恢复。
- vivo 设备安装未知来源 APK 时若系统弹出安全守护提示，按系统提示允许本次安装。

## 六、AOT 性能对照

`cmd package compile -m speed -f` → `status=speed`，高级页滚动（LAUNCH=1、SETTLE=40s、每页 2 轮）与 2.0.2 发布记录及开发阶段收尾基线同口径对照：

- **KPA**：gfx p50 5/5、p90 11/8、p99 13/12，janky 2/413（0.48%）· 1/412（0.24%）；2.0.2 发布记录 p50 5/5、p90 11/8、p99 14/12，janky 0.48% / 0.24%；开发阶段收尾对照 KPA janky 0.24%。
- **477V**：gfx p50 5/5、p90 9/9、p99 11/11，janky 9/732（1.23%）· 3/710（0.42%）；2.0.2 发布记录 p50 6/6、p90 9/10、p99 12/11，janky 1.36% / 1.43%；开发阶段收尾对照 477V janky 0.68% / 0.42%。
- 结论：两机与 2.0.2 发布记录及开发阶段收尾处于同一噪声范围内，无显著变差；477V p90 仍略高于 8.33ms 单帧预算，为已知历史遗留。测后编译状态恢复 `verify`、无障碍服务开关保持原值（两机均为关闭），设备全部息屏。

## 七、已知问题与后续

- 1280×960@120Hz 设备上设置页滚动 p90 仍略高于单帧预算，后续版本继续优化。
- 启动游戏为测试性 / 实验性功能；不保证各机型、各游戏都能启动，欢迎反馈。
- 备份/恢复界面使用系统文件选择器，各厂商系统界面可能略有差异。
- vivo 真实系统横屏旋转未单独实测；1:1 以模拟器 720×720@240dpi 结论为准。
- 主服务文件 5,295 行未达 4,800–4,900 行估算目标（判据 / 视图初始化 / 字段 / 薄委托保留在主类），是否继续精简后续另议。
- 防闪矩阵已知长尾残余（极短窗口残余遮挡 / 注入竞态）已备案、不阻塞本次发布。
- 本次发版相对 2.0.3 开发验收基线仅版本字面量与文档变化，未重跑锁屏真机门禁（沿用开发阶段验收证据）；手机竖屏与部分机型的锁屏真机门禁未跑。

## 八、公开库同步记录

- 公开库：`yyrocg-afk/DongDongUnlock`（独立源码快照树，非本仓库历史）
- 公开库 `main` 提交：`634ef4edf3f49d9a3df76471cc16b966863a38c8`（在 `57cf67b` 之上，`release: 2.0.3 / 20003`，24 文件 +3392/−2380；同步 2.0.3 源码、3 语文案、测试、README 中英、`docs/release-2.0.3.md` 与既有 `CREDITS` / `NOTICE` / `docs/licenses/` / `docs/media/` / `docs/screenshots/`；随后 `docs: 回填 2.0.3 公开库发布记录` 仅改本文件）
- tag：`v2.0.3` → `634ef4edf3f49d9a3df76471cc16b966863a38c8`
- Release：`v2.0.3` —— https://github.com/yyrocg-afk/DongDongUnlock/releases/tag/v2.0.3 （已发布，非 draft、非 prerelease、Latest，2026-12-29 20:23 北京时间，标题「咚咚解锁 2.0.3」，body 为 `发布说明-2.0.3.md`）
- 资产：`DongDongUnlock-2.0.3.apk`（10,580,606 B，GitHub 摘要 `sha256:8fe3c626aa2d581bca020fb9805c44573a87e14d3d0c9507a99584df7147038f`）、`DongDongUnlock-2.0.3.apk.sha256`（91 B，GitHub 摘要 `sha256:cc1f1f5cbf3bb5d9966a8c5377c96699aa6a08f5adbfae6531759af4b34be9b1`）；两者 `state=uploaded`。
- 公开源码 zip：`DongDongUnlock-public-source-2.0.3.zip`（201 文件、6,870,234 B、SHA-256 `4c760e106cfe08c42f3bffcb318d6bb5e5542b119e7e954bf55589ac5d6f8781`，由 release 提交 `634ef4e` 的 201 blob 打包）
- 旧 Release `v2.0.2`（tag `310fff5…`）、`v2.0.1`（`816aef1…`）、`v2.0.0`（`94f7dbc…`）与 `v1.9.9`（`4460672…`）未改动；公开库历史未 force 改写。禁止文件名 0 命中；新增/修改公开文档与 Release 正文敏感词 0 命中（公开树既有 `KonamiGate.kt`、README 既有「彩蛋」小节、源码注释中 WO-/ID- 引用沿用原样）。

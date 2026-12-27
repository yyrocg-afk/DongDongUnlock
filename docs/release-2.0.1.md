# 2.0.1 / 20001 版本说明（正式稳定版）

> 日期：2026-12-27
> 分支：`main`
> 包名：`com.dongdong.unlock` ｜ `minSdk 26` / `targetSdk 36` / `compileSdk 36`

## 一、发布决定

- 版本号升至 **2.0.1 / 20001**：`app/build.gradle` 的 `releaseVersionName` / `releaseVersionCode` 默认值改为 `2.0.1` / `20001`（环境变量覆盖逻辑保留），关于页版本回落字面量同步为 `2.0.1`。
- **正式签名**：沿用 1.9.9 / 2.0.0 的同一把 release keystore（RSA 2048，v2 + v3；证书 SHA-256 `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a`）。签名由本机 `local.properties` 注入，本文件不记录口令与 keystore 路径；`app/build.gradle` 的签名读取机制未改。
- **混淆/压缩**：保持 `minifyEnabled false`，未启用 R8 / `shrinkResources`；`applicationId` / `targetSdk` / `minSdk` 未改。
- **启动游戏**：仍为测试性 / 实验性功能，默认开启，可在「高级 → 实验性 → 三击 START 启动游戏」关闭；对外口径与 2.0.0 文档口径修正一致。
- **升级策略**：同签名（2.0.0 / 1.9.9 正式版 → 2.0.1）直接覆盖安装并保留设置与引导完成状态；不同签名的旧测试包 / debug 包需先卸载再安装（不保留数据）。

## 二、本版内容

相对 2.0.0 / 20000，本版为发布后小修：

- **预设默认值调整**：媒体视频音量默认 `25%`（原 `0%`），视频等比例播放默认开启（原关闭）。只影响未写过该设置的新装 / 清数据用户；已有设置值不变。
- **高级 → 系统集成状态提示**：补「后台运行（电池优化白名单）」与「系统锁定」的状态徽标、说明与跳转入口；新手引导第 2 步文案同步提示到「高级 → 系统集成」；三语文案。
- **设置页手柄焦点环**：整行设置项的焦点环改为画在行外侧并留间隙，不再贴住或压住行首文字、滑轨与尾部开关（修 ID-126；开关行与滑杆行同口径，调节态仍加粗）。
- **致谢**：公开 README / CREDITS 补 `Moo_ningning` 致谢（关于页随 2.1.0 关于页改版补）。
- **演示素材与许可**：公开 README 中英新增「演示素材 / Demo assets」段，后续 README 配图与功能演示统一使用开源自制游戏（MORDOBOY GBA、Super Tilt Bro.、Miniplanets，SFC 补位 Unarmed）；CREDITS / NOTICE 同步署名与许可，不随 APK 分发游戏本体。
- **其它**：锁屏按键反馈细节补齐（按手测回填）。

## 三、门禁实测

固定门禁（离线 `assembleDebug testDebugUnitTest lintDebug` + 字符串校验）exit 0（HEAD `769c402`，证据 `产出\咚咚解锁-2.0.1发布-20261227\evidence\gate-build.log`）：

- **238 单测 / 0 failed / 0 skipped**
- **lint 0 error / 16 warning**
- **check-strings OK（323 strings × 3 locales）**
- debug APK：**14,504,511 B**，SHA-256 `75bf5734e2fa6c4cc253cd796dd507c006a0a0493321837a69465f9df5571e65`
- debug 包 `aapt2 dump badging`：`versionName='2.0.1'`、`versionCode='20001'`（debug 包带 `application-debuggable`，仅供测试）

## 四、正式构建与产物

- 环境：离线 `gradle assembleRelease`（JDK 17 / Gradle 9.3.1 / Android SDK 36 / build-tools 36.0.0），未联网、未刷新依赖。
- 构建产物由同一把正式 keystore、同一 alias 经 build-tools 36.0.0 `apksigner sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true` 重签，随后 `zipalign -c -p 4` 通过。

### 交付物

| 项 | 值 |
|---|---|
| 文件 | `DongDongUnlock-2.0.1.apk` |
| 版本 | **2.0.1 / 20001**（`minSdk 26`、`targetSdk 36`、`application-label: 咚咚解锁`） |
| 字节数 | **10,547,838 B** |
| SHA-256 | `47014869cd40b1175aff4ebd4efd77392976ab06f5565c920e7462f129409c9c` |
| debuggable | 无（`aapt2 dump badging` 无 `application-debuggable`；安装后 `pkgFlags` 无 `DEBUGGABLE`） |
| 签名校验 | `apksigner verify --verbose --print-certs`：**Verifies**；v1 `false`、**v2 `true`**、**v3 `true`**、1 signer |
| 签名证书 DN | `CN=DongDongUnlock, OU=Release, O=DongDong, L=Local, ST=Local, C=CN` |
| 证书 SHA-256 | `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a` |
| 证书 SHA-1 / MD5 | `feb9496678c46349c53d5dbeab8df28862103787` / `01438504019a1e727b217550fd4c2fee` |
| 公钥 SHA-256 | `3bed8c459461fa9b2083413f5483f4500b9ef15e040f27cccc19271cb31e5c06` |
| 密钥算法 | RSA 2048 |

同目录随附 `DongDongUnlock-2.0.1.apk.sha256` 与 `.apk.idsig`（v4 sidecar，非安装必需）。

## 五、安装与升级

- 2.0.0 / 1.9.9 或更早正式版：直接 `adb install -r DongDongUnlock-2.0.1.apk` 覆盖升级，保留原设置、引导完成状态与媒体目录配置。
- 旧测试包 / debug 签名包：先卸载再安装（跨签名，不保留旧数据）。
- 引导完成状态、按键映射、语言、主题、诊断日志开关与媒体收藏可通过「高级 → 备份与诊断」导出/恢复。
- vivo 设备安装未知来源 APK 时若系统弹出安全守护提示，按系统提示允许本次安装。

## 六、验收结论与遗留

- **门禁与正式包**：见上；KPA、477V、一加3、vivo 四台在线正式签名设备均安装同一正式包，核对 `versionName=2.0.1` / `versionCode=20001` / 签名 `[d762face] version:3` / `pkgFlags` 无 `DEBUGGABLE` / 机内 `base.apk` SHA-256 与交付物一致；`firstInstallTime` 保持原值（同签名覆盖，未清数据）。KPA2 为 debug 签名测试机（2.0.0 DEBUGGABLE），已用同签名 2.0.1 debug 包更新；跨签名正式包需卸载清数据，未刷。
- **ID-126 真机复现与修复**：KPA 2.0.0 正式包深色中文下，手柄焦点落到「24 小时制」开关行时，焦点环内描边压住行首「24」与副标题首字（同根因 SliderRow 环贴住滑轨两端）；2.0.1 改为焦点环外置、留 1.5dp 间隙、2dp 描边（不占布局、不改对齐）。2.0.1 正式包 KPA 深色中文（开关行 / 滑杆行）与 KPA2 浅色中文（debug 包）截图复核：环与文字、滑轨、开关之间均有可见间隙，无压边（证据 `evidence\id126\`）。
- **性能红线（AOT 正式包，`cmd package compile -m speed -f` → `status=speed`）**：KPA 与 477V 高级页滚动 `measure4.py`（LAUNCH=1、SETTLE=40s、每页 2 轮）与 WO-02 验收的 2.0.0 基线同口径对照：
  - KPA：gfx p50 6/6、p90 8/11、p99 13/12，janky 0/412（0.0%）· 0/411（0.0%）；raw p50 6.58/6.71、p90 7.62/7.71（2.0.0 基线 p50 6/6、p90 11/8、p99 13/13，janky 0.24%）。
  - 477V：gfx p50 5/5、p90 9/9、p99 11/11，janky 7/735（0.95%）· 8/709（1.13%）；raw p50 6.15/6.28、p90 9.75/9.49（2.0.0 基线 p50 5/5、p90 9/9、p99 11/11，janky 1.23%/0.85%）。
  - 结论：两机与改前处于同一噪声范围、无变差；477V p90 仍高于 8.33ms 单帧预算，为已知历史遗留。测后编译状态恢复 verify、无障碍服务按原值还原。
- **2.0.1 前置验收**：WO-01 默认值与发布口径（KPA2 新默认值）、WO-02 系统集成三种状态与引导第②步（KPA / 477V / vivo）、WO-03 演示素材选型与公开文档、WO-04 视觉可行性调研均已验收通过；实体手柄震动反馈复验已通过（手测回填项；细节见 HANDOFF，不在公开文档展开）。
- **未验 / 遗留**：
  - 实体手柄三击 START 启动游戏整链手感未单独文字确认（触发逻辑、▶ 与虚拟机构已验）。
  - vivo 真实系统横屏旋转未测（`wm size` 模拟）；1:1 已按用户 2026-12-27 回填改以模拟器 720×720@240dpi 为准，实机不再看。
  - KPA2 正式包（跨签名）未刷，待需要时另行批准；当前为 2.0.1 debug 包。
  - 477V（1280×960@120Hz）设置页滚动 p90 高于单帧预算为历史遗留。
  - 启动游戏为测试性 / 实验性功能，验证有限。

## 七、GitHub 公开库同步记录

- 公开库：`yyrocg-afk/DongDongUnlock`（独立源码快照树，非本仓库历史）
- 公开库 `main` 提交：`816aef1524ce53b96cb21d35ad9be21878f7e5ef`（在 `332cb46` 之上，`release: 2.0.1 / 20001`，16 文件 +473/−70；同步 2.0.1 源码、3 语文案、测试、README 中英、CREDITS、NOTICE 与本文档）
- tag：`v2.0.1` → `816aef1524ce53b96cb21d35ad9be21878f7e5ef`
- Release：`v2.0.1` —— https://github.com/yyrocg-afk/DongDongUnlock/releases/tag/v2.0.1 （已发布，非 draft、非 prerelease、Latest，2026-12-27 12:33 北京时间，标题「咚咚解锁 2.0.1」，body 为 `公开发布\发布说明-2.0.1.md`）
- 资产：`DongDongUnlock-2.0.1.apk`（10,547,838 B，GitHub 摘要 `sha256:47014869cd40b1175aff4ebd4efd77392976ab06f5565c920e7462f129409c9c`）、`DongDongUnlock-2.0.1.apk.sha256`（91 B）；两者 `state=uploaded`。
- 旧 Release `v2.0.0`（tag `94f7dbc…`）与 `v1.9.9`（tag `4460672…`）未改动；公开库历史未 force 改写。

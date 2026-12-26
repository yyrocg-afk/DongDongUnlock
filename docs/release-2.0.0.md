# 2.0.0 / 20000 版本说明（正式稳定版 · 含测试性启动游戏）

> 日期：2026-12-26
> 分支：`main`
> 包名：`com.dongdong.unlock` ｜ `minSdk 26` / `targetSdk 36` / `compileSdk 36`

## 一、发布决定

- 版本号升至 **2.0.0 / 20000**：`app/build.gradle` 的 `releaseVersionName` / `releaseVersionCode` 默认值改为 `2.0.0` / `20000`（环境变量覆盖逻辑保留），关于页版本兜底字面量同步为 `2.0.0`。
- **正式签名**：沿用 1.9.9 的同一把 release keystore（RSA 2048，v2 + v3；证书 SHA-256 `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a`）。签名由本机 `local.properties` 注入，本文件不记录口令与 keystore 路径；`app/build.gradle` 的签名读取机制未改。
- **混淆/压缩**：保持 `minifyEnabled false`，未启用 R8 / `shrinkResources`；`applicationId` / `targetSdk` / `minSdk` 未改。
- **启动游戏以测试性 / 实验性功能进入正式包**：默认开启，可在「高级 → 实验性」关闭；公开材料（README、发布说明、Release notes）统一标注「测试性 / 实验性」，不写成稳定功能，实验性选项单独成卡。
- **升级策略**：同签名（1.9.9 正式版 → 2.0.0）直接覆盖安装并保留设置与引导完成状态；不同签名的旧测试包 / debug 包需先卸载再安装（不保留数据）。

## 二、本版内容

相对 1.9.9 / 10909，本版合入 2.0.0 版本线：

### 2.1 启动游戏（测试性 / 实验性）

- 新增「高级 → 实验性 → 三击 START 启动游戏」开关（默认开启，可在「高级 → 实验性」关闭）。
- 仅当锁屏轮播**停在可启动的游戏画面**且本次三击使用的按键是 **START** 时，尝试启动对应游戏（当前面向 ES-DE 索引到的 GBA 画面，经 RetroArch 启动）；其它按键仍按原样解锁到桌面。
- 启动过渡垫在 RetroArch 真实首帧前保持锁屏不透明；启动失败给出提示且不阻断解锁/锁屏。
- 可启动帧判定基于纯数据 ROM 映射索引（含外置 SD 的 ES-DE ROM 根）；启动提示贴底并低频忽隐忽现；▶ 仅在可启动帧且按 START 时显示。
- 该功能为**测试性 / 实验性**，验证有限，欢迎反馈。

### 2.2 其它更新

- **ES-DE 中文游戏名**：读取 ES-DE `gamelist.xml`，锁屏信息行优先显示中文游戏名；扫描时后台补名。
- **预设默认值调整**：媒体默认播放视频、左右下角默认不显示、模糊背景填充默认开启、过渡动画默认标准档、封面停留时间与锁屏出现延迟默认 5 秒；四角道具缩放范围放宽到 50–200%。
- **设置页 / 观感调整**：四角格子去角标并放大显示；「系统集成」的服务状态徽标移到标题右侧；3D 盒道具放大、背景提亮；实验性选项（三击 START 启动游戏）单独成卡。
- **备份恢复补全**：备份 zip 格式升级到 format 2，新增新手引导完成状态、手柄按键映射（原始键值）、语言、主题、诊断日志开关和媒体收藏；导入旧备份时缺少的项保持当前设置不变，不阻断原有设置恢复。
- **其它**：锁屏热路径减少重复设置加载；后台媒体扫描降低优先级。

## 三、门禁实测

固定门禁（离线 `assembleDebug testDebugUnitTest lintDebug` + 字符串校验）exit 0：

- **230 单测 / 0 failed / 0 skipped**
- **lint 0 error / 16 warning**
- **check-strings OK（315 strings × 3 locales）**
- debug APK：**14,500,619 B**，SHA-256 `3f179c3aa3ef6cdfacc6b163bc789de1dddd7e00033d9a58d3b30fe994b7be00`
- debug 包 `aapt2 dump badging`：`versionName='2.0.0'`、`versionCode='20000'`（debug 包带 `application-debuggable`，仅供测试）

## 四、正式构建与产物

- 环境：离线 `gradle assembleRelease`（JDK 17 / Gradle 9.3.1 / Android SDK 36 / build-tools 36.0.0），未联网、未刷新依赖。
- 构建产物由同一把正式 keystore、同一 alias 经 build-tools 36.0.0 `apksigner sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true` 重签，随后 `zipalign -c -p 4` 通过。

### 交付物

| 项 | 值 |
|---|---|
| 文件 | `DongDongUnlock-2.0.0.apk` |
| 版本 | **2.0.0 / 20000**（`minSdk 26`、`targetSdk 36`、`application-label: 咚咚解锁`） |
| 字节数 | **10,527,358 B** |
| SHA-256 | `98de5852887f180867801a5faaa3c68b39638f46a15dbb80c506d74904c2d2a9` |
| debuggable | 无（`aapt2 dump badging` 无 `application-debuggable`；安装后 `pkgFlags` 无 `DEBUGGABLE`） |
| 签名校验 | `apksigner verify --verbose --print-certs`：**Verifies**；v1 `false`、**v2 `true`**、**v3 `true`**、1 signer |
| 签名证书 DN | `CN=DongDongUnlock, OU=Release, O=DongDong, L=Local, ST=Local, C=CN` |
| 证书 SHA-256 | `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a` |
| 证书 SHA-1 / MD5 | `feb9496678c46349c53d5dbeab8df28862103787` / `01438504019a1e727b217550fd4c2fee` |
| 公钥 SHA-256 | `3bed8c459461fa9b2083413f5483f4500b9ef15e040f27cccc19271cb31e5c06` |
| 密钥算法 | RSA 2048 |

同目录随附 `DongDongUnlock-2.0.0.apk.sha256` 与 `.apk.idsig`（v4 sidecar，非安装必需）。

## 五、安装与升级

- 1.9.9 或更早正式版：直接 `adb install -r DongDongUnlock-2.0.0.apk` 覆盖升级，保留原设置、引导完成状态与媒体目录配置（实测升级后不重走引导，非默认设置保留）。
- 旧测试包 / debug 签名包：先卸载再安装（跨签名，不保留旧数据）。
- 引导完成状态、按键映射、语言、主题、诊断日志开关与媒体收藏可通过「高级 → 备份与诊断」导出/恢复；实测 2.0.0 正式包导出 → 另一台全新安装导入 → 再导出逐项一致。
- vivo 设备安装未知来源 APK 时若系统弹出安全守护提示，按系统提示允许本次安装。

## 六、测试性功能说明（启动游戏）

「三击 START 启动游戏」为**测试性 / 实验性**功能，默认开启，可在「高级 → 实验性 → 三击 START 启动游戏」关闭：

- 触发条件：锁屏轮播停在可启动的游戏画面，且本次三击使用的按键为 START。
- 当前范围：ES-DE 索引到的 GBA 画面，经 RetroArch 启动；其它按键仍解锁到桌面；不在可启动画面时按 START 仅正常解锁。
- 失败处理：启动失败给出提示，不阻断解锁与锁屏。
- 验证有限，不保证各机型、各游戏都能启动；欢迎通过 GitHub Issues 反馈。

## 七、验收结论与遗留

- **门禁与正式包**：见上；四台在线设备（3:2 掌机、4:3@120Hz 掌机、16:9 手机横屏、20:9 手机竖屏）均安装同一正式包，版本 / 签名 / 非 debuggable 核对一致；另一台 3:2 掌机离线跳过。
- **四机适配**：3:2（960×640）、4:3（1280×960@120Hz）、16:9 手机横屏（1920×1080）与 20:9 手机（1080×2400 竖屏；`wm size 2400x1080` 横屏模拟；`720×720@240dpi` 1:1 兼容模拟）的设置四页、平台筛选 / 角位 / 新手引导浮层均无裁切、重叠或底栏遮挡，可滚到底；中英文与深浅主题正常。20:9 设备横屏与 1:1 为模拟而非原生。
- **锁屏浏览无闪烁门禁**：两台横屏掌机各 8 轮亮灭 + 8 轮媒体轮播（`gate=PASS`，16 张截图全 OK，`black=0`）。
- **性能对照（AOT 正式包）**：设置四页滚动 p50 与改前基线基本持平；KPA（3:2）原始帧 p50 6.5–8.9ms、p90 7.7–11.5ms，卡顿率 ≤0.25%；477V（4:3@120Hz）p50 6.3–7.5ms，p90 9.9–12.9ms，卡顿率约 1.0–1.8%。477V 的 p90 仍高于 8.33ms 单帧预算，属已知历史遗留，未比 1.9.9 显著变差。
- **备份恢复（2.0.0 正式包）**：导出包含引导完成、按键原始键值、语言、主题、诊断日志开关与媒体收藏；在另一台设备导入后英文、深色主题、诊断日志关闭生效，强停重开不再弹出引导，再导出与导入前逐组一致。
- **未验 / 遗留**：
  - 实体手柄真人操作项（三击 START 启动游戏、启动态 ▶ 及锁屏隐藏交互的震动与动画）未做真人实测，目前仅有逻辑单测与代码路径核对。
  - 一加3 冷启动 / gfxinfo 未单独测；KPA2 验收时离线。
  - vivo 真实系统横屏旋转未测（用 `wm size` 模拟）；1:1 为 720×720@240dpi 兼容模拟而非原生 1:1 设备。
  - 477V（1280×960@120Hz）设置页滚动 p90 高于单帧预算为历史遗留。
  - 启动游戏为测试性 / 实验性功能，验证有限。
  - 3:2 掌机上一轮性能测试中曾出现一次系统图形层（libhwui `JankTracker`）原生中断，干净重跑未复现，按平台偶发记录待观察。

## 八、GitHub 公开库同步记录

- 公开库：`yyrocg-afk/DongDongUnlock`（独立源码快照树，非本仓库历史）
- 公开库 `main` 提交：`94f7dbc`（`94f7dbce54aca6865d0b72fe7720d67d4d0e232e`，在公开库 `b0f6fa9` 之上，`release: 2.0.0 / 20000（含测试性启动游戏）`；用户批准后 `git push origin main` 成功 `b0f6fa9..94f7dbc`，同时推送 tag `v2.0.0` → `94f7dbc`）
- Release：`v2.0.0` —— https://github.com/yyrocg-afk/DongDongUnlock/releases/tag/v2.0.0 （已发布，非 draft、非 prerelease、Latest，2026-12-26 17:49 北京时间，标题「咚咚解锁 2.0.0（测试性启动游戏）」，body 为 `公开发布\发布说明-2.0.0.md`）
- 资产：`DongDongUnlock-2.0.0.apk`（10,527,358 B，GitHub 摘要 `sha256:98de5852887f180867801a5faaa3c68b39638f46a15dbb80c506d74904c2d2a9`）、`DongDongUnlock-2.0.0.apk.sha256`（91 B）；两者 `state=uploaded`。
- 旧 Release `v1.9.9`（tag `4460672…`）与 1.9.9 公开快照提交未改动。
- Release 正文经用户手改精简（去掉隐藏交互细节与「测试与验收」小节）；本地 `公开发布\发布说明-2.0.0.md` 已与之同步。公开库其后仅有文档修正提交（`CREDITS` 与本文去掉隐藏交互细节，不含代码与 APK 改动）；为覆盖早期过程记录里的相关字样，公开库 `main` 用 `--force-with-lease` 把这两个文档提交合并改写为单个中性的文档提交，`94f7dbc` 及更早历史与 tag `v2.0.0` 未动；公开库 `main` 头以远端为准。
- 2026-12-27 文档口径同步：公开 `README.md` / `README.en.md` / `CREDITS` / 本文与 Release `v2.0.0` 正文的启动游戏表述由「默认关闭」统一改为「默认开启，可在「高级 → 实验性」关闭」；`README.md` / `README.en.md` / `CREDITS` 补 `Moo_ningning` 致谢；公开源码 zip 随之重建（文件集不变，代码与 APK 未变）。

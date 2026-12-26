# 1.9.9 / 10909 版本说明（正式稳定版）

> 日期：2026-12-23
> 分支：`main`（由 `compose-settings` 快进，原 `video-spike-1.4.0` 保留为历史分支）
> 包名：`com.dongdong.unlock` ｜ `minSdk 26` / `targetSdk 36` / `compileSdk 36`

## 一、发布决定（用户 2026-12-23 拍板）

- **正式签名密钥**：使用用户新生成的正式 release keystore（RSA 2048，PKCS12，alias `dongdong-release`；keystore 由用户本机保管，不进仓库）。本机通过被 `.gitignore` 忽略的 `local.properties` 注入 `RELEASE_STORE_FILE / RELEASE_STORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD` 构建；`app/build.gradle` 的签名读取机制未改。本文件不记录口令与 keystore 路径。
- **旧包数据迁移**：不保留旧测试包数据；四台在线机直接卸载旧测试包（经用户「允许卸载并安装」确认），再安装正式包。KPA2 离线，跳过。
- **混淆/压缩**：保持 `minifyEnabled false`，未启用 `shrinkResources` / R8；`applicationId` 未改。
- **主线与远端**：主线名改回 `main`；`video-spike-1.4.0` 保留不删；已获授权将 `origin/main` 快进到本版提交（不 force、不打 tag）。远端默认分支经 `git ls-remote --symref origin HEAD` 核对已指向 `refs/heads/main`（本地旧的 `origin/HEAD` 缓存曾指向 `origin/video-spike-1.4.0`，以远端为准）。

## 二、本版内容

相对 1.9.8 / 10908，仅合入 1.9.9 收口两张工单，**不增加新功能**：

- **WO-01（`a4c834e`）**：锁屏中央提示文字（`lockText(shadow=true)`）阴影边界被 TextView 自身裁成矩形硬边的修复——改为 `padding(8dp, 5dp, 8dp, 9dp)` 并抽阴影常量，用像素精确的 margin 抵消文本框增高，保持可见字形位置与 4dp/8dp 行距；同时清理零调用者 `showLockOverlayImmediately()`、`STANDARD_REVEAL_TIMING`、`revealTiming()`。
- **WO-02（`a3b0923`）**：工程默认版本升至 `1.9.9 / 10909`（`app/build.gradle` 默认值；环境变量覆盖逻辑保留），关于页版本兜底字面量同步为 `1.9.9`。设置页无性能代码改动、无视觉/布局/交互/文案/焦点语义改动。

## 三、门禁（最终提交前实测）

固定门禁：`pwsh -NoProfile -ExecutionPolicy Bypass -File "D:\DSH Workspace\脚本\构建.ps1"`（离线 `assembleDebug testDebugUnitTest lintDebug` + `tests/check-strings.py`）：

- `BUILD SUCCESSFUL`（exit 0）；**155 单测 / 0 failed / 0 skipped**
- **lint 0 error / 16 warning**
- **check-strings OK（308 strings × 3 locales）**
- debug APK：14,446,911 B，SHA-256 `374ed8a60f9cef2dcdbf78137034757e8a0cf94ba800540652a3e58b97458920`

证据：`产出\咚咚解锁-1.9.9-20261223\wo03-evidence\gate-build.log`。

## 四、正式构建与产物

- 环境：工具链 `D:\tools\android-toolchain`（JDK 17 / Gradle 9.3.1 / build-tools 36.0.0 / SDK 36），**离线** `gradle.bat --offline assembleRelease`（未联网、未 `--refresh-dependencies`）。构建日志：`wo03-evidence\release-build.log`。
- 构建产物 `app/build/outputs/apk/release/app-release.apk`（10,493,146 B）由 AGP 以正式 keystore 签名，`apksigner verify` 显示仅 v2 通过（v3 为 false）。为满足施工单「v2/v3 同时 Verifies」，用同一把正式 keystore、同一 alias，以 build-tools 36.0.0 的 `apksigner sign` 对该产物重签：`--v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true`（不改代码/资源，不改 `build.gradle` 签名机制），随后 `zipalign -c -p 4` 通过。最终交付包随附同目录的 `.apk.idsig`（apksigner 默认生成的 v4 sidecar，91,675 B，非安装必需）。

### 交付物

| 项 | 值 |
|---|---|
| 路径 | `D:\DSH Workspace\产出\咚咚解锁-1.9.9-20261223\咚咚解锁-1.9.9-正式版.apk` |
| 字节数 | **10,490,494 B** |
| SHA-256 | `5d18d15107e72c522f714f929b12c68c528e3ae9e3c1d008d890338e07c2b172` |
| versionName / versionCode | **1.9.9 / 10909**（`minSdk 26`、`targetSdk 36`、`application-label: 咚咚解锁`） |
| debuggable | 无（`aapt2 dump badging` 无 `application-debuggable`；四机 `pkgFlags=[HAS_CODE ALLOW_CLEAR_USER_DATA]`） |
| 签名校验 | `apksigner verify --verbose --print-certs`：**Verifies**；v1 `false`、**v2 `true`**、**v3 `true`**、1 signer |
| 签名证书 DN | `CN=DongDongUnlock, OU=Release, O=DongDong, L=Local, ST=Local, C=CN` |
| 证书 SHA-256 | `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a` |
| 证书 SHA-1 / MD5 | `feb9496678c46349c53d5dbeab8df28862103787` / `01438504019a1e727b217550fd4c2fee` |
| 公钥 SHA-256 | `3bed8c459461fa9b2083413f5483f4500b9ef15e040f27cccc19271cb31e5c06` |
| 密钥算法 | RSA 2048 |

证据：`wo03-evidence\apksigner-verify.txt`、`aapt2-badging.txt`、`release-sha256.txt`、`release-build.log`。

## 五、安装与升级

正式包签名与旧测试包（debug key 签名）不同，不能 `install -r` 覆盖。按用户决定：先卸载四台在线机上的旧测试包（不保留数据），再用

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File "D:\DSH Workspace\脚本\install-all-devices.ps1" -Apk "D:\DSH Workspace\产出\咚咚解锁-1.9.9-20261223\咚咚解锁-1.9.9-正式版.apk"
```

一次安装（vivo 自动走 `脚本\install-phone.ps1`）。装完逐台核对结果（`wo03-evidence\install-verify.txt`）：

| 设备 | serial | lastUpdateTime | versionName/versionCode | pkgFlags 无 DEBUGGABLE |
|---|---|---|---|---|
| KPA 传承灰 | `BW0306G250004752` | 2026-12-23 20:40:45 | 1.9.9 / 10909 | 是（`HAS_CODE ALLOW_CLEAR_USER_DATA`） |
| 477V | `RG477V13494214` | 2026-12-23 20:40:51 | 1.9.9 / 10909 | 是 |
| 一加3 | `90ea56fd` | 2026-12-23 20:40:50 | 1.9.9 / 10909 | 是 |
| vivo V2055A | `9584133552004U4` | 2026-12-23 20:41:05 | 1.9.9 / 10909 | 是 |

四机 `dumpsys package` 签名摘要一致（`signatures:[d762face] version:3`）。KPA2 离线，未安装。旧数据不迁移；后续备份可用应用内「导出备份 / 从备份恢复」。

## 六、验收结论与遗留

四机适配、门禁、安装、锁屏浏览无闪烁门禁均通过；详细矩阵、性能数据、设备状态与限制见 `产出\咚咚解锁-1.9.9-20261223\四机适配性测试报告.md`。

- **未达**：477V（1280×960@120Hz）设置页滚动 p90 11–13ms，超过 8.33ms 单帧预算，且高于 WO-02 摘要基线（p90 5.95–10.03ms）；按单如实记为「未达每帧预算」，不写「流畅无卡顿」。本版未改设置页性能代码，原因未定位（条件差异见报告）。
- **未验**：实体手柄按键/Konami 彩蛋真人操作；KPA2（离线）；一加3 冷启动与 gfxinfo；KPA 六步引导完整走查；vivo 真实系统横屏旋转（OEM 旋转锁定不生效，横屏用 `wm size 2400x1080` 模拟）；vivo 1:1 为 720×720@240dpi 兼容模拟而非原生 1:1 设备。
- **运行/诊断**：正式包诊断日志默认关闭；验收期间在四机 UI 打开过「记录诊断日志」供门禁取证；vivo 测后已关闭，其余三台留在开启状态（见报告「设备收尾状态」）。

# 咚咚解锁 1.9.9 / 10909（正式稳定版）

> 发布日期：2026-12-23
> 包名：`com.dongdong.unlock` ｜ `minSdk 26` / `targetSdk 36` / `compileSdk 36`

## 本版内容

相对 1.9.8 / 10908，本版为收口版本，不增加新功能：

- 修复锁屏中央提示文字（启用阴影时）的下阴影被文本框自身裁成矩形硬边的问题，可见字形位置保持不变。
- 清理零调用的旧代码（`showLockOverlayImmediately()`、`STANDARD_REVEAL_TIMING` 等）。
- 工程默认版本号升至 `1.9.9 / 10909`，关于页版本显示同步。

## 交付物

| 项 | 值 |
|---|---|
| 文件 | `DongDongUnlock-1.9.9.apk` |
| 版本 | 1.9.9 / 10909 |
| 字节数 | 10,490,494 B |
| SHA-256 | `5d18d15107e72c522f714f929b12c68c528e3ae9e3c1d008d890338e07c2b172` |
| 签名 | v2 + v3 通过（RSA 2048，独立发布证书） |
| 签名证书 DN | `CN=DongDongUnlock, OU=Release, O=DongDong, L=Local, ST=Local, C=CN` |
| 签名证书 SHA-256 | `2cc825f136e1edfc20aa43d9b5d80238e040516ffd07d22fa732dc4c08547d4a` |

## 测试与验收

- 单元测试：155 项全部通过；`lintDebug` 0 error / 16 warning。
- 已在多台 Android 掌机与手机上完成安装、锁屏浏览、媒体轮播与适配验收。
- 已知问题：部分 1280×960@120Hz 设备上设置页滚动未完全达到每帧预算，后续版本继续优化。

> 提示：正式版签名与早期测试包不同，旧测试包需先卸载再安装（不保留旧数据）。

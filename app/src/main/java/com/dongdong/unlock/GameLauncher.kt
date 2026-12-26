package com.dongdong.unlock

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent

/**
 * ID-007 R2 首版启动器：GBA → RetroArch。
 *
 * 纯数据部分（核心文件名、完整路径、extras、flags、包优先级）与 Android Intent 构造分开，
 * 便于 JVM 单测；只有 [resolvePackage] / [buildIntent] 碰框架 API。
 */
internal object GameLauncher {
    const val RETROARCH_ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture"
    const val EXTRA_ROM = "ROM"
    const val EXTRA_LIBRETRO = "LIBRETRO"
    const val EXTRA_CONFIGFILE = "CONFIGFILE"
    const val CORE_MGBA = "mgba_libretro_android.so"
    const val FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

    /** 探测顺序固定：普通版 → aarch64 → ra32（KPA 实装为 .aarch64）。 */
    val RETROARCH_PACKAGES = listOf(
        "com.retroarch",
        "com.retroarch.aarch64",
        "com.retroarch.ra32",
    )

    data class LaunchArgs(
        val packageName: String,
        val activity: String,
        val romPath: String,
        val libretroPath: String,
        val configPath: String,
        val flags: Int,
    )

    /** 首版只支持 GBA：ES-DE `gba` 与天马 `GBA` 都用 mGBA 核心。 */
    fun coreFileFor(library: String, system: String): String? = when {
        library == MediaLibrary.LIBRARY_ESDE && system == "gba" -> CORE_MGBA
        library == MediaLibrary.LIBRARY_TIANMA && system == "GBA" -> CORE_MGBA
        else -> null
    }

    // RetroArch 的 launch 契约要求 LIBRETRO 是自身应用数据目录里的完整核心路径（R2 §5.1 实测
    // /data/data/<pkg>/cores 可用）；lint 的 SdCardPath 面向本应用自己的文件，这里目标是另一
    // 应用的私有目录，故只对这一处豁免。
    @SuppressLint("SdCardPath")
    fun corePath(packageName: String, coreFile: String): String =
        "/data/data/$packageName/cores/$coreFile"

    fun configPath(packageName: String): String =
        "/storage/emulated/0/Android/data/$packageName/files/retroarch.cfg"

    fun launchArgs(
        library: String,
        system: String,
        packageName: String,
        romPath: String,
    ): LaunchArgs? {
        if (packageName.isEmpty() || romPath.isEmpty()) return null
        val core = coreFileFor(library, system) ?: return null
        return LaunchArgs(
            packageName = packageName,
            activity = RETROARCH_ACTIVITY,
            romPath = romPath,
            libretroPath = corePath(packageName, core),
            configPath = configPath(packageName),
            flags = FLAGS,
        )
    }

    /** 按 [RETROARCH_PACKAGES] 顺序返回第一个可解析的包；纯逻辑，便于单测顺序。 */
    fun firstResolvable(canResolve: (String) -> Boolean): String? =
        RETROARCH_PACKAGES.firstOrNull(canResolve)

    /** 需要 AndroidManifest 的 `<queries>` 才能在 Android 11+ 看到 RetroArch。 */
    fun resolvePackage(context: Context): String? = firstResolvable { packageName ->
        runCatching {
            context.packageManager.resolveActivity(
                Intent().setClassName(packageName, RETROARCH_ACTIVITY),
                0,
            ) != null
        }.getOrDefault(false)
    }

    fun buildIntent(args: LaunchArgs): Intent = Intent().apply {
        setClassName(args.packageName, args.activity)
        putExtra(EXTRA_ROM, args.romPath)
        putExtra(EXTRA_LIBRETRO, args.libretroPath)
        putExtra(EXTRA_CONFIGFILE, args.configPath)
        flags = args.flags
    }
}

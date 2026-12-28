package com.dongdong.unlock.compose

import android.content.Intent
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.dongdong.unlock.Diag
import com.dongdong.unlock.LockAppearance
import com.dongdong.unlock.LockAppearanceSettings
import com.dongdong.unlock.LockBehaviorSettings
import com.dongdong.unlock.AppLanguage
import com.dongdong.unlock.KeyMapping
import com.dongdong.unlock.MediaClipStore
import com.dongdong.unlock.MediaLibrary
import com.dongdong.unlock.MediaRootPicker
import com.dongdong.unlock.MediaScanManifest
import com.dongdong.unlock.MediaScreensaverSettingsStore
import com.dongdong.unlock.R
import com.dongdong.unlock.SettingsBackup
import com.dongdong.unlock.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compose 版设置页的实验入口，只在 debug 变体注册。旧 MainActivity 与锁屏逻辑保持原样。
 */
class ComposeSettingsActivity : ComponentActivity() {
    private lateinit var appearanceState: MutableState<LockAppearance>
    private lateinit var onboarding: OnboardingController
    private var pendingBackup: SettingsBackup.BackgroundBlob? = null
    private var pendingMediaTarget: String = MediaLibrary.LIBRARY_ESDE
    // debug-only 深链（ID-198）：非 debuggable 包这两个值永远是 null / 0，不读 intent、不改行为。
    private val deepLinkTarget = mutableStateOf<DebugDeepLink.Goto?>(null)
    private var deepLinkSerial by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) applyDebugIntent(intent)
        applyHighRefreshRate()
        appearanceState = mutableStateOf(LockAppearanceSettings.load(this))
        onboarding = OnboardingController(this)
        val dark = ThemeMode.isDarkNow(this)
        val canvas = if (dark) 0xFF0D1117.toInt() else 0xFFF3F6FA.toInt()
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(canvas),
        )
        window.statusBarColor = canvas
        window.navigationBarColor = canvas
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) {
            0
        } else {
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }

        if (savedInstanceState == null && !KeyMapping.isOnboardingDone(this)) {
            onboarding.start(0)
        }

        setContentView(
            ComposeView(this).apply {
                setContent {
                    DongDongTheme(dark = dark) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ComposeSettingsApp(
                                appearance = appearanceState.value,
                                onUpdate = ::updateAppearance,
                                onPickBackgroundImage = ::pickBackgroundImage,
                                onRemoveBackgroundImage = ::removeBackgroundImage,
                                onBackgroundColor = { color ->
                                    this@ComposeSettingsActivity.setBackgroundColor(color, custom = false)
                                },
                                onCustomBackgroundColor = { color ->
                                    this@ComposeSettingsActivity.setBackgroundColor(color, custom = true)
                                },
                                onResetAppearance = ::resetAppearance,
                                onOpenWizard = ::startWizard,
                                onChangeMediaRoot = ::changeMediaRoot,
                                onExportBackup = ::exportBackup,
                                onImportBackup = ::confirmImportBackup,
                                onExportDiagnostics = ::exportDiagnostics,
                                onAppearanceReload = {
                                    appearanceState.value = LockAppearanceSettings.load(this@ComposeSettingsActivity)
                                },
                                initialTab = deepLinkTarget.value?.tab ?: SettingsTab.APPEARANCE,
                                debugGoto = deepLinkTarget.value,
                                debugGotoSerial = deepLinkSerial,
                            )
                            OnboardingOverlay(
                                controller = onboarding,
                                onChooseMediaRoot = ::changeMediaRoot,
                            )
                            // 轻提示浮在内容与向导之上；它不可聚焦，不会抢手柄焦点。
                            LightToastHost()
                        }
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        // 从系统无障碍设置返回时服务可能刚开，重读一次状态。
        onboarding.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyDebugIntent(intent)
    }

    /**
     * debug-only 深链（ID-198）：只在 debuggable 包生效；正式包 / 非调试包直接返回，不读 extra。
     *   --es dd_goto <设置条目 key>：切到所在 Tab 并把对应卡片滚进视口（映射见 [DebugDeepLink]）
     *   --ez dd_diag true|false   ：切「记录诊断日志」开关并轻提示
     */
    private fun applyDebugIntent(intent: Intent?) {
        if (intent == null) return
        if (!DebugDeepLink.isDebuggable(applicationInfo.flags)) return
        val gotoKey = intent.getStringExtra(DebugDeepLink.EXTRA_GOTO)
        val diag = if (intent.hasExtra(DebugDeepLink.EXTRA_DIAG)) {
            intent.getBooleanExtra(DebugDeepLink.EXTRA_DIAG, false)
        } else {
            null
        }
        if (gotoKey.isNullOrBlank() && diag == null) return
        // debug 包里服务没开时 Diag 还没 install；先装上，深链的 diag 日志才落得出来
        Diag.install(this)
        Diag.i("deeplink", "apply goto=${gotoKey.orEmpty()} diag=$diag")
        if (!gotoKey.isNullOrBlank()) {
            val target = DebugDeepLink.resolveGoto(gotoKey)
            if (target != null) {
                deepLinkTarget.value = target
                deepLinkSerial++
            }
        }
        if (diag != null) {
            Diag.setEnabled(this, diag)
            lightToastDone(R.string.log_enabled_title)
        }
    }

    /**
     * 向系统声明这个窗口偏好高刷新率（面板有 120Hz 才生效，60Hz 机型自动落回 60）。
     * 不声明时系统按 60Hz 出帧，120Hz 手机滑设置页会一直停在 60fps。
     */
    private fun applyHighRefreshRate() {
        @Suppress("DEPRECATION")
        runCatching {
            window.attributes = window.attributes.apply { preferredRefreshRate = 120f }
        }
    }

    private fun updateAppearance(block: (android.content.Context) -> Unit) {
        block(this)
        appearanceState.value = LockAppearanceSettings.load(this)
    }

    private fun setBackgroundColor(color: Int, custom: Boolean) {
        val hadImage = appearanceState.value.backgroundImageUri != null
        if (hadImage) {
            appearanceState.value.backgroundImageUri?.let(::releaseImagePermission)
            LockAppearanceSettings.setBackgroundImageUri(this, null)
            lightToast(R.string.background_color_replaces_image)
        }
        LockAppearanceSettings.setBackgroundColor(this, color, custom)
        appearanceState.value = LockAppearanceSettings.load(this)
    }

    private fun pickBackgroundImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_PICK_IMAGE)
    }

    private fun removeBackgroundImage() {
        appearanceState.value.backgroundImageUri?.let(::releaseImagePermission)
        LockAppearanceSettings.setBackgroundImageUri(this, null)
        appearanceState.value = LockAppearanceSettings.load(this)
    }

    private fun resetAppearance() {
        appearanceState.value.backgroundImageUri?.let(::releaseImagePermission)
        LockAppearanceSettings.reset(this)
        LockBehaviorSettings.setScreenOffSeconds(
            this,
            LockBehaviorSettings.DEFAULT_SCREEN_OFF_SECONDS,
        )
        appearanceState.value = LockAppearanceSettings.load(this)
        lightToastDone(R.string.appearance_restored)
    }

    private fun startWizard(step: Int) {
        onboarding.start(step)
    }

    private fun changeMediaRoot(target: String) {
        val settings = MediaScreensaverSettingsStore.load(this)
        val current = if (target == MediaLibrary.LIBRARY_TIANMA) {
            settings.tianmaRootDirectory
        } else {
            settings.rootDirectory
        }
        pendingMediaTarget = target
        runCatching { MediaRootPicker.launch(this, current) }
            .onFailure { lightToast(R.string.media_root_error) }
    }

    private fun exportBackup() {
        val backgroundUri = appearanceState.value.backgroundImageUri
        if (backgroundUri == null) {
            launchCreateBackup(null)
            return
        }
        Thread {
            val blob = SettingsBackup.readBackground(this, backgroundUri)
            runOnUiThread {
                if (blob == null) {
                    launchCreateBackup(null)
                } else if (blob.bytes.size > SettingsBackup.WARN_BACKGROUND_BYTES) {
                    val size = android.text.format.Formatter.formatShortFileSize(
                        this,
                        blob.bytes.size.toLong(),
                    )
                    android.app.AlertDialog.Builder(this)
                        .setTitle(R.string.backup_large_title)
                        .setMessage(getString(R.string.backup_large_message, size))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.backup_continue) { _, _ ->
                            launchCreateBackup(blob)
                        }
                        .show()
                } else {
                    launchCreateBackup(blob)
                }
            }
        }.start()
    }

    private fun launchCreateBackup(blob: SettingsBackup.BackgroundBlob?) {
        pendingBackup = blob
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(
                Intent.EXTRA_TITLE,
                "dongdong-backup-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(Date()) + ".zip",
            )
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, downloadFolderUri())
        }
        runCatching { startActivityForResult(intent, REQUEST_CREATE_BACKUP) }
            .onFailure { lightToast(R.string.backup_export_error) }
    }

    private fun confirmImportBackup() {
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.backup_restore_confirm_title)
            .setMessage(R.string.backup_restore_confirm_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.backup_restore_action) { _, _ -> launchImportBackup() }
            .show()
    }

    private fun launchImportBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"),
            )
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, downloadFolderUri())
        }
        runCatching { startActivityForResult(intent, REQUEST_OPEN_BACKUP) }
            .onFailure { lightToast(R.string.backup_restore_error) }
    }

    private fun exportDiagnostics() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TITLE,
                "dongdong-diag-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
                    .format(Date()) + ".txt",
            )
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, downloadFolderUri())
        }
        runCatching { startActivityForResult(intent, REQUEST_DIAG_EXPORT) }
            .onFailure { lightToast(R.string.diag_export_error) }
    }

    private fun writeDiagnostics(target: Uri) {
        val text = buildDiagnosticsText()
        val bytes = text.toByteArray(Charsets.UTF_8)
        val written = runCatching {
            var stream: java.io.OutputStream? = null
            for (mode in arrayOf("rwt", "wt", "w")) {
                stream = runCatching { contentResolver.openOutputStream(target, mode) }.getOrNull()
                if (stream != null) break
            }
            if (stream == null) stream = contentResolver.openOutputStream(target)
            stream?.use { it.write(bytes) }
            stream != null
        }.getOrDefault(false)
        if (written) {
            lightToastDone(R.string.diag_export_done)
        } else {
            lightToast(R.string.diag_export_error)
        }
    }

    private fun buildDiagnosticsText(): String {
        val builder = StringBuilder()
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        builder.append("DongDong Unlock diagnostics\n")
        builder.append("version=").append(version).append('\n')
        builder.append("device=").append(android.os.Build.MANUFACTURER).append(' ')
            .append(android.os.Build.MODEL).append('\n')
        // 1.9.8 (A3): some handhelds report Build.MODEL = "unknown"; brand/build/screen give the
        // report enough identity to tell two machines apart.
        builder.append("brand=").append(android.os.Build.BRAND)
            .append(" (device=").append(android.os.Build.DEVICE).append(")\n")
        builder.append("build=").append(android.os.Build.DISPLAY)
            .append(" (id=").append(android.os.Build.ID).append(")\n")
        builder.append("android=").append(android.os.Build.VERSION.RELEASE)
            .append(" (").append(android.os.Build.VERSION.SDK_INT).append(")\n")
        @Suppress("DEPRECATION")
        val metrics = android.util.DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }
        val density = if (metrics.density > 0f) metrics.density else 1f
        val densityText = if (density == density.toInt().toFloat()) {
            density.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", density)
        }
        builder.append("screen=").append(metrics.widthPixels).append('x')
            .append(metrics.heightPixels).append(" @").append(densityText).append('x')
            .append(" (").append(metrics.densityDpi).append("dpi, ")
            .append(Math.round(metrics.widthPixels / density)).append('x')
            .append(Math.round(metrics.heightPixels / density)).append("dp)\n")
        builder.append("generated=").append(stamp).append('\n')
        builder.append("log_enabled=").append(com.dongdong.unlock.Diag.enabled).append('\n')
        builder.append("\n== flash_diag (last wake verdicts) ==\n")
        getSharedPreferences("flash_diag", MODE_PRIVATE).getString("cycles", "")
            .orEmpty()
            .split(';')
            .filter { it.isNotBlank() }
            .forEach { builder.append(it).append('\n') }
        builder.append("\n== flash_trace (last wakes, frame samples) ==\n")
        getSharedPreferences("flash_trace", MODE_PRIVATE).getString("last", "")
            .orEmpty()
            .split("||")
            .filter { it.isNotBlank() }
            .forEach { builder.append(it).append('\n') }
        builder.append("\n== session log (last ")
            .append(com.dongdong.unlock.Diag.snapshot().size).append(") ==\n")
        com.dongdong.unlock.Diag.snapshot().forEach { builder.append(it).append('\n') }
        return builder.toString()
    }

    private fun downloadFolderUri(): Uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents",
        "primary:Download",
    )

    private fun releaseImagePermission(raw: String) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                Uri.parse(raw),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQUEST_PICK_IMAGE -> {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                LockAppearanceSettings.setBackgroundImageUri(this, uri.toString())
                appearanceState.value = LockAppearanceSettings.load(this)
            }
            REQUEST_CREATE_BACKUP -> Thread {
                val ok = runCatching {
                    SettingsBackup.write(this, uri, pendingBackup)
                }.isSuccess
                runOnUiThread {
                    if (ok) {
                        lightToastDone(R.string.backup_export_done)
                    } else {
                        lightToast(R.string.backup_export_error)
                    }
                }
            }.start()
            REQUEST_OPEN_BACKUP -> Thread {
                val summary = runCatching { SettingsBackup.restore(this, uri) }.getOrNull()
                runOnUiThread {
                    if (summary == null) {
                        lightToast(R.string.backup_restore_error)
                    } else {
                        lightToastDone(
                            if (summary.backgroundRestored) {
                                R.string.backup_restore_done_with_image
                            } else {
                                R.string.backup_restore_done
                            },
                        )
                        recreate()
                    }
                }
            }.start()
            REQUEST_DIAG_EXPORT -> writeDiagnostics(uri)
            MediaRootPicker.REQUEST -> {
                val dir = MediaRootPicker.resolve(uri)
                if (dir == null || !dir.isDirectory) {
                    lightToast(R.string.media_root_invalid)
                } else {
                    val tianma = pendingMediaTarget == MediaLibrary.LIBRARY_TIANMA
                    val check = if (tianma) MediaLibrary.looksLikeTianma(dir) else MediaLibrary.looksLikeEsde(dir)
                    if (!check.ok) {
                        lightToast(
                            if (tianma) R.string.media_scan_bad_tianma else R.string.media_scan_bad_esde,
                        )
                    } else {
                        if (tianma) {
                            MediaScreensaverSettingsStore.setTianmaRoot(this, dir.absolutePath)
                        } else {
                            MediaScreensaverSettingsStore.setMediaRoot(this, dir.absolutePath)
                        }
                        java.io.File(filesDir, MediaClipStore.SNAPSHOT_FILE_NAME).delete()
                        MediaScanManifest.file(filesDir).delete()
                        lightToastDone(
                            if (tianma) R.string.media_scan_ok_tianma else R.string.media_scan_ok_esde,
                            check.platformCount,
                        )
                        // 向导里选目录不能 recreate：会把向导状态一起清掉，退回第 1 步。
                        if (onboarding.visible) {
                            onboarding.refresh()
                        } else {
                            recreate()
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val REQUEST_PICK_IMAGE = 7011
        const val REQUEST_CREATE_BACKUP = 7012
        const val REQUEST_OPEN_BACKUP = 7013
        const val REQUEST_DIAG_EXPORT = 7014
    }
}

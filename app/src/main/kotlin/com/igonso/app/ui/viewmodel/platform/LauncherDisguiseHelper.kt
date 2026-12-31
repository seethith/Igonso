package com.igonso.app.ui.viewmodel.platform

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.igonso.app.R

enum class IgonsoLauncherDisguise(
    val id: String,
    val label: String,
    val appNamePreview: String,
    val subtitle: String,
    val aliasClassName: String,
    @DrawableRes val previewDrawableRes: Int,
) {
    DEFAULT(
        id = "default",
        label = "默认 Igonso",
        appNamePreview = "Igonso",
        subtitle = "原始纯黑 OLED 图标与名称",
        aliasClassName = "com.igonso.app.MainActivityDefault",
        previewDrawableRes = R.drawable.ic_launcher_artwork,
    ),
    NOTES(
        id = "notes",
        label = "极简笔记",
        appNamePreview = "笔记",
        subtitle = "低调笔记图标，桌面名称显示为「笔记」",
        aliasClassName = "com.igonso.app.MainActivityNotes",
        previewDrawableRes = R.drawable.ic_disguise_notes,
    ),
    CALCULATOR(
        id = "calculator",
        label = "科学计算器",
        appNamePreview = "计算器",
        subtitle = "暗色计算器图标，桌面名称显示为「计算器」",
        aliasClassName = "com.igonso.app.MainActivityCalculator",
        previewDrawableRes = R.drawable.ic_disguise_calculator,
    ),
    MONO(
        id = "mono",
        label = "纯黑图库",
        appNamePreview = "图库",
        subtitle = "无文字极简几何图标，桌面名称显示为「图库」",
        aliasClassName = "com.igonso.app.MainActivityMono",
        previewDrawableRes = R.drawable.ic_disguise_mono,
    );

    companion object {
        fun current(context: Context): IgonsoLauncherDisguise {
            val pm = context.packageManager
            val pkg = context.packageName
            return entries.firstOrNull { disguise ->
                val state = pm.getComponentEnabledSetting(ComponentName(pkg, disguise.aliasClassName))
                when (state) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> disguise == DEFAULT
                    else -> false
                }
            } ?: DEFAULT
        }

        fun apply(context: Context, target: IgonsoLauncherDisguise) {
            val pm = context.packageManager
            val pkg = context.packageName
            // Always enable target FIRST so Android launcher never loses the entry point!
            pm.setComponentEnabledSetting(
                ComponentName(pkg, target.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.forEach { other ->
                if (other != target) {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, other.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
    }
}

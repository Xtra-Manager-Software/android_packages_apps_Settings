/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.ios

import android.app.settings.SettingsEnums
import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.settings.R
import com.android.settings.Utils
import com.android.settings.dashboard.DashboardFragment
import com.android.settings.ios.compose.GlassSliderRow
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settings.spa.preference.ComposePreference
import com.android.settingslib.search.SearchIndexable
import kotlin.math.roundToInt
import lineageos.providers.LineageSettings

private object IosStatusBarUtils {
    const val KEY_STATUS_STYLE = "henshin_status_style"
    const val STYLE_HENSHIN = 0
    const val STYLE_IOS = 1

    const val KEY_COLORED_NOTIF = "henshin_sb_colored_notifs"
    const val KEY_DUAL_BAR = "henshin_sb_dual_bar"
    const val KEY_UNIFIED_CLUSTER = "henshin_sb_unified_cluster"
    const val KEY_DUAL_ROW2_HEIGHT_DP = "henshin_sb_row2_height_dp"
    const val KEY_HEIGHT_OFFSET_DP = "henshin_sb_height_offset_dp"
    const val KEY_SIDE_PADDING_DP = "henshin_sb_padding_side_dp"
    const val KEY_TOP_OFFSET_DP = "henshin_sb_padding_top_dp"
    const val KEY_SYSTEM_ICON_SPACING_DP = "henshin_sb_icon_spacing_dp"
    const val KEY_NOTIF_ICON_SPACING_DP = "henshin_sb_notif_spacing_dp"

    const val USE_STYLE_SIDE_PADDING = -1
    const val DEFAULT_ROW2_HEIGHT_DP = 22

    const val KEY_ICON_BLACKLIST = "icon_blacklist"
    const val KEY_CLOCK_SECONDS = "clock_seconds"

    const val CLOCK_POSITION_CENTER = 1
    const val CLOCK_POSITION_LEFT = 2
    const val BATTERY_STYLE_TEXT = 2
    const val QS_SLIDER_HIDDEN = 0

    fun isRtl(context: Context): Boolean =
        context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    fun hasCenteredCutout(context: Context): Boolean {
        val wm = context.getSystemService(WindowManager::class.java) ?: return false
        val metrics = wm.currentWindowMetrics
        val cutout = metrics.windowInsets.displayCutout ?: return false
        val centerX = metrics.bounds.width() / 2
        return cutout.boundingRectTop.let {
            !it.isEmpty && it.left <= centerX && it.right >= centerX
        }
    }

    fun statusStyle(resolver: ContentResolver): Int =
        Settings.Secure.getInt(resolver, KEY_STATUS_STYLE, 0)
}

/** Native Settings subscreen replacing LineageParts' StatusBarSettings, styled like Tampilan. */
@SearchIndexable
class IosStatusBarFragment : DashboardFragment() {
    private val styleObserver =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (context != null) refreshState()
            }
        }

    private lateinit var quickPulldown: ListPreference
    private lateinit var clockCategory: PreferenceCategory
    private lateinit var clockPosition: ListPreference
    private lateinit var clockSeconds: SwitchPreferenceCompat
    private lateinit var clockAutoHide: SwitchPreferenceCompat
    private lateinit var clockAmPm: ListPreference
    private lateinit var clockNote: Preference
    private lateinit var batteryCategory: PreferenceCategory
    private lateinit var batteryStyle: ListPreference
    private lateinit var batteryPercent: ListPreference
    private lateinit var batteryNote: Preference
    private lateinit var brightnessSlider: ListPreference
    private lateinit var brightnessPosition: ListPreference
    private lateinit var autoBrightness: SwitchPreferenceCompat
    private lateinit var coloredNotifs: SwitchPreferenceCompat
    private lateinit var dualBar: SwitchPreferenceCompat
    private lateinit var unifiedCluster: ListPreference
    private lateinit var layoutSliders: ComposePreference
    private lateinit var layoutReset: Preference

    private var dualBarEnabledState by mutableStateOf(false)
    private var row2HeightDpState by mutableIntStateOf(IosStatusBarUtils.DEFAULT_ROW2_HEIGHT_DP)
    private var heightOffsetDpState by mutableIntStateOf(0)
    private var sidePaddingDpState by mutableIntStateOf(IosStatusBarUtils.USE_STYLE_SIDE_PADDING)
    private var topOffsetDpState by mutableIntStateOf(0)
    private var systemSpacingDpState by mutableIntStateOf(0)
    private var notifSpacingDpState by mutableIntStateOf(0)
    private var currentStyleState by mutableIntStateOf(IosStatusBarUtils.STYLE_HENSHIN)

    override fun getLogTag() = "IosStatusBar"

    override fun getMetricsCategory() = SettingsEnums.DISPLAY

    override fun getPreferenceScreenResId() = R.xml.ios_status_bar

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        val resolver = requireContext().contentResolver

        quickPulldown = requireNotNull(findPreference("qs_quick_pulldown"))
        clockCategory = requireNotNull(findPreference("ios_status_bar_clock_category"))
        clockPosition = requireNotNull(findPreference("status_bar_clock"))
        clockSeconds = requireNotNull(findPreference(IosStatusBarUtils.KEY_CLOCK_SECONDS))
        clockAutoHide = requireNotNull(findPreference("status_bar_clock_auto_hide"))
        clockAmPm = requireNotNull(findPreference("status_bar_am_pm"))
        clockNote = requireNotNull(findPreference("ios_status_bar_clock_note"))
        batteryCategory = requireNotNull(findPreference("ios_status_bar_battery_category"))
        batteryStyle = requireNotNull(findPreference("status_bar_battery_style"))
        batteryPercent = requireNotNull(findPreference("status_bar_show_battery_percent"))
        batteryNote = requireNotNull(findPreference("ios_status_bar_battery_note"))
        brightnessSlider = requireNotNull(findPreference("qs_show_brightness_slider"))
        brightnessPosition = requireNotNull(findPreference("qs_brightness_slider_position"))
        autoBrightness = requireNotNull(findPreference("qs_show_auto_brightness"))
        coloredNotifs = requireNotNull(findPreference(IosStatusBarUtils.KEY_COLORED_NOTIF))
        dualBar = requireNotNull(findPreference(IosStatusBarUtils.KEY_DUAL_BAR))
        unifiedCluster = requireNotNull(findPreference(IosStatusBarUtils.KEY_UNIFIED_CLUSTER))
        layoutSliders = requireNotNull(findPreference("ios_status_bar_layout_sliders"))
        layoutReset = requireNotNull(findPreference("ios_status_bar_layout_reset"))

        quickPulldown.setSummaryProvider { pref ->
            val value = (pref as ListPreference).value?.toIntOrNull() ?: 0
            val res = pref.context.resources
            when (value) {
                0 -> res.getString(R.string.ios_status_bar_quick_pulldown_off)
                1, 2 -> {
                    val isLeft = (value == 2) xor IosStatusBarUtils.isRtl(pref.context)
                    val side =
                        res.getString(
                            if (isLeft) R.string.ios_status_bar_left
                            else R.string.ios_status_bar_right
                        )
                    res.getString(R.string.ios_status_bar_quick_pulldown_summary, side)
                }
                else -> ""
            }
        }
        quickPulldown.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.System.putInt(
                resolver,
                LineageSettings.System.STATUS_BAR_QUICK_QS_PULLDOWN,
                (newValue as String).toInt(),
            )
            true
        }

        clockPosition.setOnPreferenceChangeListener { _, newValue ->
            val pos = (newValue as String).toInt()
            LineageSettings.System.putInt(resolver, LineageSettings.System.STATUS_BAR_CLOCK, pos)
            updateClockNote(IosStatusBarUtils.statusStyle(resolver), pos)
            true
        }
        clockSeconds.setOnPreferenceChangeListener { _, newValue ->
            Settings.Secure.putInt(
                resolver,
                IosStatusBarUtils.KEY_CLOCK_SECONDS,
                if (newValue as Boolean) 1 else 0,
            )
            true
        }
        clockAutoHide.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.System.putInt(
                resolver,
                LineageSettings.System.STATUS_BAR_CLOCK_AUTO_HIDE,
                if (newValue as Boolean) 1 else 0,
            )
            true
        }
        clockAmPm.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.System.putInt(
                resolver,
                LineageSettings.System.STATUS_BAR_AM_PM,
                (newValue as String).toInt(),
            )
            true
        }

        batteryStyle.setOnPreferenceChangeListener { _, newValue ->
            val style = (newValue as String).toInt()
            LineageSettings.System.putInt(
                resolver,
                LineageSettings.System.STATUS_BAR_BATTERY_STYLE,
                style,
            )
            updateBatteryState(IosStatusBarUtils.statusStyle(resolver), style)
            true
        }
        batteryPercent.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.System.putInt(
                resolver,
                LineageSettings.System.STATUS_BAR_SHOW_BATTERY_PERCENT,
                (newValue as String).toInt(),
            )
            true
        }

        brightnessSlider.setOnPreferenceChangeListener { _, newValue ->
            val mode = (newValue as String).toInt()
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.QS_SHOW_BRIGHTNESS_SLIDER,
                mode,
            )
            updateBrightnessDependents(mode)
            true
        }
        brightnessPosition.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.QS_BRIGHTNESS_SLIDER_POSITION,
                (newValue as String).toInt(),
            )
            true
        }
        autoBrightness.isVisible =
            resources.getBoolean(com.android.internal.R.bool.config_automatic_brightness_available)
        autoBrightness.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.QS_SHOW_AUTO_BRIGHTNESS,
                if (newValue as Boolean) 1 else 0,
            )
            true
        }

        coloredNotifs.setOnPreferenceChangeListener { _, newValue ->
            Settings.Secure.putInt(
                resolver,
                IosStatusBarUtils.KEY_COLORED_NOTIF,
                if (newValue as Boolean) 1 else 0,
            )
            true
        }

        dualBar.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            Settings.Secure.putInt(
                resolver,
                IosStatusBarUtils.KEY_DUAL_BAR,
                if (enabled) 1 else 0,
            )
            dualBarEnabledState = enabled
            true
        }

        unifiedCluster.setOnPreferenceChangeListener { _, newValue ->
            Settings.Secure.putInt(
                resolver,
                IosStatusBarUtils.KEY_UNIFIED_CLUSTER,
                (newValue as String).toInt(),
            )
            true
        }

        layoutReset.setOnPreferenceClickListener {
            Settings.Secure.putInt(
                resolver,
                IosStatusBarUtils.KEY_DUAL_ROW2_HEIGHT_DP,
                IosStatusBarUtils.DEFAULT_ROW2_HEIGHT_DP,
            )
            Settings.Secure.putInt(resolver, IosStatusBarUtils.KEY_HEIGHT_OFFSET_DP, 0)
            Settings.Secure.putInt(
                resolver,
                IosStatusBarUtils.KEY_SIDE_PADDING_DP,
                IosStatusBarUtils.USE_STYLE_SIDE_PADDING,
            )
            Settings.Secure.putInt(resolver, IosStatusBarUtils.KEY_TOP_OFFSET_DP, 0)
            Settings.Secure.putInt(resolver, IosStatusBarUtils.KEY_SYSTEM_ICON_SPACING_DP, 0)
            Settings.Secure.putInt(resolver, IosStatusBarUtils.KEY_NOTIF_ICON_SPACING_DP, 0)
            loadLayoutTuningState(resolver)
            true
        }

        layoutSliders.setContent {
            val defaultSideDp =
                if (currentStyleState == IosStatusBarUtils.STYLE_IOS) 6 else 4
            val sideDisplay =
                if (sidePaddingDpState == IosStatusBarUtils.USE_STYLE_SIDE_PADDING) {
                    stringResource(R.string.ios_status_bar_value_default)
                } else {
                    stringResource(R.string.ios_status_bar_value_dp, sidePaddingDpState)
                }
            val sideSliderValue =
                if (sidePaddingDpState == IosStatusBarUtils.USE_STYLE_SIDE_PADDING) {
                    defaultSideDp.toFloat()
                } else {
                    sidePaddingDpState.toFloat()
                }
            Column(modifier = Modifier.fillMaxWidth()) {
                if (dualBarEnabledState) {
                    GlassSliderRow(
                        title = stringResource(R.string.ios_status_bar_row2_height_title),
                        value = stringResource(R.string.ios_status_bar_value_dp, row2HeightDpState),
                        from = 16f,
                        to = 30f,
                        current = row2HeightDpState.toFloat(),
                        steps = 13,
                        onChange = { row2HeightDpState = it.roundToInt() },
                        onChangeFinished = {
                            Settings.Secure.putInt(
                                resolver,
                                IosStatusBarUtils.KEY_DUAL_ROW2_HEIGHT_DP,
                                row2HeightDpState,
                            )
                        },
                    )
                }
                GlassSliderRow(
                    title = stringResource(R.string.ios_status_bar_height_offset_title),
                    value = formatSignedDp(heightOffsetDpState),
                    from = -8f,
                    to = 16f,
                    current = heightOffsetDpState.toFloat(),
                    steps = 23,
                    onChange = { heightOffsetDpState = it.roundToInt() },
                    onChangeFinished = {
                        Settings.Secure.putInt(
                            resolver,
                            IosStatusBarUtils.KEY_HEIGHT_OFFSET_DP,
                            heightOffsetDpState,
                        )
                    },
                )
                GlassSliderRow(
                    title = stringResource(R.string.ios_status_bar_side_padding_title),
                    value = sideDisplay,
                    from = 0f,
                    to = 20f,
                    current = sideSliderValue,
                    steps = 19,
                    onChange = {
                        val next = it.roundToInt()
                        sidePaddingDpState = next
                        Settings.Secure.putInt(resolver, IosStatusBarUtils.KEY_SIDE_PADDING_DP, next)
                    },
                )
                GlassSliderRow(
                    title = stringResource(R.string.ios_status_bar_top_offset_title),
                    value = formatSignedDp(topOffsetDpState),
                    from = -4f,
                    to = 8f,
                    current = topOffsetDpState.toFloat(),
                    steps = 11,
                    onChange = {
                        val next = it.roundToInt()
                        topOffsetDpState = next
                        Settings.Secure.putInt(resolver, IosStatusBarUtils.KEY_TOP_OFFSET_DP, next)
                    },
                )
                GlassSliderRow(
                    title = stringResource(R.string.ios_status_bar_system_spacing_title),
                    value = formatSignedDp(systemSpacingDpState),
                    from = -2f,
                    to = 8f,
                    current = systemSpacingDpState.toFloat(),
                    steps = 9,
                    onChange = {
                        val next = it.roundToInt()
                        systemSpacingDpState = next
                        Settings.Secure.putInt(
                            resolver,
                            IosStatusBarUtils.KEY_SYSTEM_ICON_SPACING_DP,
                            next,
                        )
                    },
                )
                GlassSliderRow(
                    title = stringResource(R.string.ios_status_bar_notif_spacing_title),
                    value = formatSignedDp(notifSpacingDpState),
                    from = -2f,
                    to = 8f,
                    current = notifSpacingDpState.toFloat(),
                    steps = 9,
                    onChange = {
                        val next = it.roundToInt()
                        notifSpacingDpState = next
                        Settings.Secure.putInt(
                            resolver,
                            IosStatusBarUtils.KEY_NOTIF_ICON_SPACING_DP,
                            next,
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun formatSignedDp(value: Int): String =
        if (value > 0) stringResource(R.string.ios_status_bar_value_dp_plus, value)
        else stringResource(R.string.ios_status_bar_value_dp, value)

    private fun loadLayoutTuningState(resolver: ContentResolver) {
        dualBarEnabledState =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_DUAL_BAR, 0) != 0
        row2HeightDpState =
            Settings.Secure.getInt(
                resolver,
                IosStatusBarUtils.KEY_DUAL_ROW2_HEIGHT_DP,
                IosStatusBarUtils.DEFAULT_ROW2_HEIGHT_DP,
            )
        heightOffsetDpState =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_HEIGHT_OFFSET_DP, 0)
        sidePaddingDpState =
            Settings.Secure.getInt(
                resolver,
                IosStatusBarUtils.KEY_SIDE_PADDING_DP,
                IosStatusBarUtils.USE_STYLE_SIDE_PADDING,
            )
        topOffsetDpState =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_TOP_OFFSET_DP, 0)
        systemSpacingDpState =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_SYSTEM_ICON_SPACING_DP, 0)
        notifSpacingDpState =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_NOTIF_ICON_SPACING_DP, 0)
        dualBar.isChecked = dualBarEnabledState
    }

    override fun onStart() {
        super.onStart()
        requireContext()
            .contentResolver
            .registerContentObserver(
                Settings.Secure.getUriFor(IosStatusBarUtils.KEY_STATUS_STYLE),
                false,
                styleObserver,
            )
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    override fun onStop() {
        requireContext().contentResolver.unregisterContentObserver(styleObserver)
        super.onStop()
    }

    private fun refreshState() {
        val context = requireContext()
        val resolver = context.contentResolver
        val isRtl = IosStatusBarUtils.isRtl(context)
        val statusStyle = IosStatusBarUtils.statusStyle(resolver)
        val blacklist = Settings.Secure.getString(resolver, IosStatusBarUtils.KEY_ICON_BLACKLIST)

        quickPulldown.setEntries(
            if (isRtl) R.array.ios_status_bar_quick_pulldown_entries_rtl
            else R.array.ios_status_bar_quick_pulldown_entries
        )
        quickPulldown.value =
            LineageSettings.System.getInt(
                    resolver,
                    LineageSettings.System.STATUS_BAR_QUICK_QS_PULLDOWN,
                    0,
                )
                .toString()

        val hideClock = TextUtils.delimitedStringContains(blacklist, ',', "clock")
        clockCategory.isVisible = !hideClock

        val trafficMode =
            LineageSettings.Secure.getInt(resolver, LineageSettings.Secure.NETWORK_TRAFFIC_MODE, 0)
        val trafficPos =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_POSITION,
                1,
            )
        val disallowCenter =
            IosStatusBarUtils.hasCenteredCutout(context) ||
                (trafficMode != 0 && trafficPos == IosStatusBarUtils.CLOCK_POSITION_CENTER)

        if (disallowCenter) {
            clockPosition.setEntries(
                if (isRtl) R.array.ios_status_bar_clock_position_entries_notch_rtl
                else R.array.ios_status_bar_clock_position_entries_notch
            )
            clockPosition.setEntryValues(R.array.ios_status_bar_clock_position_values_notch)
        } else {
            clockPosition.setEntries(
                if (isRtl) R.array.ios_status_bar_clock_position_entries_rtl
                else R.array.ios_status_bar_clock_position_entries
            )
            clockPosition.setEntryValues(R.array.ios_status_bar_clock_position_values)
        }

        val currentClockPos =
            LineageSettings.System.getInt(
                resolver,
                LineageSettings.System.STATUS_BAR_CLOCK,
                IosStatusBarUtils.CLOCK_POSITION_LEFT,
            )
        clockPosition.value = currentClockPos.toString()
        clockSeconds.isChecked =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_CLOCK_SECONDS, 0) != 0
        clockAutoHide.isChecked =
            LineageSettings.System.getInt(
                resolver,
                LineageSettings.System.STATUS_BAR_CLOCK_AUTO_HIDE,
                0,
            ) != 0

        if (DateFormat.is24HourFormat(context)) {
            clockAmPm.isEnabled = false
            clockAmPm.summaryProvider =
                Preference.SummaryProvider<ListPreference> {
                    context.getString(R.string.ios_status_bar_am_pm_info)
                }
        } else {
            clockAmPm.isEnabled = true
            clockAmPm.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            clockAmPm.value =
                LineageSettings.System.getInt(resolver, LineageSettings.System.STATUS_BAR_AM_PM, 2)
                    .toString()
        }
        updateClockNote(statusStyle, currentClockPos)

        val hideBattery =
            !Utils.isBatteryPresent(context) ||
                TextUtils.delimitedStringContains(blacklist, ',', "battery")
        batteryCategory.isVisible = !hideBattery
        val currentBatteryStyle =
            LineageSettings.System.getInt(
                resolver,
                LineageSettings.System.STATUS_BAR_BATTERY_STYLE,
                0,
            )
        batteryStyle.value = currentBatteryStyle.toString()
        batteryPercent.value =
            LineageSettings.System.getInt(
                    resolver,
                    LineageSettings.System.STATUS_BAR_SHOW_BATTERY_PERCENT,
                    0,
                )
                .toString()
        updateBatteryState(statusStyle, currentBatteryStyle)

        val sliderMode =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.QS_SHOW_BRIGHTNESS_SLIDER,
                1,
            )
        brightnessSlider.value = sliderMode.toString()
        brightnessPosition.value =
            LineageSettings.Secure.getInt(
                    resolver,
                    LineageSettings.Secure.QS_BRIGHTNESS_SLIDER_POSITION,
                    0,
                )
                .toString()
        autoBrightness.isChecked =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.QS_SHOW_AUTO_BRIGHTNESS,
                1,
            ) != 0
        updateBrightnessDependents(sliderMode)
        currentStyleState = statusStyle
        coloredNotifs.isChecked =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_COLORED_NOTIF, 0) != 0
        unifiedCluster.value =
            Settings.Secure.getInt(resolver, IosStatusBarUtils.KEY_UNIFIED_CLUSTER, 0).toString()
        unifiedCluster.isEnabled =
            statusStyle == IosStatusBarUtils.STYLE_HENSHIN ||
                statusStyle == IosStatusBarUtils.STYLE_IOS
        loadLayoutTuningState(resolver)
    }

    private fun updateClockNote(statusStyle: Int, clockPos: Int) {
        // Android (style 2) now defaults to the left clock position, so no centered-clock note.
        clockNote.isVisible = false
    }

    private fun updateBatteryState(statusStyle: Int, batteryIconStyle: Int) {
        when (statusStyle) {
            IosStatusBarUtils.STYLE_HENSHIN -> {
                batteryStyle.isEnabled = false
                batteryPercent.isEnabled = true
                batteryNote.setTitle(R.string.ios_status_bar_battery_henshin_note)
                batteryNote.isVisible = batteryCategory.isVisible
            }
            IosStatusBarUtils.STYLE_IOS -> {
                batteryStyle.isEnabled = false
                batteryPercent.isEnabled = false
                batteryNote.setTitle(R.string.ios_status_bar_battery_ios_note)
                batteryNote.isVisible = batteryCategory.isVisible
            }
            else -> {
                batteryStyle.isEnabled = true
                batteryPercent.isEnabled =
                    batteryIconStyle != IosStatusBarUtils.BATTERY_STYLE_TEXT
                batteryNote.isVisible = false
            }
        }
    }

    private fun updateBrightnessDependents(sliderMode: Int) {
        val enabled = sliderMode != IosStatusBarUtils.QS_SLIDER_HIDDEN
        brightnessPosition.isEnabled = enabled
        autoBrightness.isEnabled = enabled
    }

    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER: BaseSearchIndexProvider =
            object : BaseSearchIndexProvider(R.xml.ios_status_bar) {
                override fun isPageSearchEnabled(context: Context) = IosPages.isEnabled(context)
            }
    }
}

/** Native Settings subscreen replacing LineageParts' NetworkTrafficSettings. */
@SearchIndexable
class IosNetworkTrafficFragment : DashboardFragment() {
    private lateinit var modePref: ListPreference
    private lateinit var positionPref: ListPreference
    private lateinit var autoHidePref: SwitchPreferenceCompat
    private lateinit var hideArrowsPref: SwitchPreferenceCompat
    private lateinit var unitsPref: ListPreference
    private lateinit var showUnitsPref: ListPreference

    override fun getLogTag() = "IosNetworkTraffic"

    override fun getMetricsCategory() = SettingsEnums.DISPLAY

    override fun getPreferenceScreenResId() = R.xml.ios_network_traffic

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        val context = requireContext()
        val resolver = context.contentResolver

        modePref = requireNotNull(findPreference(LineageSettings.Secure.NETWORK_TRAFFIC_MODE))
        positionPref =
            requireNotNull(findPreference(LineageSettings.Secure.NETWORK_TRAFFIC_POSITION))
        autoHidePref =
            requireNotNull(findPreference(LineageSettings.Secure.NETWORK_TRAFFIC_AUTOHIDE))
        hideArrowsPref =
            requireNotNull(findPreference(LineageSettings.Secure.NETWORK_TRAFFIC_HIDE_ARROWS))
        unitsPref = requireNotNull(findPreference(LineageSettings.Secure.NETWORK_TRAFFIC_UNITS))
        showUnitsPref =
            requireNotNull(findPreference(LineageSettings.Secure.NETWORK_TRAFFIC_SHOW_UNITS))

        val mode =
            LineageSettings.Secure.getInt(resolver, LineageSettings.Secure.NETWORK_TRAFFIC_MODE, 0)
        modePref.value = mode.toString()
        modePref.setOnPreferenceChangeListener { _, newValue ->
            val next = (newValue as String).toInt()
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_MODE,
                next,
            )
            updateEnabled(next)
            true
        }

        val clockPos =
            LineageSettings.System.getInt(
                resolver,
                LineageSettings.System.STATUS_BAR_CLOCK,
                IosStatusBarUtils.CLOCK_POSITION_LEFT,
            )
        val disallowCenter =
            IosStatusBarUtils.hasCenteredCutout(context) ||
                clockPos == IosStatusBarUtils.CLOCK_POSITION_CENTER
        val isRtl = IosStatusBarUtils.isRtl(context)
        if (disallowCenter) {
            positionPref.setEntries(
                if (isRtl) R.array.ios_net_traffic_position_entries_notch_rtl
                else R.array.ios_net_traffic_position_entries_notch
            )
            positionPref.setEntryValues(R.array.ios_net_traffic_position_values_notch)
        } else {
            positionPref.setEntries(
                if (isRtl) R.array.ios_net_traffic_position_entries_rtl
                else R.array.ios_net_traffic_position_entries
            )
            positionPref.setEntryValues(R.array.ios_net_traffic_position_values)
        }

        var pos =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_POSITION,
                POSITION_CENTER,
            )
        if (disallowCenter && pos == POSITION_CENTER) {
            pos = POSITION_END
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_POSITION,
                pos,
            )
        }
        positionPref.value = pos.toString()
        positionPref.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_POSITION,
                (newValue as String).toInt(),
            )
            true
        }

        autoHidePref.isChecked =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_AUTOHIDE,
                0,
            ) != 0
        autoHidePref.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_AUTOHIDE,
                if (newValue as Boolean) 1 else 0,
            )
            true
        }

        hideArrowsPref.isChecked =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_HIDE_ARROWS,
                0,
            ) != 0
        hideArrowsPref.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_HIDE_ARROWS,
                if (newValue as Boolean) 1 else 0,
            )
            true
        }

        val units =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_UNITS,
                UNITS_KILOBYTES,
            )
        unitsPref.value = units.toString()
        unitsPref.setOnPreferenceChangeListener { _, newValue ->
            val next = (newValue as String).toInt()
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_UNITS,
                next,
            )
            adjustShowUnits(next, resolver)
            true
        }

        showUnitsPref.setOnPreferenceChangeListener { _, newValue ->
            LineageSettings.Secure.putInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_SHOW_UNITS,
                (newValue as String).toInt(),
            )
            true
        }
        adjustShowUnits(units, resolver)
        updateEnabled(mode)
    }

    private fun adjustShowUnits(units: Int, resolver: ContentResolver) {
        var showUnits =
            LineageSettings.Secure.getInt(
                resolver,
                LineageSettings.Secure.NETWORK_TRAFFIC_SHOW_UNITS,
                SHOW_UNITS_ON,
            )
        when (units) {
            UNITS_KILOBYTES,
            UNITS_MEGABYTES -> {
                showUnitsPref.setEntries(R.array.ios_net_traffic_show_units_entries)
                showUnitsPref.setEntryValues(R.array.ios_net_traffic_show_units_values)
            }
            UNITS_AUTOBYTES -> {
                if (showUnits == SHOW_UNITS_OFF) {
                    showUnits = SHOW_UNITS_COMPACT
                    LineageSettings.Secure.putInt(
                        resolver,
                        LineageSettings.Secure.NETWORK_TRAFFIC_SHOW_UNITS,
                        showUnits,
                    )
                }
                showUnitsPref.setEntries(R.array.ios_net_traffic_show_units_entries_auto)
                showUnitsPref.setEntryValues(R.array.ios_net_traffic_show_units_values_auto)
            }
            else -> {
                if (showUnits == SHOW_UNITS_COMPACT) {
                    showUnits = SHOW_UNITS_ON
                    LineageSettings.Secure.putInt(
                        resolver,
                        LineageSettings.Secure.NETWORK_TRAFFIC_SHOW_UNITS,
                        showUnits,
                    )
                }
                showUnitsPref.setEntries(R.array.ios_net_traffic_show_units_entries_bits)
                showUnitsPref.setEntryValues(R.array.ios_net_traffic_show_units_values_bits)
            }
        }
        showUnitsPref.value = showUnits.toString()
    }

    private fun updateEnabled(mode: Int) {
        val enabled = mode != 0
        positionPref.isEnabled = enabled
        autoHidePref.isEnabled = enabled
        hideArrowsPref.isEnabled = enabled
        unitsPref.isEnabled = enabled
        showUnitsPref.isEnabled = enabled
    }

    companion object {
        private const val POSITION_CENTER = 1
        private const val POSITION_END = 2
        private const val UNITS_KILOBYTES = 2
        private const val UNITS_MEGABYTES = 3
        private const val UNITS_AUTOBYTES = 4
        private const val SHOW_UNITS_OFF = 0
        private const val SHOW_UNITS_ON = 1
        private const val SHOW_UNITS_COMPACT = 2

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER: BaseSearchIndexProvider =
            object : BaseSearchIndexProvider(R.xml.ios_network_traffic) {
                override fun isPageSearchEnabled(context: Context) = IosPages.isEnabled(context)
            }
    }
}

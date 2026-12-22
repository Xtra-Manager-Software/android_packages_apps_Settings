/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.ios

import android.app.settings.SettingsEnums
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.settings.R
import com.android.settings.dashboard.DashboardFragment
import com.android.settings.ios.compose.GlassSliderRow
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settings.spa.preference.ComposePreference
import com.android.settingslib.search.SearchIndexable
import kotlin.math.roundToInt

/** Subscreen for HenshinOS Magic Bar (Dynamic Island & One UI 7-style Live Notifications). */
@SearchIndexable
class IosMagicBarFragment : DashboardFragment() {
    private lateinit var modePref: ListPreference
    private lateinit var hideLandPref: SwitchPreferenceCompat
    private lateinit var islandCategory: PreferenceCategory
    private lateinit var islandAlwaysOnPref: SwitchPreferenceCompat
    private lateinit var islandLengthPref: ComposePreference
    private lateinit var nowBarCategory: PreferenceCategory
    private lateinit var nbStatusPref: SwitchPreferenceCompat
    private lateinit var nbShadePref: SwitchPreferenceCompat
    private lateinit var nbLockPref: SwitchPreferenceCompat
    private lateinit var nbTempAlwaysOnPref: SwitchPreferenceCompat
    private lateinit var chargingCatPref: SwitchPreferenceCompat
    private lateinit var chargingPersistentPref: SwitchPreferenceCompat

    private var islandLengthDpState by mutableIntStateOf(0)

    override fun getPreferenceScreenResId(): Int = R.xml.ios_magic_bar

    override fun getLogTag(): String = "IosMagicBarFragment"

    override fun getMetricsCategory(): Int = SettingsEnums.DISPLAY

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        val resolver = requireContext().contentResolver

        modePref = findPreference(KEY_MODE)!!
        hideLandPref = findPreference(KEY_HIDE_LANDSCAPE)!!
        islandCategory = findPreference("ios_magic_bar_island_category")!!
        islandAlwaysOnPref = findPreference(KEY_ISLAND_ALWAYS_ON)!!
        islandLengthPref = findPreference("ios_magic_bar_island_length_slider")!!
        nowBarCategory = findPreference("ios_magic_bar_nowbar_category")!!
        nbStatusPref = findPreference(KEY_NB_STATUSBAR)!!
        nbShadePref = findPreference(KEY_NB_SHADE)!!
        nbLockPref = findPreference(KEY_NB_LOCKSCREEN)!!
        nbTempAlwaysOnPref = findPreference(KEY_NB_TEMP_ALWAYS_ON)!!
        chargingCatPref = findPreference("henshin_mb_cat_charging")!!
        chargingPersistentPref = findPreference(KEY_CHARGING_PERSISTENT)!!

        // Legacy removed mode (Both=3) safely maps back to Dynamic Island (1).
        val storedMode = Settings.Secure.getInt(resolver, KEY_MODE, MODE_DYNAMIC_ISLAND)
        val mode =
            if (storedMode == MODE_OFF || storedMode == MODE_DYNAMIC_ISLAND || storedMode == MODE_NOW_BAR) {
                storedMode
            } else {
                Settings.Secure.putInt(resolver, KEY_MODE, MODE_DYNAMIC_ISLAND)
                MODE_DYNAMIC_ISLAND
            }
        modePref.value = mode.toString()
        modePref.summary = modePref.entry
        modePref.setOnPreferenceChangeListener { _, newValue ->
            val v = (newValue as String).toInt()
            Settings.Secure.putInt(resolver, KEY_MODE, v)
            modePref.value = v.toString()
            modePref.summary = modePref.entry
            refreshEnabled(v)
            true
        }

        bindSecureSwitch(hideLandPref, KEY_HIDE_LANDSCAPE, true)
        bindSecureSwitch(islandAlwaysOnPref, KEY_ISLAND_ALWAYS_ON, false)
        bindSecureSwitch(nbStatusPref, KEY_NB_STATUSBAR, true)
        bindSecureSwitch(nbShadePref, KEY_NB_SHADE, true)
        bindSecureSwitch(nbLockPref, KEY_NB_LOCKSCREEN, true)
        bindSecureSwitch(nbTempAlwaysOnPref, KEY_NB_TEMP_ALWAYS_ON, false)
        bindSecureSwitch(chargingPersistentPref, KEY_CHARGING_PERSISTENT, false)

        islandLengthDpState =
            Settings.Secure.getInt(resolver, KEY_ISLAND_LENGTH_DP, 0)
                .coerceIn(MIN_ISLAND_LENGTH_DP, MAX_ISLAND_LENGTH_DP)
        islandLengthPref.setContent {
            Column(modifier = Modifier.fillMaxWidth()) {
                DynamicIslandLengthPreview(lengthDp = islandLengthDpState)
                val label =
                    when {
                        islandLengthDpState == 0 -> stringResource(R.string.ios_magic_bar_island_length_default)
                        islandLengthDpState > 0 -> "+${islandLengthDpState} dp"
                        else -> "${islandLengthDpState} dp"
                    }
                GlassSliderRow(
                    title = stringResource(R.string.ios_magic_bar_island_length_title),
                    value = label,
                    from = MIN_ISLAND_LENGTH_DP.toFloat(),
                    to = MAX_ISLAND_LENGTH_DP.toFloat(),
                    current = islandLengthDpState.toFloat(),
                    steps = (MAX_ISLAND_LENGTH_DP - MIN_ISLAND_LENGTH_DP) - 1,
                    onChange = { raw ->
                        val clamped =
                            raw.roundToInt().coerceIn(MIN_ISLAND_LENGTH_DP, MAX_ISLAND_LENGTH_DP)
                        if (clamped != islandLengthDpState) {
                            islandLengthDpState = clamped
                            Settings.Secure.putInt(resolver, KEY_ISLAND_LENGTH_DP, clamped)
                        }
                    },
                )
            }
        }

        for ((catKey, def) in CATEGORY_DEFAULTS) {
            val pref = findPreference<SwitchPreferenceCompat>("henshin_mb_cat_$catKey") ?: continue
            if (catKey == "charging") {
                pref.isChecked =
                    Settings.Secure.getInt(resolver, "henshin_mb_cat_charging", if (def) 1 else 0) != 0
                pref.onPreferenceChangeListener =
                    Preference.OnPreferenceChangeListener { _, newValue ->
                        val on = newValue as Boolean
                        Settings.Secure.putInt(resolver, "henshin_mb_cat_charging", if (on) 1 else 0)
                        chargingPersistentPref.isEnabled = modePref.value?.toIntOrNull() != MODE_OFF && on
                        true
                    }
            } else {
                bindSecureSwitch(pref, "henshin_mb_cat_$catKey", def)
            }
        }

        refreshEnabled(mode)
    }

    private fun bindSecureSwitch(pref: SwitchPreferenceCompat, key: String, defaultOn: Boolean) {
        val resolver = requireContext().contentResolver
        pref.isChecked = Settings.Secure.getInt(resolver, key, if (defaultOn) 1 else 0) != 0
        pref.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _, newValue ->
                val on = newValue as Boolean
                Settings.Secure.putInt(resolver, key, if (on) 1 else 0)
                true
            }
    }

    private fun refreshEnabled(mode: Int) {
        val active = mode != MODE_OFF
        val usesIsland = mode == MODE_DYNAMIC_ISLAND
        val usesNowBar = mode == MODE_NOW_BAR
        hideLandPref.isEnabled = active
        islandCategory.isVisible = usesIsland
        islandAlwaysOnPref.isEnabled = usesIsland
        islandLengthPref.isEnabled = usesIsland
        nowBarCategory.isVisible = usesNowBar
        nbStatusPref.isEnabled = usesNowBar
        nbShadePref.isEnabled = usesNowBar
        nbLockPref.isEnabled = usesNowBar
        nbTempAlwaysOnPref.isEnabled = usesNowBar
        for ((catKey, _) in CATEGORY_DEFAULTS) {
            findPreference<SwitchPreferenceCompat>("henshin_mb_cat_$catKey")?.isEnabled = active
        }
        chargingPersistentPref.isEnabled = active && chargingCatPref.isChecked
    }

    companion object {
        private const val KEY_MODE = "henshin_magic_bar_mode"
        private const val KEY_ISLAND_ALWAYS_ON = "henshin_magic_bar_island_always_on"
        private const val KEY_ISLAND_LENGTH_DP = "henshin_magic_bar_island_length_dp"
        private const val KEY_CHARGING_PERSISTENT = "henshin_magic_bar_charging_persistent"
        private const val KEY_NB_STATUSBAR = "henshin_magic_bar_nb_statusbar"
        private const val KEY_NB_SHADE = "henshin_magic_bar_nb_shade"
        private const val KEY_NB_LOCKSCREEN = "henshin_magic_bar_nb_lockscreen"
        private const val KEY_NB_TEMP_ALWAYS_ON = "henshin_magic_bar_nb_temp_always_on"
        private const val KEY_HIDE_LANDSCAPE = "henshin_magic_bar_hide_landscape"

        private const val MIN_ISLAND_LENGTH_DP = -12
        private const val MAX_ISLAND_LENGTH_DP = 60

        private const val MODE_OFF = 0
        private const val MODE_DYNAMIC_ISLAND = 1
        private const val MODE_NOW_BAR = 2

        private val CATEGORY_DEFAULTS =
            listOf(
                "call" to true,
                "screen_record" to true,
                "cast" to true,
                "live_update" to true,
                "timer" to true,
                "media" to true,
                "hotspot" to true,
                "flashlight" to true,
                "dnd" to true,
                "battery_saver" to true,
                "vpn" to false,
                "data_saver" to false,
                "alarm" to false,
                "charging" to true,
                "bluetooth" to true,
                "ringer" to true,
                "privacy" to true,
                "rotation" to false,
            )

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER: BaseSearchIndexProvider =
            object : BaseSearchIndexProvider(R.xml.ios_magic_bar) {
                override fun isPageSearchEnabled(context: Context) = IosPages.isEnabled(context)
            }
    }
}

/**
 * Live mini preview showing how edge-anchored Dynamic Island icons track length changes 1:1
 * around a simulated camera cutout, even when "Always show Dynamic Island" is turned off.
 */
@Composable
private fun DynamicIslandLengthPreview(lengthDp: Int) {
    val barHeights = listOf(6.dp, 12.dp, 9.dp, 6.dp)
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
                .height(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val basePillDp = 128.dp
            val maxAllowed = maxWidth.coerceAtLeast(92.dp)
            val pillWidth = (basePillDp + lengthDp.dp).coerceIn(92.dp, maxAllowed)
            val edgePad =
                (10f + if (lengthDp < 0) lengthDp * 0.3f else 0f).coerceIn(6f, 10f).dp
            Box(
                modifier =
                    Modifier.width(pillWidth)
                        .height(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                // Simulated center punch-hole lens so outward icon travel stays legible.
                Box(
                    modifier =
                        Modifier.size(14.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF161618))
                            .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                )
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = edgePad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier =
                            Modifier.size(14.dp)
                                .clip(CircleShape)
                                .border(2.dp, Color(0xFF30D158), CircleShape)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        for (h in barHeights) {
                            Box(
                                modifier =
                                    Modifier.width(2.dp)
                                        .height(h)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.90f))
                            )
                        }
                    }
                }
            }
        }
    }
}

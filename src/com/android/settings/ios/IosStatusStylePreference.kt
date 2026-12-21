/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.ios

import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.AttributeSet
import android.widget.RadioButton
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.android.settings.R

/** The three styles of the status bar, each with a picture. The chosen one is in effect at once. */
class IosStatusStylePreference(context: Context, attrs: AttributeSet) :
    Preference(context, attrs) {

    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = notifyChanged()
        }

    init {
        layoutResource = R.layout.ios_status_style_picker
        isSelectable = false
        isPersistent = false
    }

    override fun onAttached() {
        super.onAttached()
        context.contentResolver.registerContentObserver(uri, false, observer)
    }

    override fun onDetached() {
        context.contentResolver.unregisterContentObserver(observer)
        super.onDetached()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val chosen = chosenStyle()
        for ((style, id) in
            listOf(
                STYLE_HENSHIN to R.id.ios_status_henshin,
                STYLE_IOS to R.id.ios_status_ios,
                STYLE_OEM to R.id.ios_status_oem,
            )) {
            (holder.findViewById(id) as RadioButton).apply {
                isChecked = chosen == style
                setCompoundDrawablesWithIntrinsicBounds(
                    null,
                    IosStatusBarPreview(context, style),
                    null,
                    IosSelectionMark(context, chosen == style),
                )
                setOnClickListener {
                    if (chosenStyle() != style) {
                        Settings.Secure.putInt(context.contentResolver, KEY, style)
                        notifyChanged()
                    }
                }
            }
        }
    }

    private fun chosenStyle(): Int = Settings.Secure.getInt(context.contentResolver, KEY, 0)

    private val uri: Uri = Settings.Secure.getUriFor(KEY)

    private companion object {
        /** SystemUI reads it. */
        const val KEY = "henshin_status_style"
        const val STYLE_HENSHIN = 0
        const val STYLE_IOS = 1
        const val STYLE_OEM = 2
    }
}

/** A small status bar drawn as the style shows it. */
internal class IosStatusBarPreview(context: Context, private val style: Int) :
    IosPreviewDrawable(context, 88, 22) {
    private val isDark =
        context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val inkColor = if (isDark) Color.WHITE else Color.BLACK
    private val battery =
        Path().apply {
            addRoundRect(64f, 8f, 80f, 15f, 2f, 2f, Path.Direction.CW)
        }

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 88f, bounds.height() / 22f)
        ink.color = inkColor
        ink.style = Paint.Style.FILL
        // Clock always sits on the left across HenshinOS, iOS, and stock Android.
        canvas.drawRoundRect(8f, 8.5f, 22f, 11.5f, 1.5f, 1.5f, ink)

        when (style) {
            0 -> {
                // HenshinOS: tucked label dot + 4 soft bars, Wi-Fi dot, tipless emerald-cyan pill.
                ink.color = (inkColor and 0x00FFFFFF) or 0xB8000000.toInt()
                canvas.drawRoundRect(41.5f, 6.4f, 46.5f, 8.6f, 1f, 1f, ink)
                ink.color = inkColor
                val barH = floatArrayOf(3.2f, 4.8f, 6.8f, 8.8f)
                for (i in barH.indices) {
                    val x = 42f + i * 3.1f
                    canvas.drawRoundRect(x, 15.2f - barH[i], x + 2.0f, 15.2f, 1f, 1f, ink)
                }
                ink.color = (inkColor and 0x00FFFFFF) or 0xB8000000.toInt()
                canvas.drawCircle(57.2f, 11.4f, 1.5f, ink)
                // Soft translucent capsule bed + emerald-to-cyan liquid fill (tipless).
                ink.color = (inkColor and 0x00FFFFFF) or 0x33000000
                canvas.drawRoundRect(61.5f, 6.8f, 81.5f, 15.4f, 4.3f, 4.3f, ink)
                // Reset paint alpha to opaque before attaching the gradient shader.
                ink.color = Color.WHITE
                ink.shader =
                    android.graphics.LinearGradient(
                        61.5f,
                        0f,
                        77.5f,
                        0f,
                        Color.parseColor("#10B981"),
                        Color.parseColor("#22D3EE"),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                canvas.drawRoundRect(61.5f, 6.8f, 77.5f, 15.4f, 4.3f, 4.3f, ink)
                ink.shader = null
            }
            1 -> {
                // iOS: 4 vertical bars, Wi-Fi dot, solid capsule with detached nub.
                ink.color = (inkColor and 0x00FFFFFF) or 0xB0000000.toInt()
                for (i in 0 until 3) {
                    canvas.drawCircle(48f + 5f * i, 11f, 1.4f, ink)
                }
                ink.color = inkColor
                canvas.drawRoundRect(61f, 7f, 78f, 15.5f, 3f, 3f, ink)
                canvas.drawRoundRect(79.2f, 9.6f, 80.8f, 12.9f, 0.8f, 0.8f, ink)
            }
            else -> {
                // Android stock: regular bars + plain horizontal battery pill.
                ink.color = (inkColor and 0x00FFFFFF) or 0xB0000000.toInt()
                for (i in 0 until 3) {
                    canvas.drawCircle(48f + 5f * i, 11f, 1.4f, ink)
                }
                ink.color = inkColor
                canvas.drawPath(battery, ink)
            }
        }
        canvas.restore()
    }
}

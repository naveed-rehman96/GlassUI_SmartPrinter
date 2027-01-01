package com.glassprint.scanner.app.util.ui

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.annotation.StyleRes
import com.glassprint.scanner.app.R
import com.google.android.material.button.MaterialButton

/** Builds a [MaterialButton] in code with one of the AppButton styles (a style cannot be passed as a theme). */
fun appButton(context: Context, @StyleRes style: Int, label: CharSequence, topMargin: Int = 0, onClick: () -> Unit): MaterialButton {
    val overlay = when (style) {
        R.style.AppButton_Destructive -> R.style.ThemeOverlay_App_Btn_Destructive
        R.style.AppButton_Tonal -> R.style.ThemeOverlay_App_Btn_Tonal
        R.style.AppButton_Text -> R.style.ThemeOverlay_App_Btn_Text
        else -> R.style.ThemeOverlay_App_Btn_Primary
    }
    return MaterialButton(ContextThemeWrapper(context, overlay)).apply {
        text = label
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .also { it.topMargin = topMargin }
        setOnClickListener { onClick() }
    }
}

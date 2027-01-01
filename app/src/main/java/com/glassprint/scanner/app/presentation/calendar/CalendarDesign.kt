package com.glassprint.scanner.app.presentation.calendar

import androidx.annotation.StringRes
import com.glassprint.scanner.app.R

enum class CalendarDesign(@StringRes val labelRes: Int, val isLandscape: Boolean) {
    CLASSIC(R.string.cal_design_classic,     false),
    SIDE_RIGHT(R.string.cal_design_side_photo, true),
    SIDE_LEFT(R.string.cal_design_left_photo,  true),
    FRAMED(R.string.cal_design_framed,         false),
    MINIMAL(R.string.cal_design_minimal,       false),
    MODERN(R.string.cal_design_modern,         false)
}

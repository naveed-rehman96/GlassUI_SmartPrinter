package com.glassprint.scanner.app.presentation.aidoc

import androidx.annotation.StringRes
import com.glassprint.scanner.app.R

enum class AiDocumentType(@StringRes val labelRes: Int) {
    COVER_LETTER(R.string.cover_letter),
    APPLICATION(R.string.application_letter),
    RESUME(R.string.resume_cv),
    BUSINESS_LETTER(R.string.business_letter),
    THANK_YOU(R.string.thank_you_letter)
}

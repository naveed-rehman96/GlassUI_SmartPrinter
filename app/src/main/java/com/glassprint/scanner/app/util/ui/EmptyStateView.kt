package com.glassprint.scanner.app.util.ui

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ViewEmptyStateBinding

/**
 * Consistent empty / error placeholder: icon halo, title, one-line explanation and an optional
 * call-to-action button. Declare it in XML (esvIcon / esvTitle / esvMessage / esvActionText) and
 * change it at runtime with the setters, e.g. for "no results" vs "nothing here yet".
 */
class EmptyStateView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val binding: ViewEmptyStateBinding

    init {
        orientation = VERTICAL
        gravity = android.view.Gravity.CENTER
        val pad = (32 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        binding = ViewEmptyStateBinding.inflate(LayoutInflater.from(context), this)

        val a = context.obtainStyledAttributes(attrs, R.styleable.EmptyStateView)
        try {
            a.getResourceId(R.styleable.EmptyStateView_esvIcon, 0).takeIf { it != 0 }?.let(::setIcon)
            binding.tvEmptyTitle.text = a.getText(R.styleable.EmptyStateView_esvTitle)
            setMessage(a.getText(R.styleable.EmptyStateView_esvMessage))
            a.getText(R.styleable.EmptyStateView_esvActionText)?.let { setAction(it, null) }
        } finally {
            a.recycle() // TypedArray is only AutoCloseable from API 31
        }
    }

    fun setIcon(@DrawableRes icon: Int) = binding.ivEmptyIcon.setImageResource(icon)

    fun setTitle(@StringRes title: Int) = binding.tvEmptyTitle.setText(title)
    fun setTitle(title: CharSequence?) { binding.tvEmptyTitle.text = title }

    fun setMessage(@StringRes message: Int) = setMessage(context.getString(message))
    fun setMessage(message: CharSequence?) {
        binding.tvEmptyMessage.text = message
        binding.tvEmptyMessage.visibility = if (message.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun setAction(@StringRes label: Int, onClick: (() -> Unit)?) = setAction(context.getString(label), onClick)
    fun setAction(label: CharSequence?, onClick: (() -> Unit)?) {
        binding.btnEmptyAction.text = label
        binding.btnEmptyAction.visibility = if (label.isNullOrEmpty()) View.GONE else View.VISIBLE
        binding.btnEmptyAction.setOnClickListener { onClick?.invoke() }
    }

    fun clearAction() = setAction(null as CharSequence?, null)

    /** Convenience for "something failed, retry?" states. */
    fun showError(@StringRes message: Int = R.string.err_generic_friendly, onRetry: () -> Unit) {
        setIcon(R.drawable.ic_fb_error)
        setTitle(R.string.empty_error_title)
        setMessage(message)
        setAction(R.string.action_try_again, onRetry)
    }
}

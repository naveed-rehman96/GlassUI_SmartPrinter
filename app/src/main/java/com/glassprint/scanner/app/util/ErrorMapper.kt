package com.glassprint.scanner.app.util

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import com.glassprint.scanner.app.R
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Maps technical failures to short, friendly, translated messages. The real exception is logged. */
object ErrorMapper {

    @StringRes
    fun messageRes(error: Throwable?): Int = when {
        error == null -> R.string.err_generic_friendly
        error is UnknownHostException || error is SocketTimeoutException || error is ConnectException -> R.string.err_network
        error is FileNotFoundException -> R.string.err_file_not_found
        error is OutOfMemoryError -> R.string.err_memory
        error is SecurityException -> R.string.err_permission
        error is IOException && error.message?.contains("ENOSPC", ignoreCase = true) == true -> R.string.err_storage_full
        error is IOException && error.message?.contains("No space left", ignoreCase = true) == true -> R.string.err_storage_full
        error.javaClass.simpleName.contains("InvalidPassword") -> R.string.err_password
        else -> R.string.err_generic_friendly
    }

    fun message(context: Context, error: Throwable?, tag: String = "ErrorMapper"): String {
        if (error != null) Log.e(tag, "User-visible failure", error)
        return context.getString(messageRes(error))
    }
}

fun Throwable.toUserMessage(context: Context): String = ErrorMapper.message(context, this)

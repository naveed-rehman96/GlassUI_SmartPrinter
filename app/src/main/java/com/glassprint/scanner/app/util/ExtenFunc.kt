package com.glassprint.scanner.app.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.View
import androidx.core.view.isVisible
import kotlin.math.roundToInt

object ExtenFunc {

    fun Float.roundDecimals(decimalsTillRound: Int = 2): Float {
        var roundDecimalValue = 1f
        for (i in 0 until decimalsTillRound) roundDecimalValue *= 10f
        return (this * roundDecimalValue).roundToInt() / roundDecimalValue
    }

    fun Float.percentageInt(total: Float = 100f): Int {
        return (100f - ((this / total) * 100f)).roundToInt()
    }

    fun isNetworkAvailable(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val nw = connectivityManager.activeNetwork ?: return false
        val actNw = connectivityManager.getNetworkCapabilities(nw) ?: return false
        return when {
            actNw.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> true
            actNw.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true
            //for other device how are able to connect with Ethernet
            actNw.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true
            //for check internet over Bluetooth
            actNw.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> true
            else -> false
        }
    }

}

fun View.visibleOrInvisible(value: Boolean) {
    this.visibility = if (value) View.VISIBLE else View.INVISIBLE
}

fun View.visibleView() {
    this.visibility = View.VISIBLE
}

fun View.visibleViewIfNotVisible() {
    if (!this.isVisible) this.visibility = View.VISIBLE
}

fun View.goneView() {
    this.visibility = View.GONE
}


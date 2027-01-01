package com.glassprint.scanner.app.util

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.Window
import com.glassprint.scanner.app.databinding.LayoutExitDialogBinding

class ExitAppDialog(var activity: Activity) : Dialog(activity) {
    private lateinit var exitDialogBinding: LayoutExitDialogBinding
    var exitAppDialogCallbacks: HomeActivityVMCallbacks? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        exitDialogBinding = LayoutExitDialogBinding.inflate(layoutInflater)
        setContentView(exitDialogBinding.root)
        
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
        
        setCancelable(true)
        

        exitDialogBinding.noTv.setOnClickListener {
            exitAppDialogCallbacks?.notExitApp()
            dismissDialog()
        }
        exitDialogBinding.yesTv.setOnClickListener {
            exitAppDialogCallbacks?.getCloseAppDialog()
            dismissDialog()
        }
    }

    fun showDialog() {
        try {
            if (!isShowing && !activity.isFinishing) this.show()
        } catch (e: Exception) {
            Log.e("ExitAppDialog", "showDialog Error: ${e.message}")
        }
    }

    private fun dismissDialog() {
        try {
            if (isShowing) this.dismiss()
        } catch (e: Exception) {
            Log.e("ExitAppDialog", "dismissDialog Error: ${e.message}")
        }
    }
}

interface HomeActivityVMCallbacks {
    fun getCloseAppDialog() {}
    fun notExitApp()
}

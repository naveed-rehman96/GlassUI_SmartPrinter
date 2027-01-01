package com.glassprint.scanner.app.util

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences


class PreferenceManager {
    private var initialized = false
    private lateinit var preferences: SharedPreferences
    fun init(context: Context) {
        preferences = context.getSharedPreferences(context.packageName + "_preferences", ContextWrapper.MODE_PRIVATE)
        initialized = true
    }

    fun savedImagePath(abc: String) {
        if (initialized) preferences.edit().putString("saved_path", abc).apply()
    }

    fun saveStringPreferences(key: String, value: String) {
        if (initialized) preferences.edit().putString(key, value).apply()
    }

    fun getStringPrefrences(key: String): String {
        return if (initialized) preferences.getString(key, "")!! else ""
    }

    fun saveBooleansPrefrences(key: String, value: Boolean) {
       preferences.edit().putBoolean(key, value).apply()
    }
    fun getBooleansPrefrences(key: String): Boolean {
        return if (initialized) preferences.getBoolean(key, true) else false
    }

    fun saveBoardingsBooleansPrefrences(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }
    fun getBoardingsBooleansPrefrences(key: String): Boolean {
        return if (initialized) preferences.getBoolean(key, false) else false
    }

    fun saveRatingPrefrences(key: String, value: Boolean) {
       preferences.edit().putBoolean(key, value).apply()
    }
    fun getRatingPrefrences(key: String): Boolean {
        return if (initialized) preferences.getBoolean(key, false) else false
    }

    fun saveIntPrefrences(key: String, value: Int) {
        if (initialized) preferences.edit().putInt(key, value).apply()
    }
    fun getIntPrefrences(key: String): Int {
        return if (initialized) preferences.getInt(key, 1) else 1
    }
    fun saveLongPrefrences(key: String, value: Long) {
        if (initialized) preferences.edit().putLong(key, value).apply()
    }

    fun getLongPrefrences(key: String): Long {
        return if (initialized) preferences.getLong(key, 1) else 1
    }


    fun saveOnBoardingsBooleansPrefrences(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }
    fun getOnBoardingsBooleansPrefrences(key: String): Boolean {
        return if (initialized) preferences.getBoolean(key, false) else false
    }
}

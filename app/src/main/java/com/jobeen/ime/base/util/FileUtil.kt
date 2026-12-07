package com.jobeen.ime.base.util

import android.content.Context
import android.os.Environment

@Suppress("NOTHING_TO_INLINE")
inline fun Context.isStorageAvailable(): Boolean {
    return Environment.MEDIA_MOUNTED == Environment.getExternalStorageState()
}


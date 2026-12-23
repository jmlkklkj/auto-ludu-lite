package com.auto.ludu.util

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

object ScreenMetricsHelper {

    data class ScreenSize(val width: Int, val height: Int, val density: Float)

    @Suppress("DEPRECATION")
    fun getRealScreenSize(context: Context): ScreenSize {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            ScreenSize(
                width = bounds.width().coerceAtLeast(1),
                height = bounds.height().coerceAtLeast(1),
                density = density,
            )
        } else {
            val dm = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(dm)
            ScreenSize(
                width = dm.widthPixels.coerceAtLeast(1),
                height = dm.heightPixels.coerceAtLeast(1),
                density = dm.density.coerceAtLeast(0.5f),
            )
        }
    }

    fun dpToPx(context: Context, dp: Float): Int {
        return (dp * context.resources.displayMetrics.density + 0.5f).toInt()
    }
}

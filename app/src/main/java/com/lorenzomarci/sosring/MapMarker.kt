package com.lorenzomarci.sosring

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.res.ResourcesCompat
import kotlin.math.ceil

object MapMarker {
    private const val RADIUS_DP = 21f
    private const val BORDER_DP = 3f
    private const val TEXT_SP = 15f

    fun create(context: Context, initials: String): Bitmap {
        val metrics = context.resources.displayMetrics
        val radius = RADIUS_DP * metrics.density
        val center = ceil(radius)
        val size = (center * 2).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawCircle(center, center, radius, paint)
        paint.color = ThemeManager.color(context, R.attr.tokenAction)
        canvas.drawCircle(center, center, radius - BORDER_DP * metrics.density, paint)
        paint.color = ThemeManager.color(context, R.attr.tokenOnAction)
        paint.typeface = ResourcesCompat.getFont(context, R.font.figtree_bold)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = TEXT_SP * metrics.density
        canvas.drawText(initials, center, center - (paint.ascent() + paint.descent()) / 2f, paint)
        return bitmap
    }
}

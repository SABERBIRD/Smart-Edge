package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHostView
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import kotlin.math.roundToInt

// Logical cell size for RemoteViews. Changing the sidebar scale should not switch layouts.
internal const val WIDGET_CELL_WIDTH_DP = 87
internal const val WIDGET_CELL_HEIGHT_DP = 96

/** Keep gesture targets in grid coordinates. Android maps touches through the child's scale. */
internal class WidgetTile(private val widget: AppWidgetHostView) : ViewGroup(widget.context) {
    private var logicalWidth = 0
    private var logicalHeight = 0

    init {
        addView(widget)
        widget.pivotX = 0f
        widget.pivotY = 0f
    }

    @Suppress("DEPRECATION")
    fun setSpan(cell: Cell, committed: Boolean) {
        logicalWidth = cell.w * WIDGET_CELL_WIDTH_DP
        logicalHeight = cell.h * WIDGET_CELL_HEIGHT_DP
        // Avoid asking providers to rebuild RemoteViews during drag previews.
        if (!committed) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            widget.updateAppWidgetSize(Bundle(), listOf(SizeF(logicalWidth.toFloat(), logicalHeight.toFloat())))
        } else {
            widget.updateAppWidgetSize(Bundle(), logicalWidth, logicalHeight, logicalWidth, logicalHeight)
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val density = resources.displayMetrics.density
        widget.measure(
            MeasureSpec.makeMeasureSpec((logicalWidth * density).roundToInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((logicalHeight * density).roundToInt(), MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = widget.measuredWidth
        val h = widget.measuredHeight
        val scale = minOf(width.toFloat() / w, height.toFloat() / h)
        widget.scaleX = scale
        widget.scaleY = scale
        val x = ((width - w * scale) / 2).roundToInt()
        val y = ((height - h * scale) / 2).roundToInt()
        widget.layout(x, y, x + w, y + h)
    }
}

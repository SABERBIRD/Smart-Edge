package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

class PanelGridLayout(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val store = PanelGridStore(context)
    private val prefs = PanelPreferences(context)
    private val manager = AppWidgetManager.getInstance(context)
    var host: AppWidgetHost? = null
    var onRemoved: (() -> Unit)? = null
    private val views = linkedMapOf<String, View>()
    private var items = emptyList<GridItem>()
    private var positions: Map<String, Cell> = emptyMap()
    private var selected: String? = null
    private var pressed: String? = null
    private var edge = Edge.MOVE
    private var startX = 0f
    private var startY = 0f
    private var startCell: Cell? = null
    private var lastTarget: Cell? = null
    private var targetValid = false
    private var preview: Map<String, Cell>? = null
    private var moving = false
    private var folder = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private enum class Edge {
        MOVE,
        LEFT,
        TOP,
        RIGHT,
        BOTTOM,
        REMOVE,
    }

    var editing = false
        set(value) {
            field = value
            resetGesture()
            selected = null
            requestLayout()
            invalidate()
        }

    private val cols
        get() = store.grid.columns

    private val cw
        get() = (width.toFloat() / cols).coerceAtLeast(1f)

    var editHeightLimit = Int.MAX_VALUE
        set(value) {
            if (field == value) return
            field = value
            if (editing) requestLayout()
        }

    private val ch
        get() = if (editing && !folder) {
            minOf(store.cellHeight, (editHeightLimit / store.grid.rows).coerceAtLeast(1))
        } else store.cellHeight

    private fun dp(v: Int) = context.dpToPx(v).toFloat()

    private fun haptic() {
        if (prefs.hapticEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun display(adapter: PanelAppsAdapter, inFolder: Boolean) {
        resetGesture()
        folder = inFolder
        val apps = adapter.currentList
        val appIndices = apps.withIndex().associate { "app:" + it.value.identifier to it.index }
        val saved = if (folder) emptyList() else store.items()
        val available = saved.filter { it.widgetId != null || it.key in appIndices }.toMutableList()
        val synthetic = apps.filter { app -> available.none { it.key == "app:" + app.identifier } }
        val taken = store.grid.place(available).values.toMutableList()
        for (app in synthetic) {
            val next =
                if (folder) Cell(available.size % cols, available.size / cols)
                else store.grid.free(Cell(0, 0), taken) ?: continue
            available.add(GridItem("app:" + app.identifier, next))
            taken.add(next)
        }
        positions =
            if (folder) available.associate { it.key to it.home } else store.grid.place(available)
        items = available
        val previous = views.toMap()
        views.clear()
        removeAllViews()
        for (item in items) {
            val cell = positions[item.key] ?: continue
            val id = item.widgetId
            val view =
                if (id == null) {
                    val index = appIndices[item.key] ?: continue
                    adapter
                        .onCreateViewHolder(this, adapter.getItemViewType(index))
                        .also { adapter.onBindViewHolder(it, index) }
                        .itemView
                } else {
                    val info = manager.getAppWidgetInfo(id) ?: continue
                    if (info.provider.flattenToString() != item.provider) continue
                    previous[item.key]
                        ?: host?.createView(context, id, info)?.apply {
                            background =
                                GradientDrawable().apply {
                                    setColor(0x1AFFFFFF)
                                    cornerRadius = dp(16)
                                }
                            clipToOutline = true
                        }
                        ?: continue
                }
            views[item.key] = view
            addView(view)
            if (id != null) updateOptions(id, cell)
        }
        requestLayout()
        invalidate()
    }

    private fun updateOptions(id: Int, c: Cell) {
        val density = resources.displayMetrics.density
        // Report the real on-screen cell width once laid out; height uses the non-edit cell
        // height because edit mode compresses rows to fit the viewport.
        val cellW = if (width > 0) cw else store.cellWidth.toFloat()
        val w = (c.w * cellW / density).roundToInt()
        val h = (c.h * store.cellHeight / density).roundToInt()
        val options = manager.getAppWidgetOptions(id)
        if (
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) == w &&
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) == h
        )
            return
        for (key in
            listOf(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
            )) options.putInt(key, w)
        for (key in
            listOf(
                AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
            )) options.putInt(key, h)
        manager.updateAppWidgetOptions(id, options)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw)
            for (item in items) {
                val id = item.widgetId ?: continue
                positions[item.key]?.let { updateOptions(id, it) }
            }
    }

    fun rowOf(identifier: String) = positions["app:" + identifier]?.y ?: 0

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val rows = if (folder) (items.size + cols - 1) / cols else store.grid.rows
        setMeasuredDimension(w, rows * ch)
        for ((key, v) in views) {
            val c = (preview ?: positions)[key] ?: continue
            v.measure(
                MeasureSpec.makeMeasureSpec(c.w * w / cols, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(c.h * ch, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for ((key, v) in views) {
            val c = (preview ?: positions)[key] ?: continue
            val x = (c.x * cw).roundToInt()
            val y = c.y * ch
            val oldX = v.x
            val oldY = v.y
            val animate = moving && key != pressed && v.isLaidOut && (x != v.left || y != v.top)
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            if (animate) {
                v.translationX = oldX - x
                v.translationY = oldY - y
                v.animate().translationX(0f).translationY(0f).setDuration(220).start()
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = editing && !folder

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!editing || folder) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                startX = ev.x
                startY = ev.y
                val active = selected
                val resize = active?.let { handleAt(it, ev.x, ev.y) }
                pressed =
                    if (resize != null) active
                    else
                        positions.entries
                            .firstOrNull { (_, c) ->
                                ev.x >= c.x * cw &&
                                    ev.x < (c.x + c.w) * cw &&
                                    ev.y >= c.y * ch &&
                                    ev.y < (c.y + c.h) * ch
                            }
                            ?.key
                startCell = positions[pressed]
                val c = startCell
                edge =
                    when {
                        resize != null -> resize
                        c != null && ev.x - c.x * cw < dp(20) && ev.y - c.y * ch < dp(20) ->
                            Edge.REMOVE
                        else -> Edge.MOVE
                    }
            }
            MotionEvent.ACTION_MOVE -> move(ev.x, ev.y)
            MotionEvent.ACTION_UP -> {
                val key = pressed
                if (key != null) {
                    if (moving || edge != Edge.REMOVE) move(ev.x, ev.y)
                    if (moving) {
                        val c = preview?.get(key)
                        if (c != null && c != startCell) {
                            val all = store.items()
                            val source = all.find { it.key == key } ?: items.firstOrNull { it.key == key }
                            if (source != null)
                                store.save(
                                    all.filterNot { it.key == key } +
                                        source.copy(home = c, priority = System.currentTimeMillis())
                                )
                            key.removePrefix("widget:").toIntOrNull()?.let { updateOptions(it, c) }
                        }
                        if (key.startsWith("widget:")) selected = key
                        haptic()
                    } else if (edge == Edge.REMOVE) {
                        val item = items.firstOrNull { it.key == key }
                        if (item == null) {
                            resetGesture()
                            invalidate()
                            return true
                        }
                        if (key == "app:smartedge.tool.tools") prefs.showToolsPanelButton = false
                        item.widgetId?.let { host?.deleteAppWidgetId(it) }
                        if (item.widgetId == null) prefs.removeApp(key.removePrefix("app:"))
                        store.save(store.items().filter { it.key != key })
                        selected = null
                    } else selected = key.takeIf { it.startsWith("widget:") }
                } else selected = null
                val refresh = moving || edge == Edge.REMOVE
                resetGesture()
                if (refresh) onRemoved?.invoke()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> resetGesture()
        }
        return true
    }

    private fun move(x: Float, y: Float) {
        val key = pressed ?: return
        val c = startCell ?: return
        if (edge == Edge.REMOVE) return
        val dx = x - startX
        val dy = y - startY
        if (!moving && maxOf(abs(dx), abs(dy)) <= ViewConfiguration.get(context).scaledTouchSlop)
            return
        if (!moving) {
            moving = true
            haptic()
        }
        val ix = (dx / cw).roundToInt()
        val iy = (dy / ch).roundToInt()
        val target =
            when (edge) {
                Edge.LEFT -> Cell(c.x + ix, c.y, c.w - ix, c.h)
                Edge.RIGHT -> c.copy(w = c.w + ix)
                Edge.TOP -> Cell(c.x, c.y + iy, c.w, c.h - iy)
                Edge.BOTTOM -> c.copy(h = c.h + iy)
                else -> c.copy(x = c.x + ix, y = c.y + iy)
            }
        val resize = edge != Edge.MOVE
        val inside = x >= 0 && x < width && y >= 0 && y < height
        val limits = if (resize) bounds(key) else null
        val valid =
            if (resize) {
                limits != null &&
                    target.w in limits.min.w..limits.max.w &&
                    target.h in limits.min.h..limits.max.h
            } else inside
        val solution = if (valid) store.grid.solve(items, key, target, positions.keys) else null
        targetValid = solution != null
        // Keep the last size that fit while the handle moves past a limit or hits an obstacle.
        if (!resize || solution != null) preview = solution
        if (lastTarget != target) haptic()
        lastTarget = target
        if (!resize)
            views[key]?.let { v ->
                val base = preview?.get(key) ?: c
                v.translationX = dx + (c.x - base.x) * cw
                v.translationY = dy + (c.y - base.y) * ch
                v.scaleX = 1.06f
                v.scaleY = 1.06f
                v.translationZ = dp(6)
            }
        requestLayout()
        invalidate()
    }

    private fun resetGesture() {
        views.values.forEach { v ->
            v.animate().cancel()
            v.translationX = 0f
            v.translationY = 0f
            v.translationZ = 0f
            v.scaleX = 1f
            v.scaleY = 1f
        }
        pressed = null
        moving = false
        preview = null
        lastTarget = null
        targetValid = false
        startCell = null
        parent?.requestDisallowInterceptTouchEvent(false)
        requestLayout()
        invalidate()
    }

    private fun bounds(key: String) =
        items
            .find { it.key == key }
            ?.widgetId
            ?.let { manager.getAppWidgetInfo(it) }
            ?.let(store::bounds)

    private fun handles(key: String, c: Cell): Map<Edge, Pair<Float, Float>> {
        val b = bounds(key) ?: return emptyMap()
        val x = c.x * cw
        val y = c.y * ch.toFloat()
        val w = c.w * cw
        val h = c.h * ch.toFloat()
        val result = mutableMapOf<Edge, Pair<Float, Float>>()
        if (b.min.w != b.max.w) {
            result[Edge.LEFT] = x to y + h / 2
            result[Edge.RIGHT] = x + w to y + h / 2
        }
        if (b.min.h != b.max.h) {
            result[Edge.TOP] = x + w / 2 to y
            result[Edge.BOTTOM] = x + w / 2 to y + h
        }
        return result
    }

    private fun handleAt(key: String, x: Float, y: Float): Edge? =
        positions[key]?.let { c ->
            handles(key, c)
                .entries
                .firstOrNull { (_, p) -> abs(p.first - x) <= dp(18) && abs(p.second - y) <= dp(18) }
                ?.key
        }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (!editing || folder || !prefs.editWiggle || !android.animation.ValueAnimator.areAnimatorsEnabled()
            || child === views[selected] || child === views[pressed]) {
            return super.drawChild(canvas, child, drawingTime)
        }
        val phase = (drawingTime % 320) * (2 * Math.PI / 320) + indexOfChild(child)
        val angle = (1.2 * kotlin.math.sin(phase)).toFloat()
        val previous = canvas.save()
        canvas.rotate(angle, child.x + child.width / 2f, child.y + child.height / 2f)
        val more = super.drawChild(canvas, child, drawingTime)
        canvas.restoreToCount(previous)
        postInvalidateOnAnimation()
        return more
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (editing && !folder) {
            paint.color = 0x24FFFFFF
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1)
            paint.pathEffect = DashPathEffect(floatArrayOf(dp(4), dp(3)), 0f)
            for (y in 0 until store.grid.rows) for (x in 0 until cols) canvas.drawRoundRect(
                x * cw + 2,
                y * ch + 2f,
                (x + 1) * cw - 2,
                (y + 1) * ch - 2f,
                dp(14),
                dp(14),
                paint,
            )
            paint.pathEffect = null
        }
        super.dispatchDraw(canvas)
        if (!editing || folder) return
        for ((key, c) in preview ?: positions) {
            if (key !in views) continue
            val x = c.x * cw + dp(10)
            val y = c.y * ch + dp(10)
            paint.style = Paint.Style.FILL
            paint.color = 0xff3a3d45.toInt()
            canvas.drawCircle(x, y, dp(9), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1)
            paint.color = 0x40FFFFFF
            canvas.drawCircle(x, y, dp(9), paint)
            paint.color = Color.WHITE
            canvas.drawLine(x - dp(3), y - dp(3), x + dp(3), y + dp(3), paint)
            canvas.drawLine(x + dp(3), y - dp(3), x - dp(3), y + dp(3), paint)
        }
        val target = lastTarget ?: (preview ?: positions)[selected] ?: return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2)
        paint.color =
            if (moving) {
                if (targetValid) 0xff2ecc71.toInt() else 0xffef4444.toInt()
            } else if (prefs.useCustomAccent)
                runCatching { Color.parseColor(prefs.accentColor) }.getOrDefault(0xff4a9eff.toInt())
            else 0xff4a9eff.toInt()
        canvas.drawRoundRect(
            target.x * cw + 1,
            target.y * ch + 1f,
            (target.x + target.w) * cw - 1,
            (target.y + target.h) * ch - 1f,
            dp(12),
            dp(12),
            paint,
        )
        if (!moving)
            selected?.let { key ->
                paint.style = Paint.Style.FILL
                handles(key, target).values.forEach { (x, y) ->
                    canvas.drawCircle(x, y, dp(8), paint)
                }
            }
    }
}

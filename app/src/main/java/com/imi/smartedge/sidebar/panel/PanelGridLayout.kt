package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.os.Build
import android.util.AttributeSet
import android.view.ContextThemeWrapper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import androidx.core.view.doOnNextLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pinned-apps grid of the side panel. Rows are unbounded and scroll inside [scroller]; in edit
 * mode one fully empty row is always shown below the content so it can grow.
 *
 * Long press always picks an item up and dragging moves it on the grid. With "Drag to
 * Split-Screen" on, dragging an app past the panel's edge hands it to [splitHost], which shows the
 * split, freeform and cancel targets and can hand the drag back. Edit mode (remove, resize) is
 * entered from the pencil button below the grid.
 */
class PanelGridLayout(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val store = PanelGridStore(context)
    private val prefs = PanelPreferences(context)
    private val manager = AppWidgetManager.getInstance(context)
    var host: AppWidgetHost? = null
    var onRemoved: (() -> Unit)? = null
    var splitHost: SplitDragHost? = null
    /** Vertical scroller hosting this grid, used for auto-scroll while dragging. */
    var scroller: ScrollView? = null
    private val views = linkedMapOf<String, View>()
    private val apps = mutableMapOf<String, AppInfo>()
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
    private var dragArmed = false
    private var gestureRows = 0
    private var folder = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var outside = false

    /** False after the icon came back from the zones, until the finger is over the panel again. */
    private var handOffArmed = true

    /** Receives an app dragged out of the panel while drag-to-split is on. */
    interface SplitDragHost {
        fun isOutsidePanel(rawX: Float, rawY: Float): Boolean

        fun onSplitDragStart(app: AppInfo, icon: android.graphics.drawable.Drawable?, rawX: Float, rawY: Float)

        /** Returns true when the finger is back on the panel and the grid should continue. */
        fun onSplitDragMove(rawX: Float, rawY: Float): Boolean

        fun onSplitDragEnd(rawX: Float, rawY: Float, drop: Boolean)
    }

    private enum class Edge {
        MOVE,
        LEFT,
        TOP,
        RIGHT,
        BOTTOM,
        REMOVE,
    }

    val isDragging
        get() = dragArmed || moving

    /** A widget held and released in place asks for edit mode with that widget selected. */
    var onEditRequest: ((String) -> Unit)? = null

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

    private val ch
        get() = store.cellHeight

    private fun dp(v: Int) = context.dpToPx(v).toFloat()

    private fun haptic() {
        if (prefs.hapticEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private val longPress = Runnable {
        val key = pressed
        dragArmed = true
        edge = Edge.MOVE
        gestureRows = displayRows()
        parent?.requestDisallowInterceptTouchEvent(true)
        if (prefs.hapticEnabled) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        views[key]?.apply {
            scaleX = 1.06f
            scaleY = 1.06f
            translationZ = dp(6)
        }
        requestLayout()
        invalidate()
    }

    fun display(adapter: PanelAppsAdapter, inFolder: Boolean) {
        resetGesture()
        folder = inFolder
        val list = adapter.currentList
        val appIndices = list.withIndex().associate { "app:" + it.value.identifier to it.index }
        apps.clear()
        list.forEach { apps["app:" + it.identifier] = it }
        val saved = if (folder) emptyList() else store.items()
        val available = saved.filter { it.widgetId != null || it.key in appIndices }.toMutableList()
        val synthetic = list.filter { app -> available.none { it.key == "app:" + app.identifier } }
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
                        .apply {
                            // The grid owns long press; split-screen is reached by dragging out.
                            setOnLongClickListener(null)
                            isLongClickable = false
                        }
                } else {
                    val info = manager.getAppWidgetInfo(id) ?: continue
                    if (info.provider.flattenToString() != item.provider) continue
                    previous[item.key]
                        ?: host?.createView(context, id, info)?.let(::WidgetTile)
                        ?: continue
                }
            views[item.key] = view
            addView(view)
            if (view is WidgetTile) view.setSpan(cell, committed = true)
        }
        requestLayout()
        invalidate()
    }

    fun revealWidget(id: Int) {
        doOnNextLayout {
            val cell = positions["widget:$id"] ?: return@doOnNextLayout
            requestRectangleOnScreen(android.graphics.Rect(
                (cell.x * cw).toInt(), cell.y * ch,
                ((cell.x + cell.w) * cw).toInt(), (cell.y + 1) * ch
            ))
        }
    }

    /** Selects an item in edit mode, showing its resize frame. */
    fun select(key: String) {
        if (!editing) return
        selected = key
        doOnNextLayout { if (editing && positions.containsKey(key)) invalidate() }
        invalidate()
    }

    fun rowOf(identifier: String) = positions["app:" + identifier]?.y ?: 0

    private fun usedRows(map: Map<String, Cell>) = map.values.maxOfOrNull { it.y + it.h } ?: 0

    private fun displayRows(): Int {
        if (folder) return (items.size + cols - 1) / cols
        val content = usedRows(preview ?: positions)
        val spare = if (editing || isDragging) 1 else 0
        return maxOf(1, content + spare, if (isDragging) gestureRows else 0)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, displayRows() * ch)
        for ((key, v) in views) {
            val c = (preview ?: positions)[key] ?: continue
            if (v is WidgetTile) {
                v.setSpan(c, committed = false)
            } else {
                // Eight columns can be narrower than the icon plus its normal padding.
                val icon = v.findViewById<ImageView>(R.id.ivAppIcon)
                val rich = prefs.uiTheme == PanelPreferences.THEME_RICH
                val preferred = dp(if (rich) 44 else 40) * store.scale
                val room = w / cols - dp(if (rich) 16 else 4)
                val size = minOf(preferred, room).toInt().coerceAtLeast(1)
                icon.layoutParams.width = size
                icon.layoutParams.height = size
            }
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

    private fun keyAt(x: Float, y: Float) =
        positions.entries
            .firstOrNull { (_, c) ->
                x >= c.x * cw && x < (c.x + c.w) * cw && y >= c.y * ch && y < (c.y + c.h) * ch
            }
            ?.key

    private var childCancelled = false

    /** A widget gets twice the slop while being held, since its own views may shift the finger. */
    private fun movedPastLongPressSlop(ev: MotionEvent): Boolean {
        val slop = ViewConfiguration.get(context).scaledTouchSlop *
            (if (pressed?.startsWith("widget:") == true) 2 else 1)
        return maxOf(abs(ev.x - startX), abs(ev.y - startY)) > slop
    }

    private fun movedPastSlop(ev: MotionEvent) =
        maxOf(abs(ev.x - startX), abs(ev.y - startY)) > ViewConfiguration.get(context).scaledTouchSlop

    // Observe the whole stream, including empty cells and widgets that consume touch events.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (folder || editing) return super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            resetGesture()
            childCancelled = false
            startX = ev.x
            startY = ev.y
            pressed = keyAt(ev.x, ev.y)
            startCell = positions[pressed]
            if (pressed != null) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            if (pressed?.startsWith("widget:") == true) parent?.requestDisallowInterceptTouchEvent(true)
        } else if (dragArmed) {
            if (!childCancelled) {
                // Cancel the original click before taking over the gesture.
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                childCancelled = true
                cancel.recycle()
            }
            if (ev.actionMasked == MotionEvent.ACTION_UP && !moving && !outside && !movedPastSlop(ev)) {
                // Picked up and put back in place: an app stays as it was; a widget opens edit
                // mode with its resize frame, as on the home screen.
                val key = pressed
                resetGesture()
                if (key?.startsWith("widget:") == true) onEditRequest?.invoke(key)
                return true
            }
            return onTouchEvent(ev)
        } else if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(longPress)
        } else if (ev.actionMasked == MotionEvent.ACTION_MOVE && movedPastLongPressSlop(ev)) {
            removeCallbacks(longPress)
        }
        super.dispatchTouchEvent(ev)
        return true
    }

    override fun onDetachedFromWindow() {
        if (outside) endOutside(0f, 0f, drop = false)
        resetGesture()
        super.onDetachedFromWindow()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = editing && !folder

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (folder || (!editing && (!dragArmed || !childCancelled))) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                gestureRows = displayRows()
                val active = selected
                val resize = active?.let { handleAt(it, ev.x, ev.y) }
                pressed = if (resize != null) active else keyAt(ev.x, ev.y)
                startCell = positions[pressed]
                val c = startCell
                edge =
                    when {
                        resize != null -> resize
                        c != null && ev.x - c.x * cw < minOf(dp(28), cw * 0.45f) &&
                            ev.y - c.y * ch < minOf(dp(28), ch * 0.45f) ->
                            Edge.REMOVE
                        else -> Edge.MOVE
                    }
                // Swiping scrolls the list. A selected item or resize handle moves immediately.
                if (resize != null || (pressed != null && pressed == selected && edge == Edge.MOVE)) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    dragArmed = true
                } else if (pressed != null && edge == Edge.MOVE) {
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragArmed && movedPastSlop(ev)) {
                    resetGesture()
                    return true
                }
                if (!dragArmed) return true
                if (!editing && dragOutside(ev)) return true
                move(ev.x, ev.y)
            }
            MotionEvent.ACTION_UP -> {
                when {
                    outside -> endOutside(ev.rawX, ev.rawY, drop = true)
                    !dragArmed && movedPastSlop(ev) -> resetGesture()
                    else -> finish(ev)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (outside) endOutside(ev.rawX, ev.rawY, drop = false) else resetGesture()
            }
        }
        return true
    }

    /**
     * Hands an app dragged past the panel's edge to [splitHost], and takes it back when the host
     * reports that the finger rested on "Back to panel". Returns true while the host owns the drag.
     */
    private fun dragOutside(ev: MotionEvent): Boolean {
        val host = splitHost ?: return false
        if (outside) {
            if (!host.onSplitDragMove(ev.rawX, ev.rawY)) return true
            outside = false
            handOffArmed = false
            views[pressed]?.alpha = 1f
            return false
        }
        val app = apps[pressed] ?: return false
        if (!prefs.dragToSplit || app.type != AppInfo.Type.APP) return false
        if (!host.isOutsidePanel(ev.rawX, ev.rawY)) {
            handOffArmed = true
            return false
        }
        if (!handOffArmed) return false
        outside = true
        preview = null
        lastTarget = null
        targetValid = false
        val view = views[pressed]
        val icon = view?.findViewById<ImageView>(R.id.ivAppIcon)?.drawable
        view?.alpha = 0f
        host.onSplitDragStart(app, icon, ev.rawX, ev.rawY)
        requestLayout()
        invalidate()
        return true
    }

    private fun endOutside(rawX: Float, rawY: Float, drop: Boolean) {
        outside = false
        splitHost?.onSplitDragEnd(rawX, rawY, drop)
        resetGesture()
    }

    private fun finish(ev: MotionEvent) {
        val key = pressed
        if (key == null) {
            selected = null
            resetGesture()
            return
        }
        if (moving || edge != Edge.REMOVE) move(ev.x, ev.y)
        var refresh = false
        if (moving) {
            val c = preview?.get(key)
            // A move preview exists only while valid; a resize keeps its last size that fit.
            if (c != null && c != startCell) {
                val all = store.items()
                val source = all.find { it.key == key } ?: items.firstOrNull { it.key == key }
                if (source != null)
                    store.save(
                        all.filterNot { it.key == key } +
                            source.copy(home = c, priority = System.currentTimeMillis())
                    )
                refresh = true
            }
            if (editing) selected = key
            haptic()
        } else if (editing) {
            if (edge == Edge.REMOVE && !movedPastSlop(ev)) removeItem(key)
            else selected = key
        }
        resetGesture()
        if (refresh) onRemoved?.invoke()
        invalidate()
    }

    private fun removeItem(key: String) {
        val item = items.firstOrNull { it.key == key } ?: return
        val title =
            item.widgetId?.let { id ->
                manager.getAppWidgetInfo(id)?.loadLabel(context.packageManager)
            } ?: apps[key]?.appName ?: ""
        val remove = {
            if (key == "app:smartedge.tool.tools") prefs.showToolsPanelButton = false
            item.widgetId?.let { host?.deleteAppWidgetId(it) }
            if (item.widgetId == null) prefs.removeApp(key.removePrefix("app:"))
            store.save(store.items().filter { it.key != key })
            if (selected == key) selected = null
            onRemoved?.invoke()
        }
        // Shortcuts are easy to pin again. Widgets may lose their configuration.
        if (item.widgetId == null) {
            remove()
            return
        }
        try {
            val dialog =
                MaterialAlertDialogBuilder(ContextThemeWrapper(context, R.style.Theme_SidePanel_M3))
                    .setTitle(title)
                    .setMessage(R.string.dialog_remove_app_msg)
                    .setPositiveButton(R.string.btn_remove) { _, _ -> remove() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
            @Suppress("DEPRECATION")
            dialog.window?.setType(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
            )
            dialog.show()
        } catch (e: WindowManager.BadTokenException) {
            android.util.Log.w("PanelGrid", "Cannot show widget removal dialog", e)
        }
    }

    private fun autoScroll(y: Float) {
        val sv = scroller ?: return
        val top = sv.scrollY.toFloat()
        val bottom = top + sv.height
        val zone = dp(40)
        when {
            y < top + zone && sv.canScrollVertically(-1) -> sv.scrollBy(0, -dp(12).toInt())
            y > bottom - zone && sv.canScrollVertically(1) -> sv.scrollBy(0, dp(12).toInt())
        }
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
            gestureRows = maxOf(gestureRows, displayRows())
            haptic()
        }
        if (edge != Edge.LEFT && edge != Edge.RIGHT) autoScroll(y)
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
        // Items may go into the spare empty row; that row then becomes content and a new one appears.
        val withinRows = target.y >= 0 && target.y + target.h <= gestureRows
        val limits = if (resize) bounds(key) else null
        val valid =
            withinRows &&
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
        if (solution != null) {
            val grown = usedRows(solution) + 1
            if (grown > gestureRows) gestureRows = grown
        }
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
        removeCallbacks(longPress)
        handOffArmed = true
        views.values.forEach { v ->
            v.animate().cancel()
            v.alpha = 1f
            v.translationX = 0f
            v.translationY = 0f
            v.translationZ = 0f
            v.scaleX = 1f
            v.scaleY = 1f
        }
        pressed = null
        moving = false
        dragArmed = false
        preview = null
        lastTarget = null
        targetValid = false
        startCell = null
        gestureRows = 0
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

    override fun dispatchDraw(canvas: Canvas) {
        val showCells = (editing || isDragging) && !folder
        if (showCells) {
            paint.color = 0x24FFFFFF
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1)
            paint.pathEffect = DashPathEffect(floatArrayOf(dp(4), dp(3)), 0f)
            for (y in 0 until displayRows()) for (x in 0 until cols) canvas.drawRoundRect(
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
        if (!showCells) return
        if (editing)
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
        val target = (if (moving) lastTarget else null) ?: (preview ?: positions)[selected] ?: return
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
        if (!moving && editing)
            selected?.let { key ->
                paint.style = Paint.Style.FILL
                handles(key, target).values.forEach { (x, y) ->
                    canvas.drawCircle(x, y, dp(8), paint)
                }
            }
    }
}

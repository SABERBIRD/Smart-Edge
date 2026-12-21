package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

internal const val PANEL_HOST_ID = 0x5E0E
internal const val GRID_ITEMS = "panel_grid_items"
/** Rows are unbounded on screen (the grid scrolls); this only bounds the placement search. */
internal const val GRID_ROW_LIMIT = 400
internal const val GRID_MAX_COLUMNS = 8
internal const val WIDGET_MAX_ROWS = 8

internal class PanelGridStore(val context: Context) {
    private val prefs = PanelPreferences(context)
    private val storage = prefs.prefs
    val grid get() = GridPlacement(prefs.panelColumns, GRID_ROW_LIMIT)
    val scale get() = context.getAutoScalingFactor() * prefs.scaleFactor
    val cellWidth get() = (58 * context.resources.displayMetrics.density * scale).toInt().coerceAtLeast(1)
    val cellHeight get() = (64 * context.resources.displayMetrics.density * scale).toInt().coerceAtLeast(1)

    fun items(): List<GridItem> {
        val pinned = buildList {
            prefs.getPanelApps().forEach { add("app:" + it) }
            if (prefs.showTools && prefs.showToolsPanelButton) add("app:smartedge.tool.tools")
        }.distinct()
        val saved = read(storage.getString(GRID_ITEMS, null))
        val items = saved.filter { it.widgetId != null || it.key in pinned }.toMutableList()
        val layout = grid
        val taken = layout.place(items).values.toMutableList()
        for (key in pinned) {
            if (items.any { it.key == key }) continue
            val c = layout.free(Cell(0, 0), taken) ?: Cell(0, layout.rows + items.size)
            items.add(GridItem(key, c))
            taken.add(c)
        }
        if (items != saved) save(items)
        return items
    }

    fun resize(columns: Int): Boolean {
        if (columns !in 1..GRID_MAX_COLUMNS) return false
        val placed = grid.resized(items(), columns) ?: return false
        save(placed, columns)
        return true
    }

    fun save(items: List<GridItem>, columns: Int? = null) {
        val json = JSONArray()
        for (item in items) {
            json.put(JSONObject().apply {
                put("key", item.key)
                put("hc", item.home.x)
                put("hr", item.home.y)
                put("w", item.home.w)
                put("h", item.home.h)
                put("t", item.priority)
                if (item.provider.isNotEmpty()) {
                    put("provider", item.provider)
                    put("appWidgetId", item.widgetId)
                }
            })
        }
        val edit = storage.edit().putString(GRID_ITEMS, json.toString())
        if (columns != null) edit.putInt(PanelPreferences.KEY_PANEL_COLUMNS, columns)
        edit.apply()
    }

    fun addWidget(id: Int, info: AppWidgetProviderInfo): Boolean {
        val items = items()
        if (items.any { it.widgetId == id }) return true
        val bounds = bounds(info)
        val taken = grid.place(items).values
        val cell = grid.free(bounds.default, taken) ?: grid.free(bounds.min, taken) ?: return false
        save(items + GridItem("widget:$id", cell, System.currentTimeMillis(), info.provider.flattenToString()))
        return true
    }

    fun bounds(info: AppWidgetProviderInfo): WidgetBounds {
        val density = context.resources.displayMetrics.density
        val cellWidth = (WIDGET_CELL_WIDTH_DP * density).toInt()
        val cellHeight = (WIDGET_CELL_HEIGHT_DP * density).toInt()
        fun cells(px: Int, cell: Int) = ceil(px.toDouble() / cell).toInt().coerceAtLeast(1)
        fun axis(default: Int, min: Int, max: Int, limit: Int, resizable: Boolean): Triple<Int, Int, Int> {
            if (!resizable) return Triple(default, default, default)
            val upper = max.coerceAtMost(limit).coerceAtLeast(min)
            return Triple(default.coerceIn(min, upper), min, upper)
        }
        val modern = Build.VERSION.SDK_INT >= 31
        val w = if (modern && info.targetCellWidth > 0) info.targetCellWidth else cells(info.minWidth, cellWidth)
        val h = if (modern && info.targetCellHeight > 0) info.targetCellHeight else cells(info.minHeight, cellHeight)
        val minW = cells(if (info.minResizeWidth > 0) info.minResizeWidth else info.minWidth, cellWidth)
        val minH = cells(if (info.minResizeHeight > 0) info.minResizeHeight else info.minHeight, cellHeight)
        val maxW = if (modern && info.maxResizeWidth > 0) info.maxResizeWidth / cellWidth else grid.columns
        val maxH = if (modern && info.maxResizeHeight > 0) info.maxResizeHeight / cellHeight else WIDGET_MAX_ROWS
        val x = axis(w, minW, maxW, grid.columns, info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0)
        val y = axis(h, minH, maxH, WIDGET_MAX_ROWS, info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0)
        return WidgetBounds(
            Cell(0, 0, x.first, y.first),
            Cell(0, 0, x.second, y.second),
            Cell(0, 0, x.third, y.third)
        )
    }

    companion object {
        fun read(raw: String?): List<GridItem> {
            val array = runCatching { JSONArray(raw ?: "[]") }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val key = o.optString("key")
                val widget = key.startsWith("widget:") && key.substringAfter(':').toIntOrNull()?.let { it > 0 } == true
                if (!widget && !key.startsWith("app:")) return@mapNotNull null
                val cell = Cell(
                    o.optInt("hc").coerceIn(0, 10000),
                    o.optInt("hr").coerceIn(0, 10000),
                    if (widget) o.optInt("w", 1).coerceIn(1, GRID_MAX_COLUMNS) else 1,
                    if (widget) o.optInt("h", 1).coerceIn(1, WIDGET_MAX_ROWS) else 1
                )
                GridItem(key, cell, o.optLong("t"), o.optString("provider"))
            }.distinctBy { it.key }
        }
    }
}

internal data class WidgetBounds(val default: Cell, val min: Cell, val max: Cell)

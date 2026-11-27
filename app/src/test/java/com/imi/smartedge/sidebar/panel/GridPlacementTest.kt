package com.imi.smartedge.sidebar.panel

import org.junit.Assert.*
import org.junit.Test

class GridPlacementTest {
    private val grid = GridPlacement(3, 2)
    private val app = GridItem("app:a", Cell(0, 0))
    private val widget = GridItem("widget:1", Cell(1, 0, 2, 1))
    private val snapshot = listOf(app, widget)

    @Test fun previewAndReturnPreserveOriginalHomes() {
        val preview = grid.solve(snapshot, app.key, Cell(1, 0))!!
        assertNotEquals(widget.home, preview[widget.key])
        assertEquals(grid.place(snapshot), grid.solve(snapshot, app.key, app.home))
        val committed = listOf(app.copy(home = Cell(1, 0), priority = 1), widget)
        assertEquals(preview, grid.place(committed))
        assertEquals(widget.home, grid.solve(committed, app.key, app.home)!![widget.key])
        assertEquals(widget.home, grid.place(listOf(widget))[widget.key])
    }

    @Test fun rejectsOutOfBoundsAndImpossibleResize() {
        assertNull(grid.solve(snapshot, widget.key, Cell(2, 0, 2, 1)))
        assertNull(grid.solve(snapshot, widget.key, Cell(0, 0, 3, 2)))
        assertEquals(widget.home, grid.place(snapshot)[widget.key])
    }

    @Test fun overflowReturnsWhenSpaceIsRestored() {
        val small = GridPlacement(1, 1)
        assertEquals(setOf(app.key), small.place(snapshot).keys)
        assertEquals(snapshot.size, grid.place(snapshot).size)
    }
}

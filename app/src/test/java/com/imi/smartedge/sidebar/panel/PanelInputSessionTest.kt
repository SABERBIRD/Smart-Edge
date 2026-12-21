package com.imi.smartedge.sidebar.panel

import org.junit.Assert.*
import org.junit.Test

class PanelInputSessionTest {
    private val session = PanelInputSession()

    @Test fun staleWindowAndKeyboardTransitionsCannotDismissPanel() {
        session.open(1000, true)
        assertFalse(session.canDismissForWindow(990))
        assertFalse(session.canDismissForWindow(1100))
        assertFalse(session.canDismissForWindow(1450))
        assertTrue(session.canDismissForWindow(1700))
    }

    @Test fun nonHandleOpeningHasNoGracePeriod() {
        session.open(1000, false)
        assertFalse(session.canDismissForWindow(990))
        assertTrue(session.canDismissForWindow(1001))
    }

    @Test fun backMustStartAndEndInSameSession() {
        session.open(1000, true)
        assertFalse(session.releaseBack(990, false))
        session.pressBack(1010)
        assertFalse(session.releaseBack(1010, true))
        session.pressBack(1100)
        session.open(1200, true)
        assertFalse(session.releaseBack(1100, false))
        session.pressBack(1220)
        assertTrue(session.releaseBack(1220, false))
    }
}

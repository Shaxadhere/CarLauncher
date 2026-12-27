package com.carlauncher.ct200h

import org.junit.Assert.*
import org.junit.Test

class DockTest {
    @Test fun savedBar() {
        assertEquals(DockList.DEFAULT, DockList.parse(null)); assertEquals(emptyList<String>(), DockList.parse(""))
        assertEquals(listOf("NAV", "app:a/b"), DockList.parse("NAV\napp:a/b\nNAV"))
    }

    @Test fun addingStopsWhenFull() {
        assertEquals(listOf("NAV"), DockList.add(listOf("NAV"), "NAV"))
        val full = List(DockList.MAX) { "app:$it" }; assertEquals(full, DockList.add(full, "NAV"))
    }

    @Test fun movingStaysInside() {
        val l = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), DockList.move(l, "a", 1)); assertEquals(l, DockList.move(l, "a", -1)); assertEquals(l, DockList.move(l, "c", 1))
    }
}

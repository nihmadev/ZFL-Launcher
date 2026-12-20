package com.zfl.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterWidgetTest {
    private val layout = LayoutData(
        pages = listOf((0 until 12).map { AppItem("a$it") }),
        dock = emptyList(),
        today = emptyList(),
        grid = GridSpec(4, 6),
    )

    @Test
    fun placesWidgetAtTopOfFirstPageKeepingEveryApp() {
        val next = layout.withStarterWidget(StarterWidget.Clock)
        val widget = next.pages[0][0] as WidgetItem
        assertEquals(STARTER_WIDGET_ID, widget.id)
        assertEquals(WidgetKind.Clock, widget.kind)
        assertEquals(WidgetSize.Medium, widget.size)
        assertEquals(layout.allAppKeys(), next.allAppKeys())
        assertEquals(StarterWidget.Clock, starterWidgetOf(next))
    }

    @Test
    fun choosingAgainReplacesTheWidget() {
        val next = layout.withStarterWidget(StarterWidget.Clock).withStarterWidget(StarterWidget.SmartStack)
        assertEquals(1, next.allPageWidgets().count { it.id == STARTER_WIDGET_ID })
        assertTrue(next.pages[0][0] is WidgetStack)
        assertEquals(StarterWidget.SmartStack, starterWidgetOf(next))
    }

    @Test
    fun noneRemovesAnEarlierChoice() {
        val next = layout.withStarterWidget(StarterWidget.Weather).withStarterWidget(StarterWidget.None)
        assertEquals(StarterWidget.None, starterWidgetOf(next))
        assertTrue(next.allPageWidgets().isEmpty())
        assertEquals(layout.allAppKeys(), next.allAppKeys())
    }
}

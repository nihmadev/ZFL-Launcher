package com.zfl.launcher.data

/** The widget the setup puts at the top of the first Home Screen page, or [None]. */
enum class StarterWidget { None, Clock, Calendar, Weather, SmartStack }

/** Fixed id of the setup's widget, so choosing again replaces it instead of adding another. */
const val STARTER_WIDGET_ID: String = "widget-setup"

/** The widget for [choice] in the largest size of Medium/Small that fits [grid]; null for [StarterWidget.None]. */
fun starterWidget(choice: StarterWidget, grid: GridSpec): PageWidget? {
    val size = if (grid.fits(WidgetSize.Medium.span)) WidgetSize.Medium else WidgetSize.Small
    return when (choice) {
        StarterWidget.None -> null
        StarterWidget.Clock -> WidgetItem(STARTER_WIDGET_ID, WidgetKind.Clock, size)
        StarterWidget.Calendar -> WidgetItem(STARTER_WIDGET_ID, WidgetKind.Calendar, size)
        StarterWidget.Weather -> WidgetItem(STARTER_WIDGET_ID, WidgetKind.Weather, size)
        StarterWidget.SmartStack -> smartStack(STARTER_WIDGET_ID, size)
    }
}

/**
 * The layout with [choice] at the top of the first page, replacing the widget an earlier pass of
 * the setup placed there (or just removing it for [StarterWidget.None]).
 */
fun LayoutData.withStarterWidget(choice: StarterWidget, dockCapacity: Int = DEFAULT_DOCK_CAPACITY): LayoutData {
    val base = if (findWidget(STARTER_WIDGET_ID) != null) removeWidget(STARTER_WIDGET_ID, dockCapacity) else this
    val widget = starterWidget(choice, grid) ?: return base
    return base.addWidget(widget, WidgetTarget.Page(0), dockCapacity)
}

/** Which starter widget [layout] holds, so the setup step shows the current choice when revisited. */
fun starterWidgetOf(layout: LayoutData?): StarterWidget {
    val widget = layout?.findWidget(STARTER_WIDGET_ID) ?: return StarterWidget.None
    return when (widget) {
        is WidgetStack -> StarterWidget.SmartStack
        is WidgetItem -> when (widget.kind) {
            WidgetKind.Clock -> StarterWidget.Clock
            WidgetKind.Calendar -> StarterWidget.Calendar
            WidgetKind.Weather -> StarterWidget.Weather
            else -> StarterWidget.None
        }
        else -> StarterWidget.None
    }
}

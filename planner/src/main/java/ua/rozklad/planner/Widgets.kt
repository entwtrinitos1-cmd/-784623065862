package ua.rozklad.planner

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

/** Общая логика обоих виджетов: на любое событие перерисовать всё. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetUpdater.ACTION_TICK) WidgetUpdater.updateAll(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdater.updateAll(context)
    }

    override fun onDisabled(context: Context) {
        WidgetUpdater.updateAll(context)
    }
}

/** Квадратный 2×2: таймер и текущий урок. */
class SmallWidget : BaseWidget()

/** Компактный 4×2: текущий урок, таймер, следующий. */
class NowWidget : BaseWidget()

/** Большой 4×5: текущий урок и весь день списком. */
class DayWidget : BaseWidget()

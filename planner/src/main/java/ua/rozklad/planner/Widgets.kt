package ua.rozklad.planner

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

/** Общая логика обоих виджетов: на любое событие перерисовать всё. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetUpdater.ACTION_TICK,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> WidgetUpdater.updateAll(context)
        }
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

package ua.rozklad.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDateTime
import java.time.ZoneId

/** Что показывать на виджете в данный момент. */
data class WidgetState(
    val status: String,
    val subject: String,
    val time: String,
    val mode: Int,              // 0 очно, 1 дистанційно, -1 вільно
    val targetMillis: Long?,    // момент, до которого идёт обратный отсчёт
    val timerLabel: String,
    val next: String,
    val progress: Int,
    val listDay: Int,           // какой день показывать списком
    val listTitle: String,
    val isToday: Boolean,
    val nowMin: Int,
    val currentIndex: Int,
    val nextTickMillis: Long
)

object WidgetUpdater {
    const val ACTION_TICK = "ua.rozklad.widget.TICK"

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val LIGHT = 0xFFD8D8D8.toInt()
    private const val DIM = 0xFF555555.toInt()
    private const val GRAY = 0xFFBBBBBB.toInt()
    private const val RED = 0xFFFF5A5F.toInt()

    private val ROWS = intArrayOf(R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5, R.id.row6, R.id.row7, R.id.row8, R.id.row9)
    private val NAMES = intArrayOf(R.id.n0, R.id.n1, R.id.n2, R.id.n3, R.id.n4, R.id.n5, R.id.n6, R.id.n7, R.id.n8, R.id.n9)
    private val TIMES = intArrayOf(R.id.t0, R.id.t1, R.id.t2, R.id.t3, R.id.t4, R.id.t5, R.id.t6, R.id.t7, R.id.t8, R.id.t9)

    fun updateAll(c: Context) {
        val mgr = AppWidgetManager.getInstance(c)
        val nowIds = mgr.getAppWidgetIds(ComponentName(c, NowWidget::class.java))
        val dayIds = mgr.getAppWidgetIds(ComponentName(c, DayWidget::class.java))
        val smallIds = mgr.getAppWidgetIds(ComponentName(c, SmallWidget::class.java))
        if (nowIds.isEmpty() && dayIds.isEmpty() && smallIds.isEmpty()) {
            cancelTick(c)
            return
        }
        val s = compute(c)
        for (id in smallIds) mgr.updateAppWidget(id, renderSmall(c, s))
        for (id in nowIds) mgr.updateAppWidget(id, render(c, R.layout.widget_now, s, false))
        for (id in dayIds) mgr.updateAppWidget(id, render(c, R.layout.widget_day, s, true))
        scheduleTick(c, s.nextTickMillis)
    }

    fun compute(c: Context): WidgetState {
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        val midnight = now.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val day = now.dayOfWeek.value - 1
        val m = now.hour * 60 + now.minute
        val sec = m * 60 + now.second
        val today = Schedule.lessons(c, day)
        val nextMinute = midnight + (m + 1) * 60_000L

        fun at(min: Int) = midnight + min * 60_000L

        val cur = today.indexOfFirst { m >= it.start && m < it.end }
        if (cur >= 0) {
            val l = today[cur]
            val n = today.getOrNull(cur + 1)
            return WidgetState(
                status = "Зараз · урок ${cur + 1}",
                subject = Schedule.withEmoji(l.name),
                time = "${Schedule.fmt(l.start)} – ${Schedule.fmt(l.end)}",
                mode = if (l.distance) 1 else 0,
                targetMillis = at(l.end),
                timerLabel = "до кінця",
                next = if (n != null) "${Schedule.withEmoji(n.name)} · ${Schedule.fmt(n.start)}" else "Кінець дня",
                progress = ((sec - l.start * 60) * 100 / ((l.end - l.start) * 60)).coerceIn(0, 100),
                listDay = day,
                listTitle = Schedule.DAY_NAMES[day],
                isToday = true,
                nowMin = m,
                currentIndex = cur,
                nextTickMillis = minOf(nextMinute, at(l.end))
            )
        }

        val nx = today.indexOfFirst { it.start > m }
        if (nx >= 0) {
            val l = today[nx]
            val prev = today.lastOrNull { it.end <= m }
            val isGap = prev != null && !prev.distance && l.distance && l.start - prev.end > 15
            val status = when {
                prev == null -> "Скоро перший урок"
                isGap -> "Вікно перед дистанційкою"
                else -> "Перерва"
            }
            val n2 = today.getOrNull(nx + 1)
            val progress = if (prev == null) 0
            else ((sec - prev.end * 60) * 100 / ((l.start - prev.end) * 60)).coerceIn(0, 100)
            // До первого урока далеко — не будим телефон каждую минуту.
            val tick = if (prev == null && l.start - m > 60) at(l.start - 60) else minOf(nextMinute, at(l.start))
            return WidgetState(
                status = status,
                subject = Schedule.withEmoji(l.name),
                time = "${Schedule.fmt(l.start)} – ${Schedule.fmt(l.end)}",
                mode = if (l.distance) 1 else 0,
                targetMillis = at(l.start),
                timerLabel = "до початку",
                next = if (n2 != null) "${Schedule.withEmoji(n2.name)} · ${Schedule.fmt(n2.start)}" else "Кінець дня",
                progress = progress,
                listDay = day,
                listTitle = Schedule.DAY_NAMES[day],
                isToday = true,
                nowMin = m,
                currentIndex = -1,
                nextTickMillis = tick
            )
        }

        // Сегодня уроков больше нет — ищем следующий учебный день.
        var nd = -1
        var offset = 0
        for (i in 1..7) {
            val d = (day + i) % 7
            if (Schedule.lessons(c, d).isNotEmpty()) { nd = d; offset = i; break }
        }
        val nextMidnight = midnight + 24 * 60 * 60_000L + 60_000L
        if (nd < 0) {
            return WidgetState("Розклад порожній", "📚 Додай уроки", "Натисни олівець угорі", -1, null,
                "", "—", 0, day, Schedule.DAY_NAMES[day], true, m, -1, nextMidnight)
        }
        val first = Schedule.lessons(c, nd).first()
        val whenText = if (offset == 1) "Завтра" else Schedule.DAY_NAMES[nd]
        return WidgetState(
            status = if (today.isEmpty()) "Вихідний" else "Уроки закінчились",
            subject = if (today.isEmpty()) "😴 Відпочивай" else "🌙 Відпочивай",
            time = "$whenText: ${Schedule.DAY_NAMES[nd].lowercase()}",
            mode = -1,
            targetMillis = null,
            timerLabel = "уроків лишилось",
            next = "${Schedule.withEmoji(first.name)} · ${Schedule.fmt(first.start)}",
            progress = 100,
            listDay = nd,
            listTitle = "$whenText · ${Schedule.DAY_NAMES[nd]}",
            isToday = false,
            nowMin = m,
            currentIndex = -1,
            nextTickMillis = nextMidnight
        )
    }

    private fun editIntent(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0,
        Intent(c, EditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Таймер, полоска прогресса и красная точка — общие для всех размеров. */
    private fun applyCommon(v: RemoteViews, s: WidgetState) {
        v.setTextViewText(R.id.status, s.status)
        v.setTextViewText(R.id.subject, s.subject)
        v.setTextViewText(R.id.time, s.time)
        v.setTextViewText(R.id.timer_label, s.timerLabel)
        v.setViewVisibility(R.id.status_dot, if (s.isToday && s.currentIndex >= 0) View.VISIBLE else View.GONE)
        if (s.targetMillis != null) {
            val base = SystemClock.elapsedRealtime() + (s.targetMillis - System.currentTimeMillis())
            v.setViewVisibility(R.id.timer, View.VISIBLE)
            v.setViewVisibility(R.id.timer_static, View.GONE)
            v.setChronometer(R.id.timer, base, null, true)
            v.setChronometerCountDown(R.id.timer, true)
        } else {
            v.setViewVisibility(R.id.timer, View.GONE)
            v.setViewVisibility(R.id.timer_static, View.VISIBLE)
            v.setTextViewText(R.id.timer_static, "0")
        }
        v.setProgressBar(R.id.progress, 100, s.progress, false)
    }

    private fun renderSmall(c: Context, s: WidgetState): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_small)
        applyCommon(v, s)
        // В 2×2 мало места: коротко «урок 3» вместо «Зараз · урок 3».
        v.setTextViewText(R.id.status, s.status.removePrefix("Зараз · "))
        v.setViewVisibility(R.id.mode_small, if (s.mode == 1) View.VISIBLE else View.GONE)
        v.setOnClickPendingIntent(R.id.root, editIntent(c))
        return v
    }

    private fun render(c: Context, layout: Int, s: WidgetState, full: Boolean): RemoteViews {
        val v = RemoteViews(c.packageName, layout)
        applyCommon(v, s)
        v.setTextViewText(R.id.status, s.status)
        v.setTextViewText(R.id.next, s.next)

        when (s.mode) {
            1 -> {
                v.setTextViewText(R.id.mode, "ДИСТАНЦІЙНО")
                v.setTextColor(R.id.mode, RED)
                v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_red)
            }
            0 -> {
                v.setTextViewText(R.id.mode, "ОЧНО")
                v.setTextColor(R.id.mode, GRAY)
                v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_gray)
            }
            else -> {
                v.setTextViewText(R.id.mode, "ВІЛЬНО")
                v.setTextColor(R.id.mode, GRAY)
                v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_gray)
            }
        }

        v.setOnClickPendingIntent(R.id.settings, editIntent(c))

        if (full) {
            val list = Schedule.lessons(c, s.listDay)
            v.setTextViewText(R.id.day_name, s.listTitle)
            v.setTextViewText(R.id.day_count, Schedule.lessonsWord(list.size))
            for (i in ROWS.indices) {
                val l = list.getOrNull(i)
                if (l == null) {
                    v.setViewVisibility(ROWS[i], View.GONE)
                    continue
                }
                v.setViewVisibility(ROWS[i], View.VISIBLE)
                val done = s.isToday && s.nowMin >= l.end
                val current = s.isToday && i == s.currentIndex
                val prefix = if (current) "● " else ""
                v.setTextViewText(NAMES[i], prefix + Schedule.withEmoji(l.name))
                v.setTextViewText(TIMES[i], (if (l.distance) "ДС " else "") + Schedule.fmt(l.start))
                val nameColor = when {
                    current -> WHITE
                    done -> DIM
                    else -> LIGHT
                }
                v.setTextColor(NAMES[i], nameColor)
                v.setTextColor(TIMES[i], if (done) DIM else if (l.distance) RED else nameColor)
            }
        }
        return v
    }

    private fun tickIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 1,
        Intent(c, NowWidget::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun scheduleTick(c: Context, atMillis: Long) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val at = maxOf(atMillis, System.currentTimeMillis() + 5_000L)
        // Неточный будильник: не требует разрешений, срабатывает в пределах ~15 секунд.
        am.setWindow(AlarmManager.RTC, at, 15_000L, tickIntent(c))
    }

    private fun cancelTick(c: Context) {
        c.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(c))
    }
}

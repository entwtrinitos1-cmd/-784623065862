package ua.rozklad.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.ceil

/** Что показывать на виджете в данный момент. */
data class WidgetState(
    val status: String,
    val subject: String,
    val time: String,
    val mode: Int,              // 0 очно, 1 дистанційно, -1 вільно
    val big: String,            // большое точечное число
    val bigLabel: String,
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
    private const val DIM = 0xFF5A5B60.toInt()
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
        val dots = dotBitmap(c, s.big)
        for (id in smallIds) mgr.updateAppWidget(id, renderSmall(c, s, dots))
        for (id in nowIds) mgr.updateAppWidget(id, render(c, R.layout.widget_now, s, dots, false))
        for (id in dayIds) mgr.updateAppWidget(id, render(c, R.layout.widget_day, s, dots, true))
        scheduleTick(c, s.nextTickMillis)
    }

    fun label(c: Context, name: String) =
        if (Schedule.useEmoji(c)) Schedule.withEmoji(name) else name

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
        fun minutesUntil(min: Int) = ceil((min * 60 - sec) / 60.0).toInt().coerceAtLeast(0)
        fun lbl(n: String) = label(c, n)

        val cur = today.indexOfFirst { m >= it.start && m < it.end }
        if (cur >= 0) {
            val l = today[cur]
            val n = today.getOrNull(cur + 1)
            return WidgetState(
                status = "Зараз · урок ${cur + 1}",
                subject = lbl(l.name),
                time = "${Schedule.fmt(l.start)} – ${Schedule.fmt(l.end)}",
                mode = if (l.distance) 1 else 0,
                big = minutesUntil(l.end).toString(),
                bigLabel = "хв до кінця",
                next = if (n != null) "${lbl(n.name)} · ${Schedule.fmt(n.start)}" else "Кінець дня",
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
            // До первого урока больше часа — показываем время начала, а не минуты.
            val far = prev == null && l.start - m > 60
            return WidgetState(
                status = status,
                subject = lbl(l.name),
                time = "${Schedule.fmt(l.start)} – ${Schedule.fmt(l.end)}",
                mode = if (l.distance) 1 else 0,
                big = if (far) Schedule.fmt(l.start) else minutesUntil(l.start).toString(),
                bigLabel = if (far) "початок" else "хв до початку",
                next = if (n2 != null) "${lbl(n2.name)} · ${Schedule.fmt(n2.start)}" else "Кінець дня",
                progress = progress,
                listDay = day,
                listTitle = Schedule.DAY_NAMES[day],
                isToday = true,
                nowMin = m,
                currentIndex = -1,
                nextTickMillis = if (far) at(l.start - 60) else minOf(nextMinute, at(l.start))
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
            return WidgetState("Розклад порожній", "Додай уроки", "Натисни олівець", -1, "—",
                "", "—", 0, day, Schedule.DAY_NAMES[day], true, m, -1, nextMidnight)
        }
        val first = Schedule.lessons(c, nd).first()
        val whenText = if (offset == 1) "Завтра" else Schedule.DAY_NAMES[nd]
        return WidgetState(
            status = if (today.isEmpty()) "Вихідний" else "Уроки закінчились",
            subject = "Відпочивай",
            time = "$whenText: ${lbl(first.name)}",
            mode = -1,
            big = Schedule.fmt(first.start),
            bigLabel = whenText.lowercase(),
            next = "${lbl(first.name)} · ${Schedule.fmt(first.start)}",
            progress = 100,
            listDay = nd,
            listTitle = "$whenText · ${Schedule.DAY_NAMES[nd]}",
            isToday = false,
            nowMin = m,
            currentIndex = -1,
            nextTickMillis = nextMidnight
        )
    }

    /**
     * Точечные цифры рисуем картинкой: лаунчеры часто не грузят шрифты приложения,
     * а картинка выглядит одинаково везде.
     */
    private fun dotBitmap(c: Context, text: String): Bitmap {
        val tf = try {
            c.resources.getFont(R.font.doto)
        } catch (e: Exception) {
            Typeface.MONOSPACE
        }
        val d = c.resources.displayMetrics.density
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = 64 * d
            color = WHITE
            letterSpacing = 0.04f
        }
        // Обрезаем пустоту сверху/снизу: цифры занимают примерно от ascent цифры до baseline.
        val bounds = android.graphics.Rect()
        p.getTextBounds(text, 0, text.length, bounds)
        val w = ceil(p.measureText(text)).toInt().coerceAtLeast(1)
        val h = (bounds.height() + 4 * d).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(text, 0f, -bounds.top + 2 * d, p)
        return bmp
    }

    private fun editIntent(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0,
        Intent(c, EditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun applyCommon(v: RemoteViews, s: WidgetState, dots: Bitmap) {
        v.setTextViewText(R.id.status, s.status)
        v.setTextViewText(R.id.subject, s.subject)
        v.setTextViewText(R.id.time, s.time)
        v.setTextViewText(R.id.timer_label, s.bigLabel)
        v.setImageViewBitmap(R.id.timer_img, dots)
        v.setViewVisibility(R.id.status_dot, if (s.isToday && s.currentIndex >= 0) View.VISIBLE else View.GONE)
        v.setProgressBar(R.id.progress, 100, s.progress, false)
    }

    private fun renderSmall(c: Context, s: WidgetState, dots: Bitmap): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_small)
        applyCommon(v, s, dots)
        // В 2×2 мало места: «урок 3» вместо «Зараз · урок 3».
        v.setTextViewText(R.id.status, s.status.removePrefix("Зараз · "))
        v.setViewVisibility(R.id.mode_small, if (s.mode == 1) View.VISIBLE else View.GONE)
        v.setOnClickPendingIntent(R.id.root, editIntent(c))
        return v
    }

    private fun render(c: Context, layout: Int, s: WidgetState, dots: Bitmap, full: Boolean): RemoteViews {
        val v = RemoteViews(c.packageName, layout)
        applyCommon(v, s, dots)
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
                v.setTextViewText(NAMES[i], prefix + label(c, l.name))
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

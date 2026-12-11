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
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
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
    val icon: Int,              // контурная иконка предмета
    val big: String,            // большое точечное число
    val bigLabel: String,
    val next: String,
    val progress: Int,
    val listDay: Int,
    val listTitle: String,
    val isToday: Boolean,
    val nowMin: Int,
    val currentIndex: Int,
    val nextTickMillis: Long
)

object WidgetUpdater {
    const val ACTION_TICK = "ua.rozklad.widget.TICK"

    // Цвета из концепта
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val LIGHT = 0xFFD8D8D8.toInt()
    private const val DONE = 0xFF555555.toInt()
    private const val PILL = 0xFFBBBBBB.toInt()
    private const val RED_TEXT = 0xFFFF5A5F.toInt()
    private const val RED = 0xFFD71921.toInt()

    private val ROWS = intArrayOf(R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5, R.id.row6, R.id.row7, R.id.row8, R.id.row9)
    private val SEPS = intArrayOf(R.id.sep0, R.id.sep1, R.id.sep2, R.id.sep3, R.id.sep4, R.id.sep5, R.id.sep6, R.id.sep7, R.id.sep8, R.id.sep9)
    private val ICONS = intArrayOf(R.id.i0, R.id.i1, R.id.i2, R.id.i3, R.id.i4, R.id.i5, R.id.i6, R.id.i7, R.id.i8, R.id.i9)
    private val NAMES = intArrayOf(R.id.n0, R.id.n1, R.id.n2, R.id.n3, R.id.n4, R.id.n5, R.id.n6, R.id.n7, R.id.n8, R.id.n9)
    private val TIMES = intArrayOf(R.id.tm0, R.id.tm1, R.id.tm2, R.id.tm3, R.id.tm4, R.id.tm5, R.id.tm6, R.id.tm7, R.id.tm8, R.id.tm9)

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
        for (id in smallIds) mgr.updateAppWidget(id, renderCard(c, R.layout.widget_small, s, 40f, small = true))
        for (id in nowIds) mgr.updateAppWidget(id, renderCard(c, R.layout.widget_now, s, 42f, small = false))
        for (id in dayIds) mgr.updateAppWidget(id, renderDay(c, s))
        scheduleTick(c, s.nextTickMillis)
    }

    /** Контурная иконка Tabler по названию предмета (как в концепте). */
    fun iconFor(name: String): Int {
        val n = name.lowercase()
        return when {
            "фізкульт" in n || "фіз-ра" in n || "фізра" in n -> R.drawable.ti_ball_football
            "алгеб" in n -> R.drawable.ti_math_function
            "геометр" in n -> R.drawable.ti_triangle
            "фізик" in n -> R.drawable.ti_atom
            "хім" in n -> R.drawable.ti_flask
            "біолог" in n -> R.drawable.ti_leaf
            "географ" in n -> R.drawable.ti_world
            "англ" in n -> R.drawable.ti_language
            "інформ" in n -> R.drawable.ti_device_laptop
            "економ" in n -> R.drawable.ti_coin
            "мистец" in n -> R.drawable.ti_palette
            "всесвіт" in n -> R.drawable.ti_hourglass
            "істор" in n -> R.drawable.ti_building_castle
            "зар" in n && "літ" in n -> R.drawable.ti_books
            "літ" in n -> R.drawable.ti_book
            "мова" in n -> R.drawable.ti_pencil
            else -> R.drawable.ti_school
        }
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
        fun minutesUntil(min: Int) = ceil((min * 60 - sec) / 60.0).toInt().coerceAtLeast(0)

        val cur = today.indexOfFirst { m >= it.start && m < it.end }
        if (cur >= 0) {
            val l = today[cur]
            val n = today.getOrNull(cur + 1)
            return WidgetState(
                status = "Зараз · урок ${cur + 1}",
                subject = l.name,
                time = "${Schedule.fmt(l.start)} – ${Schedule.fmt(l.end)}",
                mode = if (l.distance) 1 else 0,
                icon = iconFor(l.name),
                big = minutesUntil(l.end).toString(),
                bigLabel = "хв до кінця",
                next = if (n != null) "${n.name} · ${Schedule.fmt(n.start)}" else "Кінець дня",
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
            // Больше 99 минут не помещается красиво — показываем время начала.
            val far = l.start - m > 99
            return WidgetState(
                status = status,
                subject = l.name,
                time = "${Schedule.fmt(l.start)} – ${Schedule.fmt(l.end)}",
                mode = if (l.distance) 1 else 0,
                icon = iconFor(l.name),
                big = if (far) Schedule.fmt(l.start) else minutesUntil(l.start).toString(),
                bigLabel = if (far) "початок" else "хв до початку",
                next = if (n2 != null) "${n2.name} · ${Schedule.fmt(n2.start)}" else "Кінець дня",
                progress = progress,
                listDay = day,
                listTitle = Schedule.DAY_NAMES[day],
                isToday = true,
                nowMin = m,
                currentIndex = -1,
                nextTickMillis = if (far) at(l.start - 99) else minOf(nextMinute, at(l.start))
            )
        }

        // Уроки закончились — показываем следующий учебный день.
        var nd = -1
        var offset = 0
        for (i in 1..7) {
            val d = (day + i) % 7
            if (Schedule.lessons(c, d).isNotEmpty()) { nd = d; offset = i; break }
        }
        val nextMidnight = midnight + 24 * 60 * 60_000L + 60_000L
        if (nd < 0) {
            return WidgetState("Розклад порожній", "Додай уроки", "Натисни на віджет", -1,
                R.drawable.ti_school, "0", "уроків", "—", 0, day, Schedule.DAY_NAMES[day], true, m, -1, nextMidnight)
        }
        val first = Schedule.lessons(c, nd).first()
        val whenText = if (offset == 1) "Завтра" else Schedule.DAY_NAMES[nd]
        return WidgetState(
            status = if (today.isEmpty()) "Вихідний" else "Уроки закінчились",
            subject = "Відпочивай",
            time = "$whenText: ${Schedule.DAY_NAMES[nd].lowercase()}",
            mode = -1,
            icon = R.drawable.ti_moon,
            big = "0",
            bigLabel = "уроків лишилось",
            next = "${first.name} · ${Schedule.fmt(first.start)}",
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
     * Текст шрифтом Doto, нарисованный картинкой: лаунчер не всегда грузит
     * шрифты приложения, а картинка выглядит одинаково везде.
     */
    private fun dotoText(c: Context, text: String, sp: Float, color: Int): Bitmap {
        val tf = try {
            c.resources.getFont(R.font.doto)
        } catch (e: Exception) {
            Typeface.MONOSPACE
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, c.resources.displayMetrics)
            this.color = color
            letterSpacing = 0.04f
        }
        // Высота по цифре «0», чтобы любые числа стояли на одной линии.
        val ref = Rect()
        p.getTextBounds("0", 0, 1, ref)
        val b = Rect()
        p.getTextBounds(text, 0, text.length, b)
        val top = minOf(ref.top, b.top)
        val bottom = maxOf(ref.bottom, b.bottom)
        val w = ceil(p.measureText(text)).toInt().coerceAtLeast(1) + 2
        val h = (bottom - top).coerceAtLeast(1) + 2
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(text, 1f, (1 - top).toFloat(), p)
        return bmp
    }

    private fun editIntent(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0,
        Intent(c, EditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Карточка «Зараз» (4×2) и её квадратная версия (2×2). */
    private fun renderCard(c: Context, layout: Int, s: WidgetState, bigSp: Float, small: Boolean): RemoteViews {
        val v = RemoteViews(c.packageName, layout)
        v.setTextViewText(R.id.status, if (small) s.status.removePrefix("Зараз · ") else s.status)
        v.setTextViewText(R.id.subject, s.subject)
        v.setTextViewText(R.id.time, s.time)
        v.setImageViewResource(R.id.icon, s.icon)
        v.setImageViewBitmap(R.id.timer_img, dotoText(c, s.big, if (small && s.big.length > 2) 30f else bigSp, WHITE))
        v.setTextViewText(R.id.timer_label, s.bigLabel)
        v.setProgressBar(R.id.progress, 100, s.progress, false)

        if (small) {
            v.setViewVisibility(R.id.mode, if (s.mode == 1) View.VISIBLE else View.GONE)
        } else {
            v.setTextViewText(R.id.next, s.next)
            when (s.mode) {
                1 -> {
                    v.setTextViewText(R.id.mode, "ДИСТАНЦІЙНО")
                    v.setTextColor(R.id.mode, RED_TEXT)
                    v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_red)
                }
                0 -> {
                    v.setTextViewText(R.id.mode, "ОЧНО")
                    v.setTextColor(R.id.mode, PILL)
                    v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_gray)
                }
                else -> {
                    v.setTextViewText(R.id.mode, "ВІЛЬНО")
                    v.setTextColor(R.id.mode, PILL)
                    v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_gray)
                }
            }
        }
        v.setOnClickPendingIntent(R.id.root, editIntent(c))
        return v
    }

    /** Карточка «День» — список уроков, как нижняя карточка концепта. */
    private fun renderDay(c: Context, s: WidgetState): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_day)
        val list = Schedule.lessons(c, s.listDay)
        v.setTextViewText(R.id.day_name, s.listTitle)
        v.setTextViewText(R.id.day_count, Schedule.lessonsWord(list.size))
        for (i in ROWS.indices) {
            val l = list.getOrNull(i)
            if (l == null) {
                v.setViewVisibility(ROWS[i], View.GONE)
                v.setViewVisibility(SEPS[i], View.GONE)
                continue
            }
            v.setViewVisibility(ROWS[i], View.VISIBLE)
            // Пунктир между очными и дистанционными уроками.
            val sep = i > 0 && l.distance && !list[i - 1].distance
            v.setViewVisibility(SEPS[i], if (sep) View.VISIBLE else View.GONE)

            val done = s.isToday && s.nowMin >= l.end
            val current = s.isToday && i == s.currentIndex
            val color = when {
                current -> WHITE
                done -> DONE
                else -> LIGHT
            }
            v.setImageViewResource(ICONS[i], iconFor(l.name))
            v.setInt(ICONS[i], "setColorFilter", if (current) RED else color)
            v.setTextViewText(NAMES[i], l.name)
            v.setTextColor(NAMES[i], color)
            val timeText = (if (l.distance) "ДС " else "") + Schedule.fmt(l.start)
            val timeColor = if (l.distance && !done) RED_TEXT else color
            v.setImageViewBitmap(TIMES[i], dotoText(c, timeText, 13f, timeColor))
        }
        v.setOnClickPendingIntent(R.id.root, editIntent(c))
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
        val pi = tickIntent(c)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            // Точный будильник срабатывает вовремя даже для «спящих» приложений.
            am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, pi)
        } else {
            am.setWindow(AlarmManager.RTC, at, 15_000L, pi)
        }
    }

    private fun cancelTick(c: Context) {
        c.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(c))
    }
}

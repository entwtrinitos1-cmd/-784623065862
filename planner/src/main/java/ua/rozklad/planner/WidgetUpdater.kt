package ua.rozklad.planner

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
    const val ACTION_TICK = "ua.rozklad.planner.TICK"

    // Цвета из концепта
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val LIGHT = 0xFFD8D8D8.toInt()
    private const val DONE = 0xFF555555.toInt()
    private const val PILL = 0xFFBBBBBB.toInt()
    private const val RED_TEXT = 0xFFFF5A5F.toInt()
    private const val RED = 0xFFD71921.toInt()

    private val ROWS = intArrayOf(R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5, R.id.row6, R.id.row7, R.id.row8, R.id.row9, R.id.row10, R.id.row11, R.id.row12, R.id.row13)
    private val SEPS = intArrayOf(R.id.sep0, R.id.sep1, R.id.sep2, R.id.sep3, R.id.sep4, R.id.sep5, R.id.sep6, R.id.sep7, R.id.sep8, R.id.sep9, R.id.sep10, R.id.sep11, R.id.sep12, R.id.sep13)
    private val ICONS = intArrayOf(R.id.i0, R.id.i1, R.id.i2, R.id.i3, R.id.i4, R.id.i5, R.id.i6, R.id.i7, R.id.i8, R.id.i9, R.id.i10, R.id.i11, R.id.i12, R.id.i13)
    private val NAMES = intArrayOf(R.id.n0, R.id.n1, R.id.n2, R.id.n3, R.id.n4, R.id.n5, R.id.n6, R.id.n7, R.id.n8, R.id.n9, R.id.n10, R.id.n11, R.id.n12, R.id.n13)
    private val TIMES = intArrayOf(R.id.tm0, R.id.tm1, R.id.tm2, R.id.tm3, R.id.tm4, R.id.tm5, R.id.tm6, R.id.tm7, R.id.tm8, R.id.tm9, R.id.tm10, R.id.tm11, R.id.tm12, R.id.tm13)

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

    /** Контурная иконка по названию справи. */
    fun iconFor(name: String): Int {
        val n = name.lowercase()
        return when {
            "сон" in n || "спат" in n -> R.drawable.ti_moon
            "їж" in n || "готув" in n || "обід" in n || "сніданок" in n || "вечеря" in n -> R.drawable.ti_chef_hat
            "десн" in n || "активн" in n || "спорт" in n || "трену" in n -> R.drawable.ti_run
            "фізкульт" in n -> R.drawable.ti_ball_football
            "матем" in n || "алгеб" in n -> R.drawable.ti_math_function
            "геометр" in n -> R.drawable.ti_triangle
            "фізик" in n -> R.drawable.ti_atom
            "хім" in n -> R.drawable.ti_flask
            "біолог" in n -> R.drawable.ti_leaf
            "географ" in n -> R.drawable.ti_world
            "німец" in n || "англ" in n -> R.drawable.ti_language
            "мова" in n -> R.drawable.ti_pencil
            "інформ" in n || "програм" in n -> R.drawable.ti_device_laptop
            "економ" in n -> R.drawable.ti_coin
            "мистец" in n || "малюв" in n -> R.drawable.ti_palette
            "всесвіт" in n -> R.drawable.ti_hourglass
            "істор" in n -> R.drawable.ti_building_castle
            "літ" in n || "читан" in n -> R.drawable.ti_book
            "навчан" in n || "урок" in n || "школ" in n -> R.drawable.ti_school
            else -> R.drawable.ti_calendar_event
        }
    }

    /** Остаток: до 99 хв — минутами, дальше — часами «2:45». */
    private fun left(min: Int): Pair<String, String> =
        if (min <= 99) Pair(min.toString(), "хв") else Pair("%d:%02d".format(min / 60, min % 60), "год")

    fun compute(c: Context): WidgetState {
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        val midnight = now.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val day = now.dayOfWeek.value - 1
        val m = now.hour * 60 + now.minute
        val sec = m * 60 + now.second
        val today = Schedule.events(c, day)
        val nextMinute = midnight + (m + 1) * 60_000L

        fun minutesUntil(min: Int) = ceil((min * 60 - sec) / 60.0).toInt().coerceAtLeast(0)
        fun range(e: Event) = "${Schedule.fmt(e.shownStart)} – ${Schedule.fmt(e.shownEnd)}"

        // Если справи пересекаются, берём ту, что началась позже.
        val cur = today.indices.lastOrNull { m >= today[it].start && m < today[it].end } ?: -1
        val nextIdx = today.indexOfFirst { it.start > m }
        val tomorrow = Schedule.events(c, day + 1).firstOrNull { !it.continued }
        val nextText = when {
            nextIdx >= 0 -> "${today[nextIdx].name} · ${Schedule.fmt(today[nextIdx].start)}"
            tomorrow != null -> "Завтра: ${tomorrow.name} · ${Schedule.fmt(tomorrow.start)}"
            else -> "—"
        }

        if (cur >= 0) {
            val e = today[cur]
            val n = today.getOrNull(nextIdx)
            val (big, unit) = left(minutesUntil(e.end))
            val total = (e.end - e.start).coerceAtLeast(1)
            val nextLine = if (n != null) "${n.name} · ${Schedule.fmt(n.start)}" else nextText
            return WidgetState(
                status = "Зараз",
                subject = e.name,
                time = range(e),
                mode = if (e.extra) 1 else 0,
                icon = iconFor(e.name),
                big = big,
                bigLabel = "$unit до кінця",
                next = nextLine,
                progress = ((sec - e.start * 60) * 100 / (total * 60)).coerceIn(0, 100),
                listDay = day,
                listTitle = Schedule.DAY_NAMES[day],
                isToday = true,
                nowMin = m,
                currentIndex = cur,
                nextTickMillis = nextMinute
            )
        }

        if (nextIdx >= 0) {
            val e = today[nextIdx]
            val prevEnd = today.filter { it.end <= m }.maxOfOrNull { it.end }
            val (big, unit) = left(minutesUntil(e.start))
            val after = today.getOrNull(nextIdx + 1)
            return WidgetState(
                status = "Вільний час",
                subject = e.name,
                time = range(e),
                mode = if (e.extra) 1 else 0,
                icon = iconFor(e.name),
                big = big,
                bigLabel = "$unit до початку",
                next = if (after != null) "${after.name} · ${Schedule.fmt(after.start)}" else "Кінець дня",
                progress = if (prevEnd == null) 0
                else ((sec - prevEnd * 60) * 100 / ((e.start - prevEnd) * 60).coerceAtLeast(1)).coerceIn(0, 100),
                listDay = day,
                listTitle = Schedule.DAY_NAMES[day],
                isToday = true,
                nowMin = m,
                currentIndex = -1,
                nextTickMillis = nextMinute
            )
        }

        // На сегодня ничего — ждём завтра.
        val minsToMidnight = 1440 - m
        val firstTomorrow = tomorrow?.start ?: 0
        val (big, unit) = left(minutesUntil(1440 + firstTomorrow).coerceAtLeast(minsToMidnight))
        return WidgetState(
            status = "Вільний час",
            subject = tomorrow?.name ?: "Нічого не заплановано",
            time = if (tomorrow != null) "Завтра · ${Schedule.fmt(tomorrow.start)}" else "Натисни, щоб додати",
            mode = -1,
            icon = if (tomorrow != null) iconFor(tomorrow.name) else R.drawable.ti_calendar_event,
            big = big,
            bigLabel = "$unit до початку",
            next = nextText,
            progress = 0,
            listDay = (day + 1) % 7,
            listTitle = "Завтра · ${Schedule.DAY_NAMES[(day + 1) % 7]}",
            isToday = false,
            nowMin = m,
            currentIndex = -1,
            nextTickMillis = nextMinute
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
        v.setTextViewText(R.id.status, s.status)
        v.setTextViewText(R.id.subject, s.subject)
        v.setTextViewText(R.id.time, s.time)
        v.setImageViewResource(R.id.icon, s.icon)
        v.setImageViewBitmap(R.id.timer_img, dotoText(c, s.big, if (s.big.length > 2) (if (small) 30f else 36f) else bigSp, WHITE))
        v.setTextViewText(R.id.timer_label, s.bigLabel)
        v.setProgressBar(R.id.progress, 100, s.progress, false)

        if (small) {
            v.setViewVisibility(R.id.mode, if (s.mode == 1) View.VISIBLE else View.GONE)
        } else {
            v.setTextViewText(R.id.next, s.next)
            when (s.mode) {
                1 -> {
                    v.setTextViewText(R.id.mode, "ДОДАТКОВО")
                    v.setTextColor(R.id.mode, RED_TEXT)
                    v.setInt(R.id.mode, "setBackgroundResource", R.drawable.pill_red)
                }
                0 -> {
                    v.setTextViewText(R.id.mode, "ОСНОВНЕ")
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

    /** Карточка «День» — все справи дня. */
    private fun renderDay(c: Context, s: WidgetState): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_day)
        val list = Schedule.events(c, s.listDay)
        v.setTextViewText(R.id.day_name, s.listTitle)
        v.setTextViewText(R.id.day_count, Schedule.eventsWord(list.size))
        for (i in ROWS.indices) {
            val e = list.getOrNull(i)
            if (e == null) {
                v.setViewVisibility(ROWS[i], View.GONE)
                v.setViewVisibility(SEPS[i], View.GONE)
                continue
            }
            v.setViewVisibility(ROWS[i], View.VISIBLE)
            // Пунктир перед первой додатковою справою.
            val sep = i > 0 && e.extra && !list[i - 1].extra
            v.setViewVisibility(SEPS[i], if (sep) View.VISIBLE else View.GONE)

            val done = s.isToday && s.nowMin >= e.end
            val current = s.isToday && i == s.currentIndex
            val color = when {
                current -> WHITE
                done -> DONE
                else -> LIGHT
            }
            v.setImageViewResource(ICONS[i], iconFor(e.name))
            v.setInt(ICONS[i], "setColorFilter", if (current) RED else color)
            v.setTextViewText(NAMES[i], e.name)
            v.setTextColor(NAMES[i], color)
            val timeText = if (e.continued) "до " + Schedule.fmt(e.end) else Schedule.fmt(e.start)
            val timeColor = if (e.extra && !done) RED_TEXT else color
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

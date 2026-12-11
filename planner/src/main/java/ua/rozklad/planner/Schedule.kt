package ua.rozklad.planner

import android.content.Context
import android.content.SharedPreferences

/**
 * Одна справа в конкретный день. Время — минуты от начала суток.
 * Ночная справа (22:00–06:00) делится на две части:
 *  - вечерняя: start=1320, end=1800 (end после полуночи, чтобы таймер считал до 06:00);
 *  - утренняя (на следующий день): start=0, end=360, continued=true.
 */
data class Event(
    val name: String,
    val start: Int,
    val end: Int,
    val extra: Boolean,
    val continued: Boolean = false,
    val shownStart: Int = start,
    val shownEnd: Int = end
)

object Schedule {
    val DAY_NAMES = arrayOf("Понеділок", "Вівторок", "Середа", "Четвер", "П'ятниця", "Субота", "Неділя")

    /** Разделы редактора: 0 щодня, 1 будні, 2..8 пн..нд. */
    val SECTION_NAMES = arrayOf("Щодня", "Будні (пн–пт)") + DAY_NAMES

    private val DEFAULTS = arrayOf(
        "22:00-06:00 Сон",
        "12:00-13:00 Приготування їжі",
        "08:00-08:45 Фізика і Астрономія\n09:00-09:45 Українська література\n10:00-10:45 Хімія\n11:00-11:45 Українська мова\n13:00-13:45 Мистецтво\n14:00-14:45 Інформатика\n15:00-15:45 Фізкультура\n17:00-18:00 Історія (дод.)\n18:30-19:30 Фізика (дод.)",
        "08:00-08:45 Алгебра\n09:00-09:45 Геометрія\n10:00-10:45 Українська мова\n11:00-11:45 Англійська мова\n13:00-13:45 Алгебра\n14:00-14:45 Біологія і екологія\n17:00-18:00 Історія (дод.)\n18:00-19:30 Німецька (дод.)",
        "08:00-08:45 Алгебра\n09:00-09:45 Геометрія\n10:00-10:45 Англійська мова\n11:00-11:45 Англійська мова\n13:00-13:45 Алгебра\n14:00-14:45 Геометрія\n15:00-15:45 Фізика і Астрономія\n17:00-18:00 Історія (дод.)\n18:30-19:30 Фізика (дод.)",
        "08:00-08:45 Українська мова\n09:00-09:45 Геометрія\n10:00-10:45 Фізика і Астрономія\n11:00-11:45 Алгебра\n14:00-14:45 Всесвітня історія\n15:00-15:45 Фізика і Астрономія\n16:00-17:00 Математика (дод.)\n19:30-21:00 Німецька (дод.)",
        "08:00-08:45 Біологія і екологія\n09:00-09:45 Історія України\n10:00-10:45 Географія\n11:00-11:45 Зарубіжна література\n13:00-13:45 Українська література\n14:00-14:45 Історія України / Хімія\n15:00-15:45 Фізкультура\n17:00-18:00 Історія (дод.)",
        "12:00-16:00 Активність від Десни",
        "13:30-17:30 Активність від Десни"
    )

    fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences("rozporyadok", Context.MODE_PRIVATE)

    fun sectionText(c: Context, i: Int): String =
        prefs(c).getString("v2_s$i", DEFAULTS[i]) ?: ""

    fun saveSection(e: SharedPreferences.Editor, i: Int, text: String) {
        e.putString("v2_s$i", text)
    }

    private data class Rule(val name: String, val start: Int, val end: Int, val extra: Boolean)

    private val LINE = Regex("""^\s*(\d{1,2})[:.](\d{2})\s*[-–—]\s*(\d{1,2})[:.](\d{2})\s+(.+)$""")

    /** Разбирает строку «08:00-12:00 Навчання». Возвращает null, если формат неверный. */
    fun parseLine(line: String): Pair<Pair<Int, Int>, String>? {
        val m = LINE.find(line) ?: return null
        val (h1, m1, h2, m2, name) = m.destructured
        val a = h1.toInt() * 60 + m1.toInt()
        val b = h2.toInt() * 60 + m2.toInt()
        if (h1.toInt() > 24 || h2.toInt() > 24 || m1.toInt() > 59 || m2.toInt() > 59) return null
        if (a == b) return null
        return Pair(Pair(a, b), name.trim())
    }

    /** Номер первой неверной строки в тексте раздела или -1. */
    fun firstBadLine(text: String): Int {
        text.lines().forEachIndexed { i, l -> if (l.isNotBlank() && parseLine(l) == null) return i + 1 }
        return -1
    }

    private fun isExtra(name: String): Boolean {
        val n = name.lowercase()
        return "(дод" in n || "(доп" in n
    }

    fun cleanName(name: String) =
        name.replace(Regex("""\s*\((дод|доп)[^)]*\)""", RegexOption.IGNORE_CASE), "").trim()

    private fun rulesFor(c: Context, day: Int): List<Rule> {
        val sections = mutableListOf(0)
        if (day in 0..4) sections.add(1)
        sections.add(2 + day)
        return sections.flatMap { s ->
            sectionText(c, s).lines().mapNotNull { l ->
                val p = parseLine(l) ?: return@mapNotNull null
                Rule(cleanName(p.second), p.first.first, p.first.second, isExtra(p.second))
            }
        }
    }

    /** day: 0 = понеділок … 6 = неділя */
    fun events(c: Context, day: Int): List<Event> {
        val d = ((day % 7) + 7) % 7
        val result = ArrayList<Event>()
        for (r in rulesFor(c, d)) {
            if (r.end > r.start) result.add(Event(r.name, r.start, r.end, r.extra))
            else result.add(Event(r.name, r.start, r.end + 1440, r.extra, shownEnd = r.end))
        }
        // Хвост ночных справ со вчера: 00:00 → конец.
        for (r in rulesFor(c, (d + 6) % 7)) {
            if (r.end < r.start && r.end > 0) {
                result.add(Event(r.name, 0, r.end, r.extra, continued = true, shownStart = r.start))
            }
        }
        return result.sortedBy { it.start }
    }

    fun fmt(min: Int): String {
        val m = ((min % 1440) + 1440) % 1440
        return "%d:%02d".format(m / 60, m % 60)
    }

    fun eventsWord(n: Int): String {
        val m10 = n % 10
        val m100 = n % 100
        return when {
            m10 == 1 && m100 != 11 -> "$n справа"
            m10 in 2..4 && m100 !in 12..14 -> "$n справи"
            else -> "$n справ"
        }
    }
}

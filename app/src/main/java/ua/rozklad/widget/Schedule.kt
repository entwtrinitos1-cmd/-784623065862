package ua.rozklad.widget

import android.content.Context
import android.content.SharedPreferences

/** Один урок: время в минутах от начала суток. */
data class Lesson(val name: String, val start: Int, val end: Int, val distance: Boolean)

/**
 * Хранение расписания и расчёт времени.
 * Очные уроки идут с [start] подряд (урок + перемена),
 * потом «вікно» [gap] минут, потом дистанционные с тем же ритмом.
 */
object Schedule {
    val DAY_NAMES = arrayOf("Понеділок", "Вівторок", "Середа", "Четвер", "П'ятниця", "Субота", "Неділя")

    private val DEFAULT_IN_PERSON = arrayOf(
        "Економіка\nУкр. літ\nГеометрія\nАлгебра\nФізика",
        "Географія\nУкр. мова\nАнгл. мова\nІсторія України",
        "Алгебра\nУкр. мова\nХімія\nАлгебра",
        "Зар. літ\nАнгл. мова\nБіологія\nАнгл. мова",
        "Геометрія\nУкр. мова\nФізика",
        "",
        ""
    )
    private val DEFAULT_DISTANCE = arrayOf(
        "Інформатика\nФізкультура",
        "Всесвітня історія\nФізика\nІсторія України / Хімія",
        "Алгебра\nЕкономіка\nБіологія",
        "Укр. літ\nМистецтво\nФізкультура",
        "Географія\nАлгебра",
        "",
        ""
    )

    const val KEY_START = "start"
    const val KEY_LEN = "len"
    const val KEY_BREAK = "brk"
    const val KEY_GAP = "gap"
    const val KEY_EMOJI = "emoji"

    fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences("rozklad", Context.MODE_PRIVATE)

    fun inPersonText(c: Context, day: Int): String =
        prefs(c).getString("d${day}_o", DEFAULT_IN_PERSON[day]) ?: ""

    fun distanceText(c: Context, day: Int): String =
        prefs(c).getString("d${day}_ds", DEFAULT_DISTANCE[day]) ?: ""

    fun start(c: Context) = prefs(c).getInt(KEY_START, 8 * 60)
    fun lessonLen(c: Context) = prefs(c).getInt(KEY_LEN, 45)
    fun breakLen(c: Context) = prefs(c).getInt(KEY_BREAK, 15)
    fun gap(c: Context) = prefs(c).getInt(KEY_GAP, 60)
    fun useEmoji(c: Context) = prefs(c).getBoolean(KEY_EMOJI, false)

    private fun split(s: String) = s.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** day: 0 = понеділок … 6 = неділя */
    fun lessons(c: Context, day: Int): List<Lesson> {
        if (day !in 0..6) return emptyList()
        val len = lessonLen(c)
        val step = len + breakLen(c)
        val inPerson = split(inPersonText(c, day))
        val distance = split(distanceText(c, day))
        val result = ArrayList<Lesson>()
        var t = start(c)
        for (name in inPerson) {
            result.add(Lesson(name, t, t + len, false))
            t += step
        }
        if (inPerson.isNotEmpty() && distance.isNotEmpty()) t += gap(c)
        for (name in distance) {
            result.add(Lesson(name, t, t + len, true))
            t += step
        }
        return result
    }

    fun emoji(name: String): String {
        val n = name.lowercase()
        return when {
            "фізкульт" in n || "фіз-ра" in n || "фізра" in n -> "⚽"
            "алгеб" in n -> "🔢"
            "геометр" in n -> "📐"
            "фізик" in n -> "⚛️"
            "хім" in n -> "🧪"
            "біолог" in n -> "🌿"
            "географ" in n -> "🌍"
            "англ" in n -> "🇬🇧"
            "інформ" in n -> "💻"
            "економ" in n -> "💰"
            "мистец" in n -> "🎨"
            "всесвіт" in n -> "⏳"
            "істор" in n -> "🏛️"
            "літ" in n -> "📖"
            "мова" in n -> "✏️"
            else -> "📚"
        }
    }

    fun withEmoji(name: String) = "${emoji(name)} $name"

    fun fmt(min: Int) = "%d:%02d".format(min / 60, min % 60)

    fun lessonsWord(n: Int): String {
        val m10 = n % 10
        val m100 = n % 100
        return when {
            m10 == 1 && m100 != 11 -> "$n урок"
            m10 in 2..4 && m100 !in 12..14 -> "$n уроки"
            else -> "$n уроків"
        }
    }
}

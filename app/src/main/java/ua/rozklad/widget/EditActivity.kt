package ua.rozklad.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Окно редактирования. Открывается только из виджета (олівець),
 * в меню приложений его нет.
 */
class EditActivity : Activity() {

    private val inPersonFields = ArrayList<EditText>()
    private val distanceFields = ArrayList<EditText>()
    private lateinit var startField: EditText
    private lateinit var lenField: EditText
    private lateinit var breakField: EditText
    private lateinit var gapField: EditText
    private lateinit var emojiBox: CheckBox
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Расписание уже заполнено, поэтому даже «Назад» оставляет виджет на экране.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))

        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt()
            setPadding(p, p, p, p)
        }

        root.addView(TextView(this).apply {
            text = "Розклад"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(hint("Кожен предмет з нового рядка. Час рахується сам."))

        for (d in 0 until 7) {
            root.addView(TextView(this).apply {
                text = Schedule.DAY_NAMES[d]
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, (20 * dp).toInt(), 0, (4 * dp).toInt())
            })
            root.addView(hint("Очні уроки"))
            val o = multiline(Schedule.inPersonText(this, d))
            inPersonFields.add(o); root.addView(o)
            root.addView(hint("Дистанційні (після вікна)"))
            val ds = multiline(Schedule.distanceText(this, d))
            distanceFields.add(ds); root.addView(ds)
        }

        root.addView(TextView(this).apply {
            text = "Час"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, (24 * dp).toInt(), 0, (4 * dp).toInt())
        })
        root.addView(hint("Початок першого уроку (год:хв)"))
        startField = single(Schedule.fmt(Schedule.start(this)), InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME)
        root.addView(startField)
        root.addView(hint("Тривалість уроку, хв"))
        lenField = single(Schedule.lessonLen(this).toString(), InputType.TYPE_CLASS_NUMBER)
        root.addView(lenField)
        root.addView(hint("Перерва, хв"))
        breakField = single(Schedule.breakLen(this).toString(), InputType.TYPE_CLASS_NUMBER)
        root.addView(breakField)
        root.addView(hint("Вікно між очними і дистанційними, хв"))
        gapField = single(Schedule.gap(this).toString(), InputType.TYPE_CLASS_NUMBER)
        root.addView(gapField)

        emojiBox = CheckBox(this).apply {
            text = "Емодзі біля предметів"
            isChecked = Schedule.useEmoji(this@EditActivity)
        }
        root.addView(emojiBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (16 * dp).toInt() })

        root.addView(Button(this).apply {
            text = "Зберегти"
            setOnClickListener { save() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (24 * dp).toInt() })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun hint(t: String) = TextView(this).apply {
        text = t
        textSize = 13f
        alpha = 0.7f
    }

    private fun multiline(value: String) = EditText(this).apply {
        setText(value)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        minLines = 2
        gravity = Gravity.TOP or Gravity.START
    }

    private fun single(value: String, type: Int) = EditText(this).apply {
        setText(value)
        inputType = type
        maxLines = 1
    }

    private fun parseTime(s: String): Int? {
        val parts = s.trim().replace('.', ':').split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    private fun parsePositive(f: EditText, allowZero: Boolean): Int? {
        val v = f.text.toString().trim().toIntOrNull()
        if (v == null || v < 0 || (!allowZero && v == 0) || v > 300) {
            f.error = "Введи число"
            return null
        }
        return v
    }

    private fun save() {
        val start = parseTime(startField.text.toString())
        if (start == null) {
            startField.error = "Формат 8:00"
            return
        }
        val len = parsePositive(lenField, false) ?: return
        val brk = parsePositive(breakField, true) ?: return
        val gap = parsePositive(gapField, true) ?: return

        val e = Schedule.prefs(this).edit()
        for (d in 0 until 7) {
            e.putString("d${d}_o", inPersonFields[d].text.toString())
            e.putString("d${d}_ds", distanceFields[d].text.toString())
        }
        e.putInt(Schedule.KEY_START, start)
        e.putInt(Schedule.KEY_LEN, len)
        e.putInt(Schedule.KEY_BREAK, brk)
        e.putInt(Schedule.KEY_GAP, gap)
        e.putBoolean(Schedule.KEY_EMOJI, emojiBox.isChecked)
        e.apply()

        WidgetUpdater.updateAll(this)
        Toast.makeText(this, "Збережено", Toast.LENGTH_SHORT).show()
        finish()
    }
}

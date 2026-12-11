package ua.rozklad.planner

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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Редактор розпорядку. Открывается нажатием на любой виджет. */
class EditActivity : Activity() {

    private val fields = ArrayList<EditText>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))

        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt()
            setPadding(p, p, p, p)
        }

        root.addView(TextView(this).apply {
            text = "Розпорядок"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(hint(
            "Кожна справа з нового рядка у форматі «08:00-12:00 Навчання».\n" +
            "Додай «(дод.)» після назви — справа буде позначена червоним як додаткова.\n" +
            "Нічні справи (22:00-06:00) переходять на наступний день самі."
        ))

        for (i in Schedule.SECTION_NAMES.indices) {
            root.addView(TextView(this).apply {
                text = Schedule.SECTION_NAMES[i]
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, (20 * dp).toInt(), 0, (4 * dp).toInt())
            })
            val f = EditText(this).apply {
                setText(Schedule.sectionText(this@EditActivity, i))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                minLines = 2
                gravity = Gravity.TOP or Gravity.START
                setHint("08:00-12:00 Навчання")
            }
            fields.add(f)
            root.addView(f)
        }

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
        setPadding(0, (6 * resources.displayMetrics.density).toInt(), 0, 0)
    }

    private fun save() {
        for ((i, f) in fields.withIndex()) {
            val bad = Schedule.firstBadLine(f.text.toString())
            if (bad > 0) {
                f.error = "Рядок $bad: потрібен формат 08:00-12:00 Назва"
                f.requestFocus()
                return
            }
        }
        val e = Schedule.prefs(this).edit()
        for ((i, f) in fields.withIndex()) Schedule.saveSection(e, i, f.text.toString())
        e.apply()
        WidgetUpdater.updateAll(this)
        Toast.makeText(this, "Збережено", Toast.LENGTH_SHORT).show()
        finish()
    }
}

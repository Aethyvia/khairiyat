package app.khairiyat.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.khairiyat.graph
import app.khairiyat.ui.screens.PickPersonScreen
import app.khairiyat.ui.theme.KhairiyatTheme

/** Opens when a person tile is added from the phone's widget list, or held to change its person. */
class PickPersonActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Backing out leaves no empty tile behind.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContent {
            val s by graph.settings.flow.collectAsStateWithLifecycle()
            KhairiyatTheme(s.access) {
                PickPersonScreen({ finish() }, PersonWidget.personFor(this, id)) { p ->
                    PersonWidget.setPerson(this, id, p.id)
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                    finish()
                }
            }
        }
    }
}

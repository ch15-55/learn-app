package cn.yanxu.study

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.yanxu.study.ui.YanXuRoot

class MainActivity: ComponentActivity() {
    private val widgetTask = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        widgetTask.value = intent?.getStringExtra(EXTRA_WIDGET_TASK)
        setContent { YanXuRoot(viewModel(), initialTaskId = widgetTask.value, onWidgetTaskConsumed = {
            widgetTask.value = null
            intent?.removeExtra(EXTRA_WIDGET_TASK)
        }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetTask.value = intent.getStringExtra(EXTRA_WIDGET_TASK)
    }

    companion object {
        const val EXTRA_WIDGET_TASK = "widgetTask"
    }
}

package ru.kit.schedule

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ru.kit.schedule.ui.AppViewModel
import ru.kit.schedule.ui.ScheduleRoot
import ru.kit.schedule.ui.theme.ScheduleTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScheduleTheme {
                ScheduleRoot(viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.startAutoRefresh()
    }

    override fun onStop() {
        viewModel.stopAutoRefresh()
        super.onStop()
    }
}

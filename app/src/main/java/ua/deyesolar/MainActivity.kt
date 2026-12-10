package ua.deyesolar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.deyesolar.ui.AppViewModel
import ua.deyesolar.ui.DeyeTheme
import ua.deyesolar.ui.MonthScreen
import ua.deyesolar.ui.Palette
import ua.deyesolar.ui.SettingsScreen
import ua.deyesolar.ui.TodayScreen

private enum class Tab(val title: String, val icon: ImageVector) {
    Today("Сьогодні", Icons.Filled.WbSunny),
    Month("Місяць", Icons.Filled.CalendarMonth),
    Settings("Налаштування", Icons.Filled.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeyeTheme {
                val vm: AppViewModel = viewModel()
                val state by vm.state.collectAsStateWithLifecycle()
                LifecycleResumeEffect(vm) {
                    vm.onResume()
                    onPauseOrDispose { }
                }
                var tab by rememberSaveable { mutableIntStateOf(if (state.configured) 0 else 2) }
                Scaffold(
                    containerColor = Palette.Background,
                    bottomBar = {
                        NavigationBar(containerColor = androidx.compose.ui.graphics.Color.White) {
                            Tab.entries.forEachIndexed { index, item ->
                                NavigationBarItem(
                                    selected = tab == index,
                                    onClick = { tab = index },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(item.title) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    val modifier = Modifier.padding(padding)
                    when (Tab.entries[tab]) {
                        Tab.Today -> TodayScreen(state, vm::refreshToday, vm::installUpdate, onOpenSettings = { tab = 2 }, modifier)
                        Tab.Month -> MonthScreen(state, vm::loadMonth, modifier)
                        Tab.Settings -> SettingsScreen(state, vm, modifier)
                    }
                }
            }
        }
    }
}

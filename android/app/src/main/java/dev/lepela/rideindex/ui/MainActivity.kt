package dev.lepela.rideindex.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lepela.rideindex.data.SettingsStore
import dev.lepela.rideindex.ui.theme.Road
import dev.lepela.rideindex.ui.theme.RideTheme
import dev.lepela.rideindex.work.RefreshScheduler

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Road.Asphalt.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Road.Asphalt.toArgb()),
        )
        RefreshScheduler.scheduleAll(this)
        val store = SettingsStore(applicationContext)
        setContent {
            RideTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val snap by store.snapshots.collectAsState(initial = null)
                val rgb = snap?.rgbEnabled ?: true
                UnderglowBackground(enabled = rgb) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentColor = Road.Text, // 투명 배경에서는 글자 기본색이 정해지지 않으므로 직접 지정
                        bottomBar = { TabBar(tab) { tab = it } },
                    ) { inner ->
                        val m = Modifier.padding(inner)
                        if (tab == 0) MainScreen(store, m, rgb) else SettingsScreen(store, m)
                    }
                }
            }
        }
    }
}

/** 하단 탭 두 개. 선택된 탭 아래에 차선 노랑 줄. */
@Composable
private fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Road.Asphalt.copy(alpha = 0.82f)).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        listOf("지수", "설정").forEachIndexed { i, label ->
            val on = i == selected
            Column(
                Modifier.weight(1f).clickable(role = Role.Tab) { onSelect(i) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label, color = if (on) Road.Text else Road.Muted, fontSize = 15.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                Box(
                    Modifier.padding(top = 6.dp).width(28.dp).height(3.dp)
                        .background(if (on) Road.Lane else Color.Transparent, RoundedCornerShape(2.dp)),
                )
            }
        }
    }
}

package dev.lepela.rideindex.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.lepela.rideindex.ui.theme.Road
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.lepela.rideindex.data.SettingsStore
import dev.lepela.rideindex.engine.LatLon
import kotlinx.coroutines.launch

private enum class Target(val label: String) { HOME("집"), WORK("회사") }

@Composable
fun SettingsScreen(store: SettingsStore, modifier: Modifier = Modifier) {
    val snap by store.snapshots.collectAsState(initial = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Target?>(null) }
    var url by remember { mutableStateOf("") }
    LaunchedEffect(snap?.pagesUrl) { snap?.pagesUrl?.let { url = it } }

    fun register(target: Target) {
        scope.launch {
            message = "${target.label} 위치를 읽는 중"
            val p = runCatching { LocationRegistrar(context).current() }.getOrNull()
            if (p == null) {
                message = "위치를 읽지 못했습니다. 위치 설정을 켠 뒤 다시 누릅니다."
                return@launch
            }
            if (target == Target.HOME) store.setHome(p) else store.setWork(p)
            message = "${target.label}을 등록했습니다: ${formatCoord(p.lat)}, ${formatCoord(p.lon)}"
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val t = pending
        if (result.values.any { it } && t != null) register(t) else message = "위치 권한이 없어 등록하지 못했습니다."
    }

    fun request(target: Target) {
        pending = target
        val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) register(target) else launcher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    val s = snap
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("설정", style = MaterialTheme.typography.headlineSmall)

        Section("집과 회사", "버튼을 누른 곳의 위치를 이 기기에만 저장합니다. 게시값이 없을 때 이 두 곳으로 직접 계산합니다.") {
            PlaceRow("집", s?.home) { request(Target.HOME) }
            PlaceRow("회사", s?.work) { request(Target.WORK) }
            val text = secretsText(s?.home, s?.work)
            OutlinedButton(
                enabled = text.isNotEmpty(),
                onClick = { copy(context, text); message = copiedMessage(text) },
                border = BorderStroke(1.dp, Road.Line),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("GitHub Secrets에 넣을 좌표 복사", color = if (text.isNotEmpty()) Road.Text else Road.Muted) }
            Text("복사한 줄은 저장소 Secrets의 HOME_LAT, HOME_LON, WORK_LAT, WORK_LON에 넣습니다.",
                color = Road.Muted, fontSize = 12.sp)
        }

        Section("RGB 조명", "앱 배경에 언더글로 빛을 돌립니다. 휴대폰에서 애니메이션을 끈 경우 멈춘 색으로 보입니다.") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(if (s?.rgbEnabled != false) "켜짐" else "꺼짐", modifier = Modifier.weight(1f))
                Switch(
                    checked = s?.rgbEnabled != false,
                    onCheckedChange = { on -> scope.launch { store.setRgbEnabled(on) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = Road.Lane, checkedThumbColor = Road.Asphalt),
                )
            }
        }

        Section("홈 화면 위젯", "출근·퇴근 점수를 홈 화면에 둡니다. 탭하면 새로 받습니다.") {
            Button(
                onClick = { message = if (pinWidget(context)) "추가 확인 창을 열었습니다." else "이 홈 화면은 앱에서 위젯 추가를 지원하지 않습니다. 홈 화면을 길게 눌러 위젯에서 「주행 지수」를 고릅니다." },
                colors = ButtonDefaults.buttonColors(containerColor = Road.SurfaceHigh, contentColor = Road.Text),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("홈 화면에 위젯 추가") }
        }

        Section("게시 주소", "GitHub Pages 주소입니다. 바꿀 일이 없으면 그대로 둡니다.") {
            OutlinedTextField(
                value = url, onValueChange = { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Road.Lane, unfocusedBorderColor = Road.Line, cursorColor = Road.Lane,
                ),
            )
            Button(
                onClick = { scope.launch { store.setPagesUrl(url); message = "게시 주소를 저장했습니다." } },
                colors = ButtonDefaults.buttonColors(containerColor = Road.SurfaceHigh, contentColor = Road.Text),
            ) { Text("주소 저장") }
        }

        if (message.isNotEmpty()) Text(message, color = Road.Lane)
    }
}

@Composable
private fun Section(title: String, note: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Road.Surface.copy(alpha = 0.86f), RoundedCornerShape(20.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(note, color = Road.Muted, fontSize = 13.sp)
        content()
    }
}

@Composable
private fun PlaceRow(label: String, p: LatLon?, onRegister: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            Text(
                p?.let { "${formatCoord(it.lat)}, ${formatCoord(it.lon)}" } ?: "등록 안 됨",
                color = if (p == null) Road.Muted else Road.Text, fontSize = 13.sp,
            )
        }
        Button(
            onClick = onRegister,
            colors = ButtonDefaults.buttonColors(containerColor = Road.Lane, contentColor = Road.Asphalt),
        ) { Text(if (p == null) "지금 위치로 등록" else "지금 위치로 바꾸기", fontWeight = FontWeight.SemiBold) }
    }
}

/** 런처가 지원하면 위젯 추가 확인 창을 연다. */
private fun pinWidget(context: Context): Boolean {
    val mgr = context.getSystemService(android.appwidget.AppWidgetManager::class.java) ?: return false
    if (!mgr.isRequestPinAppWidgetSupported) return false
    val provider = android.content.ComponentName(context, dev.lepela.rideindex.widget.RideWidgetReceiver::class.java)
    return mgr.requestPinAppWidget(provider, null, null)
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    cm.setPrimaryClip(ClipData.newPlainText("ride-index-coords", text))
}

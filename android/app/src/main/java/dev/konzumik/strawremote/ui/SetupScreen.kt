package dev.konzumik.strawremote.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.Screen

@Composable
fun SetupScreen(vm: RemoteViewModel) {
    val p = LocalPal.current
    val servers by vm.servers.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val error by vm.setupError.collectAsState()
    var address by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        Spacer(Modifier.height(28.dp))
        Image(painterResource(R.drawable.strawberry_big), null, Modifier.size(72.dp))
        Spacer(Modifier.height(14.dp))
        Text("ПУЛЬТ", style = MaterialTheme.typography.displaySmall, color = p.primary)
        Text("STRAWBERRY", style = MaterialTheme.typography.displaySmall, color = p.text)
        Spacer(Modifier.height(8.dp))
        Text(
            "Управляй музыкой на компьютере. Подключение нужно подтвердить на ПК — один раз.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        Spacer(Modifier.height(28.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("КОМПЬЮТЕРЫ В СЕТИ", style = MaterialTheme.typography.labelMedium, color = p.muted,
                modifier = Modifier.weight(1f))
            if (scanning) CircularProgressIndicator(Modifier.size(18.dp), color = p.primary, strokeWidth = 2.dp)
            else IconBtn(Ic.Refresh, p.secondary, size = 36.dp, iconSize = 20.dp) { vm.scan() }
        }
        Spacer(Modifier.height(8.dp))
        if (servers.isEmpty() && !scanning) {
            Text("Пока никого. Нажми ↻ или введи адрес ниже.", style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
        servers.forEach { s ->
            Panel(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { vm.pair(s) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ic.Computer, null, Modifier.size(28.dp), tint = p.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium, color = p.text)
                        Text("${s.host}:${s.port}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                    Text("ПОДКЛЮЧИТЬ", style = MaterialTheme.typography.labelMedium, color = p.secondary)
                }
            }
        }

        Spacer(Modifier.height(26.dp))
        Text("ИЛИ ПО АДРЕСУ", style = MaterialTheme.typography.labelMedium, color = p.muted)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                address, { address = it },
                Modifier.weight(1f),
                placeholder = { Text("192.168.1.10", color = p.muted) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { vm.connectManual(address) }),
                shape = p.shape(10.dp),
            )
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(56.dp).clip(p.shape(10.dp)).background(p.primary).clickable { vm.connectManual(address) },
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.Play, null, tint = p.onPrimary) }
        }
        Text(
            "Через WireGuard поиск не видит компьютер — тогда вводи адрес.",
            style = MaterialTheme.typography.bodySmall, color = p.muted, modifier = Modifier.padding(top = 6.dp),
        )
        error?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = p.primary)
        }
    }
}

@Composable
fun PairingScreen(vm: RemoteViewModel, s: Screen.Pairing) {
    val p = LocalPal.current
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "p")

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (k in 0..1) {
                    val f = (pulse + k * 0.5f) % 1f
                    drawCircle(
                        Brush.sweepGradient(listOf(p.g1, p.g2, p.g3, p.g1)),
                        radius = size.minDimension / 2 * (0.45f + 0.55f * f),
                        alpha = 1f - f,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            Icon(Ic.Computer, null, Modifier.size(54.dp), tint = p.primary)
        }
        Spacer(Modifier.height(18.dp))
        Text("ПОДТВЕРДИ НА КОМПЬЮТЕРЕ", style = MaterialTheme.typography.titleMedium, color = p.text)
        Text(s.server.name, style = MaterialTheme.typography.bodyMedium, color = p.muted)
        Spacer(Modifier.height(26.dp))
        Text(
            s.code.chunked(3).joinToString(" "),
            style = TextStyle(fontFamily = Tektur, fontWeight = FontWeight(900), fontSize = 52.sp,
                letterSpacing = 4.sp, brush = p.hGradient),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Код должен совпадать с уведомлением на ПК.\nЛКМ по уведомлению — разрешить, ПКМ — отклонить.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(36.dp))
        Chip("ОТМЕНА", Ic.Close, p.muted) { vm.cancelPairing() }
    }
}

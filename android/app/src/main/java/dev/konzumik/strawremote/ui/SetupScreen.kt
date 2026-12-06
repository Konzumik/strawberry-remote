package dev.konzumik.strawremote.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SetupScreen(vm: RemoteViewModel) {
    val cs = MaterialTheme.colorScheme
    val servers by vm.servers.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val error by vm.setupError.collectAsState()
    var address by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        // The strawberry on a slowly turning cookie shape.
        val spin = rememberInfiniteTransition(label = "spin")
        val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "angle")
        Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }
                    .clip(MaterialShapes.Cookie9Sided.toShape()).background(cs.primaryContainer)
            )
            Image(painterResource(R.drawable.strawberry_big), null, Modifier.size(60.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmallEmphasized, color = cs.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.setup_subtitle), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(R.string.computers_on_network), Modifier.weight(1f).padding(top = 8.dp))
            if (scanning) LoadingIndicator(Modifier.size(40.dp))
            else IconButton({ vm.scan() }, shapes = IconButtonDefaults.shapes()) {
                Icon(Ic.Refresh, stringResource(R.string.scan), tint = cs.primary)
            }
        }
        if (servers.isEmpty() && !scanning) {
            Text(stringResource(R.string.no_computers), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            servers.forEachIndexed { i, s ->
                SegmentedListItem(
                    onClick = { vm.pair(s) },
                    shapes = ListItemDefaults.segmentedShapes(index = i, count = servers.size),
                    leadingContent = {
                        Box(
                            Modifier.size(44.dp).clip(MaterialShapes.Cookie4Sided.toShape()).background(cs.primary),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Ic.Computer, null, Modifier.size(24.dp), tint = cs.onPrimary) }
                    },
                    supportingContent = { Text("${s.host}:${s.port}") },
                    trailingContent = { Icon(Ic.Forward, stringResource(R.string.connect), tint = cs.primary) },
                ) { Text(s.name) }
            }
        }

        Spacer(Modifier.height(28.dp))
        SectionHeader(stringResource(R.string.by_address))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                address, { address = it },
                Modifier.weight(1f),
                label = { Text(stringResource(R.string.address_label)) },
                placeholder = { Text("192.168.1.10") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { vm.connectManual(address) }),
                shape = MaterialTheme.shapes.large,
            )
            Spacer(Modifier.width(12.dp))
            FilledIconButton(
                onClick = { vm.connectManual(address) },
                shapes = IconButtonDefaults.shapes(),
                enabled = address.isNotBlank(),
                modifier = Modifier.padding(top = 8.dp).size(IconButtonDefaults.mediumContainerSize()),
            ) { Icon(Ic.Forward, stringResource(R.string.connect)) }
        }
        Text(
            stringResource(R.string.wireguard_hint),
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, start = 4.dp),
        )
        error?.let {
            Spacer(Modifier.height(20.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = cs.errorContainer, contentColor = cs.onErrorContainer),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(it.text(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PairingScreen(vm: RemoteViewModel, s: Screen.Pairing) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // The expressive loading indicator, morphing through Material shapes behind the computer icon.
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.fillMaxSize(), color = cs.primaryContainer)
            Icon(Ic.Computer, null, Modifier.size(52.dp), tint = cs.onPrimaryContainer)
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.confirm_on_pc), style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center)
        Text(s.server.name, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        Text(
            s.code.chunked(3).joinToString(" "),
            style = MaterialTheme.typography.displayLarge.merge(
                TextStyle(fontWeight = FontWeight.Black, letterSpacing = 4.sp, brush = accentBrush())
            ),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.pairing_hint),
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 340.dp),
        )
        Spacer(Modifier.height(36.dp))
        OutlinedButton({ vm.cancelPairing() }, shapes = ButtonDefaults.shapes()) {
            Icon(Ic.Close, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.cancel))
        }
    }
}

/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.ui

import android.content.ClipData
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.mage.age.qr.MultipartQr
import dev.mage.age.qr.QrEncoder
import dev.mage.age.ui.components.SegmentedButtonGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FRAME_MS = 100L

/**
 * Shows a public key as a scannable QR plus its text, with a copy action. Keys too long for one code
 * are shown as an animated multi-part (UR) sequence that the scanner reads frame by frame.
 */
@Composable
fun QrDialog(
    title: String,
    value: String,
    initialFit: MultipartQr.Fit = MultipartQr.Fit.FAR,
    onFitChange: (MultipartQr.Fit) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // As large as the dialog allows, drawn at whole pixels (see QrEncoder).
    val sizePx = with(density) { (LocalConfiguration.current.screenWidthDp.dp - 96.dp).roundToPx() }
    val animated = MultipartQr.needsMultipart(value)
    // One frame for a plain key, or a cycle of frames for an animated one.
    var frame by remember(value, sizePx) { mutableStateOf<ImageBitmap?>(null) }
    // The choice lives here, so the switch updates at once. The caller saves it through onFitChange.
    var fit by remember(initialFit) { mutableStateOf(initialFit) }
    LaunchedEffect(value, sizePx, fit) {
        val encoder = if (animated) MultipartQr.encoder(value, fit) else null
        while (true) {
            frame = withContext(Dispatchers.Default) { QrEncoder.encode(encoder?.nextPart() ?: value, sizePx).asImageBitmap() }
            if (encoder == null) break
            delay(FRAME_MS)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                frame?.let { image ->
                    Image(
                        bitmap = image,
                        contentDescription = "QR code for $title",
                        modifier = Modifier.size(with(density) { sizePx.toDp() }),
                    )
                }
                if (animated) {
                    SegmentedButtonGroup(
                        options = listOf("Close (fast)", "Far (tolerant)"),
                        selectedIndex = if (fit == MultipartQr.Fit.CLOSE) 0 else 1,
                        onSelect = {
                            fit = if (it == 0) MultipartQr.Fit.CLOSE else MultipartQr.Fit.FAR
                            onFitChange(fit)
                        },
                    )
                    Text(
                        "Animated code: hold the scanner on it until every frame is read. Turn screen brightness up for a faster scan.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(value, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(title, value)))
                    onDismiss()
                }
            }) { Text("Copy") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

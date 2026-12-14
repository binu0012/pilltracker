@file:OptIn(ExperimentalMaterial3Api::class)

package com.binu.pilltracker

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val MedColors = listOf(
    0xFF00897B, 0xFF1E88E5, 0xFF8E24AA, 0xFFE53935,
    0xFFFB8C00, 0xFFF9A825, 0xFF43A047, 0xFF6D4C41,
).map { Color(it) }

val TakenGreen = Color(0xFF2E7D32)
val MissedRed = Color(0xFFD32F2F)
val DueAmber = Color(0xFFEF6C00)
val SkipGrey = Color(0xFF8A8A8A)

fun medColor(m: Med): Color = MedColors[m.color.mod(MedColors.size)]

private val LightColors = lightColorScheme(
    primary = Color(0xFF00796B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8EBE6),
    onPrimaryContainer = Color(0xFF00201C),
    secondaryContainer = Color(0xFFD7E8E5),
    onSecondaryContainer = Color(0xFF0F2522),
    background = Color(0xFFF5FAF9),
    surface = Color(0xFFF5FAF9),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF4F3),
    surfaceContainerHighest = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6ED3C6),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048),
    onPrimaryContainer = Color(0xFFA7F3EA),
)

@Composable
fun PillTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}

@Composable
fun MedBadge(m: Med, size: Dp = 44.dp) {
    val c = medColor(m)
    Box(
        Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Medication, contentDescription = null, tint = c, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, action: String?, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) Button(onClick = onAction) { Text(action) }
    }
}

/** Label and colour for a dose's current state. */
@Composable
fun statusOf(d: DoseItem, now: Long): Pair<String, Color> {
    val log = d.log
    return when {
        log != null && log.status == DoseStatus.TAKEN -> "Taken at ${fmtTime(log.at)}" to TakenGreen
        log != null && log.status == DoseStatus.SKIPPED -> "Skipped" to MissedRed
        log != null && log.status == DoseStatus.MISSED -> "Not confirmed" to SkipGrey
        d.scheduled > now -> "Upcoming" to MaterialTheme.colorScheme.onSurfaceVariant
        now - d.scheduled < 2 * 3_600_000L -> "Due now" to DueAmber
        else -> "Not confirmed" to SkipGrey
    }
}

/** A short confirm tap when a dose is marked as taken in the app. */
fun confirmHaptic(view: View) {
    view.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    )
}

/** The same feel from a notification button, where there's no view to tap. */
fun confirmVibrate(ctx: Context) {
    runCatching {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        }
        if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
        else v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

package com.lifora.feature.prayer

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.model.prayer.Qibla
import com.lifora.core.ui.LocalAppFormatter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Qibla direction for the prayer place: the bearing in degrees always, and a live compass (the phone's rotation sensor,
 * corrected to true north) when opened. The phone buzzes once when it points to the Qibla.
 */
@Composable
internal fun QiblaCard(lat: Double, lng: Double, place: String) {
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val qibla = remember(lat, lng) { Qibla.bearing(lat, lng) }
    var open by rememberSaveable { mutableStateOf(false) }
    var heading by remember { mutableFloatStateOf(Float.NaN) }
    var accuracy by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH) }
    val sensors = remember { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val rotation = remember { sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    if (open && rotation != null) {
        DisposableEffect(Unit) {
            val declination = GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination
            val m = FloatArray(9)
            val o = FloatArray(3)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(m, e.values)
                    SensorManager.getOrientation(m, o)
                    heading = ((Math.toDegrees(o[0].toDouble()) + declination + 360.0) % 360.0).toFloat()
                }
                override fun onAccuracyChanged(s: Sensor, a: Int) { accuracy = a }
            }
            sensors?.registerListener(listener, rotation, SensorManager.SENSOR_DELAY_UI)
            onDispose { sensors?.unregisterListener(listener) }
        }
    }
    val turn = if (heading.isNaN()) Double.NaN else Qibla.turn(qibla, heading.toDouble())
    val facing = !turn.isNaN() && abs(turn) < 5
    LaunchedEffect(facing) {
        if (facing) runCatching {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("🕋 " + stringResource(R.string.pr_qibla), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.pr_qibla_from, f.number(Math.round(qibla)), place, f.number(Math.round(Qibla.km(lat, lng)))),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { open = !open }) { Text(stringResource(if (open) R.string.pr_qibla_hide else R.string.pr_qibla_show)) }
        }
        if (open) {
            if (rotation == null) {
                Text(stringResource(R.string.pr_qibla_no_sensor), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else {
                // The dial turns with the phone (north stays north); the green arrow points to the Kaaba.
                val dial by animateFloatAsState(if (heading.isNaN()) 0f else -heading, label = "dial")
                val primary = MaterialTheme.colorScheme.onSurface
                val green = Color(0xFF16A34A)
                Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(230.dp)) {
                        val r = size.minDimension / 2f
                        val c = Offset(size.width / 2, size.height / 2)
                        drawCircle(if (facing) green.copy(alpha = 0.18f) else primary.copy(alpha = 0.06f), r)
                        drawCircle(primary.copy(alpha = 0.25f), r, style = Stroke(3f))
                        rotate(dial, c) {
                            for (d in 0 until 360 step 15) {
                                val a = Math.toRadians(d - 90.0)
                                val inner = if (d % 90 == 0) r - 26f else r - 14f
                                drawLine(primary.copy(alpha = if (d % 90 == 0) 0.9f else 0.35f), Offset(c.x + (inner * cos(a)).toFloat(), c.y + (inner * sin(a)).toFloat()), Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat()), strokeWidth = if (d % 90 == 0) 5f else 2f)
                            }
                            // North mark.
                            drawPath(Path().apply { moveTo(c.x, c.y - r + 30f); lineTo(c.x - 12f, c.y - r + 54f); lineTo(c.x + 12f, c.y - r + 54f); close() }, Color(0xFFEF4444))
                            // Qibla arrow.
                            rotate(qibla.toFloat(), c) {
                                drawLine(green, c, Offset(c.x, c.y - r + 40f), strokeWidth = 12f, cap = StrokeCap.Round)
                                drawPath(Path().apply { moveTo(c.x, c.y - r + 12f); lineTo(c.x - 22f, c.y - r + 50f); lineTo(c.x + 22f, c.y - r + 50f); close() }, green)
                            }
                        }
                        drawCircle(primary, 8f, c)
                        // The phone's direction: straight up.
                        drawLine(primary.copy(alpha = 0.5f), Offset(c.x, c.y - r - 6f), Offset(c.x, c.y - r + 18f), strokeWidth = 4f)
                    }
                }
                Text(
                    when {
                        turn.isNaN() -> stringResource(R.string.pr_qibla_wait)
                        facing -> "✅ " + stringResource(R.string.pr_qibla_facing)
                        turn > 0 -> stringResource(R.string.pr_qibla_right, f.number(Math.round(turn)))
                        else -> stringResource(R.string.pr_qibla_left, f.number(Math.round(-turn)))
                    },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (facing) green else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) R.string.pr_qibla_calibrate else R.string.pr_qibla_tip),
                    style = MaterialTheme.typography.bodySmall, color = if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

/**
 * A digital tasbih: tap anywhere to count, a short buzz each time and a long one at every round (33, 99, 100 or none).
 * The count and the total are kept on the phone.
 */
@Composable
internal fun TasbihCard() {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val prefs = remember { context.getSharedPreferences("tasbih", Context.MODE_PRIVATE) }
    var count by remember { mutableIntStateOf(prefs.getInt("count", 0)) }
    var round by remember { mutableIntStateOf(prefs.getInt("round", 33)) }
    var total by remember { mutableIntStateOf(prefs.getInt("total", 0)) }
    var open by rememberSaveable { mutableStateOf(false) }
    fun save() = prefs.edit().putInt("count", count).putInt("round", round).putInt("total", total).apply()
    fun buzz(ms: Long) = runCatching {
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }
    GlassCard(Modifier.fillMaxWidth(), onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("📿 " + stringResource(R.string.pr_tasbih), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.pr_tasbih_sub, f.number(count.toLong()), f.number(total.toLong())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { open = true }) { Text(stringResource(R.string.pr_tasbih_open)) }
        }
    }
    if (open) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { save(); open = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                Modifier.fillMaxSize()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF0F766E), Color(0xFF0F172A))))
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {
                        count++; total++
                        val end = round > 0 && count % round == 0
                        buzz(if (end) 400 else 20)
                        if (total % 10 == 0) save()
                    },
            ) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📿 " + stringResource(R.string.pr_tasbih), color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.weight(1f))
                    val inRound = if (round > 0) count % round else count
                    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val s = 14.dp.toPx()
                            drawCircle(Color.White.copy(alpha = 0.12f), size.minDimension / 2 - s / 2, style = Stroke(s))
                            if (round > 0) drawArc(Color.White, -90f, 360f * inRound / round, false, Offset(s / 2, s / 2), androidx.compose.ui.geometry.Size(size.width - s, size.height - s), style = Stroke(s, cap = StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(f.number(count.toLong()), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                            if (round > 0) Text(stringResource(R.string.pr_tasbih_rounds, f.number((count / round).toLong())), color = Color.White.copy(alpha = 0.8f))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.pr_tasbih_tap), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                        listOf(33, 99, 100, 0).forEach { r ->
                            androidx.compose.material3.FilterChip(round == r, { round = r; save() }, label = { Text(if (r == 0) "∞" else f.number(r.toLong()), color = Color.White) })
                        }
                    }
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { if (count > 0) { count--; total = (total - 1).coerceAtLeast(0) } }) { Text("−1", color = Color.White) }
                        TextButton(onClick = { count = 0; save() }) { Text(stringResource(R.string.pr_tasbih_reset), color = Color.White) }
                        TextButton(onClick = { save(); open = false }) { Text(stringResource(R.string.pr_tasbih_done), color = Color.White) }
                    }
                }
            }
        }
    }
}

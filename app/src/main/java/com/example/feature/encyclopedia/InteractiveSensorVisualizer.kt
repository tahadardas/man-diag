package com.example.feature.encyclopedia

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ElectricMeter
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.SensorPinInfo
import com.example.core.model.SensorSpec
import com.example.core.model.SensorType
import com.example.ui.components.CodePill
import com.example.ui.components.KeyValueRow
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal

/**
 * Maps a known illustrative asset id to a drawable. Unknown ids return null: we never show a
 * default pressure-sensor picture for an arbitrary part (that would look like a matching photo).
 * The bundled drawables are generic illustrations, NOT photos of the exact part number.
 */
@DrawableRes
fun sensorDrawableRes(assetId: String?): Int? = when (assetId) {
    "img_sensor_temp" -> R.drawable.img_sensor_temp
    "img_sensor_speed" -> R.drawable.img_sensor_speed
    "img_sensor_exhaust_nox" -> R.drawable.img_sensor_exhaust_nox
    "img_sensor_chassis_pedal" -> R.drawable.img_sensor_chassis_pedal
    "img_sensor_pressure" -> R.drawable.img_sensor_pressure
    else -> null
}

@Composable
private fun MissingSensorImagePlaceholder(modifier: Modifier = Modifier) {
    Box(modifier = modifier.background(Color(0xFF0E1B2A)), contentAlignment = Alignment.Center) {
        Text(
            text = "لا توجد صورة موثقة لهذه القطعة",
            color = Color(0xFF94A3B8),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

private enum class OperatingTestMode(val labelAr: String) {
    IGNITION_ON("الكونتاك ON"),
    ENGINE_IDLE("سلانسيه Idle"),
    UNDER_LOAD("تحت الحمل"),
    OPEN_SHORT("قطع / قصر")
}

/**
 * Compact dark studio sensor image thumbnail with pin count badge for list cards.
 */
@Composable
fun SensorThumbnailImage(
    sensor: SensorSpec,
    modifier: Modifier = Modifier
) {
    val resId = sensorDrawableRes(sensor.assetId)
    Box(
        modifier = modifier
            .size(74.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E1B2A))
    ) {
        if (resId != null) {
            Image(
                painter = painterResource(id = resId),
                contentDescription = "${sensor.nameAr} (صورة توضيحية عامة)",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            MissingSensorImagePlaceholder(Modifier.fillMaxSize())
        }
        val pinBadge = if (sensor.pins.isNotEmpty()) "${sensor.pins.size}P" else "${sensor.connectorPinCount ?: 0}P"
        Surface(
            color = Color(0xCC0B1728),
            shape = RoundedCornerShape(topStart = 8.dp),
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            Text(
                text = pinBadge,
                color = TechnicalTeal,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Full Interactive Sensor Workbench:
 * - Photorealistic studio hardware photo with tappable numbered pin hotspots
 * - Interactive Bosch/MAN connector cavity diagram with live Multimeter probes & LCD readout
 * - Operating condition switcher (Ignition ON / Idle / Under Load / Open-Short fault simulation)
 * - Synchronized selected-pin electrical readout card
 */
@Composable
fun InteractiveSensorWorkbench(
    sensor: SensorSpec,
    modifier: Modifier = Modifier
) {
    val pins = remember(sensor.id) {
        if (sensor.pins.isNotEmpty()) {
            sensor.pins
        } else {
            val count = (sensor.connectorPinCount ?: 2).coerceIn(1, 6)
            (1..count).map { idx ->
                SensorPinInfo(
                    pinNumber = idx.toString(),
                    functionAr = "طرف رقم $idx (راجع مخطط VIN)",
                    functionEn = "Pin $idx",
                    supplyVoltage = sensor.supplyVoltageAr,
                    groundType = sensor.groundTypeAr,
                    signalType = sensor.signalTypeAr,
                    ecuCorrespondingPin = sensor.correspondingEcuPinsAr,
                    verificationStatus = sensor.verificationStatus
                )
            }
        }
    }

    var selectedPinIndex by remember(sensor.id) { mutableIntStateOf(0) }
    var testMode by remember(sensor.id) { mutableStateOf(OperatingTestMode.IGNITION_ON) }

    val activePin = pins.getOrElse(selectedPinIndex) { pins.first() }
    val groundPinIndex = remember(pins) {
        pins.indexOfFirst { p ->
            val f = (p.functionAr.orEmpty() + " " + p.functionEn.orEmpty()).lowercase()
            f.contains("أرضي") || f.contains("gnd") || f.contains("ground") || f.contains("سالب") || f.contains("return")
        }.takeIf { it >= 0 } ?: 0
    }
    val simulatedReading = remember(sensor.id, selectedPinIndex, testMode) {
        computeMultimeterReadout(sensor, activePin, testMode)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_sensor_workbench_${sensor.id}"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1728)),
        border = BorderStroke(1.dp, TechnicalTeal.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.TouchApp, contentDescription = null, tint = TechnicalTeal, modifier = Modifier.size(18.dp))
                    Text(
                        "الصورة التفاعلية ومحاكاة فحص الأطراف",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                CodePill("${pins.size} أطراف", AccentBlue)
            }

            // 1. Studio Sensor Photo + Overlaid Tappable Pin Hotspots
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0E1B2A))
            ) {
                val workbenchRes = sensorDrawableRes(sensor.assetId)
                if (workbenchRes != null) {
                    Image(
                        painter = painterResource(id = workbenchRes),
                        contentDescription = "${sensor.nameAr} (صورة توضيحية عامة)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    MissingSensorImagePlaceholder(Modifier.fillMaxSize())
                }
                // Subtle bottom gradient scrim for interactive pin pills
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xE6081220))
                            )
                        )
                )
                // Top-start label badge
                Surface(
                    color = Color(0xCC0B1728),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = sensor.manOemPartNumbers.firstOrNull()?.let { "MAN $it" }
                            ?: sensor.manufacturerName,
                        color = Color(0xFFE2E8F0),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                // Interactive numbered pin hotspot row directly over the sensor image
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    pins.forEachIndexed { idx, pin ->
                        val isSelected = idx == selectedPinIndex
                        val pinAccent = sensorPinAccentColor(pin)
                        Surface(
                            color = if (isSelected) pinAccent else Color(0xDD13243A),
                            shape = CircleShape,
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) Color.White else pinAccent
                            ),
                            modifier = Modifier
                                .size(38.dp)
                                .clickable { selectedPinIndex = idx }
                                .testTag("sensor_photo_pin_${pin.pinNumber}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = pin.pinNumber,
                                    color = if (isSelected) Color(0xFF081220) else Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // 2. Operating condition switcher
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(OperatingTestMode.entries) { mode ->
                    FilterChip(
                        selected = testMode == mode,
                        onClick = { testMode = mode },
                        label = { Text(mode.labelAr, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("sensor_mode_${mode.name.lowercase()}")
                    )
                }
            }

            // 3. Interactive Connector Socket + Virtual Workshop Multimeter Canvas
            SensorMultimeterCanvas(
                pins = pins,
                selectedPinIndex = selectedPinIndex,
                groundPinIndex = groundPinIndex,
                readout = simulatedReading,
                onPinTap = { selectedPinIndex = it }
            )

            // 4. Synchronized Selected Pin Details Card
            Surface(
                color = Color(0xFF122338),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, sensorPinAccentColor(activePin).copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CodePill("طرف #${activePin.pinNumber}", sensorPinAccentColor(activePin))
                            Text(
                                text = simulatedReading.valueText,
                                color = Color(0xFFFACC15),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        VerificationBadge(activePin.verificationStatus)
                    }
                    Text(
                        text = activePin.functionAr ?: "غير موثق",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (!activePin.functionEn.isNullOrBlank()) {
                        Text(
                            text = activePin.functionEn,
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = "التغذية/الإشارة: ${activePin.supplyVoltage ?: activePin.signalType ?: "راجع المواصفات"} • طرف العقل: ${activePin.ecuCorrespondingPin ?: "راجع VIN"}",
                        color = Color(0xFFCBD5E1),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.ElectricMeter, contentDescription = null, tint = TechnicalTeal, modifier = Modifier.size(16.dp))
                        Text(
                            text = simulatedReading.hintAr,
                            color = TechnicalTeal,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

private data class MultimeterReadout(
    val valueText: String,
    val modeLabel: String,
    val hintAr: String,
    val isAlert: Boolean = false
)

@Composable
private fun SensorMultimeterCanvas(
    pins: List<SensorPinInfo>,
    selectedPinIndex: Int,
    groundPinIndex: Int,
    readout: MultimeterReadout,
    onPinTap: (Int) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(172.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF081220))
            .testTag("sensor_multimeter_canvas")
            .pointerInput(pins.size) {
                detectTapGestures { tap ->
                    val connLeft = size.width * 0.44f
                    val connRight = size.width * 0.96f
                    val connTop = size.height * 0.14f
                    val connBottom = size.height * 0.68f
                    if (tap.x in connLeft..connRight && tap.y in connTop..connBottom) {
                        val step = (connRight - connLeft - 28f) / pins.size.coerceAtLeast(1)
                        val idx = ((tap.x - (connLeft + 14f)) / step).toInt().coerceIn(0, pins.lastIndex)
                        onPinTap(idx)
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height

        // Left: Industrial Yellow/Dark Multimeter Body
        val meterLeft = 14f
        val meterTop = 14f
        val meterW = w * 0.34f
        val meterH = h - 28f

        drawRoundRect(
            color = Color(0xFFEAB308),
            topLeft = Offset(meterLeft, meterTop),
            size = Size(meterW, meterH),
            cornerRadius = CornerRadius(14f, 14f)
        )
        drawRoundRect(
            color = Color(0xFF1E293B),
            topLeft = Offset(meterLeft + 5f, meterTop + 5f),
            size = Size(meterW - 10f, meterH - 10f),
            cornerRadius = CornerRadius(10f, 10f)
        )

        // LCD Display
        val lcdLeft = meterLeft + 11f
        val lcdTop = meterTop + 12f
        val lcdW = meterW - 22f
        val lcdH = meterH * 0.36f
        drawRoundRect(
            color = if (readout.isAlert) Color(0xFF3F1D24) else Color(0xFFBFD4B2),
            topLeft = Offset(lcdLeft, lcdTop),
            size = Size(lcdW, lcdH),
            cornerRadius = CornerRadius(6f, 6f)
        )

        val lcdValueLayout = textMeasurer.measure(
            text = readout.valueText,
            style = TextStyle(
                color = if (readout.isAlert) Color(0xFFFCA5A5) else Color(0xFF0F172A),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace
            )
        )
        drawText(
            textLayoutResult = lcdValueLayout,
            topLeft = Offset(
                lcdLeft + (lcdW - lcdValueLayout.size.width) / 2f,
                lcdTop + (lcdH - lcdValueLayout.size.height) / 2f - 5f
            )
        )
        val lcdModeLayout = textMeasurer.measure(
            text = readout.modeLabel,
            style = TextStyle(
                color = if (readout.isAlert) Color(0xFFFDE68A) else Color(0xFF334155),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        )
        drawText(
            textLayoutResult = lcdModeLayout,
            topLeft = Offset(
                lcdLeft + (lcdW - lcdModeLayout.size.width) / 2f,
                lcdTop + lcdH - lcdModeLayout.size.height - 2f
            )
        )

        // Rotary dial graphic
        val dialCenter = Offset(meterLeft + meterW / 2f, meterTop + meterH * 0.64f)
        drawCircle(color = Color(0xFF0F172A), radius = 18f, center = dialCenter)
        drawCircle(color = Color(0xFF64748B), radius = 18f, center = dialCenter, style = Stroke(2f))
        drawLine(
            color = Color(0xFFEAB308),
            start = dialCenter,
            end = Offset(dialCenter.x + 11f, dialCenter.y - 10f),
            strokeWidth = 3f,
            cap = StrokeCap.Round
        )

        // Meter jacks: Red (+) and Black (COM)
        val blackJack = Offset(meterLeft + meterW * 0.30f, meterTop + meterH - 16f)
        val redJack = Offset(meterLeft + meterW * 0.70f, meterTop + meterH - 16f)
        drawCircle(color = Color(0xFF020617), radius = 7f, center = blackJack)
        drawCircle(color = Color(0xFF94A3B8), radius = 7f, center = blackJack, style = Stroke(2f))
        drawCircle(color = StatusCritical, radius = 7f, center = redJack)
        drawCircle(color = Color.White, radius = 7f, center = redJack, style = Stroke(1.5f))

        // Right: Interactive Connector Housing with Numbered Pins
        val connLeft = w * 0.45f
        val connTop = h * 0.16f
        val connW = w * 0.51f
        val connH = h * 0.50f

        // Locking tab on top of connector
        drawRoundRect(
            color = TechnicalTeal,
            topLeft = Offset(connLeft + connW * 0.38f, connTop - 8f),
            size = Size(connW * 0.24f, 10f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        // Outer connector shell
        drawRoundRect(
            color = Color(0xFF172940),
            topLeft = Offset(connLeft, connTop),
            size = Size(connW, connH),
            cornerRadius = CornerRadius(14f, 14f)
        )
        drawRoundRect(
            color = AccentBlue.copy(alpha = 0.65f),
            topLeft = Offset(connLeft, connTop),
            size = Size(connW, connH),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(2.5f)
        )

        val pinCount = pins.size.coerceAtLeast(1)
        val innerPad = 14f
        val slotW = (connW - innerPad * 2f) / pinCount
        val pinRadius = (minOf(slotW * 0.36f, connH * 0.28f)).coerceIn(11f, 20f)
        val pinCenters = mutableListOf<Offset>()

        pins.forEachIndexed { idx, pin ->
            val cx = connLeft + innerPad + slotW * idx + slotW / 2f
            val cy = connTop + connH / 2f
            pinCenters.add(Offset(cx, cy))
            val isSel = idx == selectedPinIndex
            val fill = sensorPinAccentColor(pin)

            drawCircle(
                color = fill.copy(alpha = if (isSel) 1f else 0.72f),
                radius = pinRadius,
                center = Offset(cx, cy)
            )
            if (isSel) {
                drawCircle(
                    color = Color.White,
                    radius = pinRadius + 4.5f,
                    center = Offset(cx, cy),
                    style = Stroke(2.8f)
                )
            }

            val labelRes = textMeasurer.measure(
                text = pin.pinNumber,
                style = TextStyle(
                    color = Color(0xFF06101C),
                    fontSize = if (pin.pinNumber.length > 2) 8.sp else 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            drawText(
                textLayoutResult = labelRes,
                topLeft = Offset(cx - labelRes.size.width / 2f, cy - labelRes.size.height / 2f)
            )
        }

        // Draw curved virtual test leads from multimeter jacks to selected pin (+) and ground pin (COM)
        val targetRed = pinCenters.getOrElse(selectedPinIndex) { Offset(connLeft + connW / 2f, connTop + connH / 2f) }
        val targetBlack = if (groundPinIndex != selectedPinIndex && groundPinIndex in pinCenters.indices) {
            pinCenters[groundPinIndex]
        } else {
            Offset(connLeft + connW * 0.15f, h - 14f)
        }

        val blackPath = Path().apply {
            moveTo(blackJack.x, blackJack.y + 5f)
            cubicTo(
                blackJack.x, h - 4f,
                targetBlack.x - 20f, h - 4f,
                targetBlack.x, targetBlack.y + pinRadius + 3f
            )
        }
        drawPath(
            path = blackPath,
            color = Color(0xFF94A3B8),
            style = Stroke(width = 3.5f, cap = StrokeCap.Round)
        )

        val redPath = Path().apply {
            moveTo(redJack.x, redJack.y + 5f)
            cubicTo(
                redJack.x + 12f, h - 8f,
                targetRed.x + 12f, h - 18f,
                targetRed.x, targetRed.y + pinRadius + 3f
            )
        }
        drawPath(
            path = redPath,
            color = StatusCritical,
            style = Stroke(width = 3.8f, cap = StrokeCap.Round)
        )

        // Probe tip triangles touching the pins
        drawCircle(color = StatusCritical, radius = 4.5f, center = Offset(targetRed.x, targetRed.y + pinRadius + 3f))
        drawCircle(color = Color(0xFFCBD5E1), radius = 4.5f, center = Offset(targetBlack.x, targetBlack.y + pinRadius + 3f))

        // Caption below connector
        val caption = textMeasurer.measure(
            text = "اضغط على أي طرف لتوجيه مجس الأفوميتر",
            style = TextStyle(color = Color(0xFF94A3B8), fontSize = 9.sp)
        )
        drawText(
            textLayoutResult = caption,
            topLeft = Offset(connLeft + (connW - caption.size.width) / 2f, h - caption.size.height - 4f)
        )
    }
}

private fun sensorPinAccentColor(pin: SensorPinInfo): Color {
    val combined = (pin.functionAr.orEmpty() + " " + pin.functionEn.orEmpty() + " " + pin.signalType.orEmpty()).lowercase()
    return when {
        combined.contains("24v") || combined.contains("تغذية") || combined.contains("5v ref") || combined.contains("supply") -> StatusCritical
        combined.contains("أرضي") || combined.contains("ground") || combined.contains("gnd") || combined.contains("return") -> Color(0xFF94A3B8)
        combined.contains("can") || combined.contains("lin") -> AccentBlue
        else -> TechnicalTeal
    }
}

private fun computeMultimeterReadout(
    sensor: SensorSpec,
    pin: SensorPinInfo,
    mode: OperatingTestMode
): MultimeterReadout {
    val desc = (pin.functionAr.orEmpty() + " " + pin.functionEn.orEmpty() + " " + pin.signalType.orEmpty()).lowercase()
    val isGround = desc.contains("أرضي") || desc.contains("ground") || desc.contains("gnd") || desc.contains("return")
    val is24V = desc.contains("24v") || desc.contains("24.0") || (sensor.supplyVoltageAr?.contains("24") == true && (desc.contains("تغذية") || desc.contains("supply")))
    val is5VSupply = desc.contains("5v ref") || desc.contains("5v supply") || desc.contains("تغذية 5v") || desc.contains("تغذية مرجعية") || desc.contains("تغذية القناة")
    val isCanHigh = desc.contains("can high") || desc.contains("can-h")
    val isCanLow = desc.contains("can low") || desc.contains("can-l")

    if (mode == OperatingTestMode.OPEN_SHORT) {
        return when {
            sensor.sensorType == SensorType.NTC || sensor.sensorType == SensorType.PTC ->
                MultimeterReadout("5.00V / 0.0V", "FAULT SIM", "5.0V = قطع دائرة (Open) | 0.0V = قصر بالأرضي (Short)", isAlert = true)
            isCanHigh || isCanLow ->
                MultimeterReadout("120Ω / 0Ω", "CAN FAULT", "120Ω = قطع فرع CAN | 0Ω = قصر بين CAN-H و CAN-L", isAlert = true)
            else ->
                MultimeterReadout("0.0V / >4.8V", "FAULT SIM", "0.0V = قصر بالأرضي/فقد تغذية | >4.8V = قطع أرضي أو قصر موجب", isAlert = true)
        }
    }

    if (isGround) {
        return MultimeterReadout("< 0.05 V", "DC V DROP", "هبوط جهد الأرضي مقابل سالب البطارية (الحد الآمن < 0.2V)")
    }
    if (is24V) {
        val v = if (mode == OperatingTestMode.IGNITION_ON) "24.6 V" else "27.8 V"
        return MultimeterReadout(v, "DC V", "تغذية 24V (24.0–25.6V متوقف | 27.2–28.4V يعمل الدينمو)")
    }
    if (is5VSupply) {
        return MultimeterReadout("5.00 V", "DC V REF", "تغذية 5V منظمة من العقل (±0.1V) — أي هبوط يعني قصر بحساس مشترك")
    }
    if (isCanHigh) {
        return MultimeterReadout("2.75 V", "CAN-H DC", "جهد CAN-H (~2.5–3.5V) | افصل البطارية لقياس 60Ω بين H و L")
    }
    if (isCanLow) {
        return MultimeterReadout("2.25 V", "CAN-L DC", "جهد CAN-L (~1.5–2.5V) | مجموع CAN-H + CAN-L ≈ 5.0V")
    }

    return when (sensor.sensorType) {
        SensorType.NTC -> when (mode) {
            OperatingTestMode.IGNITION_ON -> MultimeterReadout("~3.20 V", "DC V (20°C)", "محرك بارد ~2500Ω (افصل الفيشة قبل قياس المقاومة بالأوم)")
            OperatingTestMode.ENGINE_IDLE -> MultimeterReadout("~2.20 V", "DC V (60°C)", "أثناء الإحماء ~800Ω — ينخفض الجهد تدريجياً بارتفاع الحرارة")
            OperatingTestMode.UNDER_LOAD -> MultimeterReadout("~1.15 V", "DC V (85°C)", "حرارة تشغيل طبيعية ~325Ω — لا تفتح الغطاء ساخناً")
            OperatingTestMode.OPEN_SHORT -> MultimeterReadout("5.00 V", "OPEN", "")
        }
        SensorType.PTC -> when (mode) {
            OperatingTestMode.IGNITION_ON -> MultimeterReadout("~220 Ω*", "PTC 25°C", "حساس PT200 — تزداد مقاومته مع الحرارة (قارن الحساسات بارداً)")
            OperatingTestMode.ENGINE_IDLE -> MultimeterReadout("~350 Ω*", "PTC 200°C", "حرارة عادم سلو (~180–260°C) — يُفحص بالأوم مفصولاً فقط")
            OperatingTestMode.UNDER_LOAD -> MultimeterReadout("~600 Ω*", "PTC 550°C", "حرارة عادم عالية / تجديد DPF — افحص القراءة على جهاز الفحص")
            OperatingTestMode.OPEN_SHORT -> MultimeterReadout("OL / 0Ω", "FAULT", "")
        }
        SensorType.INDUCTIVE -> when (mode) {
            OperatingTestMode.IGNITION_ON -> MultimeterReadout("0.0 V AC", "AC V / Ω", "المحرك/العجلة متوقفة — افصل الفيشة لقياس مقاومة الملف")
            OperatingTestMode.ENGINE_IDLE -> MultimeterReadout("3.5 V AC", "AC V", "توليد جهد متردد AC ذاتي — يفضل التحقق بالأوسيلوسكوب")
            OperatingTestMode.UNDER_LOAD -> MultimeterReadout("12.0 V AC", "AC V", "يرتفع الجهد والتردد مع زيادة السرعة (RPM)")
            OperatingTestMode.OPEN_SHORT -> MultimeterReadout("0.0 V", "FAULT", "")
        }
        SensorType.PWM -> when (mode) {
            OperatingTestMode.IGNITION_ON -> MultimeterReadout("15% PWM", "DUTY / Hz", "وضع السكون — تأكد من استقرار التردد والقناة المعاكسة")
            OperatingTestMode.ENGINE_IDLE -> MultimeterReadout("35% PWM", "DUTY / Hz", "نبضة PWM مستقرة — افحصها بالأوسيلوسكوب أو Duty%")
            OperatingTestMode.UNDER_LOAD -> MultimeterReadout("85% PWM", "DUTY / Hz", "استجابة كاملة تحت الحمل دون تقطع")
            OperatingTestMode.OPEN_SHORT -> MultimeterReadout("0% / 100%", "FAULT", "")
        }
        SensorType.CAN, SensorType.LIN -> MultimeterReadout("DATA BUS", "DIGITAL", "إشارة رقمية — افحص التغذية والأرضي ومقاومة CAN (60Ω بدون بطارية)")
        else -> when (mode) {
            OperatingTestMode.IGNITION_ON -> MultimeterReadout("0.50 V", "DC V", sensor.engineOffValuesAr ?: "قراءة الصفر/السكون (~0.5V عند ضغط صفري)")
            OperatingTestMode.ENGINE_IDLE -> MultimeterReadout("1.45 V", "DC V", sensor.engineIdleValuesAr ?: "قراءة السلو المستقرة — قارنها مع Live Data")
            OperatingTestMode.UNDER_LOAD -> MultimeterReadout("3.80 V", "DC V", sensor.underLoadValuesAr ?: "قراءة عالية تحت الحمل الكامل")
            OperatingTestMode.OPEN_SHORT -> MultimeterReadout("0.0 V", "FAULT", "")
        }
    }
}

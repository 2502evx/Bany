package com.example.banyapoolcontroller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.math.*

// ================= НАСТРОЙКИ WQTT.RU =================
const val MQTT_HOST = "m8.wqtt.ru"
const val MQTT_PORT = 1883
const val MQTT_USER = "ЛОГИН_WQTT"
const val MQTT_PASS = "ПАРОЛЬ_WQTT"

data class BathMode(val name: String, val desc: String, val targetTemp: Float, val targetHum: Float)

val bathModes = listOf(
    BathMode("1. Русская баня", "60 °C • 60 %", 60f, 60f),
    BathMode("2. Жаркая русская баня", "70 °C • 50 %", 70f, 50f),
    BathMode("3. Финская баня", "90 °C • 15 %", 90f, 15f),
    BathMode("4. Хамам", "45 °C • 90 %", 45f, 90f)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BanyaPoolApp()
        }
    }
}

@Composable
fun BanyaPoolApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Баня", "Свет", "Бассейн", "График")

    // Состояния датчиков
    var mqttConnected by remember { mutableStateOf(false) }
    var tempSteam by remember { mutableFloatStateOf(60f) }
    var humSteam by remember { mutableFloatStateOf(60f) }
    var tempRest by remember { mutableFloatStateOf(24.0f) }
    var tempOut by remember { mutableFloatStateOf(-8.0f) }
    var humOut by remember { mutableFloatStateOf(78f) }
    var isRaining by remember { mutableStateOf(false) }
    var smokeAlarm by remember { mutableStateOf(false) }

    var tempPool by remember { mutableFloatStateOf(28.0f) }
    var waterLevelOk by remember { mutableStateOf(true) }
    var poolTds by remember { mutableIntStateOf(340) }
    var poolPh by remember { mutableFloatStateOf(7.30f) }
    var poolTurbidity by remember { mutableFloatStateOf(1.6f) }
    var pumpOn by remember { mutableStateOf(true) }

    // Режим бани и свет
    var modeIndex by remember { mutableIntStateOf(0) }
    var rgbOn by remember { mutableStateOf(true) }
    var rgbHue by remember { mutableFloatStateOf(32f) }
    var rgbBrightness by remember { mutableIntStateOf(85) }

    // Клиент MQTT
    val mqttClient: Mqtt3AsyncClient = remember {
        MqttClient.builder()
            .useMqttVersion3()
            .identifier("AndroidBanya_" + UUID.randomUUID().toString().take(8))
            .serverHost(MQTT_HOST)
            .serverPort(MQTT_PORT)
            .buildAsync()
    }

    LaunchedEffect(Unit) {
        mqttClient.connectWith()
            .simpleAuth()
            .username(MQTT_USER)
            .password(MQTT_PASS.toByteArray(StandardCharsets.UTF_8))
            .applySimpleAuth()
            .send()
            .whenComplete { _, throwable ->
                if (throwable == null) {
                    mqttConnected = true
                    mqttClient.subscribeWith().topicFilter("banya/#").callback { pub ->
                        val payload = String(pub.payloadAsBytes, StandardCharsets.UTF_8)
                        when (pub.topic.toString()) {
                            "banya/steam/temp" -> payload.toFloatOrNull()?.let { tempSteam = it }
                            "banya/steam/hum" -> payload.toFloatOrNull()?.let { humSteam = it }
                            "banya/rest/temp" -> payload.toFloatOrNull()?.let { tempRest = it }
                            "banya/out/temp" -> payload.toFloatOrNull()?.let { tempOut = it }
                            "banya/out/hum" -> payload.toFloatOrNull()?.let { humOut = it }
                            "banya/out/rain" -> isRaining = (payload == "1")
                            "banya/alarm/smoke" -> smokeAlarm = (payload == "1")
                            "banya/rgb/state" -> rgbOn = (payload == "1")
                        }
                    }.send()

                    mqttClient.subscribeWith().topicFilter("pool/#").callback { pub ->
                        val payload = String(pub.payloadAsBytes, StandardCharsets.UTF_8)
                        when (pub.topic.toString()) {
                            "pool/water/temp" -> payload.toFloatOrNull()?.let { tempPool = it }
                            "pool/pump/state" -> pumpOn = (payload == "1")
                            "pool/alarm/level" -> waterLevelOk = (payload == "0")
                            "pool/water/tds" -> payload.toIntOrNull()?.let { poolTds = it }
                            "pool/water/ph" -> payload.toFloatOrNull()?.let { poolPh = it }
                            "pool/water/turbidity" -> payload.toFloatOrNull()?.let { poolTurbidity = it }
                        }
                    }.send()
                }
            }
    }

    fun publishCommand(topic: String, value: String) {
        if (mqttConnected) {
            mqttClient.publishWith()
                .topic(topic)
                .payload(value.toByteArray(StandardCharsets.UTF_8))
                .send()
        }
    }

    val bgColor = if (selectedTab == 2) Color(0xFF0A3052) else Color(0xFF1C2217)
    val cardColor = if (selectedTab == 2) Color(0xFF104470) else Color(0xFF252D1E)
    val borderColor = if (selectedTab == 2) Color(0xFF40A8E8) else Color(0xFF3E4B33)
    val activeLightColor = if (rgbOn) Color.hsv(rgbHue, 0.9f, 0.9f) else Color(0xFF2A3224)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .padding(12.dp)
    ) {
        // Верхняя панель статуса
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardColor)
                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (mqttConnected && !smokeAlarm) Color(0xFF4ADE80) else Color.Red)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (selectedTab == 2) "Система бассейна" else "Система бани",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            Text(
                text = if (mqttConnected) "WQTT • Онлайн" else "Подключение...",
                color = Color(0xFFFACC15),
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Переключатель вкладок
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { index, title ->
                val isSelected = selectedTab == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) Color.White else cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .clickable { selectedTab = index }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = if (isSelected) Color.Black else Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Основной контент вкладок
        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab) {
                0 -> BanyaScreen(
                    cardColor = cardColor,
                    borderColor = borderColor,
                    tempSteam = tempSteam,
                    humSteam = humSteam,
                    tempRest = tempRest,
                    tempOut = tempOut,
                    humOut = humOut,
                    isRaining = isRaining,
                    tempPool = tempPool,
                    pumpOn = pumpOn,
                    smokeAlarm = smokeAlarm,
                    currentMode = bathModes[modeIndex],
                    onNextMode = { modeIndex = (modeIndex + 1) % bathModes.size }
                )
                1 -> LightScreen(
                    cardColor = cardColor,
                    borderColor = borderColor,
                    rgbOn = rgbOn,
                    hue = rgbHue,
                    brightness = rgbBrightness,
                    onToggle = {
                        rgbOn = !rgbOn
                        publishCommand("banya/rgb/set", if (rgbOn) "1" else "0")
                    },
                    onHueChange = { newHue ->
                        rgbHue = newHue
                        rgbOn = true
                        publishCommand("banya/rgb/set", "1")
                    },
                    onBrightnessChange = { newBri ->
                        rgbBrightness = newBri
                        publishCommand("banya/rgb/brightness", newBri.toString())
                    }
                )
                2 -> PoolScreen(
                    cardColor = cardColor,
                    borderColor = borderColor,
                    tempPool = tempPool,
                    waterLevelOk = waterLevelOk,
                    tds = poolTds,
                    ph = poolPh,
                    turbidity = poolTurbidity,
                    pumpOn = pumpOn,
                    onTogglePump = {
                        val next = !pumpOn
                        pumpOn = next
                        publishCommand("pool/pump/set", if (next) "1" else "0")
                    }
                )
                3 -> HistoryScreen(
                    cardColor = cardColor,
                    borderColor = borderColor,
                    tempSteam = tempSteam,
                    tempRest = tempRest,
                    tempOut = tempOut,
                    tempPool = tempPool
                )
            }
        }

        // Нижняя полоса статуса подсветки (скрывается на вкладке Бассейн)
        if (selectedTab != 2) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(activeLightColor)
                    .clickable { selectedTab = 1 }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (rgbOn) "Подсветка: Спектр ${rgbHue.toInt()}° ($rgbBrightness%)" else "Подсветка: Выключена",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(text = "WQTT.ru", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun BanyaScreen(
    cardColor: Color,
    borderColor: Color,
    tempSteam: Float,
    humSteam: Float,
    tempRest: Float,
    tempOut: Float,
    humOut: Float,
    isRaining: Boolean,
    tempPool: Float,
    pumpOn: Boolean,
    smokeAlarm: Boolean,
    currentMode: BathMode,
    onNextMode: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Карточка Парная
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.25f)
                .clip(RoundedCornerShape(16.dp))
                .background(cardColor)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Парная", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Column(horizontalAlignment = Alignment.End) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .clickable { onNextMode() }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(currentMode.name, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(currentMode.desc, color = Color(0xFF9CA3AF), fontSize = 11.sp)
                }
            }

            // Двойная дуга
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(190.dp)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val tempSweep = ((tempSteam - 20f) / 90f).coerceIn(0f, 1f) * 270f
                    val humSweep = (humSteam / 100f).coerceIn(0f, 1f) * 270f

                    drawArc(Color(0xFF374151), 135f, 270f, false, style = Stroke(22f, cap = StrokeCap.Round))
                    drawArc(Color(0xFF84CC16), 135f, tempSweep, false, style = Stroke(22f, cap = StrokeCap.Round))

                    drawArc(
                        Color(0xFF374151), 135f, 270f, false,
                        topLeft = Offset(26f, 26f),
                        size = Size(size.width - 52f, size.height - 52f),
                        style = Stroke(10f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        Color(0xFFF59E0B), 135f, humSweep, false,
                        topLeft = Offset(26f, 26f),
                        size = Size(size.width - 52f, size.height - 52f),
                        style = Stroke(10f, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${tempSteam.toInt()} °C", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Text("Влажность ${humSteam.toInt()}%", color = Color(0xFFD1D5DB), fontSize = 14.sp)
                }
            }

            val isReady = abs(tempSteam - currentMode.targetTemp) <= 3f && abs(humSteam - currentMode.targetHum) <= 7f
            if (isReady) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A4A22))
                        .border(1.dp, Color(0xFF84CC16), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text("● Баня подготовлена", color = Color(0xFF84CC16), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Сетка 2x2 остальных датчиков
        Row(modifier = Modifier.fillMaxWidth().weight(0.9f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = cardColor,
                borderColor = borderColor,
                title = "Комната отдыха",
                value = String.format("%.1f °C", tempRest),
                valueColor = Color(0xFFFBBF24),
                subtext = "Комфортный режим"
            )
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = cardColor,
                borderColor = borderColor,
                title = "Улица",
                value = String.format("%.1f °C", tempOut),
                valueColor = Color(0xFF38BDF8),
                subtext = "Влажн. ${humOut.toInt()}% • ${if (isRaining) "Дождь" else "Сухо"}"
            )
        }

        Row(modifier = Modifier.fillMaxWidth().weight(0.9f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = cardColor,
                borderColor = borderColor,
                title = "Бассейн",
                value = String.format("%.1f °C", tempPool),
                valueColor = Color(0xFF22D3EE),
                subtext = if (pumpOn) "Насос • Активен" else "Насос • Ожидание"
            )
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = if (smokeAlarm) Color(0xFF7F1D1D) else cardColor,
                borderColor = borderColor,
                title = "Датчик дыма / CO",
                value = if (smokeAlarm) "ОПАСНО" else "Чисто",
                valueColor = if (smokeAlarm) Color.Red else Color(0xFF4ADE80),
                subtext = if (smokeAlarm) "Тревога!" else "Воздух в норме"
            )
        }
    }
}

@Composable
fun SensorCard(
    modifier: Modifier,
    cardColor: Color,
    borderColor: Color,
    title: String,
    value: String,
    valueColor: Color,
    subtext: String
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = valueColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(subtext, color = Color(0xFF9CA3AF), fontSize = 12.sp)
    }
}

@Composable
fun LightScreen(
    cardColor: Color,
    borderColor: Color,
    rgbOn: Boolean,
    hue: Float,
    brightness: Int,
    onToggle: () -> Unit,
    onHueChange: (Float) -> Unit,
    onBrightnessChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Button(
            onClick = onToggle,
            colors = ButtonDefaults.buttonColors(containerColor = if (rgbOn) Color(0xFF16A34A) else Color(0xFF4B5563)),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text(if (rgbOn) "ОСВЕЩЕНИЕ: ВКЛЮЧЕНО" else "ОСВЕЩЕНИЕ: ВЫКЛЮЧЕНО", fontSize = 16.sp)
        }

        // Круговой спектр выбора цвета
        val spectrumColors = remember {
            (0..360 step 15).map { Color.hsv(it.toFloat(), 1f, 1f) }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(230.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val dx = offset.x - size.width / 2f
                        val dy = offset.y - size.height / 2f
                        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                        if (angle < 0) angle += 360f
                        onHueChange(angle)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(brush = Brush.sweepGradient(spectrumColors))
                drawCircle(color = cardColor, radius = size.minDimension * 0.22f)
            }
            Text("${hue.toInt()}°", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Яркость освещения: $brightness%", color = Color.White, fontSize = 16.sp)
            Slider(
                value = brightness.toFloat(),
                onValueChange = { onBrightnessChange(it.toInt()) },
                valueRange = 10f..100f
            )
        }
    }
}

@Composable
fun PoolScreen(
    cardColor: Color,
    borderColor: Color,
    tempPool: Float,
    waterLevelOk: Boolean,
    tds: Int,
    ph: Float,
    turbidity: Float,
    pumpOn: Boolean,
    onTogglePump: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = if (waterLevelOk) cardColor else Color(0xFF991B1B),
                borderColor = borderColor,
                title = "Уровень (PVC-8M)",
                value = if (waterLevelOk) "НОРМА" else "АВАРИЯ!",
                valueColor = Color.White,
                subtext = "Поплавковый IP68"
            )
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = cardColor,
                borderColor = borderColor,
                title = "Минерализация",
                value = "$tds ppm",
                valueColor = Color(0xFF38BDF8),
                subtext = "TDS-модуль"
            )
        }

        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = cardColor,
                borderColor = borderColor,
                title = "Кислотность (pH)",
                value = String.format("%.2f pH", ph),
                valueColor = Color(0xFF4ADE80),
                subtext = "BNC электрод"
            )
            SensorCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                cardColor = cardColor,
                borderColor = borderColor,
                title = "Мутность воды",
                value = String.format("%.1f NTU", turbidity),
                valueColor = Color(0xFFFACC15),
                subtext = "Оптический датчик"
            )
        }

        Button(
            onClick = onTogglePump,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (pumpOn) Color(0xFF16A34A) else Color(0xFF334155)
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(64.dp)
        ) {
            Text(
                text = "Вода ${String.format("%.1f", tempPool)}°C  •  Насос: ${if (pumpOn) "ВКЛЮЧЕН" else "ВЫКЛЮЧЕН"}",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun HistoryScreen(
    cardColor: Color,
    borderColor: Color,
    tempSteam: Float,
    tempRest: Float,
    tempOut: Float,
    tempPool: Float
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Текущая сводка для архива", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("• Парная: ${tempSteam.toInt()} °C", color = Color(0xFF84CC16), fontSize = 16.sp)
        Text("• Комната отдыха: ${String.format("%.1f", tempRest)} °C", color = Color(0xFFFBBF24), fontSize = 16.sp)
        Text("• Улица: ${String.format("%.1f", tempOut)} °C", color = Color(0xFF38BDF8), fontSize = 16.sp)
        Text("• Бассейн (вода): ${String.format("%.1f", tempPool)} °C", color = Color(0xFF22D3EE), fontSize = 16.sp)
        Spacer(modifier = Modifier.weight(1f))
        Text(
            "Приложение получает данные в реальном времени через MQTT-брокер m8.wqtt.ru",
            color = Color(0xFF9CA3AF),
            fontSize = 12.sp
        )
    }
}

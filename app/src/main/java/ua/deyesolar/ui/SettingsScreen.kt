package ua.deyesolar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.deyesolar.data.Tariffs

@Composable
fun SettingsScreen(state: UiState, vm: AppViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Налаштування", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        TariffsCard(state.tariffs, vm::updateTariffs)
        ConnectionCard(state, vm)
        UpdateCard(state, onCheck = { vm.checkForUpdate() }, onUpdate = vm::installUpdate)
    }
}

@Composable
private fun TariffsCard(tariffs: Tariffs, onChange: (Tariffs) -> Unit) {
    RoundCard {
        Text("Тарифи, ₴ за кВт·год", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text("Зміни застосовуються одразу — суми перераховуються без завантаження.", color = Palette.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        PriceField("Продаж (зелений тариф)", tariffs.sell) { onChange(tariffs.copy(sell = it)) }
        PriceField("Купівля вдень", tariffs.buyDay) { onChange(tariffs.copy(buyDay = it)) }
        PriceField("Купівля вночі", tariffs.buyNight) { onChange(tariffs.copy(buyNight = it)) }
        Spacer(Modifier.height(10.dp))
        Text("Нічна зона", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HourField("Початок, год", tariffs.nightStart, Modifier.weight(1f)) { onChange(tariffs.copy(nightStart = it)) }
            HourField("Кінець, год", tariffs.nightEnd, Modifier.weight(1f)) { onChange(tariffs.copy(nightEnd = it)) }
        }
        Text(
            "Ніч: ${hour(tariffs.nightStart)}–${hour(tariffs.nightEnd)}, день: ${hour(tariffs.nightEnd)}–${hour(tariffs.nightStart)}",
            color = Palette.Muted, fontSize = 12.sp,
        )
    }
}

/** Keeps the raw text while typing; reports only values that parse ("5,9" and "5.9" both work). */
@Composable
private fun PriceField(label: String, value: Double, onValue: (Double) -> Unit) {
    var text by remember { mutableStateOf(number(value)) }
    val parsed = text.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            input.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }?.let(onValue)
        },
        label = { Text(label) },
        isError = parsed == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun HourField(label: String, value: Int, modifier: Modifier, onValue: (Int) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    val valid = text.toIntOrNull()?.let { it in 0..23 } == true
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            input.toIntOrNull()?.takeIf { it in 0..23 }?.let(onValue)
        },
        label = { Text(label) },
        isError = !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun ConnectionCard(state: UiState, vm: AppViewModel) {
    val saved = remember { vm.credentials() }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var appId by remember { mutableStateOf(saved.appId) }
    var appSecret by remember { mutableStateOf(saved.appSecret) }
    var email by remember { mutableStateOf(saved.email) }
    var password by remember { mutableStateOf("") }

    RoundCard {
        Text("Deye Cloud", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text(
            "App ID і App Secret — з developer.deyecloud.com. Пароль зберігається лише як SHA-256.",
            color = Palette.Muted, fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Field("Сервер API", baseUrl, { baseUrl = it }, KeyboardType.Uri)
        Field("App ID", appId, { appId = it })
        Field("App Secret", appSecret, { appSecret = it }, secret = true)
        Field("Email", email, { email = it }, KeyboardType.Email)
        Field(
            if (saved.hasPassword) "Пароль (збережено; введіть, щоб змінити)" else "Пароль",
            password, { password = it }, KeyboardType.Password, secret = true,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { vm.saveAndConnect(baseUrl, appId, appSecret, email, password); password = "" },
                enabled = !state.connecting && appId.isNotBlank() && appSecret.isNotBlank() && email.isNotBlank() &&
                    (password.isNotEmpty() || saved.hasPassword),
            ) { Text("Зберегти й підключитися") }
            if (state.connecting) {
                Spacer(Modifier.size(12.dp))
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            }
        }
        state.connectMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = if (state.connectOk) Palette.Green else Color(0xFFB4541A), fontWeight = FontWeight.Medium)
        }
        if (state.connectMessage == null && state.stationName != null) {
            Spacer(Modifier.height(8.dp))
            Text("Станція: ${state.stationName}", color = Palette.Muted)
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    )
}

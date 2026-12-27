package dev.nocturn.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.nocturn.localapi.client.QrLoginState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image

private enum class LoginMode(val label: String) {
    Qr("扫码"),
    Code("验证码"),
    Password("密码"),
}

@Composable
internal fun LoginDialog(ui: DesktopState) {
    var mode by remember { mutableStateOf(LoginMode.Qr) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(attempt) { mutableStateOf("正在获取二维码…") }
    var image by remember(attempt) { mutableStateOf<ImageBitmap?>(null) }
    var retry by remember(attempt) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var countdown by remember { mutableIntStateOf(0) }
    var remember by remember { mutableStateOf(ui.library.data.rememberLogin) }
    val scope = rememberCoroutineScope()

    fun updateRemember(value: Boolean) {
        remember = value
        ui.library.save(ui.library.data.copy(rememberLogin = value))
        ui.music.rememberLogin = value
    }

    fun finishLogin() {
        ui.login = false
        ui.reload()
        ui.notify(if (ui.music.sessionSaved) "已登录网易云音乐" else "已登录，但未保存登录状态")
    }

    LaunchedEffect(mode, attempt) {
        if (mode != LoginMode.Qr) return@LaunchedEffect
        retry = false
        image = null
        status = "正在获取二维码…"
        try {
            val (key, bytes) = ui.music.qr()
            image = Image.makeFromEncoded(bytes).toComposeImageBitmap()
            status = "使用网易云音乐 App 扫码登录"
            repeat(90) {
                delay(2000)
                when (ui.music.poll(key)) {
                    QrLoginState.Authorized -> {
                        finishLogin()
                        return@LaunchedEffect
                    }
                    QrLoginState.WaitingForConfirmation -> status = "请在手机上确认登录"
                    QrLoginState.WaitingForScan -> Unit
                    else -> {
                        status = "二维码已失效"
                        retry = true
                        return@LaunchedEffect
                    }
                }
            }
            status = "二维码已过期"
            retry = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "登录服务暂不可用，请重试"
            retry = true
        }
    }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown--
        }
    }

    fun sendCode() {
        if (busy || countdown > 0 || phone.isBlank()) return
        scope.launch {
            busy = true
            message = ""
            try {
                ui.music.sendVerificationCode(phone.trim())
                countdown = 60
                message = "验证码已发送"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "验证码发送失败，请稍后重试"
            } finally {
                busy = false
            }
        }
    }

    fun loginWithCode() {
        if (busy || phone.isBlank() || code.isBlank()) return
        scope.launch {
            busy = true
            message = ""
            try {
                if (ui.music.loginWithCode(phone.trim(), code.trim())) finishLogin()
                else message = "登录失败，请重新获取验证码"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "登录失败，请检查手机号和验证码"
            } finally {
                busy = false
            }
        }
    }

    fun loginWithPassword() {
        if (busy || phone.isBlank() || password.isEmpty()) return
        scope.launch {
            busy = true
            message = ""
            try {
                if (ui.music.loginWithPassword(phone.trim(), password)) finishLogin()
                else message = "登录失败，请检查手机号和密码"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "登录失败，请检查手机号和密码"
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { ui.login = false },
        title = { Text("登录网易云音乐") },
        text = {
            Column(
                Modifier.widthIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LoginMode.entries.forEach { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = {
                                mode = option
                                message = ""
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                when (mode) {
                    LoginMode.Qr -> {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (!retry) {
                                image?.let { Image(it, "登录二维码", Modifier.size(202.dp)) }
                                    ?: CircularProgressIndicator()
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(status)
                        }
                    }
                    LoginMode.Code -> {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.filter(Char::isDigit).take(20) },
                            label = { Text("手机号") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.filter(Char::isDigit).take(8) },
                                label = { Text("验证码") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = ::sendCode, enabled = !busy && countdown == 0) {
                                Text(if (countdown > 0) "${countdown}s" else "发送验证码")
                            }
                        }
                    }
                    LoginMode.Password -> {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.filter(Char::isDigit).take(20) },
                            label = { Text("手机号") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it.take(128) },
                            label = { Text("密码") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(remember, onCheckedChange = ::updateRemember)
                    Text("在这台电脑上记住登录")
                }
                if (message.isNotBlank()) {
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when (mode) {
                LoginMode.Qr -> TextButton({ attempt++ }) { Text(if (retry) "重新获取" else "刷新二维码") }
                LoginMode.Code -> Button(onClick = ::loginWithCode, enabled = !busy) { Text("登录") }
                LoginMode.Password -> Button(onClick = ::loginWithPassword, enabled = !busy) { Text("登录") }
            }
        },
        dismissButton = { TextButton({ ui.login = false }) { Text("取消") } },
    )
}

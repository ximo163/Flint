package app.flint.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.flint.R
import app.flint.app
import app.flint.data.ApiError
import kotlinx.coroutines.launch

@Composable
fun LoginScreen() {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    var server by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    // 密码不写进界面状态存档
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().background(T.c.bg).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Ico(R.drawable.ic_launcher_fg, null, Color.Unspecified, 96.dp)
        Txt("连上你的\n音乐库", T.huge)
        Spacer(Modifier.height(8.dp))
        Txt("Flint 播放你自己的 Navidrome 服务器里的歌", color = T.c.sub)
        Spacer(Modifier.height(32.dp))
        Field("服务器地址", server, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri)) { server = it }
        Spacer(Modifier.height(10.dp))
        Field("用户名", username) { username = it }
        Spacer(Modifier.height(10.dp))
        Field("密码", password, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password), secret = true) { password = it }
        val insecure = server.trim().let { it.isNotEmpty() && !it.startsWith("https://") }
        Txt(
            error ?: if (insecure) "没有用 https 时，密码会明文经过网络。只在自己家的网络里这样用。" else "",
            T.small, if (error != null) T.c.sparkText else T.c.sub, Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
        )
        BigButton("登录", enabled = server.isNotBlank() && username.isNotBlank() && password.isNotBlank(), busy = busy) {
            busy = true
            error = null
            scope.launch {
                try {
                    app.api.login(server, username, password)
                } catch (e: ApiError) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }
    }
}

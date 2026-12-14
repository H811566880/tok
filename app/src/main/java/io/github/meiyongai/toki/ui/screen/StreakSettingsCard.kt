package io.github.meiyongai.toki.ui.screen

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.provider.StreakBridgeProvider
import io.github.meiyongai.toki.ui.component.PreferenceItem
import androidx.compose.ui.graphics.Shape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class StreakFriend(val id: String, val name: String)

@Composable
fun StreakSettingsCard(shape: Shape, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<String?>(null) }
    var friends by remember { mutableStateOf<List<StreakFriend>>(emptyList()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var minute by remember { mutableStateOf(540) }
    var stickers by remember { mutableStateOf<List<String>>(emptyList()) }
    var sticker by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var friendQuery by remember { mutableStateOf("") }

    fun refresh() {
        scope.launch {
            loading = true
            val state = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.call(StreakBridgeProvider.AUTHORITY, "read_state", null, null) }.getOrNull()
            }
            account = state?.getString("account")
            minute = state?.getInt("minute", 540) ?: 540
            sticker = state?.getString("sticker").orEmpty()
            stickers = runCatching {
                val array = JSONArray(state?.getString("stickers") ?: "[]")
                (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
            friends = runCatching {
                val array = JSONArray(state?.getString("friends") ?: "[]")
                (0 until array.length()).mapNotNull { i ->
                    array.optJSONObject(i)?.let { StreakFriend(it.optString("id"), it.optString("name")) }
                }
            }.getOrDefault(emptyList())
            selected = runCatching {
                val array = JSONArray(state?.getString("selected") ?: "[]")
                (0 until array.length()).map { array.optString(it) }.toSet()
            }.getOrDefault(emptySet())
            loading = false
        }
    }

    PreferenceItem(
        title = "续火花设置",
        summary = if (enabled) "在这里选好友和发送时间；需先同步 TikTok 好友" else "先打开上方续火花开关",
        shape = shape,
        onClick = { if (enabled) { open = true; refresh() } }
    )

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("每日自动续火") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when {
                        loading -> "正在读取设置…"
                        account == null -> "尚未同步好友。点击下方按钮打开 TikTok；保持 TikTok 运行片刻后返回并点刷新。"
                        else -> "账号 $account · ${selected.size} 位好友 · 点击信息页火花按钮立即发送"
                    }, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !loading, onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { context.contentResolver.call(StreakBridgeProvider.AUTHORITY, "request_sync", null, null) }
                                }
                                val launch = context.packageManager.getLaunchIntentForPackage("com.zhiliaoapp.musically")
                                    ?: context.packageManager.getLaunchIntentForPackage("com.ss.android.ugc.trill")
                                if (launch != null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                else Toast.makeText(context, "请先安装受支持的 TikTok", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("同步好友并打开 TikTok") }
                        TextButton(enabled = !loading, onClick = { refresh() }) { Text("刷新") }
                    }
                    if (account != null) {
                        if (stickers.isNotEmpty()) {
                            Text("收藏贴纸")
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { sticker = "" }) { Text("随机") }
                                stickers.take(8).forEach { id ->
                                    TextButton(onClick = { sticker = id }) { Text(if (id == sticker) "✓ $id" else id) }
                                }
                            }
                        }
                        if (friends.isEmpty()) Text("好友列表为空；请确认 TikTok 登录并稍后刷新。")
                        else OutlinedTextField(
                            value = friendQuery,
                            onValueChange = { friendQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("搜索好友") },
                            placeholder = { Text("输入昵称或账号") }
                        )
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(friends.filter { friendQuery.isBlank() || it.name.contains(friendQuery, true) || it.id.contains(friendQuery) }, key = { it.id }) { friend ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = friend.id in selected, onCheckedChange = { checked ->
                                        selected = if (checked) selected + friend.id else selected - friend.id
                                    })
                                    Text(friend.name, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = account != null && selected.isNotEmpty(), onClick = {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.call(StreakBridgeProvider.AUTHORITY, "save_schedule", null, android.os.Bundle().apply {
                                     putString("account", account)
                                     putInt("minute", minute)
                                     putString("selected", JSONArray(selected.toList()).toString())
                                })?.getBoolean("ok") == true && runCatching {
                                    context.contentResolver.call(StreakBridgeProvider.AUTHORITY, "save_sticker", null, android.os.Bundle().apply {
                                        putString("account", account); putString("sticker", sticker)
                                    })?.getBoolean("ok") == true
                                }.getOrDefault(false)
                            }.getOrDefault(false)
                        }
                        Toast.makeText(context, if (result) "续火设置已保存" else "保存失败，请先同步好友", Toast.LENGTH_SHORT).show()
                        if (result) open = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("关闭") } }
        )
    }
}

package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.AlertDialog
import android.widget.ArrayAdapter
import android.widget.GridView

/** A module-owned read-only favorites grid. Selection is never a send action. */
internal object StreakSelectionDialog {
    data class Item(val stickerId: String, val payload: String, val label: String)

    fun show(activity: Activity, items: List<Item>, selected: (Item) -> Unit,
        cleared: () -> Unit): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val snapshot = items.filter { it.stickerId.isNotBlank() && it.payload.isNotBlank() }
            .distinctBy { it.stickerId }.toList()
        val grid = GridView(activity).apply {
            id = android.R.id.list
            numColumns = 3
            adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_1,
                snapshot.map { it.label.ifBlank { "收藏贴纸" } })
        }
        val dialog = AlertDialog.Builder(activity).setTitle("预设火花收藏（仅选择，不发送）")
            .setMessage(if (snapshot.isEmpty()) "暂无可信收藏；不会发送或消耗今日机会" else "选择收藏只保存预设；发送仍需点击火花按钮")
            .setView(grid).setNegativeButton("取消", null)
            .setNeutralButton("清除预设") { _, _ -> cleared() }.create()
        grid.setOnItemClickListener { _, _, position, _ ->
            snapshot.getOrNull(position)?.let { selected(it) }; dialog.dismiss()
        }
        dialog.show()
        return dialog
    }
}

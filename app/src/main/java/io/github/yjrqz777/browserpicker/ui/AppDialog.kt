package io.github.yjrqz777.browserpicker.ui

import android.app.Dialog
import android.content.Context
import android.view.View
import android.view.ViewGroup
import io.github.yjrqz777.browserpicker.R

/** 统一二级弹窗的窗口外观：主题卡片背景、固定最大宽度，内容过高时由根 ScrollView 滚动。 */
object AppDialog {
    private const val MAX_WIDTH_DP = 440f
    private const val HORIZONTAL_MARGIN_DP = 16f

    fun show(context: Context, content: View): Dialog {
        val dialog = Dialog(context, R.style.Theme_BrowserPicker_Dialog)
        dialog.setContentView(content)
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        dialog.window?.setLayout(dialogWidth(context), ViewGroup.LayoutParams.WRAP_CONTENT)
        return dialog
    }

    private fun dialogWidth(context: Context): Int {
        val dm = context.resources.displayMetrics
        val margin = (HORIZONTAL_MARGIN_DP * dm.density).toInt()
        return minOf(dm.widthPixels - margin * 2, (MAX_WIDTH_DP * dm.density).toInt())
    }
}

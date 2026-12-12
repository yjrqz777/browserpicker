package io.github.yjrqz777.browserpicker.ui.settings

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import io.github.yjrqz777.browserpicker.R

// 只在本次主题重建期间传递画面，不保留旧 Activity，也不把位图写入 Bundle。
internal class ThemeTransition private constructor(private var frame: Bitmap?) {
    companion object {
        fun capture(root: View): ThemeTransition? {
            if (!ValueAnimator.areAnimatorsEnabled() || root.width == 0 || root.height == 0) return null
            // 限制大屏设备上的临时位图大小。硬件位图无法绘制到软件画布时直接切换。
            val scale = minOf(1f, 2400f / maxOf(root.width, root.height))
            val bitmap = Bitmap.createBitmap(
                (root.width * scale).toInt().coerceAtLeast(1),
                (root.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            canvas.drawColor(root.context.getColor(R.color.bg_page))
            canvas.scale(scale, scale)
            try {
                root.draw(canvas)
            } catch (_: IllegalArgumentException) {
                return null
            }
            return ThemeTransition(bitmap)
        }
    }

    fun play(activity: Activity, button: View) {
        val bitmap = frame ?: return
        frame = null
        val overlay = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setImageBitmap(bitmap)
        }
        activity.addContentView(overlay, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        overlay.animate().alpha(0f).setDuration(280L).withEndAction {
            (overlay.parent as? ViewGroup)?.removeView(overlay)
            overlay.setImageDrawable(null)
        }.start()
        // 系统外观与指定模式相同时，仍给按钮一次轻微的旋转反馈。
        button.rotation = -35f
        button.animate().rotation(0f).setDuration(320L).setInterpolator(DecelerateInterpolator()).start()
    }
}

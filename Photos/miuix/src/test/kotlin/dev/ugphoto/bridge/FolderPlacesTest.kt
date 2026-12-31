package dev.ugphoto.bridge

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
class FolderPlacesTest {
    class Home : Activity() { fun D1() = 0 }

    private fun View.find(label: String): View? {
        if (contentDescription == label) return this
        if (this is ViewGroup) for (i in 0 until childCount) {
            getChildAt(i).find(label)?.let { return it }
        }
        return null
    }

    @Test
    fun doubleTapOpensFavoritesOnlyOnEmptySpace() {
        val controller = Robolectric.buildActivity(Home::class.java).setup()
        val activity = controller.get()
        val body = FrameLayout(activity)
        var clicks = 0
        val tile = View(activity).apply { setOnClickListener { clicks++ } }
        body.addView(tile, FrameLayout.LayoutParams(180, 180, android.view.Gravity.CENTER))
        activity.setContentView(body)
        FolderMemory.attach(activity, GalleryMemory.accountKey())
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(180, tile.width)
        val at = IntArray(2)
        tile.getLocationInWindow(at)
        fun tap(x: Int, y: Int) {
            val now = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                activity.window.callback.dispatchTouchEvent(event)
                event.recycle()
                main.idleFor(20, TimeUnit.MILLISECONDS)
            }
        }
        tap(at[0] + 50, at[1] + 50)
        assertEquals(1, clicks)
        tap(at[0] + 50, at[1] + 50)
        assertEquals(2, clicks)
        assertNull(ShadowDialog.getLatestDialog())
        tap(body.width / 2, body.height * 3 / 4)
        assertNull(ShadowDialog.getLatestDialog())
        tap(body.width / 2, body.height * 3 / 4)
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue(dialog is FolderPlaces && dialog.isShowing)
        dialog.window!!.decorView.find("关闭收藏路径")!!.performClick()
        main.idle()
        assertFalse(dialog.isShowing)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w760dp-h360dp-land-night-xhdpi")
    fun saveFolderReopenSheetAndJumpFromHome() {
        val controller = Robolectric.buildActivity(Home::class.java).setup()
        val host = controller.get()
        val owner = GalleryMemory.accountKey()
        FolderMemory.attach(host, owner)
        val trail = listOf(JSONObject().put("name", "测试").put("path", "/test").put("pathId", 42))
        fun open() = FolderPlaces(host, owner, trail, null) {}.apply { show() }
        val first = open()
        first.window!!.decorView.find("收藏当前路径")!!.performClick()
        first.dismiss()
        val reopened = open()
        val root = reopened.window!!.decorView
        assertNotNull(root.find("拖动排序 · 测试"))
        assertFalse(root.find("已收藏当前路径")!!.isEnabled)
        reopened.dismiss()
        assertTrue(FolderMemory.showPlaces(host))
        val homeSheet = ShadowDialog.getLatestDialog()
        val row = homeSheet.window!!.decorView.find("拖动排序 · 测试")!!.parent as View
        assertTrue(row.performClick())
        val destination = shadowOf(host).nextStartedActivity
        assertEquals("com.ugreen.modulescore.album.ui.folder.AlbumFolderDetailActivity", destination.component!!.className)
        assertEquals("/test", destination.getStringExtra("path"))
        assertEquals(42L, destination.getLongExtra("path_id", -1))
        assertTrue(destination.getBooleanExtra("dev.ugphoto.favoriteJump", false))
        assertFalse(homeSheet.isShowing)
        controller.pause().stop().destroy()
    }
}

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import dev.ugphoto.bridge.ToolbarEditorActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

// Test doubles for the native action catalog read by ToolbarLayout.
class nu6(@JvmField val a: Int, @JvmField val b: Int = 0, @JvmField val c: Int = android.R.drawable.ic_menu_edit)
object tt6 {
    @JvmField val preview = nu6(1000)
    @JvmField val favorite = nu6(1001)
    @JvmField val photo = nu6(1012)
}
object iu6 { @JvmField val delete = nu6(1003) }
object yt6 { @JvmField val rename = nu6(1004) }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
class ToolbarEditorTest {
    private fun View.walk(): Sequence<View> = sequence {
        yield(this@walk)
        if (this@walk is ViewGroup) for (i in 0 until childCount) yieldAll(getChildAt(i).walk())
    }

    private fun View.find(description: String) = walk().first { it.contentDescription == description }

    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS)

    @Test
    fun openEditAndSwitchTabs() {
        val controller = Robolectric.buildActivity(ToolbarEditorActivity::class.java).setup()
        settle()
        val page = controller.get()
        assertFalse(page.isFinishing)
        val root = page.window.decorView
        val list = root.find("底栏操作列表") as ListView
        assertTrue(list.childCount > 1)
        assertTrue(root.find("选中时").isSelected)
        assertTrue(root.find("隐藏：收藏 / 取消收藏").performClick())
        settle()
        assertFalse(root.walk().any { it.contentDescription == "预览：收藏 / 取消收藏" })
        assertTrue(root.find("照片 / 视频预览").performClick())
        settle()
        assertTrue(root.find("照片 / 视频预览").isSelected)
        assertNotNull(root.find("预览：收藏 / 取消收藏"))
        assertNotNull(root.find("预览：action_1012 [仅照片]"))
        assertTrue(root.find("选中时").performClick())
        settle()
        assertFalse(root.walk().any { it.contentDescription == "预览：收藏 / 取消收藏" })
        assertTrue(root.find("返回").performClick())
        assertTrue(page.isFinishing)
        controller.pause().stop().destroy()
    }
}

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.WindowInsets
import com.ugreen.modulescore.album.SheetActivity
import dev.ugphoto.bridge.SelectionSheet
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Minimal test doubles of the pinned host's obfuscated modifier interfaces.
// AuditMiuixDex checks that the production APK still provides these signatures.
class yar {
    var move: fvi? = null
    var draw: fvi? = null
    var sides = 0f
}
fun interface fvi { fun invoke(value: Any): Any }
class u0m(val packed: Long)
class jr3(var anchor: Float) { fun c() = anchor }
object e1o { @JvmField val a = Any() }
object hl90 { @JvmField val a = Any() }
class Composer(private val host: Activity) { fun k(local: Any) = if (local === e1o.a) host else null }
object pq30 {
    @JvmStatic fun E(modifier: yar, move: fvi) = modifier.apply { this.move = move }
}
object b8a0 {
    @JvmStatic fun L(modifier: yar, left: Float, top: Float, right: Float, bottom: Float): yar {
        check(left == right && top == 0f && bottom == 0f)
        return modifier.apply { sides = left }
    }
}
object tq4 {
    @JvmStatic fun t(modifier: yar, draw: fvi) = modifier.apply { this.draw = draw }
}
class qgn(@JvmField val a: Canvas) {
    fun J0() = this
    fun w() = this
    fun h() = (a.width.toFloat().toBits().toLong() shl 32) or a.height.toFloat().toBits().toLong()
    fun a() = a.drawColor(Color.CYAN)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionSheetTest {
    @Test
    fun dragMovesTouchBoundsAndClipsTheVisibleSheet() {
        val controller = Robolectric.buildActivity(SheetActivity::class.java).setup()
        val host = controller.get()
        val state = jr3(1600f)
        val bar = SelectionSheet.frame(yar(), state, 1600, 4, Composer(host)) as yar
        assertEquals(14f, bar.sides, 0f)
        val decor = host.window.decorView
        val content = decor.findViewById<android.view.View>(android.R.id.content)
        val inset = ((decor.rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars()
                or WindowInsets.Type.displayCutout())?.bottom ?: 0) - content.paddingBottom).coerceAtLeast(0)
        val bmp = Bitmap.createBitmap(664, 800, Bitmap.Config.ARGB_8888)
        val scope = qgn(Canvas(bmp))
        for (px in listOf(0, 132, 180, 380, 700, 180, 132, 0)) {
            state.anchor = 1600f - px
            bmp.eraseColor(Color.TRANSPARENT)
            val move = bar.move!!.invoke(Any()) as u0m
            bar.draw!!.invoke(scope)
            if (px == 0) {
                assertEquals(0, move.packed.toInt())
                assertEquals(Color.TRANSPARENT, bmp.getPixel(332, 3))
            } else {
                assertEquals(-24 - inset, move.packed.toInt())
                assertEquals(Color.CYAN, bmp.getPixel(332, px - 2))
                assertNotEquals(Color.CYAN, bmp.getPixel(0, px - 1))
                assertNotEquals(Color.CYAN, bmp.getPixel(332, px + 2))
            }
        }
        assertEquals(10f + inset / 2f, SelectionSheet.contentPadding(0f, state), 0f)
        assertEquals(80f, SelectionSheet.contentPadding(80f, state), 0f)
        assertEquals(0f, SelectionSheet.contentPadding(0f, jr3(0f)), 0f)
        controller.pause().stop().destroy()
    }
}

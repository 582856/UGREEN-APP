package dev.ugphoto.miuix

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.ugphoto.bridge.FolderSorting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
class SortPageTest {
    @get:Rule
    val page = createAndroidComposeRule<MiuixSortActivity>()

    @Test
    fun preferencesInTheRealActivityUseTheExistingStore() {
        val policy = FolderSorting.policy(page.activity)
        page.onNodeWithText("全局一致").assertIsDisplayed().performClick()
        page.waitForIdle()
        assertFalse(policy.global())
        page.onNodeWithText("继承父目录排序").performScrollTo().performClick()
        page.waitForIdle()
        assertFalse(policy.inherit())
        page.onNodeWithText("默认排序").performScrollTo().performClick()
        page.waitForIdle()
        page.onNodeWithText("名称 · 升序").assertIsDisplayed().performClick()
        page.waitForIdle()
        assertEquals("FOLDER_NAME_ASC", policy.defaultSort())
        page.onNodeWithText("名称 · 升序").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w760dp-h360dp-land-night-xhdpi")
    fun landscapeNightBackKeepsTheCurrentOrder() {
        val policy = FolderSorting.policy(page.activity)
        page.onNodeWithText("全局一致").performClick()
        page.onNodeWithText("默认排序").performScrollTo().performClick()
        page.onNodeWithText("文件类型 · 降序").performScrollTo().assertIsDisplayed()
        page.onNodeWithContentDescription("返回").performClick()
        page.waitForIdle()
        page.onNodeWithText("全局一致").assertExists()
        assertEquals("FOLDER_NAME_DESC", policy.defaultSort())
    }
}

// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jobeen.ime.data.keyboard.theme.MonetPalette
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.ui.KeyboardThemeActivity
import com.jobeen.ime.ui.MainActivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose UI 仪器测试：四签导航、设置搜索、皮肤切换三条主路径。
 * 在模拟器 CI（android-test.yml）运行；断言只认用户可见文案与
 * 落盘偏好，不认内部结构。页面切换是独立 Activity，语义树跨
 * 窗口可见，等待一律用 waitUntil 轮询目标文案出现。
 */
@RunWith(AndroidJUnit4::class)
class MainNavigationUiTest {

    // 页签跳转会 CLEAR_TOP 复用/销毁主页 Activity，createAndroidComposeRule
    // 的 ActivityScenarioRule 收尾会对已销毁的场景抛 NPE；改空规则 +
    // 手动启动，收尾容错关闭。
    @get:Rule
    val mainRule = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun launchMain() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun closeMain() {
        runCatching { scenario.close() }
    }

    private fun waitForText(text: String) {
        mainRule.waitUntil(timeoutMillis = 15_000) {
            mainRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForSearchButton() {
        // 冷启动先过 InitActivity（解压资源＋首次部署，模拟器上
        // 可达数十秒），主页搜索钮要等初始化完成才出现。
        mainRule.waitUntil(timeoutMillis = 180_000) {
            mainRule.onAllNodesWithContentDescription("搜索设置")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun clickDockTab(label: String) {
        mainRule.waitUntil(timeoutMillis = 15_000) {
            mainRule.onAllNodesWithContentDescription(label)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // 底栏双层绘制（玻璃 accent 层＋可点层）同名节点不止一个，
        // 点第一个的中心坐标即可，命中顶层可点区。
        mainRule.onAllNodesWithText(label).onFirst().performClick()
        mainRule.waitForIdle()
    }

    @Test
    fun fourTabs_navigateEachPage() {
        // 主页：搜索钮在顶栏。
        waitForSearchButton()
        mainRule.onNodeWithContentDescription("搜索设置").assertIsDisplayed()
        clickDockTab("文件")
        waitForText("文件管理")
        clickDockTab("工具")
        waitForText("常用语")
        clickDockTab("关于")
        waitForText("RIME 版本")
        clickDockTab("主页")
        waitForSearchButton()
        mainRule.onNodeWithContentDescription("搜索设置").assertIsDisplayed()
    }

    @Test
    fun settingsSearch_findsClipboardEntry() {
        waitForSearchButton()
        mainRule.onNodeWithContentDescription("搜索设置").performClick()
        mainRule.waitUntil(timeoutMillis = 15_000) {
            mainRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        mainRule.onNode(hasSetTextAction()).performTextInput("剪贴板")
        mainRule.waitUntil(timeoutMillis = 15_000) {
            mainRule.onAllNodesWithText("剪贴板监听、历史与规则", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        mainRule.onNodeWithText("剪贴板").assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
class SkinSwitchUiTest {

    @get:Rule
    val themeRule = createAndroidComposeRule<KeyboardThemeActivity>()

    @Test
    fun skinCards_switchAndRestore() {
        val context = themeRule.activity
        themeRule.waitUntil(timeoutMillis = 15_000) {
            themeRule.onAllNodesWithText("莫奈色").fetchSemanticsNodes().isNotEmpty()
        }
        themeRule.onNodeWithText("莫奈色").performClick()
        themeRule.waitUntil(timeoutMillis = 15_000) {
            KeyboardManager.Keyboard.getThemeId(context) == MonetPalette.ID
        }
        // 切回默认，不把测试状态留给后续用例／日常使用。
        themeRule.onNodeWithText("默认").performClick()
        themeRule.waitUntil(timeoutMillis = 15_000) {
            KeyboardManager.Keyboard.getThemeId(context) != MonetPalette.ID
        }
        assertTrue(KeyboardManager.Keyboard.getThemeId(context).isNotEmpty())
    }
}

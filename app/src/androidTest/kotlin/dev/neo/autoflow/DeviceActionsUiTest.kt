package dev.neo.autoflow.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.MainActivity
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Workspace
import dev.neo.autoflow.core.RingerMode
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceActionsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun addConfigureSaveReopenAndRestoreThreeDeviceActions() {
        val graph = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
        val name = "设备动作编辑验收-${System.nanoTime()}"
        try {
            compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("新建自动化").performClick()
            compose.onNode(hasSetTextAction() and hasText("名称")).performTextReplacement(name)
            compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("删除动作", substring = true))
            compose.onNode(hasContentDescription("删除动作", substring = true)).performClick()
            compose.addAction("铃声模式")
            compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("铃声模式：响铃"))
            compose.onNodeWithContentDescription("铃声模式：响铃").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("选择铃声模式").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("静音", substring = false).performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("选择铃声模式").fetchSemanticsNodes().isEmpty() }
            compose.addAction("媒体音量")
            val volume = hasSetTextAction() and hasText("媒体音量（0–100%）")
            compose.onNodeWithTag("editor-list").performScrollToNode(volume)
            compose.onNode(volume).performTextReplacement("101")
            compose.onNodeWithText("请输入 0–100 范围内的整数").assertExists()
            compose.onNodeWithText("保存自动化").assertIsNotEnabled()
            compose.onNode(volume).performTextReplacement("37")
            compose.addAction("屏幕亮度")
            val brightness = hasSetTextAction() and hasText("屏幕亮度（0–100%）")
            compose.onNodeWithTag("editor-list").performScrollToNode(brightness)
            compose.onNode(brightness).performTextReplacement("63")
            compose.onNodeWithText("保存自动化").assertIsEnabled().performClick()
            val saved = runBlocking {
                withTimeout(10_000) { graph.workspace.filterNotNull().first { state -> state.automations.any { it.name == name } } }
                    .automations.single { it.name == name }
            }
            assertEquals(listOf(Action.RingerMode(RingerMode.SILENT), Action.MediaVolume(37), Action.ScreenBrightness(63)), saved.actions)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("自动化已保存").fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("自动化已保存").fetchSemanticsNodes().isEmpty() }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("编辑 $name"))
            compose.onNodeWithContentDescription("编辑 $name").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("铃声模式：静音"))
            compose.onNodeWithContentDescription("铃声模式：静音").assertExists()
            compose.onNodeWithContentDescription("删除动作 1：铃声模式").assertExists()
            compose.onNodeWithTag("editor-list").performScrollToNode(volume)
            compose.onNode(volume).assertTextContains("37")
            compose.onNodeWithTag("editor-list").performScrollToNode(brightness)
            compose.onNode(brightness).assertTextContains("63")
            compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
            runBlocking {
                val exported = Json.decodeFromString<Workspace>(graph.exportJson())
                val backup = Json.encodeToString(exported.copy(automations = exported.automations.filter { it.id == saved.id }))
                val beforeInvalid = graph.workspace.value
                val invalid = backup.replace("\"percent\":37", "\"percent\":101")
                assertNotEquals(backup, invalid)
                try {
                    graph.importJson(invalid)
                    throw AssertionError("Malformed backup must be rejected before publication")
                } catch (_: IllegalArgumentException) {
                    assertEquals(beforeInvalid, graph.workspace.value)
                }
                graph.importJson(backup)
                val imported = requireNotNull(graph.workspace.value).automations.single { it.name == name && it.id != saved.id }
                assertEquals(saved.actions, imported.actions)
                assertFalse(imported.enabled)
                assertNotEquals(saved.id, imported.id)
            }
        } finally {
            runBlocking { graph.workspace.value?.automations?.filter { it.name == name }?.forEach { graph.delete(it.id) } }
        }
    }

}

internal fun ComposeContentTestRule.addAction(name: String) {
    waitUntil(5_000) { onAllNodesWithTag("editor-list").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作", substring = false))
    onNodeWithText("添加动作", substring = false).performClick()
    waitUntil(5_000) { onAllNodesWithTag("action-library-list").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("action-library-list").performScrollToNode(hasText(name, substring = false))
    onNode(hasText(name, substring = false) and hasClickAction() and hasAnyAncestor(hasTestTag("action-library-list"))).assertIsDisplayed().performClick()
    waitUntil(5_000) { onAllNodesWithTag("action-library-list").fetchSemanticsNodes().isEmpty() }
}

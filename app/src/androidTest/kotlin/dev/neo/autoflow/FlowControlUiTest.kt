package dev.neo.autoflow.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.MainActivity
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@RunWith(AndroidJUnit4::class)
class FlowControlUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun addLoopSaveReopenPreservesCountVariableAndBody() {
        val graph = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
        val name = "循环编辑验收-${System.nanoTime()}"
        var savedId: String? = null
        try {
            compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("新建自动化").performClick()
            compose.onNode(hasSetTextAction() and hasText("名称")).performTextReplacement(name)
            compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("删除动作", substring = true))
            compose.onNode(hasContentDescription("删除动作", substring = true)).performClick()
            compose.addAction("循环")
            val count = hasSetTextAction() and hasText("循环次数（1–100）")
            val variable = hasSetTextAction() and hasText("循环变量名（可选）")
            val title = hasSetTextAction() and hasText("通知标题")
            compose.onNodeWithTag("editor-list").performScrollToNode(count)
            compose.onNode(count).performTextReplacement("3")
            compose.onNode(variable).performScrollTo().performTextReplacement("round")
            compose.onNodeWithTag("editor-list").performScrollToNode(title)
            compose.onNode(title).performTextReplacement("第 \${round} 轮")
            compose.onNodeWithText("保存自动化").assertIsEnabled().performClick()
            val saved = runBlocking {
                withTimeout(10_000) { graph.workspace.filterNotNull().first { state -> state.automations.any { it.name == name } } }
                    .automations.single { it.name == name }
            }
            savedId = saved.id
            val loop = saved.actions.single() as Action.Loop
            assertEquals(3, loop.count)
            assertEquals("round", loop.variable)
            assertEquals("第 \${round} 轮", (loop.body.single() as Action.Notify).title)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("自动化已保存").fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("自动化已保存").fetchSemanticsNodes().isEmpty() }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("编辑 $name"))
            compose.onNodeWithContentDescription("编辑 $name").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-list").performScrollToNode(count)
            compose.onNode(count).assertTextContains("3")
            compose.onNode(variable).performScrollTo().assertTextContains("round")
            compose.onNodeWithTag("editor-list").performScrollToNode(title)
            compose.onNode(title).assertTextContains("第 \${round} 轮")
            compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        } finally {
            runBlocking {
                val id = savedId ?: graph.workspace.value?.automations?.firstOrNull { it.name == name }?.id
                if (id != null) graph.delete(id)
            }
        }
    }

    @Test fun nestedLoopDraftRetainsBodyIdentitiesAndConfiguration() {
        val automation = dev.neo.autoflow.core.Automation(actions = listOf(Action.Loop(body = listOf(
            Action.Branch(ifTrue = listOf(Action.Loop(body = listOf(Action.WaitUntil(), Action.Stop())))),
        ))))
        val session = EditorSession(automation, automation)
        val json = Json { encodeDefaults = true }
        val restored = json.decodeFromString<EditorSession>(json.encodeToString(session))
        assertEquals(session, restored)
        assertEquals(2, restored.actionIdentities.single().body.single().ifTrue.single().body.size)
    }
}

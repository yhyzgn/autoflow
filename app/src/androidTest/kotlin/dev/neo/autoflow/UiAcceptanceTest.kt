package dev.neo.autoflow.ui

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.neo.autoflow.MainActivity
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.runtime.AutoFlowApplication
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiAcceptanceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val graph get() = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph

    private fun ready() = compose.waitUntil(10_000) {
        compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefix = InstrumentationRegistry.getArguments().getString("evidencePrefix") ?: "ui-acceptance"
        val directory = File(instrumentation.targetContext.cacheDir, "ui-acceptance").apply { mkdirs() }
        val automation = instrumentation.uiAutomation
        val appPackage = instrumentation.targetContext.packageName
        fun appRoot() = automation.rootInActiveWindow?.takeIf { it.packageName == appPackage }
            ?: automation.windows.sortedByDescending { it.isActive }.firstNotNullOfOrNull { window ->
                window.root?.takeIf { it.packageName == appPackage }
            }
        val deadline = SystemClock.uptimeMillis() + 1_500
        var root = appRoot()
        while (root == null && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(50)
            root = appRoot()
        }
        val screenshot = automation.takeScreenshot()
        val screenshotSaved = if (screenshot == null) false else try {
            File(directory, "$prefix-$name.png").outputStream().use {
                screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }
        File(directory, "$prefix-$name-evidence-status.txt").printWriter().use { out ->
            out.println("screenshotSaved=$screenshotSaved hierarchyAvailable=${root != null} activeRootPackage=${automation.rootInActiveWindow?.packageName}")
            automation.windows.forEach { window ->
                out.println("window=${window.id} active=${window.isActive} focused=${window.isFocused} type=${window.type} rootPackage=${window.root?.packageName}")
            }
        }
        val capturedRoot = root ?: return
        File(directory, "$prefix-$name-hierarchy.txt").printWriter().use { out ->
            fun visit(node: android.view.accessibility.AccessibilityNodeInfo, depth: Int) {
                val bounds = android.graphics.Rect()
                node.getBoundsInScreen(bounds)
                val state = if (android.os.Build.VERSION.SDK_INT >= 30) node.stateDescription else null
                out.println("${"  ".repeat(depth)}class=${node.className} text=${node.text} description=${node.contentDescription} state=$state clickable=${node.isClickable} enabled=${node.isEnabled} focused=${node.isFocused} bounds=$bounds details=$node")
                for (index in 0 until node.childCount) node.getChild(index)?.let { visit(it, depth + 1) }
            }
            visit(capturedRoot, 0)
        }
    }

    private fun key(code: Int, shift: Boolean = false, ctrl: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val modifiers = (if (shift) KeyEvent.META_SHIFT_ON else 0) or (if (ctrl) KeyEvent.META_CTRL_ON else 0)
        fun send(key: Int, action: Int, meta: Int) {
            val now = SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(now, now, action, key, 0, meta, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD))
        }
        if (shift) send(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.ACTION_DOWN, KeyEvent.META_SHIFT_ON)
        if (ctrl) send(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.ACTION_DOWN, KeyEvent.META_CTRL_ON)
        send(code, KeyEvent.ACTION_DOWN, modifiers)
        send(code, KeyEvent.ACTION_UP, modifiers)
        if (ctrl) send(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.ACTION_UP, 0)
        if (shift) send(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.ACTION_UP, 0)
        compose.waitForIdle()
    }

    private fun tabTo(matcher: SemanticsMatcher) {
        repeat(40) {
            if (compose.onAllNodes(matcher and isFocused()).fetchSemanticsNodes().isNotEmpty()) return
            key(KeyEvent.KEYCODE_TAB)
        }
        capture("keyboard-unreachable")
        error("Keyboard Tab could not reach $matcher")
    }

    private fun typeWithKeyboard(text: String) {
        key(KeyEvent.KEYCODE_A, ctrl = true)
        try {
            compose.waitUntil(2_000) {
                compose.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().any { node ->
                    val textValue = node.config[SemanticsProperties.EditableText].text
                    val selection = node.config[SemanticsProperties.TextSelectionRange]
                    selection.min == 0 && selection.max == textValue.length
                }
            }
        } catch (e: Throwable) {
            val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
                val editable = node.config.getOrNull(SemanticsProperties.EditableText)?.text
                val sel = node.config.getOrNull(SemanticsProperties.TextSelectionRange)
                val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)
                val txt = node.config.getOrNull(SemanticsProperties.Text)
                "editable=$editable sel=$sel desc=$desc text=$txt"
            }
            throw AssertionError("Ctrl+A failed for '$text'; focused=$focused", e)
        }
        InstrumentationRegistry.getInstrumentation().sendStringSync(text)
        compose.waitForIdle()
    }
    @Test fun templateNestedReorderSaveCancelAndRealRecord() {
        val name = "验收长名称：工作与生活的自动化编排，保留嵌套分支和执行证据-${System.nanoTime()}"
        var savedId: String? = null
        try {
            ready()
            capture("home")
            compose.onNode(hasText("模板") and hasClickAction()).performClick()
            val template = hasText("使用模板") and hasAnySibling(hasText("变量与分支"))
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(template)
            capture("templates")
            compose.onNode(template).performScrollTo().performClick()
            val nameField = hasSetTextAction() and hasText("名称")
            compose.onNodeWithTag("editor-list").performScrollToNode(nameField)
            compose.onNode(nameField).performTextReplacement(name)
            key(KeyEvent.KEYCODE_BACK)
            compose.onNodeWithText("编辑自动化").assertIsDisplayed()
            compose.onNodeWithTag("editor-list").performScrollToNode(hasText("保存后保持停用"))
            compose.onNodeWithText("保存后保持停用").assertIsDisplayed()
            val moveBranch = hasContentDescription("上移动作 2：", substring = true)
            compose.onNodeWithTag("editor-list").performScrollToNode(moveBranch)
            compose.onNode(moveBranch).performScrollTo().performClick()
            val restoreBranch = hasContentDescription("下移动作 1：条件分支", substring = true)
            compose.onNodeWithTag("editor-list").performScrollToNode(restoreBranch)
            compose.onNode(restoreBranch).performScrollTo().performClick()
            capture("nested-editor")
            compose.onNodeWithText("保存自动化").assertIsEnabled().performClick()
            compose.waitUntil(10_000) { graph.workspace.value?.automations?.any { it.name == name } == true }
            val saved = graph.workspace.value!!.automations.single { it.name == name }
            savedId = saved.id
            assertEquals(false, saved.enabled)
            assertEquals(listOf(Action.SetVariable::class, Action.Branch::class), saved.actions.map { it::class })
            compose.onNode(hasText("自动化") and hasClickAction()).performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("编辑 $name"))
            compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(startY = height * 0.6f, endY = height * 0.45f) }
            capture("edit-target")
            compose.onNodeWithContentDescription("编辑 $name").performScrollTo().assertIsEnabled().performClick()
            capture("after-edit-click")
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-list").performScrollToNode(nameField)
            compose.onNode(nameField).performTextReplacement("未保存的临时名称")
            compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
            compose.onNodeWithText("放弃未保存的修改？").assertIsDisplayed()
            capture("discard-dialog")
            compose.onNodeWithText("取消").performClick()
            compose.onNode(nameField).assertTextContains("未保存的临时名称")
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) { compose.onAllNodes(nameField).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(nameField).assertTextContains("未保存的临时名称")
            compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
            compose.onNodeWithText("放弃修改").performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("立即运行 $name"))
            compose.onNodeWithContentDescription("立即运行 $name").performScrollTo().performClick()
            val recordsTab = hasText("记录") and hasClickAction()
            compose.waitUntil(10_000) { compose.onAllNodes(recordsTab and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(recordsTab).performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("运行记录").fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(15_000) { graph.workspace.value?.runs?.any { it.automationId == saved.id && it.status != RunStatus.RUNNING } == true }
            val run = graph.workspace.value!!.runs.first { it.automationId == saved.id }
            assertEquals(RunStatus.SUCCEEDED, run.status)
            assertTrue(run.steps.any { it.path.startsWith("2.") })
            val runCard = hasAnyAncestor(hasTestTag(run.id))
            compose.onNode(hasScrollToIndexAction()).performScrollToKey(run.id)
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("查看步骤") and runCard).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("查看步骤") and runCard)
            compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(startY = height * 0.6f, endY = height * 0.45f) }
            capture("record-target")
            compose.onNode(hasText("查看步骤") and runCard).performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodes(hasText("收起步骤") and runCard).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText("收起步骤") and runCard).performScrollTo().assertIsDisplayed()
            capture("records")
            compose.onNode(hasText("设置") and hasClickAction()).performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("保持屏幕常亮"))
            compose.onNodeWithText("保持屏幕常亮").assertIsDisplayed()
            capture("settings")
        } finally {
            runBlocking { savedId?.let { graph.delete(it) } }
        }
    }


    @Test fun physicalKeyboardTabsOutOfMultilineDescriptionWithoutEditingIt() {
        ready()
        tabTo(hasContentDescription("新建自动化"))
        key(KeyEvent.KEYCODE_ENTER)
        val description = hasSetTextAction() and hasText("描述（可选）")
        tabTo(description)
        typeWithKeyboard("Keep this paragraph")
        key(KeyEvent.KEYCODE_TAB)
        compose.onNode(hasText("手动", substring = false) and hasClickAction()).assertIsFocused()
        key(KeyEvent.KEYCODE_TAB, shift = true)
        val field = compose.onNode(description).assertIsFocused()
        assertEquals("Keep this paragraph", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        key(KeyEvent.KEYCODE_BACK)
        if (compose.onAllNodesWithText("放弃未保存的修改？").fetchSemanticsNodes().isEmpty()) key(KeyEvent.KEYCODE_BACK)
        tabTo(hasText("放弃修改") and hasClickAction())
        key(KeyEvent.KEYCODE_ENTER)
    }

    @Test fun physicalKeyboardCreateReorderSaveRunRecordsAndCancelEdit() {
        val name = "Keyboard acceptance ${System.nanoTime()}"
        var savedId: String? = null
        try {
            ready()
            tabTo(hasText("模板") and hasClickAction())
            key(KeyEvent.KEYCODE_ENTER)
            compose.onNodeWithText("克隆为独立的停用副本，编辑后再保存。").assertIsDisplayed()
            key(KeyEvent.KEYCODE_TAB, shift = true)
            key(KeyEvent.KEYCODE_TAB)
            key(KeyEvent.KEYCODE_BACK)
            tabTo(hasContentDescription("新建自动化"))
            key(KeyEvent.KEYCODE_SPACE)
            val nameField = hasSetTextAction() and hasText("名称")
            tabTo(nameField)
            typeWithKeyboard(name)
            compose.onNode(nameField).assertTextContains(name)
            capture("keyboard-editor-ime")
            tabTo(hasText("手动", substring = false) and hasClickAction())
            key(KeyEvent.KEYCODE_SPACE)
            tabTo(hasContentDescription("删除动作 1：", substring = true))
            key(KeyEvent.KEYCODE_ENTER)
            for (seconds in listOf("1", "2")) {
                tabTo(hasText("添加动作") and hasClickAction())
                key(KeyEvent.KEYCODE_ENTER)
                tabTo(hasText("等待", substring = false) and hasClickAction())
                key(KeyEvent.KEYCODE_ENTER)
                val field = hasSetTextAction() and hasText("等待秒数（1–300）")
                tabTo(field and hasText("5"))
                typeWithKeyboard(seconds)
            }
            tabTo(hasContentDescription("上移动作 2：", substring = true))
            key(KeyEvent.KEYCODE_SPACE)
            tabTo(hasText("保存自动化") and hasClickAction())
            key(KeyEvent.KEYCODE_ENTER)
            compose.waitUntil(10_000) { graph.workspace.value?.automations?.any { it.name == name } == true }
            val saved = graph.workspace.value!!.automations.single { it.name == name }
            savedId = saved.id
            assertEquals(listOf(Action.Wait(2), Action.Wait(1)), saved.actions)
            tabTo(hasContentDescription("立即运行 $name"))
            key(KeyEvent.KEYCODE_SPACE)
            tabTo(hasText("记录") and hasClickAction())
            key(KeyEvent.KEYCODE_ENTER)
            compose.waitUntil(10_000) { graph.workspace.value?.runs?.any { it.automationId == saved.id && it.status == RunStatus.SUCCEEDED } == true }
            val run = graph.workspace.value!!.runs.first { it.automationId == saved.id }
            tabTo(hasText("查看步骤") and hasAnyAncestor(hasTestTag(run.id)))
            key(KeyEvent.KEYCODE_ENTER)
            compose.onNode(hasText("收起步骤") and hasAnyAncestor(hasTestTag(run.id))).assertIsDisplayed()
            assertEquals(listOf("等待 2 秒", "等待 1 秒"), run.steps.map { it.label })
            capture("keyboard-records")
            key(KeyEvent.KEYCODE_BACK)
            tabTo(hasText("自动化") and hasClickAction())
            key(KeyEvent.KEYCODE_ENTER)
            tabTo(hasContentDescription("编辑 $name"))
            key(KeyEvent.KEYCODE_ENTER)
            tabTo(nameField)
            typeWithKeyboard("Unsaved keyboard edit")
            key(KeyEvent.KEYCODE_BACK)
            if (compose.onAllNodesWithText("放弃未保存的修改？").fetchSemanticsNodes().isEmpty()) key(KeyEvent.KEYCODE_BACK)
            tabTo(hasText("取消") and hasClickAction())
            key(KeyEvent.KEYCODE_ENTER)
            compose.onNode(nameField).assertTextContains("Unsaved keyboard edit")
            key(KeyEvent.KEYCODE_BACK)
            tabTo(hasText("放弃修改") and hasClickAction())
            key(KeyEvent.KEYCODE_SPACE)
            assertEquals(name, graph.workspace.value!!.automations.single { it.id == saved.id }.name)
            capture("keyboard-home")
        } finally {
            runBlocking { savedId?.let { graph.delete(it) } }
        }
    }
}

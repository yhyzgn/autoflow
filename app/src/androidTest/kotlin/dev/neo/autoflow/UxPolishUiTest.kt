package dev.neo.autoflow.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.MainActivity
import dev.neo.autoflow.R
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.RunStatus
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.core.validationErrors
import dev.neo.autoflow.runtime.AutoFlowApplication
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UxPolishUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun searchableActionLibraryAndCollapseAllWorkInEditor() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNode(hasSetTextAction() and hasText("搜索动作名", substring = true)).performTextReplacement("regex")
        compose.onNodeWithText("正则提取").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("全部折叠", substring = true))
        compose.onNodeWithText("全部折叠", substring = true).performClick()
        compose.onNodeWithText("全部展开动作详情").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃修改").performClick()
    }

    @Test fun variablePickerAndLiveValidationWorkInEditor() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("通知标题"))
        compose.onAllNodesWithContentDescription("插入变量").onFirst().performClick()
        compose.onNodeWithText("插入变量引用").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("搜索变量名", substring = true)).performTextReplacement("日期")
        compose.onNodeWithText("今天日期").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("今天日期 (date)"))
        compose.onNodeWithText("今天日期 (date)").assertIsDisplayed()

        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("通知正文"))
        compose.onNode(hasSetTextAction() and hasText("通知正文")).performTextReplacement("值=\${typo_var}")
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("未定义：typo_var"))
        compose.onNodeWithText("未定义：typo_var").assertIsDisplayed()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("尚未在当前流程或全局变量中定义", substring = true))
        compose.onNodeWithText("尚未在当前流程或全局变量中定义", substring = true).assertIsDisplayed()

        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("变量"))
        compose.onNodeWithText("变量").performClick()
        compose.onNodeWithText("当前可用变量", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭变量面板").performClick()

        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃修改").performClick()
    }

    @Test fun scheduledLaunchAppDiagnosesMissingOverlayPermission() {
        val context = ApplicationProvider.getApplicationContext<AutoFlowApplication>()
        val scheduled = Automation(
            name = "定时启动应用",
            trigger = Trigger.Daily(hour = 8, minute = 0),
            actions = listOf(Action.LaunchApp(context.packageName)),
        )
        val manual = scheduled.copy(trigger = Trigger.Manual)
        val scheduledMissing = missingPermissionsFor(scheduled, context)
        val manualMissing = missingPermissionsFor(manual, context)
        assertFalse("Manual foreground LaunchApp should not require overlay", manualMissing.any { it.key == "overlay" })
        if (Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(context)) {
            assertTrue("Scheduled background LaunchApp must flag overlay permission", scheduledMissing.any { it.key == "overlay" })
        }
    }

    @Test fun appPickerShowsInstalledAppsAndSelectsTargetPackage() {
        val context = ApplicationProvider.getApplicationContext<AutoFlowApplication>()
        val targetPackage = context.packageName
        val targetLabel = context.getString(R.string.app_name)
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNode(hasSetTextAction() and hasText("搜索动作名", substring = true)).performTextReplacement("launch")
        compose.onNodeWithText("启动应用").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("从已安装应用选择"))
        compose.onNodeWithText("从已安装应用选择").performClick()
        compose.onNodeWithText("选择要启动的应用").assertIsDisplayed()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("已检测到 0 个", substring = true).fetchSemanticsNodes().isEmpty()
        }
        compose.onNode(hasSetTextAction() and hasText("搜索应用名称或包名")).performTextReplacement(targetPackage)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(targetPackage) and hasText(targetLabel)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText(targetPackage) and hasText(targetLabel)).performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText(targetLabel))
        compose.onNodeWithText(targetLabel).assertIsDisplayed()
        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃修改").performClick()
    }

    @Test fun draggableCircularFabAndKeepScreenOnToggleWork() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        var hasFlag = false
        var decorKeep = false
        var wsKeep: Boolean? = null
        compose.activityRule.scenario.onActivity { activity ->
            hasFlag = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
            decorKeep = activity.window.decorView.keepScreenOn
            wsKeep = (activity.application as AutoFlowApplication).graph.workspace.value?.keepScreenOn
        }
        assertTrue("Expected FLAG_KEEP_SCREEN_ON active by default (wsKeep=$wsKeep, decorKeep=$decorKeep)", hasFlag && decorKeep)

        compose.onNodeWithText("屏幕常亮").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("常亮已关").fetchSemanticsNodes().isNotEmpty() }
        compose.activityRule.scenario.onActivity { activity ->
            hasFlag = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        }
        assertFalse("Expected FLAG_KEEP_SCREEN_ON cleared when toggled off", hasFlag)
        compose.onNodeWithText("常亮已关").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("屏幕常亮").fetchSemanticsNodes().isNotEmpty() }
        compose.activityRule.scenario.onActivity { activity ->
            hasFlag = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        }
        assertTrue("Expected FLAG_KEEP_SCREEN_ON restored when toggled back on", hasFlag)

        val fab = compose.onNodeWithContentDescription("新建自动化")
        val before = fab.getUnclippedBoundsInRoot()
        // 1. Brisk throw left (before midpoint) should fling across and snap to the left edge
        fab.performTouchInput {
            swipe(start = center, end = Offset(center.x - 180f, center.y - 260f), durationMillis = 120)
        }
        compose.waitForIdle()
        val afterThrowLeft = fab.getUnclippedBoundsInRoot()
        assertTrue("Expected FAB to snap to left edge after throw (before=${before.left}, after=${afterThrowLeft.left})", afterThrowLeft.left.value < 32f)
        assertTrue("Expected FAB to move up (before=${before.top}, after=${afterThrowLeft.top})", afterThrowLeft.top < before.top)

        // 2. Gentle slow drag slightly right (staying on left half) should snap back to left edge
        fab.performTouchInput {
            swipe(start = center, end = Offset(center.x + 80f, center.y), durationMillis = 600)
        }
        compose.waitForIdle()
        val afterGentle = fab.getUnclippedBoundsInRoot()
        assertTrue("Expected gentle release on left half to snap back to left edge (after=${afterGentle.left})", afterGentle.left.value < 32f)

        // 3. Brisk throw right from left edge should fling across to the right edge
        fab.performTouchInput {
            swipe(start = center, end = Offset(center.x + 180f, center.y), durationMillis = 120)
        }
        compose.waitForIdle()
        val afterThrowRight = fab.getUnclippedBoundsInRoot()
        assertTrue("Expected brisk throw right to snap to right edge (before=${before.left}, after=${afterThrowRight.left})", afterThrowRight.left.value > before.left.value - 12f)

        fab.performClick()
        compose.onNodeWithText("编辑自动化").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
    }

    @Test fun cardCollapseCompletesCrisplyWithoutDoubleJump() {
        val graph = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
        val taskId = "ux-collapse-${System.nanoTime()}"
        val taskName = "收起无停顿测试"
        try {
            runBlocking {
                withTimeout(10_000) { graph.workspace.filterNotNull().first() }
                graph.save(
                    Automation(
                        id = taskId,
                        name = taskName,
                        description = "验证卡片展开和收起时不会在底部产生 1 秒停顿或二次跳动。",
                        trigger = Trigger.Manual,
                        actions = listOf(Action.Notify("标题", "正文"), Action.Wait(2)),
                    ),
                    null,
                )
                withTimeout(10_000) { graph.workspace.filterNotNull().first { ws -> ws.automations.any { it.id == taskId } } }
            }
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasSetTextAction() and hasText("搜索名称或描述")).performTextReplacement(taskName)
            compose.activityRule.scenario.onActivity { activity ->
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                val focusView = activity.currentFocus ?: activity.window.decorView
                imm.hideSoftInputFromWindow(focusView.windowToken, 0)
                focusView.clearFocus()
            }
            compose.waitForIdle()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("展开 $taskName 的配置摘要").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("展开 $taskName 的配置摘要").performScrollTo()
            compose.waitForIdle()
            val editBefore = compose.onNodeWithContentDescription("编辑 $taskName").getUnclippedBoundsInRoot()
            compose.onNodeWithContentDescription("展开 $taskName 的配置摘要").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("复制副本").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            compose.onNodeWithText("复制副本").assertIsDisplayed()

            val collapseStartNanos = System.nanoTime()
            compose.onNodeWithContentDescription("收起 $taskName 的配置摘要").performClick()
            compose.waitForIdle()
            val collapseMillis = (System.nanoTime() - collapseStartNanos) / 1_000_000L
            assertTrue("Expected card collapse animation to finish crisply without 1s linger (took ${collapseMillis}ms)", collapseMillis < 900L)
            assertTrue("Expected expanded content to be unmounted after collapse", compose.onAllNodesWithText("复制副本").fetchSemanticsNodes().isEmpty())
            val editAfter = compose.onNodeWithContentDescription("编辑 $taskName").getUnclippedBoundsInRoot()
            assertEquals("Expected card layout to return cleanly to original position", editBefore.top.value, editAfter.top.value, 1.5f)
        } finally {
            runBlocking { runCatching { graph.delete(taskId) } }
        }
    }

    @Test fun categorizedActionLibraryHasCloseAppAndLaunchAppStackModes() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNodeWithText("应用与跳转 (6)").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("搜索动作名", substring = true)).performTextReplacement("kill")
        compose.onNodeWithText("关闭应用").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("无线调试强停"))
        compose.onNodeWithText("无线调试强停").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("未配对"))
        compose.onNodeWithText("未配对").assertIsDisplayed()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("Root 强制停止"))
        compose.onNodeWithText("Root 强制停止").assertIsDisplayed().performClick()

        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNode(hasSetTextAction() and hasText("搜索动作名", substring = true)).performTextReplacement("独立栈")
        compose.onNodeWithText("启动应用").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("独立新任务栈"))
        compose.onNodeWithText("独立新任务栈").assertIsDisplayed().performClick()

        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃修改").performClick()
    }

    @Test fun privilegedSystemTogglesCategoryAndEditorWork() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNodeWithText("系统开关与高权 (11)").performScrollTo().performClick()
        compose.onNodeWithText("Wi-Fi 开关").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("开启 Wi-Fi"))
        compose.onNodeWithText("开启 Wi-Fi").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("关闭 Wi-Fi"))
        compose.onNodeWithText("关闭 Wi-Fi").assertIsDisplayed()

        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNode(hasSetTextAction() and hasText("搜索动作名", substring = true)).performTextReplacement("bluetooth")
        compose.onNodeWithText("蓝牙开关").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("开启蓝牙"))
        compose.onNodeWithText("开启蓝牙").assertIsDisplayed()

        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
        compose.onNodeWithText("添加动作").performClick()
        compose.onNode(hasSetTextAction() and hasText("搜索动作名", substring = true)).performTextReplacement("系统键值")
        compose.onNodeWithText("修改系统键值").assertIsDisplayed().performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(hasText("动画 0.5x"))
        compose.onNodeWithText("动画 0.5x").assertIsDisplayed().performClick()

        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃修改").performClick()
    }

    @Test fun templatesTabBarAndExpandedCatalogWork() {
        assertTrue("Expected rich built-in template catalog (>= 30)", builtInTemplates.size >= 30)
        assertTrue("All built-in templates must be disabled & valid", builtInTemplates.all {
            !it.automation.enabled && it.automation.validationErrors().isEmpty()
        })
        assertEquals("Built-in template titles must be unique", builtInTemplates.size, builtInTemplates.map { it.title }.distinct().size)
        TemplateCategory.entries.filter { it != TemplateCategory.ALL }.forEach { cat ->
            assertTrue("Category ${cat.label} should have at least 4 templates", builtInTemplates.count { it.category == cat } >= 4)
        }

        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("模板") and androidx.compose.ui.test.hasClickAction()).performClick()
        compose.onNodeWithText("克隆为独立的停用副本，编辑后再保存。").assertIsDisplayed()

        // Switch to 应用跳转 tab and verify CloseApp + LaunchApp stack templates appear
        compose.onNodeWithText("应用跳转 (6)").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("独立栈启动并先清后台").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("独立栈启动并先清后台").assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("游戏前强杀并全新启动"))
        compose.onNodeWithText("游戏前强杀并全新启动").assertIsDisplayed()
        // Tab bar stays pinned after scrolling list
        compose.onNodeWithText("应用跳转 (6)").assertIsDisplayed()

        // Switch to 数据文件 tab and verify JSON / Array / File templates
        compose.onNodeWithText("数据文件 (5)").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("JSON 提取与文本处理").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("JSON 提取与文本处理").assertIsDisplayed()

        // Switch to 网络状态 tab and verify network templates
        compose.onNodeWithText("网络状态 (4)").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("HTTPS GET 健康检查").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("HTTPS GET 健康检查").assertIsDisplayed()

        // Switch back to 全部 tab
        compose.onNodeWithText("全部 (${builtInTemplates.size})").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("工作日，轻装开始").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun wirelessAdbSettingsCardAndManualSheetWork() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("设置") and androidx.compose.ui.test.hasClickAction()).performClick()
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("无线调试 ADB"))
        compose.onNodeWithText("无线调试 ADB").assertIsDisplayed()
        compose.onNodeWithText("未配对").assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("手动配对 / 连接"))
        compose.onNodeWithText("手动配对 / 连接").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("手动配对 / 连接无线调试").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("手动配对 / 连接无线调试").assertIsDisplayed()
        compose.onNodeWithText("6 位配对码").assertIsDisplayed()
        compose.onNodeWithText("直连 TCP 端口").performClick()
        compose.onNodeWithText("连接端口（如 5555 或无线调试端口）").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭无线调试面板").performClick()
    }

    @Test fun updateAndAboutSettingsSectionWork() {
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("设置") and androidx.compose.ui.test.hasClickAction()).performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("应用更新"))
        compose.onNodeWithText("应用更新").assertIsDisplayed()
        compose.onNodeWithText("稳定版").assertIsDisplayed()
        compose.onNodeWithText("抢先版").performClick()
        compose.onNodeWithText("开发版").performClick()
        compose.onNodeWithText("稳定版").performClick()

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("GitHub 发布源"))
        compose.onNodeWithText("配置").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("配置 GitHub 发布源").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("配置 GitHub 发布源").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭发布源面板").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("配置 GitHub 发布源").fetchSemanticsNodes().isEmpty() }

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("开源许可说明"))
        compose.onNodeWithText("开源许可说明").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("libadb-android").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("libadb-android").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭许可说明").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("libadb-android").fetchSemanticsNodes().isEmpty() }

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("复制诊断信息"))
        compose.onNodeWithText("复制诊断信息").assertIsDisplayed()
    }

    @Test fun clearCompletedRunsAndSettingsPrivateNotesEntryWork() {
        val graph = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
        val taskId = "ux-clear-${System.nanoTime()}"
        try {
            runBlocking {
                withTimeout(10_000) { graph.workspace.filterNotNull().first() }
                graph.save(Automation(id = taskId, name = "清理记录测试", trigger = Trigger.Manual, actions = listOf(Action.SetVariable("x", "1"))), null)
                graph.enqueue(taskId)
                withTimeout(15_000) {
                    graph.workspace.filterNotNull().first { ws ->
                        ws.runs.any { it.automationId == taskId && it.status == RunStatus.SUCCEEDED }
                    }
                }
                val removed = graph.clearCompletedRuns()
                assertTrue("Expected at least 1 completed run removed", removed >= 1)
                assertEquals(0, graph.workspace.value?.runs.orEmpty().count { it.status != RunStatus.RUNNING })
            }
            compose.onNode(hasText("设置") and androidx.compose.ui.test.hasClickAction()).performClick()
            compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("深色"))
            compose.onNode(hasText("深色") and androidx.compose.ui.test.hasClickAction()).performClick()
            compose.onNode(hasText("青松黛绿") and androidx.compose.ui.test.hasClickAction()).performClick()
            compose.onNode(hasText("跟随系统") and androidx.compose.ui.test.hasClickAction()).performClick()
            compose.onNode(hasText("晴空靛蓝") and androidx.compose.ui.test.hasClickAction()).performClick()
            compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("管理私有文件"))
            compose.onNodeWithText("管理私有文件").performClick()
            compose.onNodeWithText("私有笔记文件（0 个）").assertIsDisplayed()
            compose.onNodeWithContentDescription("返回设置").performClick()
            compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("管理全局变量"))
            compose.onNodeWithText("管理全局变量").performClick()
            compose.onNodeWithText("全局变量（0 / 200）").assertIsDisplayed()
            compose.onNodeWithContentDescription("返回设置").performClick()
        } finally {
            runBlocking { runCatching { graph.delete(taskId) } }
        }
    }
}

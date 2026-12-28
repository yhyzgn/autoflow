package dev.neo.autoflow.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.neo.autoflow.core.Trigger
import dev.neo.autoflow.runtime.AutoFlowApplication
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.neo.autoflow.MainActivity
import dev.neo.autoflow.core.Action
import dev.neo.autoflow.core.ActionGuard
import dev.neo.autoflow.core.ActionGuardConnector
import dev.neo.autoflow.core.ActionGuardPredicate
import dev.neo.autoflow.core.ActionGuardOperator
import dev.neo.autoflow.core.Automation
import dev.neo.autoflow.core.RunStatus
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun numberInputFollowsItsActionThroughReorderAndDeletion() {
        var actions by mutableStateOf<List<Action>>(listOf(Action.Wait(7), Action.Wait(12)))
        var identities by mutableStateOf(listOf(ActionEditorIdentity("seven"), ActionEditorIdentity("twelve")))
        compose.setContent {
            AutoFlowTheme {
                Surface {
                    LazyColumn(Modifier.fillMaxSize()) {
                        actionEditorItems(actions, identities, "", 0, actionCount(actions)) { next, keys ->
                            actions = next
                            identities = keys
                        }
                    }
                }
            }
        }
        val seven = hasSetTextAction() and hasAnyAncestor(hasTestTag("action:seven"))
        val twelve = hasSetTextAction() and hasAnyAncestor(hasTestTag("action:twelve"))
        compose.onNode(seven).performTextReplacement("0007")
        compose.onNode(hasContentDescription("下移动作", substring = true) and hasAnyAncestor(hasTestTag("action:seven")))
            .performScrollTo().performClick()
        compose.onNode(seven).performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("0007")))
        compose.onNode(twelve).performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("12")))
        compose.onNode(hasContentDescription("删除动作", substring = true) and hasAnyAncestor(hasTestTag("action:twelve")))
            .performScrollTo().performClick()
        compose.onNode(seven).performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("0007")))
        compose.runOnIdle {
            assertEquals(listOf(Action.Wait(7)), actions)
            assertEquals(listOf("seven"), identities.map { it.id })
        }
    }

    @Test fun draftRoundTripPreservesNestedIdentityAndOlderDraftsAcquireIt() {
        val automation = Automation(actions = listOf(Action.Branch(ifTrue = listOf(Action.Wait(7)), ifFalse = listOf(Action.Wait(12)))))
        val session = EditorSession(automation, automation)
        val json = Json { encodeDefaults = true }
        val encoded = json.encodeToString(session)
        assertEquals(session, json.decodeFromString<EditorSession>(encoded))
        val legacy = JsonObject(json.parseToJsonElement(encoded).jsonObject - "actionIdentities")
        val recovered = json.decodeFromString<EditorSession>(legacy.toString())
        assertEquals(automation, recovered.current)
        assertEquals(1, recovered.actionIdentities.single().ifTrue.size)
        assertEquals(1, recovered.actionIdentities.single().ifFalse.size)
        assertNotEquals(recovered.actionIdentities.single().ifTrue.single().id, recovered.actionIdentities.single().ifFalse.single().id)
    }

    @Test fun conditionRowsFollowActionIdentityThroughReorderAndDeletion() {
        val predicates = listOf("first", "middle", "last").map { ActionGuardPredicate(ActionGuardOperator.EQUALS, it, it) }
        val guarded = Action.Notify(guard = ActionGuard(predicates = predicates, connectors = listOf(ActionGuardConnector.AND, ActionGuardConnector.OR)))
        var actions by mutableStateOf<List<Action>>(listOf(guarded, Action.Wait(1)))
        var identities by mutableStateOf(listOf(ActionEditorIdentity("guarded"), ActionEditorIdentity("later")))
        compose.setContent {
            AutoFlowTheme { Surface { LazyColumn(Modifier.fillMaxSize().testTag("editor-list")) {
                actionEditorItems(actions, identities, "", 0, actionCount(actions)) { next, keys ->
                    actions = next
                    identities = keys
                }
            } } }
        }
        val lastLeft = hasSetTextAction() and hasText("条件左值（字面量）") and
            hasAnyAncestor(hasTestTag("guard-predicate:2")) and hasAnyAncestor(hasTestTag("action:guarded"))
        compose.onNodeWithTag("editor-list").performScrollToNode(lastLeft)
        compose.onNode(lastLeft).performTextReplacement("before move")
        compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("下移动作", substring = true) and hasAnyAncestor(hasTestTag("action:guarded")))
        compose.onNode(hasContentDescription("下移动作", substring = true) and hasAnyAncestor(hasTestTag("action:guarded")))
            .performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(lastLeft)
        compose.onNode(lastLeft).assertTextContains("before move")
        compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("删除动作", substring = true) and hasAnyAncestor(hasTestTag("action:later")))
        compose.onNode(hasContentDescription("删除动作", substring = true) and hasAnyAncestor(hasTestTag("action:later")))
            .performClick()
        compose.onNodeWithTag("editor-list").performScrollToNode(lastLeft)
        compose.onNode(lastLeft).performTextReplacement("after deletion")
        compose.runOnIdle {
            assertEquals(listOf("guarded"), identities.map { it.id })
            assertEquals(predicates.dropLast(1) + predicates.last().copy(left = "after deletion"), actions.single().guard!!.predicates)
            assertEquals(guarded.guard!!.connectors, actions.single().guard!!.connectors)
        }
    }

    @Test fun conditionEditorOffersAllSixConnectorsAtEveryGapWithoutTrailingConnector() {
        var action by mutableStateOf<Action>(Action.Notify())
        compose.setContent {
            AutoFlowTheme { Surface { Column(Modifier.verticalScroll(rememberScrollState())) {
                ActionGuardFields(action, "guard-action") { action = it }
            } } }
        }
        compose.onNodeWithContentDescription("添加动作条件").performClick()
        repeat(2) { compose.onNodeWithContentDescription("添加条件子句").performScrollTo().performClick() }
        val choices = listOf(
            "And" to ActionGuardConnector.AND, "Or" to ActionGuardConnector.OR, "Xor" to ActionGuardConnector.XOR,
            "And2" to ActionGuardConnector.AND_HIGH, "Or2" to ActionGuardConnector.OR_HIGH, "Xor2" to ActionGuardConnector.XOR_HIGH,
        )
        repeat(2) { gap ->
            choices.forEach { (label, connector) ->
                compose.onNodeWithTag("guard-connector:$gap").performScrollTo().performClick()
                compose.waitForIdle()
                // Connector buttons display the current label, so text alone is ambiguous.
                compose.onNode(hasText(label, substring = false) and hasClickAction() and !hasTestTag("guard-connector:0") and !hasTestTag("guard-connector:1")).performClick()
                compose.waitForIdle()
                compose.runOnIdle { assertEquals(connector, action.guard!!.connectors[gap]) }
            }
        }
        compose.onNodeWithTag("guard-connector:2").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(2, action.guard!!.version)
            assertEquals(3, action.guard!!.predicates.size)
            assertEquals(2, action.guard!!.connectors.size)
        }
    }

    @Test fun deletingMiddleConditionRetainsIncomingConnectorAndEditsSurvivingRow() {
        val first = ActionGuardPredicate(ActionGuardOperator.EQUALS, "first", "one")
        val middle = ActionGuardPredicate(ActionGuardOperator.NOT_EQUALS, "middle", "two")
        val last = ActionGuardPredicate(ActionGuardOperator.MATCHES, "last", "three*")
        var action by mutableStateOf<Action>(Action.Notify(guard = ActionGuard(
            predicates = listOf(first, middle, last),
            connectors = listOf(ActionGuardConnector.OR, ActionGuardConnector.XOR_HIGH),
        )))
        compose.setContent {
            AutoFlowTheme { Surface { Column(Modifier.verticalScroll(rememberScrollState())) {
                ActionGuardFields(action, "guard-action") { action = it }
            } } }
        }
        compose.onNodeWithContentDescription("删除条件 2").performScrollTo().performClick()
        compose.waitForIdle()
        val survivingRow = hasAnyAncestor(hasTestTag("guard-predicate:1"))
        compose.onNode(hasSetTextAction() and hasText("条件左值（字面量）") and survivingRow)
            .performScrollTo().assertTextContains("last").performTextReplacement("edited last")
        compose.onNode(hasContentDescription("动作条件运算符") and survivingRow).performScrollTo().performClick()
        compose.onNodeWithText("Not Matches (not_matches)").performClick()
        compose.onNode(hasSetTextAction() and hasText("条件匹配式（不展开变量）") and survivingRow)
            .performScrollTo().assertTextContains("three*").performTextReplacement("edited*")
        compose.onNodeWithTag("guard-connector:1").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(first, last.copy(operator = ActionGuardOperator.NOT_MATCHES, left = "edited last", right = "edited*")), action.guard!!.predicates)
            assertEquals(listOf(ActionGuardConnector.OR), action.guard!!.connectors)
        }
    }

    @Test fun numericConditionChoicesHideUnaryRhsWithoutDiscardingIt() {
        val right = "  keep right  "
        var action by mutableStateOf<Action>(Action.Notify(guard = ActionGuard(
            predicates = listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "2", right)), connectors = emptyList(),
        )))
        compose.setContent {
            AutoFlowTheme { Surface { Column(Modifier.verticalScroll(rememberScrollState())) {
                ActionGuardFields(action, "numeric-guard") { action = it }
            } } }
        }
        val choices = listOf(
            "Maths: Less Than" to ActionGuardOperator.MATH_LESS_THAN,
            "Maths: Greater Than" to ActionGuardOperator.MATH_GREATER_THAN,
            "Maths: Equals" to ActionGuardOperator.MATH_EQUALS,
            "Maths: Isn't Equal To" to ActionGuardOperator.MATH_NOT_EQUALS,
            "Maths: Is Even" to ActionGuardOperator.EVEN,
            "Maths: Is Odd" to ActionGuardOperator.ODD,
        )
        choices.forEach { (label, operator) ->
            compose.onNodeWithTag("guard-operator").performScrollTo().performClick()
            compose.onNode(hasText(label, substring = false) and hasClickAction()).performScrollTo().performClick()
            if (operator == ActionGuardOperator.EVEN || operator == ActionGuardOperator.ODD) {
                compose.onAllNodes(hasSetTextAction() and hasText("条件右值（数值表达式）")).assertCountEquals(0)
            } else {
                compose.onNode(hasSetTextAction() and hasText("条件右值（数值表达式）"))
                    .performScrollTo().assertTextContains(right)
            }
            compose.runOnIdle {
                assertEquals(operator, action.guard!!.predicates.single().operator)
                assertEquals(right, action.guard!!.predicates.single().right)
                val automation = Automation(actions = listOf(action))
                val draft = EditorSession(automation, automation)
                val json = Json { encodeDefaults = true }
                assertEquals(draft, json.decodeFromString<EditorSession>(json.encodeToString(draft)))
            }
        }
        compose.onNodeWithTag("guard-operator").performScrollTo().performClick()
        compose.onNode(hasText("Maths: Equals", substring = false) and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("条件右值（数值表达式）"))
            .performScrollTo().assertTextContains(right)
    }

    @Test fun loadedEmptyConditionCanAddPredicateAndDeleteLastToRemoveGuard() {
        var action by mutableStateOf<Action>(Action.Notify(guard = ActionGuard(predicates = emptyList(), connectors = emptyList())))
        compose.setContent {
            AutoFlowTheme { Surface { Column(Modifier.verticalScroll(rememberScrollState())) {
                ActionGuardFields(action, "empty-guard") { action = it }
            } } }
        }
        compose.onNodeWithText("空条件始终成立。").assertIsDisplayed()
        compose.onNodeWithTag("guard-connector:0").assertDoesNotExist()
        compose.onNodeWithContentDescription("添加条件子句").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(ActionGuardPredicate(ActionGuardOperator.EQUALS, "", "")), action.guard!!.predicates)
            assertEquals(emptyList<ActionGuardConnector>(), action.guard!!.connectors)
        }
        compose.onNodeWithContentDescription("删除条件 1").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("添加动作条件").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(null, action.guard) }
    }

    @Test fun materialPickersCommitOnlyOnConfirmation() {
        var trigger by mutableStateOf<Trigger>(Trigger.Daily(hour = 7, minute = 15))
        var changes = 0
        compose.setContent {
            AutoFlowTheme {
                Surface {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        TriggerFields(trigger) { trigger = it; changes++ }
                    }
                }
            }
        }
        compose.onNodeWithText("时间  07:15:00").performClick()
        compose.onNodeWithText("选择每日执行时间").assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithTag("wheel-hour").performScrollToNode(hasContentDescription("小时 09"))
        compose.onNodeWithContentDescription("小时 09").performClick()
        compose.onNodeWithTag("wheel-minute").performScrollToNode(hasContentDescription("分钟 30"))
        compose.onNodeWithContentDescription("分钟 30").performClick()
        compose.onNodeWithTag("wheel-second").performScrollToNode(hasContentDescription("秒 15"))
        compose.onNodeWithContentDescription("秒 15").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(Trigger.Daily(hour = 7, minute = 15, second = 0), trigger); assertEquals(0, changes) }
        compose.onNodeWithText("时间  07:15:00").performClick()
        compose.onNodeWithTag("wheel-hour").performScrollToNode(hasContentDescription("小时 09"))
        compose.onNodeWithContentDescription("小时 09").performClick()
        compose.onNodeWithTag("wheel-minute").performScrollToNode(hasContentDescription("分钟 30"))
        compose.onNodeWithContentDescription("分钟 30").performClick()
        compose.onNodeWithTag("wheel-second").performScrollToNode(hasContentDescription("秒 15"))
        compose.onNodeWithContentDescription("秒 15").performClick()
        compose.onNodeWithText("确定").performClick()
        compose.runOnIdle { assertEquals(Trigger.Daily(hour = 9, minute = 30, second = 15), trigger); assertEquals(1, changes) }

        val date = LocalDate.of(2027, 6, 1)
        val epoch = date.atTime(9, 30, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        compose.runOnIdle { trigger = Trigger.Once(epoch); changes = 0 }
        compose.onNodeWithText("日期  $date").performClick()
        compose.onNodeWithText("选择日期").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(Trigger.Once(epoch), trigger); assertEquals(0, changes) }
        compose.onNodeWithText("日期  $date").performClick()
        compose.onNodeWithText("确定").performClick()
        compose.runOnIdle { assertEquals(Trigger.Once(epoch), trigger); assertEquals(1, changes) }
    }

    @Test fun utcPickerDayPreservesLocalDateAndDstPolicy() {
        val date = LocalDate.of(2027, 6, 1)
        val selected = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val foldZone = ZoneId.of("America/New_York")
        val foldDate = LocalDate.of(2027, 11, 7)
        val foldSelected = foldDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val earlier = foldDate.atTime(1, 30).atZone(foldZone)
        for (original in listOf(earlier, earlier.withLaterOffsetAtOverlap())) {
            val epoch = original.toInstant().toEpochMilli()
            assertEquals(epoch, withPickerDate(epoch, foldSelected, foldZone))
        }
        val monthEnd = LocalDate.of(2027, 1, 31).atTime(23, 45).atZone(foldZone)
        val february = LocalDate.of(2027, 2, 28)
        assertEquals(
            monthEnd.with(february).toInstant().toEpochMilli(),
            withPickerDate(monthEnd.toInstant().toEpochMilli(), february.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), foldZone),
        )
        for (zone in listOf(ZoneId.of("America/Los_Angeles"), ZoneId.of("Pacific/Kiritimati"))) {
            val original = date.minusDays(1).atTime(23, 45).atZone(zone)
            val result = java.time.Instant.ofEpochMilli(withPickerDate(original.toInstant().toEpochMilli(), selected, zone)).atZone(zone)
            assertEquals(date, result.toLocalDate())
            assertEquals(original.toLocalTime(), result.toLocalTime())
        }
        val zone = ZoneId.of("America/New_York")
        for (date in listOf(LocalDate.of(2027, 3, 14), LocalDate.of(2027, 11, 7))) {
            val hour = if (date.monthValue == 3) 2 else 1
            val original = date.minusDays(1).atTime(hour, 30).atZone(zone)
            val selected = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val expected = date.atTime(hour, 30).atZone(zone).toInstant().toEpochMilli()
            assertEquals(expected, withPickerDate(original.toInstant().toEpochMilli(), selected, zone))
        }
    }
}

@RunWith(AndroidJUnit4::class)
class AppNavigationUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun configureSaveRunAndInspectRealStepHistory() {
        val name = "UI运行验收-${System.currentTimeMillis()}"
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        compose.onNode(hasSetTextAction() and hasText("名称")).performTextReplacement(name)
        compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("删除动作", substring = true))
        compose.onNode(hasContentDescription("删除动作", substring = true)).performClick()
        compose.addAction("等待")
        val seconds = hasSetTextAction() and hasText("等待秒数（1–300）")
        compose.onNodeWithTag("editor-list").performScrollToNode(seconds)
        compose.onNode(seconds).performTextReplacement("1")
        compose.onNodeWithText("保存自动化").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("立即运行 $name").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("立即运行 $name").performScrollTo().assertIsEnabled().performClick()
        compose.onNode(hasText("记录") and hasClickAction()).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("运行记录").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(name).assertIsDisplayed()
        compose.onAllNodesWithText("查看步骤")[0].performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("步骤成功").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("等待 1 秒", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("成功", substring = false)[0].assertIsDisplayed()
    }

    @Test fun tabSwitchRetainsSearchAndCancelledBackRetainsDraft() {
        val search = hasSetTextAction() and hasText("搜索名称或描述")
        compose.onNode(search).assertIsNotFocused()
        compose.onNode(search).performTextReplacement("UI导航验收")
        compose.onNode(hasText("模板") and hasClickAction()).performClick()
        compose.onNodeWithText("克隆为独立的停用副本，编辑后再保存。").assertIsDisplayed()
        compose.onNode(hasText("自动化") and hasClickAction()).performClick()
        compose.onNode(search).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("UI导航验收")))
        compose.onNode(search).assertIsNotFocused()
        compose.onNodeWithContentDescription("清除搜索").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("新建自动化").performClick()
        val name = hasSetTextAction() and hasText("名称")
        compose.onNode(name).performTextReplacement("UI草稿保留验收")
        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃未保存的修改？").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNode(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("UI草稿保留验收")))
        compose.onNodeWithContentDescription("返回，未保存时确认放弃").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        compose.onNodeWithContentDescription("新建自动化").assertIsDisplayed()
        compose.onNode(search).assertIsNotFocused()
    }
    @Test fun compositeGuardEditorSavesReopensAndMixedPrecedenceSkipContinuesWithRedactedLogs() {
        val name = "Guard UI ${System.nanoTime()}"
        val secretLeft = "guard-left-secret-${System.nanoTime()}"
        val secretRight = "guard-right-secret-${System.nanoTime()}"
        val graph = ApplicationProvider.getApplicationContext<AutoFlowApplication>().graph
        var automationId: String? = null
        try {
            compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("新建自动化").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("新建自动化").performClick()
            compose.onNode(hasSetTextAction() and hasText("名称")).performTextReplacement(name)
            val addGuard = hasContentDescription("添加动作条件")
            compose.onNodeWithTag("editor-list").performScrollToNode(addGuard)
            compose.onNode(addGuard).performClick()
            val firstRow = hasAnyAncestor(hasTestTag("guard-predicate:0"))
            val operator = hasContentDescription("动作条件运算符") and firstRow
            compose.onNodeWithTag("editor-list").performScrollToNode(operator)
            compose.onNodeWithText("Equals (eq)").assertIsDisplayed()
            compose.onNode(operator).performClick()
            compose.onNodeWithText("Not Equals (neq)").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Equals (eq)").fetchSemanticsNodes().isEmpty() }
            val left = hasSetTextAction() and hasText("条件左值（字面量）") and firstRow
            val right = hasSetTextAction() and hasText("条件右值（字面量）") and firstRow
            compose.onNodeWithTag("editor-list").performScrollToNode(left)
            compose.onNode(left).performTextReplacement("not equal")
            compose.onNode(right).performScrollTo().performTextReplacement("different")
            compose.onNode(hasContentDescription("移除动作条件")).performScrollTo().performClick()
            compose.onNode(left).assertDoesNotExist()
            compose.onNode(right).assertDoesNotExist()
            compose.onNodeWithTag("editor-list").performScrollToNode(addGuard)
            compose.onNode(addGuard).performClick()
            compose.onNodeWithTag("editor-list").performScrollToNode(operator)
            compose.onNodeWithText("Equals (eq)").assertIsDisplayed()
            compose.onNode(operator).performClick()
            compose.onNodeWithText("Matches (matches)").performClick()
            val pattern = hasSetTextAction() and hasText("条件匹配式（不展开变量）") and firstRow
            compose.onNodeWithTag("editor-list").performScrollToNode(pattern)
            compose.onNode(pattern).performTextReplacement("~R$secretRight")
            compose.onAllNodesWithText("动作条件暂不支持正则表达式模式")[0].assertExists()
            compose.onNodeWithText("保存自动化").assertIsNotEnabled()
            compose.onNode(pattern).performTextReplacement("$secretLeft*$secretRight")
            compose.onNodeWithTag("editor-list").performScrollToNode(operator)
            compose.onNode(operator).performClick()
            compose.onNodeWithText("Not Matches (not_matches)").performClick()
            compose.onNodeWithTag("editor-list").performScrollToNode(left)
            compose.onNode(left).performTextReplacement("$secretLeft-$secretRight")
            compose.onNode(pattern).performScrollTo().assertTextContains("$secretLeft*$secretRight")
            fun clauseField(index: Int, label: String) = hasSetTextAction() and hasText(label) and hasAnyAncestor(hasTestTag("guard-predicate:$index"))
            val followingValues = listOf("$secretLeft-second", "$secretRight-third")
            followingValues.forEachIndexed { offset, value ->
                compose.onNodeWithTag("editor-list").performScrollToNode(hasContentDescription("添加条件子句"))
                compose.onNodeWithContentDescription("添加条件子句").performScrollTo().performClick()
                val nextLeft = clauseField(offset + 1, "条件左值（字面量）")
                val nextRight = clauseField(offset + 1, "条件右值（字面量）")
                compose.onNode(nextLeft).performScrollTo().performTextReplacement(value)
                compose.onNode(nextRight).performScrollTo().performTextReplacement(value)
            }
            // false And (true Or2 true) is false; a left-to-right fold would incorrectly run it.
            compose.onNodeWithTag("guard-connector:1").performScrollTo().performClick()
            compose.onNodeWithText("Or2").performClick()
            compose.onNodeWithTag("guard-connector:2").assertDoesNotExist()
            compose.waitForIdle()
            java.io.File(ApplicationProvider.getApplicationContext<AutoFlowApplication>().cacheDir, "guard-editor.png").outputStream().use { output ->
                check(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
            }
            compose.onNodeWithTag("editor-list").performScrollToNode(hasText("添加动作"))
            compose.onNodeWithText("添加动作").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("action-library-list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("action-library-list").performScrollToNode(hasText("等待", substring = false))
            compose.onNode(hasText("等待", substring = false) and hasClickAction() and hasAnyAncestor(hasTestTag("action-library-list"))).assertIsDisplayed().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("action-library-list").fetchSemanticsNodes().isEmpty() }
            val seconds = hasSetTextAction() and hasText("等待秒数（1–300）")
            compose.onNodeWithTag("editor-list").performScrollToNode(seconds)
            compose.onNode(seconds).performTextReplacement("1")
            compose.onNodeWithText("保存自动化").assertIsEnabled().performClick()
            automationId = runBlocking {
                withTimeout(10_000) {
                    graph.workspace.filterNotNull().first { it.automations.any { automation -> automation.name == name } }
                        .automations.first { it.name == name }.id
                }
            }
            val savedGuard = graph.workspace.value!!.automations.single { it.id == automationId }.actions.first().guard!!
            assertEquals(listOf(ActionGuardOperator.NOT_MATCHES, ActionGuardOperator.EQUALS, ActionGuardOperator.EQUALS), savedGuard.predicates.map { it.operator })
            assertEquals(listOf(ActionGuardConnector.AND, ActionGuardConnector.OR_HIGH), savedGuard.connectors)
            assertEquals(listOf("$secretLeft-$secretRight") + followingValues, savedGuard.predicates.map { it.left })
            assertEquals(listOf("$secretLeft*$secretRight") + followingValues, savedGuard.predicates.map { it.right })
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("编辑 $name"))
            compose.onNodeWithContentDescription("编辑 $name").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-list").performScrollToNode(operator)
            compose.onNodeWithText("Not Matches (not_matches)").assertIsDisplayed()
            compose.onNodeWithTag("editor-list").performScrollToNode(left)
            compose.onNode(left).assertTextContains("$secretLeft-$secretRight")
            compose.onNode(pattern).performScrollTo().assertTextContains("$secretLeft*$secretRight")
            followingValues.forEachIndexed { offset, value ->
                compose.onNode(clauseField(offset + 1, "条件左值（字面量）")).performScrollTo().assertTextContains(value)
                compose.onNode(clauseField(offset + 1, "条件右值（字面量）")).performScrollTo().assertTextContains(value)
            }
            compose.onNodeWithTag("guard-connector:0").performScrollTo().assertTextContains("And")
            compose.onNodeWithTag("guard-connector:1").performScrollTo().assertTextContains("Or2")
            compose.onNodeWithText("保存自动化").assertIsEnabled().performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("立即运行 $name"))
            compose.onNodeWithContentDescription("立即运行 $name").performScrollTo().performClick()
            compose.onNodeWithText("记录", substring = false).performClick()
            val savedId = automationId!!
            val run = runBlocking {
                withTimeout(10_000) {
                    graph.workspace.filterNotNull().first { workspace ->
                        workspace.runs.any { it.automationId == savedId && it.status == RunStatus.SUCCEEDED }
                    }.runs.first { it.automationId == savedId }
                }
            }
            val inRun = hasAnyAncestor(hasTestTag(run.id))
            compose.onNode(hasScrollToIndexAction()).performScrollToKey(run.id)
            compose.onNode(hasText(name) and inRun).assertIsDisplayed()
            val expandRun = hasText("查看步骤", substring = false) and inRun
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(expandRun)
            compose.onNode(expandRun).performScrollTo().performClick()
            compose.onNode(hasText("收起步骤") and inRun).assertIsDisplayed()
            compose.onNode(hasText("成功", substring = false) and inRun).assertIsDisplayed()
            assertEquals(
                mapOf("1" to Triple("发送通知", true, false), "2" to Triple("等待 1 秒", false, true)),
                run.steps.associate { it.path to Triple(it.label, it.skipped, it.success) },
            )
            assertEquals(2, run.steps.size)
            val skippedNotification = hasText("1  发送通知") and inRun
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(skippedNotification)
            compose.onNode(skippedNotification).assertIsDisplayed()
            compose.onNode(hasContentDescription("步骤跳过") and inRun).assertIsDisplayed()
            compose.onNode(hasText("已跳过") and inRun).assertIsDisplayed()
            val successfulWait = hasText("2  等待 1 秒") and inRun
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(successfulWait)
            compose.onNode(successfulWait).assertIsDisplayed()
            compose.onNode(hasContentDescription("步骤成功") and inRun).assertIsDisplayed()
            compose.onNodeWithText(secretLeft, substring = true).assertDoesNotExist()
            compose.onNodeWithText(secretRight, substring = true).assertDoesNotExist()
            assertEquals(false, run.message.contains(secretLeft) || run.message.contains(secretRight))
            run.steps.forEach { step ->
                assertEquals(false, step.message.contains(secretLeft) || step.message.contains(secretRight))
            }
            compose.waitForIdle()
            java.io.File(ApplicationProvider.getApplicationContext<AutoFlowApplication>().cacheDir, "guard-skip-log.png").outputStream().use { output ->
                check(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
            }
        } finally {
            runBlocking {
                val fixtureId = automationId ?: graph.workspace.value?.automations?.singleOrNull { it.name == name }?.id
                fixtureId?.let { graph.delete(it) }
            }
        }
    }
}

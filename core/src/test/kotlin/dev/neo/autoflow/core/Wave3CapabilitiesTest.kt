package dev.neo.autoflow.core

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Wave3CapabilitiesTest {
    @Test fun `branch supports all nine operators including set and regex and numeric`() = runBlocking {
        val observed = mutableListOf<String>()
        val automation = Automation(
            id = "branch-ops",
            name = "分支运算符测试",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.Branch(
                    variable = "missing_var",
                    equals = "",
                    ifTrue = listOf(Action.Notify("is-not-set", "ok")),
                    ifFalse = listOf(Action.Notify("wrong", "no")),
                    operator = BranchOperator.IS_NOT_SET,
                ),
                Action.SetVariable("score", "88.5"),
                Action.Branch(
                    variable = "score",
                    equals = "80",
                    ifTrue = listOf(Action.Notify("gt", "pass")),
                    ifFalse = emptyList(),
                    operator = BranchOperator.GREATER_THAN,
                ),
                Action.Branch(
                    variable = "score",
                    equals = "",
                    ifTrue = listOf(Action.Notify("is-set", "yes")),
                    ifFalse = emptyList(),
                    operator = BranchOperator.IS_SET,
                ),
                Action.SetVariable("msg", "验证码：482910，五分钟内有效"),
                Action.Branch(
                    variable = "msg",
                    equals = "验证码：\\d{6}",
                    ifTrue = listOf(Action.Notify("regex", "hit")),
                    ifFalse = emptyList(),
                    operator = BranchOperator.REGEX_MATCH,
                ),
                Action.Branch(
                    variable = "msg",
                    equals = "五分钟",
                    ifTrue = listOf(Action.Notify("contains", "hit")),
                    ifFalse = emptyList(),
                    operator = BranchOperator.CONTAINS,
                ),
            ),
        )
        val report = WorkflowEngine().execute(automation, emptyMap(), { action ->
            if (action is Action.Notify) observed += action.title
            ""
        })
        assertTrue(report.succeeded, report.message)
        assertEquals(listOf("is-not-set", "gt", "is-set", "regex", "contains"), observed)
    }

    @Test fun `array operations and regex extract work end to end`() = runBlocking {
        val notes = mutableListOf<String>()
        val automation = Automation(
            id = "array-regex",
            name = "数组与正则",
            trigger = Trigger.Manual,
            actions = listOf(
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.PUSH, value = "zebra"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.PUSH, value = "alpha"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.PUSH, value = "mid"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.SORT),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.GET, index = "1", saveAs = "first"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.CONTAINS, value = "mid", saveAs = "hasMid"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.POP, saveAs = "popped"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.JOIN, delimiter = "|", saveAs = "joined"),
                Action.ArrayOp(arrayVar = "tags", operation = ArrayOperation.LENGTH, saveAs = "len"),
                Action.RegexExtract(
                    source = "订单号 #ORD-2026-991 已发货",
                    pattern = "#(ORD-\\d{4}-\\d+)",
                    groupIndex = 1,
                    saveAs = "orderId",
                ),
                Action.Notify("summary", "\${first}/\${hasMid}/\${popped}/\${joined}/\${len}/\${orderId}"),
            ),
        )
        val report = WorkflowEngine().execute(automation, emptyMap(), { action ->
            if (action is Action.Notify) notes += action.body
            ""
        })
        assertTrue(report.succeeded, report.message)
        assertEquals(listOf("alpha/true/zebra/alpha|mid/2/ORD-2026-991"), notes)
    }

    @Test fun `time window handles daytime and overnight ranges and validation catches contradictions`() {
        assertTrue(isWithinTimeWindow(9, 30, "08:00", "22:00"))
        assertFalse(isWithinTimeWindow(23, 0, "08:00", "22:00"))
        assertTrue(isWithinTimeWindow(23, 15, "22:00", "07:00"))
        assertTrue(isWithinTimeWindow(6, 59, "22:00", "07:00"))
        assertFalse(isWithinTimeWindow(12, 0, "22:00", "07:00"))
        assertTrue(validClockTime("08:30:15"))
        assertTrue(isWithinTimeWindow(8, 30, "08:30:10", "08:30:20", nowSecond = 15))
        assertFalse(isWithinTimeWindow(8, 30, "08:30:10", "08:30:20", nowSecond = 25))

        val zone = java.time.ZoneId.of("UTC")
        val now = java.time.LocalDateTime.of(2027, 6, 1, 9, 30, 10).atZone(zone).toInstant()
        val next = Trigger.Daily(hour = 9, minute = 30, second = 45).nextAfter(now, zone)
        assertEquals(java.time.LocalDateTime.of(2027, 6, 1, 9, 30, 45).atZone(zone).toInstant(), next)

        val secWorkspace = Workspace(automations = listOf(Automation(id = "sec-daily", name = "秒级每日", trigger = Trigger.Daily(hour = 7, minute = 5, second = 30))))
        assertEquals(secWorkspace, secWorkspace.toCanonicalV3().toWorkspaceV2())
        assertTrue(Trigger.Daily(hour = 7, minute = 5, second = 30).summary().contains("07:05:30"))
        assertFalse(Trigger.Daily(hour = 7, minute = 5, second = 0).summary().contains("07:05:00"))
        val onceWithSec = java.time.LocalDateTime.of(2027, 6, 1, 8, 9, 10).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("2027-06-01 08:09:10", Trigger.Once(onceWithSec).summary())
        val onceNoSec = java.time.LocalDateTime.of(2027, 6, 1, 8, 9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("2027-06-01 08:09", Trigger.Once(onceNoSec).summary())

        assertTrue(validSafeFileName("每日日志_2026.txt"))
        assertFalse(validSafeFileName("../escape.txt"))
        assertFalse(validSafeFileName("dir/file.txt"))
        assertFalse(validSafeFileName(".."))

        val invalidCharging = Automation(conditions = Conditions(charging = true, notCharging = true))
        assertTrue(invalidCharging.validationErrors().any { it.contains("充电") })

        val invalidBattery = Automation(conditions = Conditions(minimumBattery = 80, maximumBattery = 20))
        assertTrue(invalidBattery.validationErrors().any { it.contains("最低电量") })

        val invalidWindow = Automation(conditions = Conditions(timeWindowStart = "25:00", timeWindowEnd = "07:00"))
        assertTrue(invalidWindow.validationErrors().any { it.contains("HH:mm") })

        val invalidPolicy = Automation(cooldownSeconds = -1, priority = 11)
        assertTrue(invalidPolicy.validationErrors().any { it.contains("冷却") })
        assertTrue(invalidPolicy.validationErrors().any { it.contains("优先级") })
    }

    @Test fun `wave 3 actions rich conditions and policies round trip v2 v3 v2 and redact secrets`() {
        val automation = Automation(
            id = "wave3-rt",
            name = "Wave 3 完整往返",
            enabled = true,
            trigger = Trigger.DeviceEvent(EventKind.USER_PRESENT),
            conditions = Conditions(
                charging = false,
                wifi = true,
                minimumBattery = 20,
                notCharging = true,
                notWifi = false,
                maximumBattery = 90,
                screenState = ScreenCondition.ON,
                timeWindowStart = "22:00",
                timeWindowEnd = "07:00",
            ),
            collisionPolicy = CollisionPolicy.ABORT_EXISTING,
            cooldownSeconds = 120,
            priority = 8,
            actions = listOf(
                Action.Branch("flag", "ok", listOf(Action.Beep(BeepTone.CONFIRM, 200, 60)), emptyList(), operator = BranchOperator.CONTAINS),
                Action.ArrayOp("list", ArrayOperation.PUSH, "SECRET_ELEM", "1", ",", "count"),
                Action.RegexExtract("SECRET_SRC", "(\\d+)", 1, "digits"),
                Action.Say("播报提醒", 120, 95),
                Action.ClipboardRead("clip"),
                Action.FileWrite("journal.txt", "SECRET_NOTE", append = true),
                Action.FileRead("journal.txt", "loaded"),
                Action.DndMode(DndFilter.ALARMS),
            ),
            updatedAt = 9999L,
        )
        val workspace = Workspace(automations = listOf(automation))
        val v3 = workspace.toCanonicalV3()
        val roundTripped = v3.toWorkspaceV2()
        assertEquals(workspace, roundTripped)

        val encodedV3 = encodeCanonicalWorkspaceV3(workspace, CanonicalV3ExportMode.INCLUDE_SECRETS)
        val decodedV3 = decodeCanonicalWorkspaceExchange(encodedV3)
        assertEquals(workspace, decodedV3.workspace)

        val redactedV3 = encodeCanonicalWorkspaceV3(workspace, CanonicalV3ExportMode.REDACT_SECRETS)
        assertFalse("SECRET_ELEM" in redactedV3)
        assertFalse("SECRET_SRC" in redactedV3)
        assertFalse("SECRET_NOTE" in redactedV3)

        val redactedV1 = encodeCanonicalWorkspaceExchange(workspace, CanonicalWorkspaceExportMode.REDACT_SECRETS)
        assertFalse("SECRET_NOTE" in redactedV1)
        assertFalse("播报提醒" in redactedV1)
    }
}

package dev.neo.autoflow.runtime

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.neo.autoflow.MainActivity
import java.util.concurrent.Future
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.util.UUID

internal class AndroidScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val work = WorkManager.getInstance(context)

    fun canUseExact(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    private fun intent(id: String, ticket: AlarmTicket): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java).apply {
            data = Uri.Builder().scheme("autoflow").authority("alarm").appendPath(id)
                .appendPath(ticket.token).build()
            putExtra("automation", id)
            putExtra("token", ticket.token)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun showIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        1,
        Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun schedule(id: String, ticket: AlarmTicket, exact: Boolean) {
        val operation = intent(id, ticket)
        if (exact) {
            check(canUseExact()) { "请在系统设置中授予“闹钟和提醒”权限；精确定时尚未安排" }
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(ticket.at, showIntent()), operation)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ticket.at, operation)
        }
    }

    fun cancelAlarm(id: String, ticket: AlarmTicket) {
        val operation = intent(id, ticket)
        alarms.cancel(operation)
        operation.cancel()
    }

    suspend fun isPendingWorkFinished(token: String): Boolean {
        val requestId = runCatching { UUID.fromString(token) }.getOrNull() ?: return true
        val existing = runInterruptible(Dispatchers.IO) { work.getWorkInfoById(requestId).get() }
        return existing != null && existing.state.isFinished
    }

    suspend fun enqueue(id: String, ticket: ExecutionTicket, replace: Boolean = false) {
        val requestId = UUID.fromString(ticket.token)
        val existing = runInterruptible(Dispatchers.IO) { work.getWorkInfoById(requestId).get() }
        if (existing != null && !existing.state.isFinished) return
        val builder = OneTimeWorkRequestBuilder<AutomationWorker>()
            .setId(requestId)
            .setInputData(workDataOf("automation" to id, "token" to ticket.token))
        if (ticket.expedited && Build.VERSION.SDK_INT >= 31) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
        await(work.enqueueUniqueWork(workName(id), policy, builder.build()).result)
    }

    suspend fun cancelWork(id: String) {
        await(work.cancelUniqueWork(workName(id)).result)
    }

    private suspend fun await(future: Future<*>) = runInterruptible(Dispatchers.IO) { future.get(); Unit }
    private fun workName(id: String) = "automation:$id"
}

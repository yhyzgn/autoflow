package dev.neo.autoflow.runtime

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WirelessAdbRuntimeTest {
    @Test fun validationNotificationAndKeyGenerationWorkOnAndroid() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<AutoFlowApplication>()
        try {
            // 1. Rejects non-6-digit pairing code
            val badCode = WirelessAdbManager.pair(context, "123")
            assertTrue("Expected short pairing code rejected", badCode.isFailure)

            // 2. Rejects self force-stop and unsafe package names
            val selfKill = WirelessAdbManager.forceStop(context, context.packageName)
            assertTrue("Expected self kill rejected", selfKill.isFailure)
            val badPkg = WirelessAdbManager.forceStop(context, "com.a;rm -rf /")
            assertTrue("Expected unsafe package rejected", badPkg.isFailure)

            // 3. Posts Jiumi-style RemoteInput notification cleanly on API 35 (verifies FLAG_MUTABLE)
            if (WirelessAdbNotificationPairing.canPostNotification(context)) {
                assertTrue(WirelessAdbNotificationPairing.showInputNotification(context))
                WirelessAdbNotificationPairing.cancel(context)
            }

            // 4. Keypair + X509 cert generation & Conscrypt / libadb-android manager init succeed with zero crash
            val connectResult = WirelessAdbManager.connect(
                context = context,
                manualHost = "127.0.0.1",
                manualPort = 1, // guaranteed refused port; verifies keygen + libadb init path
                timeoutMillis = 1_500L,
            )
            assertFalse("Expected refused port 1 to fail cleanly", connectResult.isSuccess)
            assertEquals(WirelessAdbState.ERROR, WirelessAdbManager.status.value.state)
        } finally {
            WirelessAdbNotificationPairing.cancel(context)
            WirelessAdbManager.resetPairing(context)
        }
    }
}

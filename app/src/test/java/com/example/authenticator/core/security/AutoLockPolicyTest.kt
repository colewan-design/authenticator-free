package com.example.authenticator.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLockPolicyTest {

    private var elapsed = 1_000_000L
    private val policy = AutoLockPolicy { elapsed }

    @Test
    fun returningBeforeTimeoutKeepsAppUnlocked() {
        policy.onBackground()
        elapsed += 59_999
        assertFalse(policy.shouldLockOnForeground(60_000))
    }

    @Test
    fun returningAfterTimeoutLocks() {
        policy.onBackground()
        elapsed += 60_000
        assertTrue(policy.shouldLockOnForeground(60_000))
    }

    @Test
    fun immediateTimeoutLocksOnBackground() {
        assertTrue(policy.lockImmediatelyOnBackground(0))
        assertFalse(policy.lockImmediatelyOnBackground(30_000))
    }

    @Test
    fun foregroundWithoutBackgroundNeverLocks() {
        assertFalse(policy.shouldLockOnForeground(0))
    }

    @Test
    fun externalFlowGetsAGracePeriod() {
        policy.beginExternalFlow()
        assertFalse("a file picker must not lock the app instantly", policy.lockImmediatelyOnBackground(0))
        policy.onBackground()
        elapsed += 30_000
        assertFalse(policy.shouldLockOnForeground(0))
    }

    @Test
    fun externalFlowGraceIsBounded() {
        policy.beginExternalFlow()
        policy.onBackground()
        elapsed += AutoLockPolicy.EXTERNAL_FLOW_GRACE_MILLIS
        assertTrue(policy.shouldLockOnForeground(0))
    }

    @Test
    fun externalFlowFlagIsClearedAfterReturn() {
        policy.beginExternalFlow()
        policy.onBackground()
        elapsed += 1_000
        policy.shouldLockOnForeground(0)
        // The next ordinary trip to the background uses the normal timeout again.
        assertTrue(policy.lockImmediatelyOnBackground(0))
    }

    @Test
    fun endExternalFlowRestoresNormalBehaviour() {
        policy.beginExternalFlow()
        policy.endExternalFlow()
        assertTrue(policy.lockImmediatelyOnBackground(0))
    }

    @Test
    fun usesMonotonicClockSoWallClockChangesDoNotMatter() {
        // The policy only sees elapsedRealtime; setting the wall clock back has no effect.
        policy.onBackground()
        elapsed += 120_000
        assertTrue(policy.shouldLockOnForeground(60_000))
    }
}

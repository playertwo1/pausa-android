package com.pausa.android.core.domain

import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.SessionStateMachine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStateMachineTest {

    @Test
    fun `happy path transitions are allowed`() {
        assertTrue(SessionStateMachine.canTransition(SessionState.IDLE, SessionState.PREPARING))
        assertTrue(SessionStateMachine.canTransition(SessionState.PREPARING, SessionState.COUNTDOWN))
        assertTrue(SessionStateMachine.canTransition(SessionState.COUNTDOWN, SessionState.RECORDING))
        assertTrue(SessionStateMachine.canTransition(SessionState.RECORDING, SessionState.USER_PAUSED))
        assertTrue(SessionStateMachine.canTransition(SessionState.USER_PAUSED, SessionState.RECORDING))
        assertTrue(SessionStateMachine.canTransition(SessionState.RECORDING, SessionState.FINALIZING))
        assertTrue(SessionStateMachine.canTransition(SessionState.USER_PAUSED, SessionState.FINALIZING))
        assertTrue(SessionStateMachine.canTransition(SessionState.FINALIZING, SessionState.ANALYZING))
        assertTrue(SessionStateMachine.canTransition(SessionState.ANALYZING, SessionState.REVIEW))
        assertTrue(SessionStateMachine.canTransition(SessionState.REVIEW, SessionState.SAVED))
    }

    @Test
    fun `cancel and discard transitions are allowed`() {
        assertTrue(SessionStateMachine.canTransition(SessionState.PREPARING, SessionState.IDLE))
        assertTrue(SessionStateMachine.canTransition(SessionState.COUNTDOWN, SessionState.IDLE))
        assertTrue(SessionStateMachine.canTransition(SessionState.REVIEW, SessionState.DISCARDED))
    }

    @Test
    fun `interruption failure and recovery transitions are allowed`() {
        assertTrue(SessionStateMachine.canTransition(SessionState.RECORDING, SessionState.INTERRUPTED))
        assertTrue(SessionStateMachine.canTransition(SessionState.RECORDING, SessionState.FAILED))
        assertTrue(SessionStateMachine.canTransition(SessionState.USER_PAUSED, SessionState.INTERRUPTED))
        assertTrue(SessionStateMachine.canTransition(SessionState.USER_PAUSED, SessionState.FAILED))
        assertTrue(SessionStateMachine.canTransition(SessionState.FINALIZING, SessionState.INTERRUPTED))
        assertTrue(SessionStateMachine.canTransition(SessionState.FINALIZING, SessionState.FAILED))
        assertTrue(SessionStateMachine.canTransition(SessionState.ANALYZING, SessionState.INTERRUPTED))
        assertTrue(SessionStateMachine.canTransition(SessionState.ANALYZING, SessionState.FAILED))
        assertTrue(SessionStateMachine.canTransition(SessionState.INTERRUPTED, SessionState.RECOVER_OR_DISCARD))
        assertTrue(SessionStateMachine.canTransition(SessionState.FAILED, SessionState.RECOVER_OR_DISCARD))
        assertTrue(SessionStateMachine.canTransition(SessionState.RECOVER_OR_DISCARD, SessionState.ANALYZING))
        assertTrue(SessionStateMachine.canTransition(SessionState.RECOVER_OR_DISCARD, SessionState.DISCARDED))
        assertTrue(SessionStateMachine.canTransition(SessionState.RECOVER_OR_DISCARD, SessionState.IDLE))
    }

    @Test
    fun `invalid transitions are rejected`() {
        assertFalse(SessionStateMachine.canTransition(SessionState.IDLE, SessionState.RECORDING))
        assertFalse(SessionStateMachine.canTransition(SessionState.IDLE, SessionState.ANALYZING))
        assertFalse(SessionStateMachine.canTransition(SessionState.COUNTDOWN, SessionState.SAVED))
        assertFalse(SessionStateMachine.canTransition(SessionState.RECORDING, SessionState.REVIEW))
        assertFalse(SessionStateMachine.canTransition(SessionState.RECORDING, SessionState.SAVED))
        assertFalse(SessionStateMachine.canTransition(SessionState.RECOVER_OR_DISCARD, SessionState.RECORDING))
        assertFalse(SessionStateMachine.canTransition(SessionState.SAVED, SessionState.IDLE))
        assertFalse(SessionStateMachine.canTransition(SessionState.DISCARDED, SessionState.REVIEW))
    }

    @Test
    fun `terminal states have no outgoing transitions`() {
        SessionState.entries.forEach { target ->
            assertFalse(SessionStateMachine.canTransition(SessionState.SAVED, target))
            assertFalse(SessionStateMachine.canTransition(SessionState.DISCARDED, target))
        }
    }
}

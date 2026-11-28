package com.example.muscle3d.domain

/**
 * Lightweight handle for a live 3D rendering session tracked by [Muscle3dSessionCoordinator].
 */
fun interface Managed3dSession {
    fun destroy()
}

/**
 * Guarantees at most one active 3D rendering session at a time (Condition 5).
 *
 * Never throws: if a stale session is still registered when a new one activates, the stale
 * session is destroyed first before registering the new session.
 */
class Muscle3dSessionCoordinator {

    private var activeSession: Managed3dSession? = null

    @Synchronized
    fun activate(session: Managed3dSession) {
        val previous = activeSession
        if (previous != null && previous !== session) {
            activeSession = null
            try {
                previous.destroy()
            } catch (_: Throwable) {
                // Condition 5: guard never throws when cleaning up a stale session
            }
        }
        activeSession = session
    }

    @Synchronized
    fun deactivate(session: Managed3dSession) {
        if (activeSession === session) {
            activeSession = null
        }
    }

    @Synchronized
    fun hasActiveSession(): Boolean = activeSession != null

    @Synchronized
    fun activeSessionOrNull(): Managed3dSession? = activeSession

    companion object {
        val shared: Muscle3dSessionCoordinator = Muscle3dSessionCoordinator()
    }
}

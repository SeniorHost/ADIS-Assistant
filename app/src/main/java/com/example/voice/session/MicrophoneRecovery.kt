package com.example.voice.session

/** Bounded retries, reset only after sustained healthy capture or an explicit new session. */
class MicrophoneRecovery {
    var failures = 0; private set
    private var healthySince: Long? = null
    fun failed(): Long? {
        healthySince = null
        failures++
        return when (failures) { 1 -> 800L; 2 -> 1500L; in 3..5 -> 3000L; else -> null }
    }
    fun audio(now: Long) {
        if (healthySince == null) healthySince = now
        if (now - healthySince!! >= 10000L) failures = 0
    }
    fun reset() { failures = 0; healthySince = null }
}

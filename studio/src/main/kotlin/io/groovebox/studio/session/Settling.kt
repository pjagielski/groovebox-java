package io.groovebox.studio.session

import io.groovebox.studio.knobs.ScriptKnob

/**
 * The knob a hand has let go of, until it has rested a while: only then is the script compiled again,
 * to settle that it makes what is playing already.
 */
class Settling(private val rest: Long = REST_NANOS) {
    private var released: ScriptKnob? = null
    // none until the first frame after it was let go of, as only frames tell the time
    private var due = NOT_YET

    /** A hand has let go of [knob], whatever it let go of before. */
    fun release(knob: ScriptKnob?) {
        released = knob
        due = NOT_YET
    }

    /** There is nothing to settle any more, as the script is evaluated as it is. */
    fun forget() = release(null)

    /** The knob that has rested long enough at [now], told once. */
    fun rested(now: Long): ScriptKnob? {
        val knob = released ?: return null
        if (due == NOT_YET) due = now + rest
        if (now < due) return null
        forget()
        return knob
    }

    private companion object {
        const val REST_NANOS = 400_000_000L
        const val NOT_YET = Long.MIN_VALUE
    }
}

package io.groovebox.studio.session

import io.groovebox.live.LiveJam
import io.groovebox.live.host.Evaluation
import io.groovebox.studio.knobs.ScriptKnob

/** What a [ScriptSession] tells the window, always on the thread the window lives on. */
interface SessionView {
    /** The script was sent to the compiler, as a person asked, and the answer is still to come. */
    fun evaluating()

    /**
     * The answer to the newest request: a jam the engine has taken, [takenNow] or from the next loop,
     * or what is wrong with the script.
     */
    fun evaluated(result: Evaluation, takenNow: Boolean)

    /** A hand let go of [knob], and the script makes what is playing already. */
    fun settled(knob: ScriptKnob)

    /** A knob was turned, and the newest jam, [jam] now, looks otherwise in the score. */
    fun redrawn(jam: LiveJam)

    /** Something went wrong with the engine rather than with the script as it was compiled. */
    fun failed(what: String)
}

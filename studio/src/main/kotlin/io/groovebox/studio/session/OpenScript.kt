package io.groovebox.studio.session

import io.groovebox.studio.knobs.ScriptKnob
import io.groovebox.studio.script.TextTrail

/**
 * The script in the editor as a [ScriptSession] uses it: its text, and the numbers in it that knobs
 * and faders write. It is apart from the editor so that a session can be tested without a window.
 */
interface OpenScript {
    /** The script as it stands. */
    val text: String

    /** Follows the text from as it stands now, so a place in it can be found after it is edited. */
    fun trail(): TextTrail

    /** Writes [number] where the script has the number of [knob]. */
    fun write(knob: ScriptKnob, number: String)

    /** The number of the gain of [track] in the script; if there is none but [add], 1 is written for it. */
    fun gain(track: String, add: Boolean = false): ScriptKnob?

    /** The number of the filter over the mix in the script; if there is none but [add], an open one is written. */
    fun filter(add: Boolean = false): ScriptKnob?

    /** [knob] as the script has it now, or as it was if it is there no more. */
    fun now(knob: ScriptKnob): ScriptKnob

    /** What is written from here on is undone apart from what was written before. */
    fun endOfTurn()
}

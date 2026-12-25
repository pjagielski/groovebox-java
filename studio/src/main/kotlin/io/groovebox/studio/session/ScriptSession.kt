package io.groovebox.studio.session

import io.groovebox.live.LiveJam
import io.groovebox.live.engine.Knob
import io.groovebox.live.engine.KnobTurn
import io.groovebox.live.engine.LiveEngine
import io.groovebox.live.host.Diagnostic
import io.groovebox.live.host.Evaluation
import io.groovebox.live.host.ScriptHost
import io.groovebox.studio.knobs.ScriptKnob
import io.groovebox.studio.knobs.ScriptKnobs
import io.groovebox.studio.mixer.FilterScale
import io.groovebox.studio.score.TrackNotes
import io.groovebox.studio.script.TextTrail
import io.groovebox.studio.session.SentScripts.Sent
import javax.sound.sampled.LineUnavailableException

/**
 * The script as it is played, with no window: it is given to the [host] to compile, and the jam made
 * of it to the [engine]. A knob turned meanwhile goes into the [script] as a number and to the engine
 * as a value, and once the hand has rested the script is compiled again, to settle that the two agree.
 *
 * All of it runs on one thread, the window's. The host answers on its own, so its answers are handed
 * over by [later]. What the window is to show of it is told to the [view].
 */
class ScriptSession(
    private val engine: LiveEngine,
    private val host: ScriptHost,
    private val script: OpenScript,
    private val view: SessionView,
    private val later: (Runnable) -> Unit,
) : AutoCloseable {
    /** The newest jam, shown while nothing plays. */
    var newest = LiveJam.silent()
        private set

    private var evaluations = 0
    // the script as it was last evaluated, but for the numbers knobs have changed since, and those turns
    private var sent = ""
    private val turnsSince = mutableListOf<KnobTurn>()
    private val scripts = SentScripts()
    private val settling = Settling()
    // what was last said to go wrong as the jam played, so it is said once
    private var toldFailure: String? = null

    /** The script whose jam sounds, or null while nothing does. */
    val sounding: Sent? get() = scripts.of(engine.heard())

    /** The new lines of [heard], the first time it is asked for after it began to sound. */
    fun arrived(heard: Sent) = scripts.arrived(heard)

    /** Plays the newest jam, or stops. */
    fun playOrStop() {
        if (engine.playing) return engine.stop()
        toldFailure = null
        // the device may be another program's, or gone
        failureOf(engine::play)?.let { view.failed("Cannot play: $it") }
    }

    /** Evaluates the script as it stands: its jam is heard from the next loop on, or at once if [takeNow]. */
    fun evaluate(takeNow: Boolean) {
        // or the knob would send the same script again, and take the place of this one
        settling.forget()
        view.evaluating()
        send(takeNow, turned = null)
    }

    /**
     * Sends the script to the host. After a knob was [turned] it is only to settle that the script makes
     * what is playing already, and nothing is said of it unless it does not.
     */
    private fun send(takeNow: Boolean, turned: ScriptKnob?) {
        toldFailure = null
        val evaluation = ++evaluations
        // the text the compiler is given: it may be edited before the answer comes
        val written = script.text
        val trail = script.trail()
        sent = written
        turnsSince.clear()
        host.evaluate(written).thenAccept { answer ->
            later { answered(answer, takeNow, evaluation, written, trail, turned) }
        }
    }

    private fun answered(answer: Evaluation, takeNow: Boolean, evaluation: Int, written: String, trail: TextTrail, turned: ScriptKnob?) {
        // the host supersedes old requests itself; this only keeps a late answer from being taken for the newest
        if (evaluation != evaluations || answer is Evaluation.Superseded) return
        // knobs turned while the compiler worked are in the script now, though not in the one it was given
        val evaluated = if (answer !is Evaluation.Success) answer else
            answer.copy(jam = turnsSince.fold(answer.jam) { jam, turn -> turn.on(jam) })
        if (turned != null && evaluated is Evaluation.Success && evaluated.jam == newest) return view.settled(script.now(turned))
        val result = published(evaluated, engine::publish)
        if (result is Evaluation.Success) {
            if (takeNow) engine.takeNow()
            newest = result.jam
            // the jam before it sounds until its loop is over, so both are kept
            scripts.add(Sent(result.jam, trail, written, sent, asked = turned == null), engine.heard())
        }
        view.evaluated(result, takeNow)
    }

    /** Turns [knob] to the number [written]: the engine plays it at once, where a script compiled again would be heard a loop later. */
    fun turn(knob: ScriptKnob, written: String) = turn({ knob }, { written })

    /** Turns the gain of [track] to [written]. A track the script gives none, and so plays at 1, is given one first. */
    fun turnGain(track: String, written: String) = turn({ script.gain(track, add = true) }, { written })

    /** Moves the filter over the mix to [position], which a script with none is given first. */
    fun turnFilter(position: Double) =
        turn({ script.filter(add = position != FilterScale.OFF) }, { it.range.written(position) })

    private fun turn(find: () -> ScriptKnob?, written: (ScriptKnob) -> String) {
        // asked first, as a number found may be one just added
        val settled = script.text == sent
        val knob = find() ?: return
        val number = written(knob)
        val value = ScriptKnobs.number(number) ?: return
        val moved = value.toDouble() != knob.value.toDouble()
        if (moved) script.write(knob, number)
        if (settled) {
            // a number a hand has written is in what was sent as well, as the engine has it already
            scripts.rewritten(sent, script.text)
            sent = script.text
        }
        if (moved) turned(KnobTurn(knob.track, knob.knob, knob.value, value))
    }

    // [turn] was made in the script, and is now in the jams made of it
    private fun turned(turn: KnobTurn) {
        turnsSince += turn
        // the jams the engine has are known by identity, so each is turned once and given back as it is
        val turned = mutableListOf<Pair<LiveJam, LiveJam>>()
        fun of(jam: LiveJam) = turned.firstOrNull { it.first === jam }?.second ?: turn.on(jam).also { turned += jam to it }
        scripts.turn(::of)
        val before = TrackNotes.master(newest)
        newest = of(newest)
        // an effect turned on or off, or a repeat moved, looks otherwise in the score
        if (turn.knob is Knob.Master && TrackNotes.master(newest) != before) view.redrawn(newest)
        engine.turn(::of)
    }

    /** The hand has let go of [knob], if there still is one. */
    fun release(knob: ScriptKnob?) = settling.release(knob)

    /**
     * To be called on every frame, at [now] in nanoseconds. A script whose knob has rested a while is
     * compiled, but not with other changes in it, which wait to be asked for; and what has gone wrong as
     * the jam played is told, once: a param that fails on every beat fails alike.
     */
    fun tick(now: Long) {
        settle(now)
        tellFailure()
    }

    private fun settle(now: Long) {
        val knob = settling.rested(now) ?: return
        // the turns of one go are undone in one go, and the next ones apart from them
        script.endOfTurn()
        if (script.text == sent) send(takeNow = false, turned = knob)
    }

    private fun tellFailure() {
        val failure = engine.failure ?: return
        val dead = engine.live()?.failure()?.isPresent == true
        if (dead) engine.stop()
        val what = if (dead) "The engine failed and has stopped" else "A param failed as the jam played, and its knob stays where it was"
        val told = "$what: ${describe(failure)}"
        if (told == toldFailure) return
        toldFailure = told
        view.failed(told)
    }

    /** Stops, and lets go of the audio device and the compiler. */
    override fun close() {
        engine.close()
        host.close()
    }

    internal companion object {
        /**
         * [evaluation] as it came out once its jam was given to [publish]: a script can compile and
         * run and still make a jam the engine cannot play, a synth it does not have or an effect
         * with nothing to play it, and that is an error in the script like any other.
         */
        fun published(evaluation: Evaluation, publish: (LiveJam) -> Unit): Evaluation {
            if (evaluation !is Evaluation.Success) return evaluation
            return try {
                publish(evaluation.jam)
                evaluation
            } catch (refused: Exception) {
                // the engine's own refusal, or whatever a computed param of the script threw
                Evaluation.Failure(evaluation.warnings + Diagnostic(Diagnostic.Severity.ERROR, describe(refused)), evaluation.timings)
            }
        }

        /** Why [action] could not be done, or null if it was. */
        fun failureOf(action: () -> Unit): String? = try {
            action()
            null
        } catch (failed: Exception) {
            describe(failed)
        }

        // a refusal is written to be read; any other is as good as its kind
        private fun describe(failed: Throwable) = failed.message
            .takeIf { failed is IllegalArgumentException || failed is IllegalStateException || failed is LineUnavailableException }
            ?: "${failed::class.simpleName}: ${failed.message ?: "no message"}"
    }
}

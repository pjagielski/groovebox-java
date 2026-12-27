package io.groovebox.synth;

import io.groovebox.audio.VoiceSource;
import io.groovebox.model.Glide;

import java.util.function.Supplier;

import static io.groovebox.synth.NovasawDsp.Adsr;
import static io.groovebox.synth.NovasawDsp.LowpassFilter;
import static io.groovebox.synth.NovasawDsp.clamp;
import static io.groovebox.synth.NovasawDsp.deterministicPhaseJitter;
import static io.groovebox.synth.NovasawDsp.polyBlepSaw;
import static io.groovebox.synth.NovasawDsp.polyBlepSquare;
import static io.groovebox.synth.NovasawDsp.wrapTwoPi;
import static io.groovebox.synth.NovasawDsp.wrapUnitPhase;

/**
 * One sounding note of the novasaw engine: 7 unison sawtooths, a diode waveshaper and a resonant
 * lowpass, advanced one frame at a time. Two envelopes run side by side: one sets the level, the
 * other opens the filter by {@code filterEnvAmountHz}, so a note can keep sounding after its
 * brightness has gone, which is what makes a pluck rather than just a short note. All the state the old {@code render} loop kept in local
 * variables lives here instead, so the note can be played out over many blocks.
 *
 * <p>The parameters are read from the supplier on every frame rather than captured once. Hand it a
 * fixed value and the note sounds exactly as a rendered sample would; hand it a patch whose
 * parameters a panel is moving, and the filter opens under the finger while the note is held.
 */
public final class NovasawVoice implements VoiceSource {

    static final int UNISON_VOICES = 7;

    /**
     * Where each saw sits in the detune, from one edge to the other, for every count of them. Seven
     * is the shape the patches were written on and is left exactly as it was; the smaller counts are
     * drawn from the same shape and kept symmetric, so turning the voices down narrows the chorus
     * rather than leaning it to one side. One saw sits in the middle and is not detuned at all,
     * which is what a bass wants and what a 303 has.
     */
    private static final double[][] UNISON_OFFSETS = {
            {},
            {0.0},
            {-1.0, 1.0},
            {-1.0, 0.0, 1.0},
            {-1.0, -0.23, 0.23, 1.0},
            {-1.0, -0.58, 0.0, 0.58, 1.0},
            {-1.0, -0.58, -0.23, 0.23, 0.58, 1.0},
            {-1.0, -0.58, -0.23, 0.0, 0.23, 0.58, 1.0},
    };
    // the shaper used to carry the drive's own gain, some five times over at the drive a patch
    // sits at; now that it is levelled, that gain lives here instead
    private static final float MAX_OUTPUT_GAIN = 1.046f;
    /** Loud enough that a sub at 1.0 stands up to the seven saws without swamping them. */
    private static final float SUB_GAIN = 2.2f;
    /** The lowest the filter is asked for, matching the knob and what the filters themselves take. */
    static final float CUTOFF_FLOOR = 40.0f;
    private static final double CENTS_TO_LOG_RATIO = Math.log(2.0) / 1200.0;
    /**
     * How fast a slide gets there, against the time the routing gives it to arrive. A 303 glides
     * through a capacitor, so the pitch closes in on the new note rather than running a straight
     * line to it, and is all but there after three of these, whatever the interval.
     */
    static final double GLIDE_CONSTANTS = 3;
    /** The velocity the accent leaves alone, for a note that comes without one. */
    static final float NEUTRAL_VELOCITY = 0.5f;

    private final Supplier<SynthParams> params;
    private final int midiNote;
    private final int heldFrames;
    private final int sampleRate;
    private final float velocity;
    private final double[] glideFrames;
    private final int[] glideNotes;
    private double glideRate;
    // the glide time the rate was worked out for, so it is worked out again only when turned
    private float glideFor = Float.NaN;
    private int nextGlide;
    private double pitch;
    private double targetPitch;
    private double frequency;
    private final double[] phase = new double[UNISON_VOICES];
    private final double[] driftPhase = new double[UNISON_VOICES];
    private final LowpassFilter filter = new LowpassFilter();
    private final DiodeLadder ladder = new DiodeLadder();
    private final Adsr amplitude = new Adsr();
    private final Adsr filterEnvelope = new Adsr();
    private final float deClickStep;
    private final Ramp detune;
    private final Ramp sub;
    private final Ramp resonance;
    private final Ramp drive;
    private final Ramp outputTrim;
    private final Ramp unisonGain;
    private final LogRamp cutoff;
    private final double[] detuneRatios = new double[UNISON_VOICES];
    private float lastDetune = Float.NaN;
    private int lastVoices;
    private final Ramp secondLevel, secondRate, bandMix, postMix, linearMix;
    private double secondPhase;
    private float filterMix;
    private final float filterMixStep;
    private FilterKind targetFilter;

    private double motionPhase;
    private double subPhase;
    private float deClick;
    private int frame;

    public NovasawVoice(int midiNote, int heldFrames, int sampleRate, Supplier<SynthParams> params) {
        this(midiNote, heldFrames, sampleRate, params, Glide.NONE);
    }

    /**
     * A note that glides as {@code glide} says, its steps counted in frames from the note's start.
     * It is one note all the way: the envelopes run once, over all of {@code heldFrames}, and only
     * the pitch moves.
     */
    public NovasawVoice(int midiNote, int heldFrames, int sampleRate, Supplier<SynthParams> params, Glide glide) {
        this(midiNote, heldFrames, sampleRate, params, glide, NEUTRAL_VELOCITY);
    }

    /**
     * As above, struck at {@code velocity}: what the routing's accent makes of the filter's sweep.
     * The level is the engine's to set, as for every voice.
     */
    public NovasawVoice(int midiNote, int heldFrames, int sampleRate, Supplier<SynthParams> params, Glide glide,
                        float velocity) {
        this.params = params;
        this.velocity = velocity;
        this.midiNote = midiNote;
        this.heldFrames = heldFrames;
        this.sampleRate = sampleRate;
        this.pitch = this.targetPitch = midiNote;
        this.frequency = hertz(midiNote);
        this.glideFrames = glide.steps().stream().mapToDouble(Glide.Step::at).toArray();
        this.glideNotes = glide.steps().stream().mapToInt(Glide.Step::midiNote).toArray();
        this.deClickStep = (float) (1.0 / (0.006 * sampleRate));
        SynthParams initial = params.get();
        int shortRamp = Math.max(1, Math.round(sampleRate * 0.005f));
        int longRamp = Math.max(1, Math.round(sampleRate * 0.010f));
        detune = new Ramp(initial.detuneCents(), longRamp);
        sub = new Ramp(initial.subLevel(), shortRamp);
        resonance = new Ramp(initial.resonance(), longRamp);
        drive = new Ramp(initial.drive(), shortRamp);
        outputTrim = new Ramp(initial.outputTrim(), shortRamp);
        unisonGain = new Ramp(initial.oscillatorGain(), longRamp);
        cutoff = new LogRamp(initial.cutoffHz(), longRamp);
        secondLevel = new Ramp(initial.routing().level(), shortRamp);
        secondRate = new Ramp(secondIncrement(initial.routing().interval()), longRamp);
        linearMix = new Ramp(initial.routing().curve() == SynthRouting.Curve.LINEAR ? 1 : 0, shortRamp);
        bandMix = new Ramp(initial.filter() == FilterKind.BAND_PASS ? 1 : 0, shortRamp);
        postMix = new Ramp(initial.routing().drive() == SynthRouting.Drive.POST ? 1 : 0, shortRamp);
        targetFilter = initial.filter();
        filterMix = targetFilter == FilterKind.LADDER ? 1.0f : 0.0f;
        filterMixStep = 1.0f / Math.max(1, Math.round(sampleRate * 0.008f));
        // spread across the cycle by however many are going to be used, not by however many there
        // could be: at three saws, dividing by seven left all three inside the first third of it,
        // so their steps nearly coincided and what should be a chorus came out as one hard edge
        int spread = Math.max(1, Math.min(UNISON_VOICES, params.get().oscillators()));
        for (int unison = 0; unison < UNISON_VOICES; unison++) {
            double evenPhase = (double) (unison % spread) / spread;
            phase[unison] = wrapUnitPhase(evenPhase + deterministicPhaseJitter(midiNote, unison, heldFrames) * 0.19);
            driftPhase[unison] = deterministicPhaseJitter(midiNote + 17, unison, heldFrames) * 2.0 * Math.PI;
        }
        this.motionPhase = deterministicPhaseJitter(midiNote, UNISON_VOICES, heldFrames) * 2.0 * Math.PI;
    }

    private static final double[] INTERVALS = new double[49];
    static {
        for (int i = 0; i < INTERVALS.length; i++) INTERVALS[i] = Math.pow(2, (i - 24) / 12.0);
    }

    private static double hertz(double midiNote) {
        return 440.0 * Math.pow(2.0, (midiNote - 69) / 12.0);
    }

    /** Moves the pitch a frame's worth towards the note it is gliding to, taking up a new one when it is due. */
    private void glide(float glideSeconds) {
        while (nextGlide < glideFrames.length && frame >= glideFrames[nextGlide]) {
            targetPitch = glideNotes[nextGlide++];
        }
        if (pitch != targetPitch) {
            if (glideSeconds != glideFor) {
                glideFor = glideSeconds;
                glideRate = 1.0 - Math.exp(-GLIDE_CONSTANTS / (glideSeconds * (double) sampleRate));
            }
            pitch += (targetPitch - pitch) * glideRate;
            // a thousandth of a cent: close enough to call it there and stop working out powers
            if (Math.abs(targetPitch - pitch) < 1e-5) {
                pitch = targetPitch;
            }
            frequency = hertz(pitch);
        }
    }

    private float secondIncrement(int interval) {
        return (float) Math.min(.49, frequency * INTERVALS[interval + 24] / sampleRate);
    }

    @Override
    public float next() {
        SynthParams current = params.get();
        glide(current.routing().glideSeconds());
        float detuneCents = detune.next(current.detuneCents());
        float subLevel = sub.next(current.subLevel());
        float resonanceValue = resonance.next(current.resonance());
        float driveValue = drive.next(current.drive());
        float trimValue = outputTrim.next(current.outputTrim());
        float gainValue = unisonGain.next(current.oscillatorGain());
        float cutoffValue = cutoff.next(current.cutoffHz());
        if (Float.compare(lastDetune, detuneCents) != 0 || lastVoices != current.oscillators()) {
            lastDetune = detuneCents;
            lastVoices = current.oscillators();
            double[] offsets = UNISON_OFFSETS[current.oscillators()];
            for (int i = 0; i < offsets.length; i++) {
                detuneRatios[i] = Math.pow(2.0, offsets[i] * detuneCents / 1200.0);
            }
        }
        float envelope = amplitude.next(frame, heldFrames, current.attackSeconds(), current.decaySeconds(),
                current.sustainLevel(), current.releaseSeconds(), sampleRate);
        SynthRouting routing = current.routing();
        int filterFrames = Math.max(1, Math.round(heldFrames * routing.filterGate()));
        float filterLevel = filterEnvelope.next(frame, filterFrames, current.filterAttackSeconds(),
                current.filterDecaySeconds(), current.filterSustainLevel(), current.filterReleaseSeconds(),
                sampleRate);
        float linear = linearMix.next(routing.curve() == SynthRouting.Curve.LINEAR ? 1 : 0);
        if (linear > 0) {
            float sweep = linearEnvelope(frame, filterFrames, sampleRate, current);
            filterLevel += linear * (sweep - filterLevel);
        }
        deClick = Math.min(1.0f, deClick + deClickStep);

        double vibrato = current.vibratoCents() == 0.0f ? 0.0
                : Math.sin(motionPhase) * current.vibratoCents();
        double vibratoRatio = vibrato == 0.0 ? 1.0 : Math.exp(vibrato * CENTS_TO_LOG_RATIO);
        motionPhase = wrapTwoPi(motionPhase + 2.0 * Math.PI * current.motionRateHz() / sampleRate);

        float mono = 0.0f;
        int voices = current.oscillators();
        for (int unison = 0; unison < voices; unison++) {
            double driftCents = current.motion() == 0.0f ? 0.0
                    : Math.sin(driftPhase[unison]) * current.motion() * 0.55;
            double driftRatio = driftRatio(driftCents);
            float phaseIncrement = (float) (frequency * detuneRatios[unison] * vibratoRatio * driftRatio / sampleRate);
            mono += switch (current.waveform()) {
                case SAW -> polyBlepSaw((float) phase[unison], phaseIncrement);
                case SQUARE -> polyBlepSquare((float) phase[unison], phaseIncrement);
                case SINE -> (float) Math.sin(2.0 * Math.PI * phase[unison]);
            };

            phase[unison] += phaseIncrement;
            if (phase[unison] >= 1.0) {
                phase[unison] -= Math.floor(phase[unison]);
            }
            driftPhase[unison] =
                    wrapTwoPi(driftPhase[unison] + 2.0 * Math.PI * (0.035 + 0.011 * unison) / sampleRate);
        }

        float second = secondLevel.next(routing.level());
        float increment = secondRate.next(secondIncrement(routing.interval()));
        if (second > 0) {
            mono += second * polyBlepSaw((float) secondPhase, increment);
            secondPhase = wrapUnitPhase(secondPhase + increment);
        }
        if (subLevel > 0) {
            // a sine an octave down, under the saws and through the same filter and drive: what
            // gives a bass line its fundamental, since detuned saws alone come out thin
            mono += (float) Math.sin(subPhase) * subLevel * SUB_GAIN;
        }
        subPhase = wrapTwoPi(subPhase + Math.PI * frequency / sampleRate);

        float voiceSample = mono * current.waveform().level() * envelope * deClick;
        float input = voiceSample * gainValue * 0.55f;
        float post = postMix.next(routing.drive() == SynthRouting.Drive.POST ? 1 : 0);
        float band = bandMix.next(current.filter() == FilterKind.BAND_PASS ? 1 : 0);
        float shaped = input;
        if (post < 1) {
            float pre = current.shape().levelled(input, driveValue) * MAX_OUTPUT_GAIN * trimValue;
            shaped = pre + post * (input - pre);
        }
        float dynamicCutoff = clamp(
                cutoffValue + filterLevel * current.filterEnvAmountHz() * routing.accentScale(velocity)
                        + (float) (pitch - 60) * current.keyTrackHzPerSemitone(),
                // forty, which is where the knob's bottom is and where both filters will go. It
                // used to stop at eighty, so the knob's whole bottom octave did the same thing and
                // a bass note could never be shut out - eighty hertz is a bass note.
                CUTOFF_FLOOR, 18000.0f);
        frame++;
        if (current.filter() != targetFilter) {
            targetFilter = current.filter();
            if (filterMix == 0.0f && targetFilter == FilterKind.LADDER) {
                ladder.reset();
            } else if (filterMix == 1.0f && targetFilter != FilterKind.LADDER) {
                filter.reset();
            }
        }
        filterMix = clamp(filterMix + (targetFilter == FilterKind.LADDER ? filterMixStep : -filterMixStep), 0, 1);
        float filtered;
        if (filterMix == 0.0f) {
            filtered = filter.process(shaped, dynamicCutoff, resonanceValue, sampleRate, band);
        } else if (filterMix == 1.0f) {
            filtered = ladder.process(shaped, dynamicCutoff, resonanceValue, sampleRate);
        } else {
            float twoPole = filter.process(shaped, dynamicCutoff, resonanceValue, sampleRate, band);
            float fourPole = ladder.process(shaped, dynamicCutoff, resonanceValue, sampleRate);
            filtered = twoPole + (fourPole - twoPole) * filterMix;
        }
        if (post > 0) {
            // A narrow pass band leaves little signal to clip. Give the post-filter drive more range.
            float clipped = current.shape().levelled(filtered * (1 + 4 * driveValue), driveValue)
                    * MAX_OUTPUT_GAIN * trimValue;
            filtered += post * (clipped - filtered);
        }
        if (routing.release() == SynthRouting.Release.FADE) {
            int fade = Math.max(1, Math.min(heldFrames / 4, Math.round(current.releaseSeconds() * sampleRate)));
            filtered *= clamp((heldFrames - frame) / (float) fade, 0, 1);
        }
        return filtered / (1.0f + resonanceValue * 0.38f);
    }

    @Override
    public boolean finished() {
        if (frame >= heldFrames && params.get().routing().release() == SynthRouting.Release.FADE) return true;
        return frame > heldFrames && (amplitude.finished()
                || frame - heldFrames >= releaseFrames(params.get(), sampleRate));
    }

    /** A safety limit for the release tail; ordinary voices end at the envelope's silence threshold. */
    static int releaseFrames(SynthParams params, int sampleRate) {
        if (params.routing().release() == SynthRouting.Release.FADE) return 0;
        return Math.max(1, (int) Math.ceil(Math.max(0.001f, params.releaseSeconds()) * sampleRate * 4));
    }

    private static float linearEnvelope(int frame, int gate, int rate, SynthParams p) {
        // A short gate can close during attack. Release starts at the height the sweep actually reached.
        float time = Math.min(frame, gate) / (float) rate;
        float attack = p.filterAttackSeconds();
        float level = time < attack ? time / attack : 1 - (1 - p.filterSustainLevel())
                * Math.min(1, (time - attack) / Math.max(.001f, p.filterDecaySeconds()));
        if (frame <= gate) return level;
        return level * Math.max(0, 1 - (frame - gate) / Math.max(1, p.filterReleaseSeconds() * rate));
    }

    static double driftRatio(double cents) {
        double x = cents * CENTS_TO_LOG_RATIO;
        return 1.0 + x + 0.5 * x * x;
    }

    private static final class Ramp {
        private final int frames;
        private float value;
        private float target;
        private float step;
        private int remaining;

        Ramp(float initial, int frames) {
            value = target = initial;
            this.frames = frames;
        }

        float next(float nextTarget) {
            if (Float.compare(target, nextTarget) != 0) {
                target = nextTarget;
                remaining = frames;
                step = (target - value) / frames;
            }
            if (remaining > 0) {
                value += step;
                if (--remaining == 0) value = target;
            }
            return value;
        }
    }

    private static final class LogRamp {
        private final int frames;
        private float value;
        private float target;
        private double ratio = 1.0;
        private int remaining;

        LogRamp(float initial, int frames) {
            value = target = initial;
            this.frames = frames;
        }

        float next(float nextTarget) {
            if (Float.compare(target, nextTarget) != 0) {
                target = nextTarget;
                remaining = frames;
                ratio = Math.pow(target / value, 1.0 / frames);
            }
            if (remaining > 0) {
                value *= ratio;
                if (--remaining == 0) value = target;
            }
            return value;
        }
    }
}

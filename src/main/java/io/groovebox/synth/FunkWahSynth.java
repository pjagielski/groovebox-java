package io.groovebox.synth;

/** Two saws a fourth apart, with the filter closing halfway through each note. */
public final class FunkWahSynth extends NovasawSynth {
    public FunkWahSynth() {
        super(SynthParams.of(.3f, .7f, .5f, .025f, 0, 0, 0, 0, 0,
                        66, .95f, 2200, 4, .5f, .7f, 1, .5f, 2, .948f)
                .withVoices(1).withFilter(FilterKind.BAND_PASS).withShape(Saturation.HARD)
                .withRouting(new SynthRouting(-5, 1, .5f, SynthRouting.Drive.POST, SynthRouting.Release.FADE,
                        SynthRouting.Curve.LINEAR)));
    }
}

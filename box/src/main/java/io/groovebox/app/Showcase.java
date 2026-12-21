package io.groovebox.app;

import io.groovebox.session.Session;

/** The score for a live performance of DemoJam. All times are beats from the start of playback. */
record Showcase(double beat) {
    static final int LEAD = 1, PAD = 2, BASS = 3;
    static final int LENGTH = 88;

    enum Cue {
        DRUMS(0, "Start with the drums"),
        BASS_IN(4, "Bring in the bass"),
        PAD_IN(8, "Layer the chords"),
        LEAD_IN(12, "Add the lead"),
        SYNTH(16, "Sweep the lead filter"),
        XY(32, "Move the filter and dub together"),
        STUTTER(40, "Freeze a slice of the mix"),
        SCATTER(42, "Scatter repeats across the beat"),
        SCOPE(48, "Watch the stereo mix change"),
        ENGINE(64, "Trace the mix to Java Sound"),
        JAVA(74, "Inside the Java render loop"),
        MIX(80, "Hear the full mix"),
        END(LENGTH, "");

        final int start;
        final String caption;

        Cue(int start, String caption) {
            this.start = start;
            this.caption = caption;
        }
    }

    private static final Cue[] CUES = Cue.values();

    Cue cue() {
        Cue current = Cue.DRUMS;
        for (Cue next : CUES) {
            if (next.start > beat) break;
            current = next;
        }
        return current;
    }

    // Work out the whole mix from the playhead. A late JavaFX pulse must never miss a track.
    void mix(Session session) {
        mute(session, BASS, beat < Cue.BASS_IN.start);
        mute(session, PAD, beat < Cue.PAD_IN.start);
        mute(session, LEAD, beat < Cue.LEAD_IN.start);
        float volume = (float) Math.clamp((LENGTH - beat) / 2, 0, 1);
        if (volume != session.masterGain()) session.setMasterGain(volume);
    }

    private static void mute(Session session, int track, boolean muted) {
        if (session.tracks().get(track).muted() != muted) session.setMuted(track, muted);
    }

    /** A smooth excursion and return, zero at both ends of a phrase. */
    double sweep() {
        var cue = cue();
        int end = switch (cue) {
            case SYNTH -> Cue.XY.start;
            case XY -> Cue.STUTTER.start;
            case SCOPE -> Cue.ENGINE.start;
            default -> cue.start;
        };
        if (end == cue.start) return 0;
        double phase = (beat - cue.start) / (end - cue.start);
        return (1 - Math.cos(2 * Math.PI * phase)) / 2;
    }
}

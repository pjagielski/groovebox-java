package io.groovebox.session;

/**
 * A jam as the engine page shows it: its tracks as lanes, which of them are heard, the master
 * mute, and a mute button for each lane. The box's {@link Session} is one; the live-coding studio
 * has its own, so the same page can draw either.
 */
public interface EngineSource {
    /**
     * Something that changes, by identity, whenever the lanes may have: the box gives the jam it
     * publishes, so the page reads the lanes again only when there is a new one.
     */
    Object revision();

    /** How many lanes there are, one for each track. */
    int lanes();

    /** The name a lane is labelled with. */
    String laneName(int lane);

    /** How many of the engine's channels a lane renders on: one for each drum row, one otherwise. */
    int laneChannels(int lane);

    /** Whether a lane's own mute is on, whatever a solo elsewhere does to it. */
    boolean muted(int lane);

    /** Whether a lane reaches the master, after its mute and the solos. */
    boolean heard(int lane);

    /** Mutes or unmutes a lane, heard at once. */
    void setMuted(int lane, boolean muted);

    /** Whether the whole master is muted. */
    boolean masterMuted();
}

package io.groovebox.audio;

import io.groovebox.model.Drum;
import io.groovebox.model.Envelope;
import io.groovebox.model.Glide;
import io.groovebox.model.LoopTrack;
import io.groovebox.model.MelodyTrack;
import io.groovebox.model.MixGain;
import io.groovebox.model.Step;
import io.groovebox.model.Note;
import io.groovebox.model.PatternCompiler;
import io.groovebox.model.Slides;
import io.groovebox.model.Song;
import io.groovebox.model.Track;
import io.groovebox.model.Voice;
import io.groovebox.synth.AnthemLeadSynth;
import io.groovebox.synth.LivePitchSynth;
import io.groovebox.synth.PitchSynth;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

public final class AudioEngine {
    public static final int DEFAULT_SAMPLE_RATE = 44_100;
    public static final int DEFAULT_BLOCK_SIZE = 512;
    public static final int DEFAULT_MAX_VOICES = 32;
    public static final OutputBuffer DEFAULT_OUTPUT_BUFFER = OutputBuffer.EIGHT_BLOCKS;

    private static final int CHANNELS = 2;
    private static final PitchSynth DEFAULT_SYNTH = new AnthemLeadSynth()::render;
    // renders the notes of a jam's loop before the loop is due, for every live session: one thread,
    // below the audio thread, as what it does can wait and the audio cannot
    private static final Executor PREPARING = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("synth-prepare").daemon().priority(Thread.MIN_PRIORITY).factory());

    private volatile SampleBank samples;
    private final int sampleRate;
    private final int blockSize;
    private final int maxVoices;
    // the line play() is writing to, so that heardNanos() can tell another thread how far it has got
    private volatile SourceDataLine playing;
    private volatile long heardFrames;
    // where every block a live session sends to the device is also written; null for nowhere
    private volatile WavTape tape;

    public AudioEngine(SampleBank samples) {
        this(samples, DEFAULT_SAMPLE_RATE, DEFAULT_BLOCK_SIZE, DEFAULT_MAX_VOICES);
    }

    /**
     * Keeps what the live sessions play on {@code next} from the next block on, the jam and the
     * sounds heard while it is stopped alike; null stops keeping it. The tape is the caller's to
     * close.
     */
    public void recordTo(WavTape next) {
        tape = next;
    }

    /** Publishes a complete drum kit; notes already sounding keep the samples they started with. */
    public void setSampleBank(SampleBank next) {
        samples = Objects.requireNonNull(next, "samples");
    }

    public AudioEngine(SampleBank samples, int sampleRate, int blockSize, int maxVoices) {
        if (sampleRate <= 0 || blockSize <= 0 || maxVoices <= 0) {
            throw new IllegalArgumentException("Audio configuration values must be positive");
        }
        this.samples = samples;
        this.sampleRate = sampleRate;
        this.blockSize = blockSize;
        this.maxVoices = maxVoices;
    }

    public RenderedAudio render(Song song, int loops) {
        RenderSession session = session(song, loops, DEFAULT_SYNTH);
        if (session.totalFrames > Integer.MAX_VALUE / CHANNELS) {
            throw new IllegalArgumentException("Render is too long to keep in memory");
        }

        float[] rendered = new float[(int) session.totalFrames * CHANNELS];
        float[] block = new float[blockSize * CHANNELS];
        int destination = 0;
        while (session.hasMore()) {
            int frames = session.renderNext(block);
            int sampleCount = frames * CHANNELS;
            System.arraycopy(block, 0, rendered, destination, sampleCount);
            destination += sampleCount;
        }
        return new RenderedAudio(sampleRate, rendered);
    }

    public void writeWav(Song song, int loops, Path destination) throws IOException {
        RenderSession session = session(song, loops, DEFAULT_SYNTH);
        float[] mix = new float[blockSize * CHANNELS];
        byte[] pcm = new byte[blockSize * CHANNELS * 2];
        try (var output = WavFileOutput.open(destination, sampleRate, session.totalFrames)) {
            while (session.hasMore()) {
                int frames = session.renderNext(mix);
                int bytes = encodePcm16(mix, frames, pcm);
                output.write(pcm, bytes);
            }
        }
    }

    public void play(Song song, int loops) throws LineUnavailableException {
        play(song, loops, DEFAULT_SYNTH);
    }

    public void play(Song song, int loops, PitchSynth synth) throws LineUnavailableException {
        play(session(song, loops, synth));
    }

    public void play(List<Note> notes, double bpm, double patternLengthBeats, int loops)
            throws LineUnavailableException {
        play(notes, bpm, patternLengthBeats, loops, DEFAULT_SYNTH);
    }

    public void play(List<Note> notes, double bpm, double patternLengthBeats, int loops, PitchSynth synth)
            throws LineUnavailableException {
        var hits = Slides.of(notes).stream()
                .map(played -> new RenderNote(played.note(), played.note().velocity(), played.glide())).toList();
        play(session(hits, bpm, patternLengthBeats, loops, synth));
    }

    private void play(RenderSession session) throws LineUnavailableException {
        float[] mix = new float[blockSize * CHANNELS];
        byte[] pcm = new byte[blockSize * CHANNELS * 2];
        AudioFormat format = new AudioFormat(sampleRate, 16, CHANNELS, true, false);

        try (SourceDataLine line = outputLine(format)) {
            line.open(format, blockSize * CHANNELS * 2 * 4);
            line.start();
            playing = line;
            try {
                while (session.hasMore()) {
                    int frames = session.renderNext(mix);
                    int bytes = encodePcm16(mix, frames, pcm);
                    writeFully(line, pcm, bytes);
                }
                line.drain();
            } finally {
                heardFrames = line.getLongFramePosition();
                playing = null;
            }
        }
    }

    /**
     * The line to the default audio device. A machine with no output at all is told from a busy one
     * by an {@link IllegalArgumentException}, which nobody who opens a device expects: here both
     * are a line that is unavailable, so the box opens without sound and Play says why.
     */
    static SourceDataLine outputLine(AudioFormat format) throws LineUnavailableException {
        try {
            return AudioSystem.getSourceDataLine(format);
        } catch (IllegalArgumentException none) {
            var unavailable = new LineUnavailableException("No audio output plays " + format);
            unavailable.initCause(none);
            throw unavailable;
        }
    }

    /**
     * The thread that renders a session for the device, ahead of every other in the JVM: a block
     * late is a hole in the sound, and nothing else here has a deadline. At the usual priority it
     * waited its turn behind the JIT's threads and the collector's while the studio compiled a
     * script, up to 45 ms at a time and often enough to run the device dry.
     */
    static Thread audioThread(Runnable render) {
        return Thread.ofPlatform().name("live-render").daemon().priority(Thread.MAX_PRIORITY).unstarted(render);
    }

    /**
     * How much of what {@link #play} is playing has been heard so far, in nanoseconds of audio: the
     * clock for a MIDI player that has to keep in time with it. 0 until playback starts.
     */
    public long heardNanos() {
        SourceDataLine line = playing;
        long frames = line != null ? line.getLongFramePosition() : heardFrames;
        return frames * 1_000_000_000L / sampleRate;
    }

    /**
     * Plays a jam that can change while it plays. Each loop is compiled from whatever {@code jam}
     * returns just before that loop starts - song and synth alike - so edits land on the next loop
     * boundary, with the same sample accuracy as {@link #play}. The song's tempo and loop length are
     * read every block and taken up at once, in the loop that is playing. When {@code externalMelody} is not
     * null, the melody's notes go there instead of through the synth, each one sent when the audio
     * device reaches its frame, less {@link LiveSession#setExternalLatencyMillis the synth's latency},
     * so an external synth stays in time with the drums.
     */
    public LiveSession playLive(Supplier<Jam> jam, NoteListener externalMelody)
            throws LineUnavailableException {
        return playLive(jam, externalMelody, DEFAULT_OUTPUT_BUFFER);
    }

    /** Plays live with the requested output buffer capacity. The device may grant a different size. */
    public LiveSession playLive(Supplier<Jam> jam, NoteListener externalMelody, OutputBuffer outputBuffer)
            throws LineUnavailableException {
        return new LiveSession(jam, externalMelody, true, outputBuffer);
    }

    /**
     * Sixteen bits, little-endian. The clamp is the last resort it has always been; what keeps the
     * mix off it on the live path is {@link Limiter}, which runs before this.
     */
    static int encodePcm16(float[] mix, int frames, byte[] pcm) {
        int samplesToEncode = frames * CHANNELS;
        for (int i = 0; i < samplesToEncode; i++) {
            float clipped = Math.max(-1.0f, Math.min(1.0f, mix[i]));
            int value = Math.round(clipped * 32767.0f);
            pcm[i * 2] = (byte) (value & 0xff);
            pcm[i * 2 + 1] = (byte) ((value >>> 8) & 0xff);
        }
        return samplesToEncode * 2;
    }

    private static void writeFully(SourceDataLine line, byte[] pcm, int bytes) {
        int written = 0;
        while (written < bytes) {
            int count = line.write(pcm, written, bytes - written);
            if (count <= 0) {
                throw new IllegalStateException("Audio line stopped while writing");
            }
            written += count;
        }
    }

    private RenderSession session(Song song, int loops, PitchSynth synth) {
        // Audio amplitude can exceed unity even when the note's velocity is already at its maximum.
        List<List<Note>> parts = PatternCompiler.compileByTrack(song);
        List<RenderNote> notes = new ArrayList<>();
        for (int track = 0; track < parts.size(); track++) {
            float gain = song.tracks().get(track).gain();
            for (Slides.Played played : Slides.of(parts.get(track))) {
                notes.add(new RenderNote(played.note(), played.note().velocity() * gain, played.glide()));
            }
        }
        notes.sort(Comparator.comparingDouble(hit -> hit.note().beat()));
        return session(notes, song.bpm(), PatternCompiler.totalBeats(song), loops, synth);
    }

    private RenderSession session(
            List<RenderNote> notes, double bpm, double patternLengthBeats, int loops, PitchSynth synth) {
        if (loops <= 0) {
            throw new IllegalArgumentException("Loops must be positive");
        }
        if (patternLengthBeats <= 0.0) {
            throw new IllegalArgumentException("Pattern length must be positive");
        }
        return new RenderSession(notes, bpm, patternLengthBeats, loops, synth);
    }

    private record RenderNote(Note note, float amplitude, Glide glide) {
    }

    private final class RenderSession {
        private final BarHit[] barHits;
        private final VoiceSlot[] voices;
        private final Transport transport;
        private final PitchSynth synth;
        private final Map<SynthKey, Sample> synthCache = new HashMap<>();
        private final Map<ShapeKey, Sample> shapeCache = new HashMap<>();
        private final double patternLengthBeats;
        private final int loops;
        private final long totalFrames;
        private int nextLoop;
        private int nextHit;
        private long position;

        private RenderSession(
                List<RenderNote> notes, double bpm, double patternLengthBeats, int loops, PitchSynth synth) {
            this.transport = new Transport(bpm, sampleRate);
            this.synth = synth;
            this.patternLengthBeats = patternLengthBeats;
            this.loops = loops;
            this.barHits = notes.stream()
                    .map(hit -> new BarHit(hit.note().beat(), sampleFor(hit.note(), hit.glide()), hit.amplitude()))
                    .toArray(BarHit[]::new);
            totalFrames = transport.frameAtBeat(loops * patternLengthBeats);
            voices = new VoiceSlot[maxVoices];
            for (int i = 0; i < voices.length; i++) {
                voices[i] = new VoiceSlot();
            }
        }

        private Sample sampleFor(Note note, Glide glide) {
            return switch (note.voice()) {
                case Drum drum -> drumSample(drum, note, transport, shapeCache);
                case Voice.Pitch pitch -> {
                    int frameCount = (int) transport.frameAtBeat(note.durationBeats());
                    Glide frames = glide.measured(transport::frameAtBeat);
                    yield synthCache.computeIfAbsent(new SynthKey(pitch.midiNote(), frameCount, frames),
                            key -> synth.render(key.midiNote(), key.frameCount(), sampleRate, key.glide()));
                }
            };
        }

        private boolean hasMore() {
            return position < totalFrames;
        }

        private int renderNext(float[] mix) {
            Arrays.fill(mix, 0.0f);
            int frames = (int) Math.min(blockSize, totalFrames - position);
            long blockEnd = position + frames;
            long segmentStart = position;

            while (hasNextEvent() && nextEventFrame() < blockEnd) {
                long eventFrame = nextEventFrame();
                renderVoices(voices, mix, null, position, segmentStart, eventFrame);
                do {
                    BarHit hit = barHits[nextHit];
                    allocateVoice(voices, eventFrame).trigger(hit.sample, eventFrame, hit.velocity);
                    advanceEvent();
                } while (hasNextEvent() && nextEventFrame() == eventFrame);
                segmentStart = eventFrame;
            }
            renderVoices(voices, mix, null, position, segmentStart, blockEnd);
            position = blockEnd;
            return frames;
        }

        private boolean hasNextEvent() {
            return barHits.length > 0 && nextLoop < loops;
        }

        private long nextEventFrame() {
            double absoluteBeat = nextLoop * patternLengthBeats + barHits[nextHit].beat;
            return transport.frameAtBeat(absoluteBeat);
        }

        private void advanceEvent() {
            nextHit++;
            if (nextHit == barHits.length) {
                nextHit = 0;
                nextLoop++;
            }
        }

    }

    /**
     * Each voice into the mix, or into its synth's own bus when it has one, so that synth's effects
     * can be put across its voices alone. With {@code gains}, each voice is played at its track's
     * gain as it stands in this block.
     */
    private static void renderVoices(VoiceSlot[] voices, float[] mix, TrackGains gains,
                                     long blockStart, long fromFrame, long toFrame) {
        renderVoices(voices, mix, gains, blockStart, fromFrame, toFrame, null, null);
    }

    private static void renderVoices(VoiceSlot[] voices, float[] mix, TrackGains gains,
                                     long blockStart, long fromFrame, long toFrame, LevelMeters meters,
                                     LevelMeters heard) {
        for (VoiceSlot voice : voices) {
            if (voice.active) {
                voice.meter = meters;
                // one with a channel is heard as it leaves the channel
                voice.heard = voice.out == null ? heard : null;
                voice.render(voice.out != null ? voice.out : mix, gains, blockStart, fromFrame, toFrame);
            }
        }
    }

    private static VoiceSlot allocateVoice(VoiceSlot[] voices, long atFrame) {
        VoiceSlot shortest = voices[0];
        for (VoiceSlot voice : voices) {
            if (!voice.active) {
                return voice;
            }
            if (voice.remainingFrames(atFrame) < shortest.remainingFrames(atFrame)) {
                shortest = voice;
            }
        }
        return shortest;
    }

    LiveRenderer liveRenderer(Supplier<Jam> jams, boolean externalMelody) {
        return new LiveRenderer(jams, externalMelody, true);
    }

    // what a LiveRenderer's scheduling can be
    private static final int STOPPED = 0;
    private static final int STARTING = 1;
    private static final int PLAYING = 2;

    LiveRenderer idleRenderer(Supplier<Jam> jams) {
        return new LiveRenderer(jams, false, false);
    }

    /**
     * A session that plays no loop: it renders silence, and sounds only what is
     * {@link LiveSession#audition auditioned} through it. It is what a key pressed on the piano
     * roll plays through while the jam is stopped, so a note can be heard before it is written.
     */
    public LiveSession openIdle(Supplier<Jam> jam) throws LineUnavailableException {
        return openIdle(jam, DEFAULT_OUTPUT_BUFFER);
    }

    /** Opens an audition session with the requested output buffer capacity. */
    public LiveSession openIdle(Supplier<Jam> jam, OutputBuffer outputBuffer) throws LineUnavailableException {
        return new LiveSession(jam, null, false, outputBuffer);
    }

    /**
     * An idle session that can later {@link LiveSession#start start} the jam itself, its external
     * synth's notes going to {@code externalMelody}: the device is opened now, so that Play is
     * heard at once. On Windows a line takes a third of a second after it starts before it plays
     * anything, however small its buffer.
     */
    public LiveSession openIdle(Supplier<Jam> jam, NoteListener externalMelody, OutputBuffer outputBuffer)
            throws LineUnavailableException {
        return new LiveSession(jam, externalMelody, false, outputBuffer);
    }

    /**
     * What is audible right now: the song of the loop being heard, how far into that loop, and the
     * tempo it is playing at — which can be newer than the song's own, as a tempo is taken up at once.
     */
    public record Position(Song song, double beat, double lengthBeats, double bpm) {
    }

    /** The output line's buffer capacity, estimated fill, and time to prepare the latest block. */
    public record AudioDiagnostics(int bufferFrames, double bufferMillis, double queuedMillis,
                                   double renderMillis) {
    }

    /** Buffer sizes the live engine can request, in render blocks. */
    public enum OutputBuffer {
        TWO_BLOCKS(2), FOUR_BLOCKS(4), EIGHT_BLOCKS(8);

        private final int blocks;

        OutputBuffer(int blocks) {
            this.blocks = blocks;
        }

        public int blocks() {
            return blocks;
        }
    }

    /**
     * One loop's worth of what to play live: the song, the synth each of its tracks is played by,
     * and the MIDI channel each is sent to instead, in the same order. A drum track's synth plays
     * nothing, as its notes are samples. A live synth is known by its identity: the same one from
     * jam to jam keeps its channel and its effects' tails, a new one gets a channel of its own.
     *
     * <p>A track's melody goes to an external synth when it has a channel, counting from 0 as MIDI
     * messages do, and the session has somewhere to send it; {@link #HERE} plays it here. Its
     * notes are routed as a loop is queued, so a track sent out or brought back is heard so from
     * the next loop on.
     *
     * <p>{@code fills} are the repeats over the whole mix that come round with its loop.
     */
    public record Jam(Song song, List<PitchSynth> synths, List<Integer> channels, float masterGain, Fills fills) {

        public Jam(Song song, List<PitchSynth> synths, List<Integer> channels, float masterGain) {
            this(song, synths, channels, masterGain, Fills.NONE);
        }

        public Jam(Song song, List<PitchSynth> synths, List<Integer> channels) {
            this(song, synths, channels, 1);
        }

        /** The channel of a track played here rather than sent out. */
        public static final int HERE = -1;

        public Jam {
            MixGain.requireValid(masterGain);
            Objects.requireNonNull(song, "song");
            Objects.requireNonNull(fills, "fills");
            synths = List.copyOf(synths);
            channels = List.copyOf(channels);
            if (synths.isEmpty() || channels.isEmpty()) {
                throw new IllegalArgumentException("A jam needs a synth and a channel");
            }
            for (int channel : channels) {
                if (channel < HERE || channel > 15) {
                    throw new IllegalArgumentException("A MIDI channel counts from 0 to 15, not " + channel);
                }
            }
        }

        /** Every track played here, each by its own synth. */
        public Jam(Song song, List<PitchSynth> synths) {
            this(song, synths, List.of(HERE));
        }

        /** One synth for every track, played here. */
        public Jam(Song song, PitchSynth synth) {
            this(song, Collections.nCopies(Math.max(1, song.tracks().size()), synth));
        }

        /** The synth that plays {@code track}'s notes; the last one for a track the list is short of. */
        public PitchSynth synthFor(int track) {
            return synths.get(Math.min(track, synths.size() - 1));
        }

        /** The channel {@code track}'s notes go out on, or {@link #HERE}; the last one for a track the list is short of. */
        public int channelFor(int track) {
            return channels.get(Math.min(track, channels.size() - 1));
        }
    }

    /**
     * A channel of its own: whatever plays into it is summed here and goes through its own effects
     * on the way to the mix, so two tracks' delays and reverbs are two, each with its own tail. A
     * live synth has one; so does a loop, once it is given effects to be heard through.
     */
    private final class SynthBus {
        final float[] frames = new float[blockSize * CHANNELS];
        final AudioEffect effects;
        // where in this block something was struck into it, as the kick's offsets are kept for the
        // sidechain: in order, since they are written as the hits are played and read as they sound
        final int[] strikeOffsets = new int[blockSize];
        int strikeCount;
        // how many blocks in a row it has put out nothing: a bus the jam has let go of goes once
        // its tail has died away
        int quietBlocks;
        // the tracks sounding into it, or the last that were while their tail dies away: whose sound it is
        final BitSet tracks = new BitSet();

        SynthBus(EffectSource source) {
            this.effects = source.effects(sampleRate);
        }
    }

    private record LiveSynthKey(PitchSynth synth, int midiNote, int frameCount, Glide glide) {
    }

    /**
     * A melody note for an external synth, placed in beats from the start of the jam, so it moves
     * with the tempo until it is sent. {@code startBeat} is the beat of the note it belongs to: its
     * own for a note-on, the note-on's for a note-off. {@code velocity} is the note's own, before
     * its track's gain, which is applied as it is sent: a note of a muted track is not sent at all.
     */
    record ExternalNote(double beat, boolean on, int midiNote, int velocity, double startBeat, int track,
                        int channel) {
    }

    /**
     * The velocity a note-on goes out with at its track's {@code gain} as it is when sent, or 0
     * when it is not to be sent at all. A sounding note stays in the MIDI range of 1 to 127.
     */
    static int sentVelocity(ExternalNote note, float gain) {
        return gain <= 0.0f ? 0 : Math.clamp(Math.round(note.velocity() * gain), 1, 127);
    }

    /**
     * A hit waiting for its beat: a rendered sample, or a note for a live synth, whose voice is made
     * when the hit is played. Keeping the recipe rather than the voice is what lets a beat repeat play
     * the same note again, through the synth as its knobs are now; keeping beats rather than frames
     * is what lets a new tempo move every hit not yet played.
     */
    private record LiveHit(double beat, Sample sample, LivePitchSynth synth, int midiNote, double heldBeats,
                           float gain, boolean kick, int track, Supplier<LoopVoice> loop, boolean passes,
                           EffectSource channel, Glide glide) {

        /** A rendered drum, mixed in dry or, with a {@code channel}, through that channel's effects. */
        static LiveHit sample(double beat, Sample sample, float gain, boolean kick, int track,
                              EffectSource channel) {
            return new LiveHit(beat, sample, null, 0, 0, gain, kick, track, null, false, channel, Glide.NONE);
        }

        static LiveHit note(double beat, LivePitchSynth synth, int midiNote, double heldBeats, float gain, int track,
                            Glide glide) {
            return new LiveHit(beat, null, synth, midiNote, heldBeats, gain, false, track, null, false, synth, glide);
        }

        /** A loop starting its pass: the voice is made when it is due, so it reads the tempo as it then is. */
        static LiveHit pass(double beat, Supplier<LoopVoice> loop, int track, EffectSource channel) {
            return new LiveHit(beat, null, null, 0, 0, 1.0f, false, track, loop, true, channel, Glide.NONE);
        }

        /**
         * One step of a pass that has been laid out: a piece of the audio struck and left to ring,
         * which is why it does not end the piece struck before it the way a whole pass does.
         */
        static LiveHit slice(double beat, Supplier<LoopVoice> loop, int track, EffectSource channel) {
            return new LiveHit(beat, null, null, 0, 0, 1.0f, false, track, loop, false, channel, Glide.NONE);
        }

        /** Limits a copied synth note to the time remaining in the slice. */
        LiveHit repeatedAt(double at, double room) {
            return new LiveHit(at, sample, synth, midiNote, Math.min(heldBeats, room), gain, kick, track, loop,
                    passes, channel, glide);
        }
    }

    /** A note of one loop and the track it comes from. */
    private record TrackNote(Note note, int track, Glide glide) {
    }

    /**
     * Something asked for by hand, to be sounded at the next block rather than at a beat: a note
     * through a synth, or - when {@code source} is given instead - a piece of audio as it stands.
     */
    private record Audition(PitchSynth synth, int midiNote, int frames, float velocity, VoiceSource source,
                           EffectSource channel) {

        static Audition note(PitchSynth synth, int midiNote, int frames, float velocity) {
            return new Audition(synth, midiNote, frames, velocity, null,
                    synth instanceof EffectSource source ? source : null);
        }

        static Audition of(VoiceSource source, float gain, EffectSource channel) {
            return new Audition(null, 0, 0, gain, source, channel);
        }
    }

    /** A loop, from the beat of the jam it starts on; {@code lengthBeats} is how long it will actually run. */
    private record LoopMark(double startBeat, Song song, double lengthBeats, Fills fills) {
    }

    private record Loops(LoopMark previous, LoopMark current) {
    }

    /**
     * Renders an endless song block by block. A loop is compiled from whatever the supplier returns
     * when the block about to be rendered reaches that loop's first beat; within the loop every hit
     * is placed at its exact frame, as in {@link RenderSession}. The one exception is a jam that
     * comes in during the loop's last moments with notes a synth renders whole that no jam before it
     * had: there is no time left to render them off the audio thread, so that loop plays the jam as
     * it stood a moment before, and the new one comes in at the loop after (see {@link #commit}).
     * Two things are taken up sooner, at the next block: the tempo, which re-times every hit not
     * yet played, and the loop's length, which cuts the loop short or runs it on (see
     * {@link #followLoopLength}). The render position never resets.
     */
    final class LiveRenderer {
        // how far back a beat repeat can reach for its slice: more than the longest slice
        private static final double BEAT_REPEAT_MEMORY_BEATS = 16;
        /**
         * How long the note slid from is held under the note slid to, for an external synth: a 64th,
         * long enough that no synth reads the two as apart, short enough not to be heard as a chord.
         */
        private static final double LEGATO_BEATS = 1.0 / 16;
        /**
         * How long before a loop starts the jam it will play is settled, should a jam come in later
         * that needs notes rendered. Longer than the preparing thread's settle and a new synth's
         * render together (50 ms and up to 140 ms in a jam of DemoJam's size), short enough that
         * a jam a little late is rarely late at all.
         */
        private static final double LOOKAHEAD_SECONDS = 0.3;

        private final Supplier<Jam> jams;
        private final PriorityBlockingQueue<ExternalNote> externalMelody;
        // filled ahead by the preparing thread as well as here, when a loop is queued
        private final Map<LiveSynthKey, Sample> synthCache = new ConcurrentHashMap<>();
        // the jam last read, so that a new one is prepared for once rather than at every block
        private Jam seen;
        // the newest jam waiting to be prepared for, and whether a preparation is under way to take it up
        private final AtomicReference<Jam> toPrepare = new AtomicReference<>();
        private final AtomicBoolean preparing = new AtomicBoolean();
        // the jam settled on for the next loop, taken by the preparing thread before any other
        private final AtomicReference<Jam> urgent = new AtomicReference<>();
        // the jam the next loop plays, settled on LOOKAHEAD_SECONDS before it, unless one that needs
        // nothing more rendered comes in after it; null until then
        private Jam committed;
        // whether the committed jam brought notes to render that no jam before it had
        private boolean committedRenders;
        // the jam a loop plays in place of the newer one it came in too late for: what the blocks
        // read, gains and tempo and length, until that one's loop, so the loop is the old jam whole
        // rather than its notes under the new one's gains
        private Jam held;
        // every note rendered whole that a loop has asked for, or will, but for those let go of once no
        // jam at hand plays them (see forget): kept by the audio thread
        // alone, so which jam a loop plays turns on what came in when, never on how fast the
        // preparing thread happened to be, and a render played faster than time is the same
        private final Set<LiveSynthKey> known = new HashSet<>();
        // the notes rendered whole of the jam last asked about, so a jam waiting on its loop is not
        // compiled again at every block
        private Jam keyed;
        private List<LiveSynthKey> keyedNotes = List.of();
        // those of the jam settled on, and of the last loop started
        private List<LiveSynthKey> committedNotes = List.of();
        private List<LiveSynthKey> loopNotes = List.of();
        private final long lookaheadFrames = Math.round(LOOKAHEAD_SECONDS * sampleRate);
        private final Map<ShapeKey, Sample> shapeCache = new HashMap<>();
        private final VoiceSlot[] voices = new VoiceSlot[maxVoices];
        private final ArrayDeque<LiveHit> hits = new ArrayDeque<>();
        // a channel for each live synth and each loop given effects, kept apart from the drums and
        // from each other so a track's effects colour only what it plays; in the order they first played
        private final Map<EffectSource, SynthBus> buses = new LinkedHashMap<>();
        // the channels of the jam as it was last read, whose buses stay however quiet they are
        private Set<EffectSource> playing = Set.of();
        private final float[] stereo = new float[CHANNELS];
        // where in this block a kick landed: the sidechain's key, played to the effects in time
        private final int[] kickOffsets = new int[blockSize];
        private int kickCount;
        // the song's hits of the last few bars, played or not: where a beat repeat's slice comes from
        private final ArrayDeque<LiveHit> recent = new ArrayDeque<>();
        // the beat repeats of its slice, due at their beats alongside the song's own hits
        private final ArrayDeque<LiveHit> repeats = new ArrayDeque<>();
        // the slice's hits, kept from its first repeat on: the song's memory moves on, the slice must not
        private final List<LiveHit> slice = new ArrayList<>();
        private final MixStutter mixStutter = new MixStutter(sampleRate);
        private final ScatterRepeat scatter = new ScatterRepeat(sampleRate);
        // the effects played over the finished mix, drums and synth together
        private final PerformanceFx performance = new PerformanceFx(sampleRate);
        // each track's gain, read from the jam every block and applied to its voices as they play
        private final TrackGains gains = new TrackGains(blockSize);
        private final LevelMeters meters = new LevelMeters(blockSize);
        // the tracks after their effects, summed only while a scope is there to show them
        private final LevelMeters heard = new LevelMeters(blockSize);
        private volatile TrackScope trackScope;
        private volatile MixLevels levels = MixLevels.SILENT;
        private float lastMaster = -1;

        MixLevels levels() { return levels; }

        void captureTracks(TrackScope next) { trackScope = next; }

        void publishBlock(EngineMonitor monitor, byte[] pcm, Limiter limiter) {
            int active = 0;
            for (VoiceSlot voice : voices) if (voice.active) active++;
            monitor.accept(meters, pcm, active, limiter.gain());
        }
        // the pass each loop track is playing, so starting it again can end the one before it
        // keyed by the loop's channel when it has one, which stays the loop's however the tracks
        // around it are numbered; by its track otherwise
        private final Map<Object, LoopVoice> loopVoices = new HashMap<>();
        // the last piece of audio tried by hand, so the next one asked for can end it
        private LoopVoice tried;
        private volatile double beatRepeatRequested;
        // asked for from another thread: the drums and loops of the next jam read, in the loop under way
        private volatile boolean takeNow;
        private double beatRepeatBeats;
        private double sliceStart;
        private double nextRepeat;
        private volatile Loops loops = new Loops(null, null);
        private volatile TempoMap tempo = TempoMap.starting(120, sampleRate);
        // STOPPED, STARTING or PLAYING: started from another thread, taken up by the render thread at
        // its next block, and stopped from either; a stop that comes while a start is being taken up
        // wins, as the render thread moves on to PLAYING only from STARTING
        private final AtomicInteger scheduling = new AtomicInteger();
        // the frame the jam started at: its first beat, and where the time it has played counts from
        private volatile long startFrame;
        // notes to sound at the next block, from a key pressed on the roll rather than from a loop
        private final Queue<Audition> auditions = new ConcurrentLinkedQueue<>();
        private long position;
        private double nextLoopBeat;

        /**
         * With {@code externalMelody}, the melody is queued for an external synth rather than
         * played. Without {@code scheduling} no loop is ever compiled: the renderer runs, so
         * voices and effects do, but the jam itself stays silent.
         */
        private LiveRenderer(Supplier<Jam> jams, boolean externalMelody, boolean scheduling) {
            this.scheduling.set(scheduling ? PLAYING : STOPPED);
            this.jams = jams;
            this.externalMelody = externalMelody
                    ? new PriorityBlockingQueue<>(64, Comparator.comparingDouble(ExternalNote::beat)
                            .thenComparing(ExternalNote::on))
                    : null;
            for (int i = 0; i < voices.length; i++) {
                voices[i] = new VoiceSlot();
            }
        }

        /** The melody's notes for an external synth, earliest first; null when the melody plays here. */
        PriorityBlockingQueue<ExternalNote> externalMelody() {
            return externalMelody;
        }

        PerformanceFx performance() {
            return performance;
        }

        /** A track's gain as the jam has it now. Safe from any thread. */
        float trackGain(int track) {
            return gains.now(track);
        }

        /** The frame {@code beat} of the jam falls on, at the tempo as it stands. Safe from any thread. */
        long frameAt(double beat) {
            return tempo.frameAt(beat);
        }

        /**
         * Plays the drums and the loops of the jam as it is from the next block on, rather than
         * from the next loop: what a knob or a pad asks for, being played rather than written.
         * Safe from any thread.
         */
        void takeNow() {
            takeNow = true;
        }

        /**
         * Repeats the slice of the grid, {@code beats} long, that the next block falls in — drums and
         * synth notes alike — until called with 0. Safe from any thread.
         */
        void beatRepeat(double beats) {
            beatRepeatRequested = Math.max(0, beats);
        }

        void stutter(int millis) {
            if (millis > 0) mixStutter.trigger(millis);
            else mixStutter.release();
        }

        void stutterBeats(double beats) {
            mixStutter.triggerBeats(beats);
        }

        void cancelStutter() {
            mixStutter.cancel();
        }

        void scatter(double probability) {
            scatter.probability(probability);
        }

        void scatterTiming(ScatterTiming timing) {
            scatter.timing(Objects.requireNonNull(timing));
        }

        /**
         * Starts the jam from its first beat at the next block, on a renderer that has been running
         * without it: the device is already open and playing, so the jam is heard as soon as the
         * block reaches it rather than after the device has woken. Nothing if the jam is playing.
         * Safe from any thread.
         */
        void startScheduling() {
            if (scheduling.get() == STOPPED) {
                // nothing played yet, and no loop under way, until the render thread takes the start up
                startFrame = Long.MAX_VALUE;
                loops = new Loops(null, null);
                scheduling.compareAndSet(STOPPED, STARTING);
            }
        }

        /**
         * Whether the preparing thread is rendering notes ahead: a note it has begun is in the cache
         * only once it is done. For tests that wait on it. Safe from any thread.
         */
        boolean preparingAhead() {
            return preparing.get();
        }

        /** The frame the jam last started at. Safe from any thread. */
        long startFrame() {
            return startFrame;
        }

        /**
         * The jam from its first beat at this block, as a renderer made to play it starts at its
         * first: beat 0 is now, the loop before is forgotten, and anything a jam last played left
         * waiting is let go. Render thread only.
         */
        private void begin(Jam jam) {
            startFrame = position;
            tempo = TempoMap.startingAt(position, jam.song().bpm(), sampleRate);
            nextLoopBeat = 0.0;
            loops = new Loops(null, null);
            seen = null;
            committed = null;
            held = null;
            takeNow = false;
        }

        /**
         * No more loops and no more notes: what is already sounding plays out, and the effects keep
         * ringing. Stop releases Beat Repeat, Stutter and the other performance effects so the
         * tail can finish. A loop track ends with the jam, which the render
         * thread does for itself at the next block.
         */
        void stopScheduling() {
            scheduling.set(STOPPED);
            beatRepeatRequested = 0;
            cancelStutter();
            scatter(0);
            performance.releaseAll();
            hits.clear();
        }

        void renderNext(float[] mix) {
            Jam current = jams.get();
            meters.begin(current.song().tracks().size());
            TrackScope showing = trackScope;
            LevelMeters heard = showing == null ? null : this.heard;
            if (heard != null) heard.begin(current.song().tracks().size());
            Arrays.fill(mix, 0.0f);
            for (SynthBus bus : buses.values()) {
                Arrays.fill(bus.frames, 0.0f);
                bus.strikeCount = 0;
                followTracks(bus);
            }
            kickCount = 0;
            long blockEnd = position + blockSize;
            for (Audition asked = auditions.poll(); asked != null; asked = auditions.poll()) {
                sound(asked);
            }
            if (scheduling.get() == STARTING) {
                begin(current);
                scheduling.compareAndSet(STARTING, PLAYING);
            }
            if (scheduling.get() == PLAYING) {
                if (current != seen) {
                    seen = current;
                    prepareAhead(current);
                }
                // the tempo of the block before: whether the loop is near enough to settle on needs no more
                if (committed == null && tempo.frameAt(nextLoopBeat) < blockEnd + lookaheadFrames) {
                    commit(current);
                    // the jam held off is the next loop's now, and is read from here on as any new jam is
                    held = null;
                }
                boolean taking = takeNow;
                if (taking) {
                    // asked for now, and so heard now, notes rendered here and all, as it always was
                    takeNow = false;
                    held = null;
                } else if (held == null && committed != null && committed != current && !isKnown(current)) {
                    // too late for the loop settled on, so held off from now rather than from that
                    // loop: the blocks between, the one that starts it among them, read the jam it plays
                    held = committed;
                }
                Jam jam = held != null ? held : current;
                playing = channelsOf(jam);
                gains.next(jam.song());
                tempo = tempo.at(position, jam.song().bpm());
                followLoopLength(jam);
                if (committed != null && tempo.frameAt(nextLoopBeat) >= blockEnd + lookaheadFrames) {
                    // the loop has run on, or slowed down, since the next one was settled on: there is
                    // time again for a jam to come in, so it is settled on when that loop is near
                    committed = null;
                }
                if (taking) {
                    take(jam);
                    if (committed != null) {
                        // the loop after this one was settled on before the jam taken came in
                        commit(jam);
                    }
                }
                while (tempo.frameAt(nextLoopBeat) < blockEnd) {
                    Jam loop = committed != null && committed != current && !isKnown(current) ? committed : current;
                    compileNextLoop(loop);
                    forget(loop, current);
                    committed = null;
                    held = loop != current ? loop : null;
                }
            } else {
                gains.hold();
                // a note in its release is a tail worth ringing on; the rest of a break is not, so a
                // loop still playing ends with the jam rather than filling the room until its bars
                // are up. Here rather than in stopScheduling, which is called from another thread.
                if (!loopVoices.isEmpty()) {
                    loopVoices.values().forEach(LoopVoice::stop);
                    loopVoices.clear();
                }
            }
            updateBeatRepeat(blockEnd);
            long segmentStart = position;
            LiveHit hit;
            while ((hit = pollNext(blockEnd)) != null) {
                long frame = Math.max(segmentStart, tempo.frameAt(hit.beat()));
                renderVoices(voices, mix, gains, position, segmentStart, frame, meters, heard);
                segmentStart = frame;
                play(hit, frame);
            }
            renderVoices(voices, mix, gains, position, segmentStart, blockEnd, meters, heard);
            mixInBuses(mix, heard, showing);
            stutterMix(mix, blockEnd);
            scatter.process(mix, position, tempo);
            performance.process(mix, blockSize, tempo.bpm());
            float target = current.masterGain();
            if (lastMaster < 0) lastMaster = target;
            for (int frame = 0; frame < blockSize; frame++) {
                float gain = lastMaster + (target - lastMaster) * (frame + 1) / blockSize;
                mix[frame * 2] *= gain; mix[frame * 2 + 1] *= gain;
            }
            lastMaster = target;
            levels = meters.finish(mix);
            if (showing != null) showing.accept(heard, mix);
            position = blockEnd;
        }

        /**
         * Sounds something now, outside the loop: through its own channel, so it is heard with that
         * track's effects, and at full gain whatever the track's fader says — it is being listened
         * to, not played. A slice tried by hand goes through the loop's channel for the same reason
         * a key pressed on the roll goes through its synth's: what is being judged is the sound as
         * it will be in the jam, and half of that sound can be in the channel.
         */
        private void sound(Audition asked) {
            VoiceSlot slot = allocateVoice(voices, position);
            if (asked.source() != null) {
                if (tried != null) {
                    tried.stop();
                }
                tried = asked.source() instanceof LoopVoice loop ? loop : null;
                slot.trigger(asked.source(), position, asked.velocity());
                if (asked.channel() != null) {
                    slot.out = busFor(asked.channel()).frames;
                }
                return;
            }
            if (asked.synth() instanceof LivePitchSynth live) {
                slot.trigger(live.voice(asked.midiNote(), asked.frames(), sampleRate, Glide.NONE, asked.velocity()),
                        position, asked.velocity());
                slot.out = busFor(live).frames;
            } else {
                slot.trigger(asked.synth().render(asked.midiNote(), asked.frames(), sampleRate), position,
                        asked.velocity());
            }
        }

        /** Sounds {@code midiNote} through {@code synth} at the next block. Safe from any thread. */
        void audition(PitchSynth synth, int midiNote, double seconds, float velocity) {
            auditions.add(Audition.note(synth, midiNote, (int) Math.round(seconds * sampleRate), velocity));
        }

        /**
         * Sounds {@code audio} from {@code from} to {@code until} at the next block, read at
         * {@code rate} frames of it a frame - the rate the loop it came from is playing at, and
         * through {@code channel} when the loop it came from has one, so a slice tried by hand
         * sounds as it will in the jam. Whatever was last tried this way stops, so clicking about
         * does not pile loops on top of one another. Safe from any thread.
         */
        void audition(Sample audio, int from, int until, double rate, float gain, EffectSource channel) {
            auditions.add(Audition.of(new LoopVoice(audio, () -> rate, fadeFrames(), from, until), gain, channel));
        }

        private void play(LiveHit hit, long frame) {
            int offset = (int) Math.max(0, frame - position);
            if (hit.kick() && (kickCount == 0 || kickOffsets[kickCount - 1] != offset)) {
                kickOffsets[kickCount++] = offset;
            }
            VoiceSlot slot = allocateVoice(voices, frame);
            if (hit.loop() != null) {
                LoopVoice voice = hit.loop().get();
                if (hit.passes()) {
                    // a loop starting again ends the pass still playing, rather than doubling with it
                    Object key = passKey(hit.channel(), hit.track());
                    LoopVoice playing = loopVoices.get(key);
                    if (playing != null) {
                        playing.stop();
                    }
                    loopVoices.put(key, voice);
                }
                slot.trigger(voice, frame, hit.gain());
                slot.track = hit.track();
                // its own channel when it has one, so a loop is heard through its effects the way a
                // melody is heard through its synth
                if (hit.channel() != null) {
                    SynthBus bus = busFor(hit.channel());
                    slot.out = bus.frames;
                    bus.tracks.set(hit.track());
                    strike(bus, frame);
                }
                return;
            }
            if (hit.synth() != null) {
                // the note's length at the tempo it starts in
                int heldFrames = (int) tempo.frames(hit.heldBeats());
                Glide glide = hit.glide().measured(tempo::frames);
                // the velocity both as the level and to the synth, whose sound may change with it
                slot.trigger(hit.synth().voice(hit.midiNote(), heldFrames, sampleRate, glide, hit.gain()), frame,
                        hit.gain());
                SynthBus bus = busFor(hit.synth());
                slot.out = bus.frames;
                bus.tracks.set(hit.track());
                strike(bus, frame);
            } else {
                slot.trigger(hit.sample(), frame, hit.gain());
                if (hit.channel() != null) {
                    SynthBus bus = busFor(hit.channel());
                    slot.out = bus.frames;
                    bus.tracks.set(hit.track());
                    strike(bus, frame);
                }
            }
            slot.track = hit.track();
        }

        private SynthBus busFor(EffectSource source) {
            return buses.computeIfAbsent(source, SynthBus::new);
        }

        /** Notes {@code bus} as struck at {@code frame}, for whatever in it has an envelope. */
        private void strike(SynthBus bus, long frame) {
            int offset = (int) Math.max(0, Math.min(blockSize - 1, frame - position));
            if (bus.strikeCount < bus.strikeOffsets.length) {
                bus.strikeOffsets[bus.strikeCount++] = offset;
            }
        }

        /** Every channel the jam names: a live synth for a melody, its own for a loop or a drum row that has one. */
        private static Set<EffectSource> channelsOf(Jam jam) {
            Set<EffectSource> found = new LinkedHashSet<>();
            for (PitchSynth synth : jam.synths()) {
                if (synth instanceof EffectSource source) {
                    found.add(source);
                }
            }
            for (Track track : jam.song().tracks()) {
                if (track instanceof LoopTrack audio && audio.channel() != null) {
                    found.add(audio.channel());
                } else if (track instanceof MelodyTrack drums && drums.channel() != null) {
                    found.add(drums.channel());
                }
            }
            return found;
        }

        /**
         * The next hit due before {@code blockEnd}, the song's or a repeat's, whichever comes first.
         * While a beat repeat holds, the song keeps going underneath — its hits are noted, so a new
         * slice can be taken from them — but past the end of the slice they are not played.
         */
        private LiveHit pollNext(long blockEnd) {
            while (true) {
                LiveHit song = hits.peekFirst();
                LiveHit repeat = repeats.peekFirst();
                boolean fromSong = song != null && (repeat == null || song.beat() <= repeat.beat());
                LiveHit next = fromSong ? song : repeat;
                if (next == null || tempo.frameAt(next.beat()) >= blockEnd) {
                    return null;
                }
                if (!fromSong) {
                    return repeats.pollFirst();
                }
                hits.pollFirst();
                recent.addLast(next);
                if (beatRepeatBeats > 0 && next.beat() >= sliceStart + beatRepeatBeats) {
                    continue;
                }
                return next;
            }
        }

        /**
         * The fill that repeats the notes at {@code now}, or null. It lets go in the block its end is
         * in, before what comes there is passed over as part of the repeat.
         */
        private Fill filledRepeat(LoopMark loop, double now, long blockEnd) {
            if (loop == null || scheduling.get() != PLAYING) {
                return null;
            }
            for (Fill fill : loop.fills().now()) {
                if (fill.kind() != Fill.Kind.BEAT_REPEAT) {
                    continue;
                }
                double pass = passAt(loop, fill, now);
                if (now >= pass + fill.at() && tempo.frameAt(endOf(loop, fill, pass)) >= blockEnd) {
                    return fill;
                }
            }
            return null;
        }

        /** The beat that the pass of {@code fill}'s beats {@code now} falls in began at. */
        private static double passAt(LoopMark loop, Fill fill, double now) {
            return loop.startBeat() + Math.floor((now - loop.startBeat()) / fill.every()) * fill.every();
        }

        /**
         * The beat {@code fill} ends at in the {@code pass} of its beats that began there. The loop may be
         * shorter than those, and the next one begins with its own first beat all the same.
         */
        private static double endOf(LoopMark loop, Fill fill, double pass) {
            return Math.min(pass + fill.end(), loop.startBeat() + loop.lengthBeats());
        }

        /** The beat the stutter of a fill that is under way at {@code now} ends at, or NaN if there is none. */
        private static double stutterEnd(LoopMark loop, List<Fill> fills, double now) {
            double end = Double.NaN;
            for (Fill fill : fills) {
                if (fill.kind() != Fill.Kind.STUTTER) {
                    continue;
                }
                double pass = passAt(loop, fill, now);
                double until = endOf(loop, fill, pass);
                if (now >= pass + fill.at() && now < until && !(end > until)) {
                    end = until;
                }
            }
            return end;
        }

        /**
         * The mix through the stutter, and any fill that stutters taken up at its own frame: the first
         * slice of it has played by then, and is what repeats, so the repeats stay in time. One already
         * repeating ends where the fills say now: at once, if it has been taken out of them.
         */
        private void stutterMix(float[] mix, long blockEnd) {
            int from = 0;
            double now = tempo.beatAt(position);
            LoopMark loop = markAt(now);
            List<Fill> fills = loop != null && scheduling.get() == PLAYING ? loop.fills().now() : List.of();
            mixStutter.endFillAt(stutterEnd(loop, fills, now));
            for (Fill fill : fills) {
                if (fill.kind() != Fill.Kind.STUTTER) {
                    continue;
                }
                double pass = passAt(loop, fill, now);
                double end = endOf(loop, fill, pass);
                double first = pass + fill.at() + fill.slice();
                long frame = tempo.frameAt(first);
                if (first >= end || frame < position + from || frame >= blockEnd) {
                    continue;
                }
                int at = (int) (frame - position);
                mixStutter.process(mix, from, at, position + from, tempo);
                mixStutter.fill(fill.slice(), end, tempo);
                from = at;
            }
            mixStutter.process(mix, from, blockSize, position + from, tempo);
        }

        /**
         * Takes up a beat repeat asked for since the last block, or lets it go, and lines up the repeats
         * due in this block. The slice is the one of the grid this block starts in, the loop's for a hand
         * on the pad and a fill's own, from its first beat, for a fill, so the repeat is
         * in time from its first pass; the rest of that slice plays as it happens, and only then does
         * it start over. Each repeat plays the slice's hits again — the drum samples, and fresh voices
         * for the synth's notes, which read the knobs as they are now.
         */
        private void updateBeatRepeat(long blockEnd) {
            double now = tempo.beatAt(position);
            // the loop this block starts in, which is not the one compiled for later in the block
            LoopMark loop = markAt(now);
            // a hand on the pad comes before a fill
            double byHand = beatRepeatRequested;
            Fill fill = byHand > 0 ? null : filledRepeat(loop, now, blockEnd);
            double wanted = fill != null ? fill.slice() : byHand;
            if (wanted != beatRepeatBeats) {
                boolean held = beatRepeatBeats > 0;
                repeats.clear();
                slice.clear();
                beatRepeatBeats = 0;
                if (wanted > 0 && loop != null) {
                    double grid = fill != null ? passAt(loop, fill, now) + fill.at() : loop.startBeat();
                    sliceStart = now - Math.max(0.0, now - grid) % wanted;
                    nextRepeat = sliceStart + wanted;
                    beatRepeatBeats = wanted;
                } else if (held && loop != null) {
                    // let go: the loops go back to where the jam has got to, rather than staying
                    // wherever the last repeat left them until the next pass comes round
                    repeats.addAll(loopsAt(now));
                }
            }
            while (!recent.isEmpty() && recent.peekFirst().beat() < now - BEAT_REPEAT_MEMORY_BEATS) {
                recent.pollFirst();
            }
            if (beatRepeatBeats == 0) {
                return;
            }
            double sliceEnd = sliceStart + beatRepeatBeats;
            if (tempo.frameAt(nextRepeat) < blockEnd && nextRepeat == sliceEnd) {
                // the first repeat is due, so the whole slice is known: some of its hits already
                // played or passed over, the rest still waiting. Kept now, before they are forgotten.
                for (ArrayDeque<LiveHit> source : List.of(recent, hits)) {
                    for (LiveHit hit : source) {
                        if (hit.beat() >= sliceStart && hit.beat() < sliceEnd) {
                            slice.add(hit);
                        }
                    }
                }
                // a loop of audio has one hit a pass, which a slice taken anywhere else has missed.
                // It is added here, where the loop had got to by the slice's start, so a repeat
                // takes the loop back with everything else rather than letting it run on underneath.
                for (LiveHit pass : loopsAt(sliceStart)) {
                    if (slice.stream().noneMatch(in -> in.loop() != null && in.track() == pass.track())) {
                        slice.add(pass);
                    }
                }
            }
            while (tempo.frameAt(nextRepeat) < blockEnd) {
                for (LiveHit hit : slice) {
                    double into = hit.beat() - sliceStart;
                    repeats.addLast(hit.repeatedAt(nextRepeat + into, beatRepeatBeats - into));
                }
                nextRepeat += beatRepeatBeats;
            }
        }

        /**
         * Every synth's bus into the mix, each through its own effects when it has them, each ducking
         * under the kick. They run on every block, silence included, or a delay's repeats and a
         * reverb's tail would stop with the last note. Tracks that share a synth are one sound by the
         * time it is through the effects, so {@code showing} has the whole of it in each of them.
         */
        private void mixInBuses(float[] mix, LevelMeters heard, TrackScope showing) {
            // a second of silence, time enough for a tail to be over
            int longQuiet = Math.max(1, sampleRate / blockSize);
            var each = buses.entrySet().iterator();
            while (each.hasNext()) {
                var entry = each.next();
                SynthBus bus = entry.getValue();
                float loudest = 0.0f;
                int nextKick = 0;
                int nextStrike = 0;
                for (int frame = 0; frame < blockSize; frame++) {
                    float left = bus.frames[frame * CHANNELS];
                    float right = bus.frames[frame * CHANNELS + 1];
                    if (bus.effects != null) {
                        if (nextKick < kickCount && kickOffsets[nextKick] == frame) {
                            bus.effects.duck();
                            nextKick++;
                        }
                        while (nextStrike < bus.strikeCount && bus.strikeOffsets[nextStrike] == frame) {
                            bus.effects.strike();
                            nextStrike++;
                        }
                        bus.effects.process(left, right, stereo);
                        left = stereo[0];
                        right = stereo[1];
                    }
                    mix[frame * CHANNELS] += left;
                    mix[frame * CHANNELS + 1] += right;
                    if (heard != null) {
                        for (int track = bus.tracks.nextSetBit(0); track >= 0;
                             track = bus.tracks.nextSetBit(showing.after(track))) {
                            heard.add(track, frame, left, right);
                        }
                    }
                    loudest = Math.max(loudest, Math.max(Math.abs(left), Math.abs(right)));
                }
                bus.quietBlocks = loudest < 1e-5f ? bus.quietBlocks + 1 : 0;
                if (bus.quietBlocks > longQuiet && !playing.contains(entry.getKey()) && !anyVoiceInto(bus)) {
                    each.remove();
                }
            }
        }

        /** Leaves {@code bus} to the tracks whose voices still sound into it, if there are any. */
        private void followTracks(SynthBus bus) {
            boolean first = true;
            for (VoiceSlot voice : voices) {
                if (voice.active && voice.out == bus.frames && voice.track >= 0) {
                    if (first) bus.tracks.clear();
                    first = false;
                    bus.tracks.set(voice.track);
                }
            }
        }

        private boolean anyVoiceInto(SynthBus bus) {
            for (VoiceSlot voice : voices) {
                if (voice.active && voice.out == bus.frames) {
                    return true;
                }
            }
            return false;
        }

        /** How many synth channels are open: one per live synth the jam has, and any still dying away. */
        int busCount() {
            return buses.size();
        }

        Position positionAt(long frame) {
            Loops snapshot = loops;
            TempoMap map = tempo;
            double beat = map.beatAt(frame);
            LoopMark mark = snapshot.current() != null && beat >= snapshot.current().startBeat()
                    ? snapshot.current()
                    : snapshot.previous();
            if (mark == null) {
                return null;
            }
            return new Position(mark.song(), Math.max(0.0, beat - mark.startBeat()), mark.lengthBeats(),
                    map.bpmAt(frame));
        }

        /**
         * Takes up a new loop length in the loop that is playing, rather than waiting for its end. A
         * shorter loop wraps at the first multiple of its length still ahead — set to 4 bars in bar 3
         * of 8, it wraps after bar 4; in bar 5, after bar 8 — and the hits queued past that point are
         * dropped. A longer one runs on: the longer song's hits past the old end are queued, and the
         * loop ends where the longer song does.
         */
        private void followLoopLength(Jam jam) {
            LoopMark loop = loops.current();
            if (loop == null) {
                return;
            }
            double wanted = lengthOf(jam.song());
            double length = loop.lengthBeats();
            if (wanted == length) {
                return;
            }
            double into = tempo.beatAt(position) - loop.startBeat();
            if (wanted > length) {
                if (!isKnown(jam) || jam == committed && committedRenders) {
                    // its notes would be rendered here, in this block, so it starts where this loop
                    // ends instead, with that time to render them, as a new jam comes in
                    return;
                }
                queue(jam, loop.startBeat(), length, wanted);
                setLength(loop, jam, wanted);
                return;
            }
            double end = Math.max(1.0, Math.ceil(into / wanted)) * wanted;
            if (end >= length) {
                return;
            }
            double cut = loop.startBeat() + end;
            hits.removeIf(hit -> hit.beat() >= cut);
            if (externalMelody != null) {
                externalMelody.removeIf(note -> note.startBeat() >= cut);
            }
            setLength(loop, jam, end);
        }

        /**
         * The jam as it is now in place of the one queued for the rest of the loop under way: every
         * hit still to come in it - a drum, a loop's pass or slice, a synth's note - is dropped and
         * queued again from {@code jam}. What has played stays played, a note already sounding
         * rings on, and the beat repeats go on as they were. Notes already queued for an
         * external synth are left as they are: they are on their way out, and sending them again
         * would send them twice.
         *
         * <p>A loop can change between being one pass and being struck slice by slice. Cut up now,
         * the pass it is playing stops, or it would play on under its own slices. Played straight
         * again, it gets a pass from here, starting where the recording has got to by now, rather
         * than silence until its next pass is due. And a loop the jam no longer has stops at once,
         * rather than playing out the rest of its pass.
         */
        private void take(Jam jam) {
            LoopMark loop = loops.current();
            if (loop == null) {
                return;
            }
            double now = tempo.beatAt(position);
            double into = now - loop.startBeat();
            double end = loop.startBeat() + loop.lengthBeats();
            hits.removeIf(hit -> hit.beat() >= now && hit.beat() < end);
            queue(jam, loop.startBeat(), into, loop.lengthBeats(), true);
            // the loop is still the one that began, but with the fills of the jam taken
            loops = new Loops(loops.previous(), new LoopMark(loop.startBeat(), loop.song(), loop.lengthBeats(), jam.fills()));
            Song song = jam.song();
            Set<Object> kept = new HashSet<>();
            for (int track = 0; track < song.tracks().size(); track++) {
                if (!(song.tracks().get(track) instanceof LoopTrack audio)) {
                    continue;
                }
                Object key = passKey(audio.channel(), track);
                kept.add(key);
                LoopVoice playing = loopVoices.get(key);
                boolean sounding = playing != null && !playing.finished();
                if (audio.laidOut() && sounding) {
                    playing.stop();
                    loopVoices.remove(key);
                } else if (!audio.laidOut() && !sounding) {
                    double pass = audio.lengthBeats(song.beatsPerBar());
                    double from = into % pass / pass * audio.audio().frameCount();
                    hits.add(LiveHit.pass(now, () -> new LoopVoice(audio.audio(), rateOf(audio, pass),
                            fadeFrames(), from), track, audio.channel()));
                }
            }
            loopVoices.entrySet().removeIf(playing -> {
                if (kept.contains(playing.getKey())) {
                    return false;
                }
                playing.getValue().stop();
                return true;
            });
            // the queue is read from its head, so the hits put back go where their beats say
            List<LiveHit> ordered = new ArrayList<>(hits);
            ordered.sort(Comparator.comparingDouble(LiveHit::beat));
            hits.clear();
            hits.addAll(ordered);
        }

        /** What a loop's pass is known by: its channel, which no renumbering of the tracks moves. */
        private static Object passKey(EffectSource channel, int track) {
            return channel != null ? channel : track;
        }

        private void setLength(LoopMark loop, Jam jam, double lengthBeats) {
            nextLoopBeat = loop.startBeat() + lengthBeats;
            loops = new Loops(loops.previous(), new LoopMark(loop.startBeat(), jam.song(), lengthBeats, jam.fills()));
        }

        private void compileNextLoop(Jam jam) {
            double loopStart = nextLoopBeat;
            double lengthBeats = lengthOf(jam.song());
            queue(jam, loopStart, 0.0, lengthBeats);
            nextLoopBeat = loopStart + lengthBeats;
            loops = new Loops(loops.current(), new LoopMark(loopStart, jam.song(), lengthBeats, jam.fills()));
        }

        /** A loop's length in beats, never less than a frame at the tempo now, so a loop always moves on. */
        private double lengthOf(Song song) {
            return Math.max(PatternCompiler.totalBeats(song), 1.0 / tempo.frames(1.0));
        }

        /** Queues the song's hits from {@code fromBeat} up to {@code toBeat} of a loop starting at {@code loopStart}. */
        private void queue(Jam jam, double loopStart, double fromBeat, double toBeat) {
            queue(jam, loopStart, fromBeat, toBeat, false);
        }

        /**
         * As {@link #queue(Jam, double, double, double)}; {@code retaking} the rest of a loop already
         * queued once, when a note for an external synth is not queued again, having been queued
         * for sending the first time.
         */
        private void queue(Jam jam, double loopStart, double fromBeat, double toBeat, boolean retaking) {
            Song song = jam.song();
            Transport transport = new Transport(song.bpm(), sampleRate);
            List<List<Note>> byTrack = PatternCompiler.compileByTrack(song);
            List<TrackNote> loop = new ArrayList<>();
            for (int track = 0; track < byTrack.size(); track++) {
                // a run of slides is one note that glides, so it is queued as one
                for (Slides.Played played : Slides.of(byTrack.get(track))) {
                    loop.add(new TrackNote(played.note(), track, played.glide()));
                }
            }
            // in order of their beats across the tracks, which is the order the hits are played in
            loop.sort(Comparator.comparingDouble(trackNote -> trackNote.note().beat()));
            // gathered rather than queued as they are made: the queue is only ever read from its
            // head, so a loop starting halfway through the pass would hold back every note behind it
            List<LiveHit> queued = new ArrayList<>();
            for (int track = 0; track < song.tracks().size(); track++) {
                if (song.tracks().get(track) instanceof LoopTrack audio) {
                    if (audio.channel() != null) {
                        // its bus from the first pass on, as a synth gets one from its first note
                        busFor(audio.channel());
                    }
                    queueLoop(queued, audio, track, song, loopStart, fromBeat, toBeat);
                }
            }
            for (TrackNote trackNote : loop) {
                Note note = trackNote.note();
                int track = trackNote.track();
                // a hit past the loop end would land after the next loop's first hits and break their order
                if (note.velocity() <= 0.0f || note.beat() < fromBeat || note.beat() >= toBeat) {
                    continue;
                }
                double beat = loopStart + note.beat();
                int channel = jam.channelFor(track);
                if (externalMelody != null && channel != Jam.HERE && note.voice() instanceof Voice.Pitch pitch) {
                    if (retaking) {
                        continue;
                    }
                    // velocity 0 on a note-on would be read as a note-off by the receiving synth
                    int velocity = Math.max(1, Math.round(note.velocity() * 127.0f));
                    externalMelody.add(new ExternalNote(beat, true, pitch.midiNote(), velocity, beat, track, channel));
                    // a slide goes out as notes that overlap, which is how a mono synth is told to
                    // glide: the next note is pressed before the last is let go. A slide onto the
                    // same pitch is a tie, and only holds the key down
                    int held = pitch.midiNote();
                    for (Glide.Step step : trackNote.glide().steps()) {
                        if (step.midiNote() == held) {
                            continue;
                        }
                        double at = beat + step.at();
                        externalMelody.add(new ExternalNote(at, true, step.midiNote(), velocity, beat, track, channel));
                        externalMelody.add(new ExternalNote(at + LEGATO_BEATS, false, held, 0, beat, track, channel));
                        held = step.midiNote();
                    }
                    externalMelody.add(new ExternalNote(beat + note.durationBeats(), false, held, 0, beat,
                            track, channel));
                } else if (jam.synthFor(track) instanceof LivePitchSynth live
                        && note.voice() instanceof Voice.Pitch pitch) {
                    // its bus from the first note on, so its effects are there before the note sounds
                    busFor(live);
                    // a voice of its own, reading the synth's parameters as it plays, so a knob
                    // moved now is heard in this note rather than in the loop after it
                    queued.add(LiveHit.note(beat, live, pitch.midiNote(), note.durationBeats(), note.velocity(),
                            track, trackNote.glide()));
                } else {
                    // a drum row with effects of its own is heard through them, as a loop is
                    EffectSource effects = song.tracks().get(track) instanceof MelodyTrack drums
                            ? drums.channel() : null;
                    if (effects != null) {
                        busFor(effects);
                    }
                    boolean kick = note.voice() instanceof Voice.Pitch pitch
                            ? jam.synthFor(track).kicks(pitch.midiNote())
                            : note.voice() == Drum.KICK || note.voice() == Drum.FAT_KICK;
                    queued.add(LiveHit.sample(beat, sampleFor(note, trackNote.glide(), transport, jam.synthFor(track)),
                            note.velocity(), kick, track, effects));
                }
            }
            // a stable sort, so notes on the same beat keep the order their tracks put them in
            queued.sort(Comparator.comparingDouble(LiveHit::beat));
            hits.addAll(queued);
        }

        /**
         * A loop starts at the top of the jam's loop and every {@code bars} bars after it, for as
         * long as the loop runs. The rate is read as it plays rather than worked out here, so a
         * tempo change re-times the pass under way.
         */
        private void queueLoop(List<LiveHit> queued, LoopTrack audio, int track, Song song, double loopStart,
                               double fromBeat, double toBeat) {
            double pass = audio.lengthBeats(song.beatsPerBar());
            for (double at = 0; at < toBeat; at += pass) {
                if (audio.laidOut()) {
                    queueSteps(queued, audio, track, loopStart, at, pass, fromBeat, toBeat);
                    continue;
                }
                if (at < fromBeat) {
                    continue;
                }
                queued.add(LiveHit.pass(loopStart + at,
                        // the rate in doubles: it is rarely a whole number, and one of 1.37 read as
                        // 1 is a loop playing at the tempo it was cut at wherever the jam is
                        () -> new LoopVoice(audio.audio(), rateOf(audio, pass), fadeFrames()),
                        track, audio.channel()));
            }
        }

        /**
         * A pass that has been laid out: one hit for every step of it that strikes anything, each at
         * the piece of the audio that step names, all read at the rate the whole loop would be.
         */
        private void queueSteps(List<LiveHit> queued, LoopTrack audio, int track, double loopStart, double at,
                                double pass, double fromBeat, double toBeat) {
            List<Step> steps = audio.steps();
            double each = pass / steps.size();
            for (int step = 0; step < steps.size(); step++) {
                double beat = at + step * each;
                if (beat < fromBeat || beat >= toBeat || steps.get(step).rests()) {
                    continue;
                }
                Step struck = steps.get(step);
                queued.add(LiveHit.slice(loopStart + beat,
                        () -> new LoopVoice(audio.audio(), rateOf(audio, pass), fadeFrames(),
                                struck.from(), struck.until()),
                        track, audio.channel()));
            }
        }

        /** Frames of the sample read for each frame played, asked for as it plays so the tempo can move. */
        private DoubleSupplier rateOf(LoopTrack audio, double pass) {
            return () -> audio.audio().frameCount() / (double) tempo.frames(pass);
        }

        /** The jam loop {@code beat} falls in: the one compiled for it, not the one compiled ahead of it. */
        private LoopMark markAt(double beat) {
            Loops snapshot = loops;
            LoopMark current = snapshot.current();
            return current != null && current.startBeat() > beat ? snapshot.previous() : current;
        }

        /**
         * A hit for each loop track playing at {@code beat}, each starting where that loop would
         * have got to by then rather than at its beginning.
         */
        private List<LiveHit> loopsAt(double beat) {
            LoopMark mark = markAt(beat);
            if (mark == null) {
                return List.of();
            }
            List<LiveHit> found = new ArrayList<>();
            Song song = mark.song();
            for (int track = 0; track < song.tracks().size(); track++) {
                if (!(song.tracks().get(track) instanceof LoopTrack audio)) {
                    continue;
                }
                if (audio.laidOut()) {
                    // its steps are hits of their own, which the slice picks up like any other
                    continue;
                }
                double pass = audio.lengthBeats(song.beatsPerBar());
                double from = (beat - mark.startBeat()) % pass / pass * audio.audio().frameCount();
                found.add(LiveHit.pass(beat, () -> new LoopVoice(audio.audio(), rateOf(audio, pass),
                        fadeFrames(), from), track, audio.channel()));
            }
            return found;
        }

        /** Five milliseconds: long enough that the end of a pass is not a click, short enough to be an end. */
        private int fadeFrames() {
            return Math.max(1, sampleRate / 200);
        }

        private Sample sampleFor(Note note, Glide glide, Transport transport, PitchSynth synth) {
            return switch (note.voice()) {
                case Drum drum -> drumSample(drum, note, transport, shapeCache);
                case Voice.Pitch pitch -> {
                    LiveSynthKey key = keyFor(synth, pitch, note, glide, transport);
                    known.add(key);
                    Sample ready = synthCache.get(key);
                    if (ready != null) {
                        yield ready;
                    }
                    // not prepared in time: rendered here, as it always was before there was preparing.
                    // Outside the map's lock, so the preparing thread never waits on this one or this on it
                    Sample rendered = renderWhole(key);
                    Sample raced = synthCache.putIfAbsent(key, rendered);
                    yield raced != null ? raced : rendered;
                }
            };
        }

        private LiveSynthKey keyFor(PitchSynth synth, Voice.Pitch pitch, Note note, Glide glide, Transport transport) {
            int frameCount = (int) transport.frameAtBeat(note.durationBeats());
            return new LiveSynthKey(synth, pitch.midiNote(), frameCount, glide.measured(transport::frameAtBeat));
        }

        private Sample renderWhole(LiveSynthKey key) {
            return key.synth().render(key.midiNote(), key.frameCount(), sampleRate, key.glide());
        }

        /**
         * Has the notes of {@code jam} that a synth renders whole rendered on another thread, so they
         * are ready by the time its loop is queued. Queued without them, they are all rendered in the
         * block that starts the loop, and a new synth, a new tempo or a jam loaded while playing can
         * take longer than the output buffer holds: a dropout. Only the newest jam is prepared for; a
         * loop due before its notes are ready renders the rest itself, as it always did.
         */
        private void prepareAhead(Jam jam) {
            toPrepare.set(jam);
            if (preparing.compareAndSet(false, true)) {
                PREPARING.execute(this::prepareWaiting);
            }
        }

        /**
         * Settles on the jam the next loop will play, a little before it starts: its notes rendered
         * whole are asked for now, ahead of any other jam's, and are known from here on. A jam that
         * comes in later is played in this one's place only if it needs nothing more rendered - a
         * drum, a gain, a live synth changed - as rendering it now would fall to the block that
         * starts the loop. Otherwise it comes in at the loop after, with that loop's time to render.
         */
        private void commit(Jam jam) {
            committedRenders = !isKnown(jam);
            committed = jam;
            committedNotes = keyedNotes;
            known.addAll(keyedNotes);
            urgent.set(jam);
            if (preparing.compareAndSet(false, true)) {
                PREPARING.execute(this::prepareWaiting);
            }
        }

        /**
         * Lets go of the notes rendered whole that no jam at hand plays: not {@code loop}, whose loop has
         * just been queued, nor the one of the loop before it, which may be gone back to, nor {@code
         * current}, which may still be waiting for its own. Someone who writes the jam as it plays makes
         * another tempo or another length every so often, and each has renders of its own, seconds long.
         * One that still sounds is held by its voice. Audio thread only.
         */
        private void forget(Jam loop, Jam current) {
            List<LiveSynthKey> before = loopNotes;
            loopNotes = notesOf(loop);
            Set<LiveSynthKey> wanted = new HashSet<>(loopNotes);
            wanted.addAll(before);
            wanted.addAll(notesOf(current));
            known.retainAll(wanted);
            synthCache.keySet().retainAll(wanted);
        }

        private List<LiveSynthKey> notesOf(Jam jam) {
            return jam == keyed ? keyedNotes : jam == committed ? committedNotes : wholeNotes(jam);
        }

        /** How many notes rendered whole are kept, for tests that see them let go of. */
        int rendersKept() {
            return synthCache.size();
        }

        /** Whether every note {@code jam} renders whole has been asked for already. Audio thread only. */
        private boolean isKnown(Jam jam) {
            if (jam != keyed) {
                keyed = jam;
                keyedNotes = wholeNotes(jam);
            }
            return known.containsAll(keyedNotes);
        }

        private void prepareWaiting() {
            try {
                while (true) {
                    // a committed jam is wanted by a set time: no settle, and before the newest
                    Jam jam = urgent.getAndSet(null);
                    if (jam == null) {
                        if (!settled()) {
                            break;
                        }
                        jam = urgent.getAndSet(null);
                        if (jam == null) {
                            jam = toPrepare.getAndSet(null);
                        }
                        if (jam == null) {
                            break;
                        }
                    }
                    prepare(jam);
                }
            } finally {
                preparing.set(false);
            }
            // one that came in between the last look and the flag going down; none once told to stop
            if (!Thread.currentThread().isInterrupted() && (toPrepare.get() != null || urgent.get() != null)
                    && preparing.compareAndSet(false, true)) {
                PREPARING.execute(this::prepareWaiting);
            }
        }

        /**
         * A moment's wait before the newest jam is taken: a knob turned through its range publishes a
         * jam at every step, and a tempo dragged would otherwise have its notes rendered at every
         * tempo it passed through.
         */
        private static boolean settled() {
            try {
                Thread.sleep(50);
                return true;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        /** The notes {@link #queue} would render for {@code jam}, rendered now, those it has already left alone. */
        private void prepare(Jam jam) {
            for (LiveSynthKey key : wholeNotes(jam)) {
                if (!synthCache.containsKey(key)) {
                    try {
                        synthCache.putIfAbsent(key, renderWhole(key));
                    } catch (RuntimeException failed) {
                        // left to the block that queues the note, which fails where it is seen
                    }
                }
            }
        }

        /** The notes of {@code jam} that a synth renders whole, as {@link #queue} would ask for them. Any thread. */
        private List<LiveSynthKey> wholeNotes(Jam jam) {
            Song song = jam.song();
            Transport transport = new Transport(song.bpm(), sampleRate);
            List<List<Note>> byTrack = PatternCompiler.compileByTrack(song);
            List<LiveSynthKey> found = new ArrayList<>();
            for (int track = 0; track < byTrack.size(); track++) {
                PitchSynth synth = jam.synthFor(track);
                // a live synth plays its voices as they sound, and an external one is sent its notes
                if (synth instanceof LivePitchSynth || externalMelody != null && jam.channelFor(track) != Jam.HERE) {
                    continue;
                }
                for (Slides.Played played : Slides.of(byTrack.get(track))) {
                    Note note = played.note();
                    if (note.velocity() > 0.0f && note.voice() instanceof Voice.Pitch pitch) {
                        found.add(keyFor(synth, pitch, note, played.glide(), transport));
                    }
                }
            }
            return found;
        }
    }

    /** A {@link LiveRenderer} playing to the default audio device until {@link #close()}. */
    public final class LiveSession implements AutoCloseable {
        private static final double MAX_TAIL_SECONDS = 12;

        private final LiveRenderer renderer;
        private final SourceDataLine line;
        private final NoteListener externalMelody;
        private final AtomicReference<Throwable> failure = new AtomicReference<>();
        private final Thread renderThread;
        private final OutputBuffer outputBuffer;
        // started with the jam and ended with it, so a new one each time the session starts the jam
        private volatile Thread melodyThread;
        private final AtomicBoolean closed = new AtomicBoolean();
        private volatile boolean running = true;
        // the melody thread has a stop of its own: an external synth's notes end when the jam does,
        // even while our own tail is still ringing
        private volatile boolean sendingMelody = true;
        private volatile boolean releasing;
        private volatile double externalLatencyMillis;
        private volatile long renderNanos = -1;
        private volatile AudioScope scope;
        private volatile EngineMonitor monitor;

        private LiveSession(Supplier<Jam> jams, NoteListener externalMelody, boolean scheduling,
                            OutputBuffer outputBuffer)
                throws LineUnavailableException {
            this.externalMelody = externalMelody;
            this.outputBuffer = outputBuffer;
            this.renderer = new LiveRenderer(jams, externalMelody != null, scheduling);
            AudioFormat format = new AudioFormat(sampleRate, 16, CHANNELS, true, false);
            this.line = outputLine(format);
            // A loop that brings in a new synth can take longer to render. A larger queue gives it
            // more time before that delay reaches the speakers.
            line.open(format, blockSize * format.getFrameSize() * outputBuffer.blocks());
            line.start();
            this.renderThread = audioThread(this::render);
            renderThread.start();
            this.melodyThread = externalMelody == null || !scheduling ? null : startMelody();
        }

        private Thread startMelody() {
            return Thread.ofPlatform().name("live-melody").daemon().start(this::sendMelody);
        }

        /** The buffer this session asked the device for. */
        public OutputBuffer outputBuffer() {
            return outputBuffer;
        }

        /**
         * Whether {@link #start} can play the jam here: the session is still open and was never
         * released, and nothing on it has failed.
         */
        public boolean canStart() {
            return running && !releasing && !closed.get() && failure.get() == null;
        }

        /**
         * Starts the jam from its first beat, from the next block on, on this session's device; it
         * plays until {@link #stop} or {@link #release}. Nothing if it is already playing.
         */
        public void start() {
            if (!canStart()) {
                throw new IllegalStateException("the session was released, closed or has failed");
            }
            if (externalMelody != null && (melodyThread == null || !melodyThread.isAlive())) {
                // nothing is queued while the jam is stopped, so what is still there is a jam's before
                renderer.externalMelody().clear();
                sendingMelody = true;
                melodyThread = startMelody();
            }
            renderer.startScheduling();
        }

        /**
         * Stops the jam and keeps the device: what it left behind dies away, and the session goes on
         * playing silence and auditions until the jam is {@link #start started} again.
         */
        public void stop() {
            renderer.stopScheduling();
            // the external synth is not ours to let ring: its notes end now
            sendingMelody = false;
            join(melodyThread);
        }

        public Position position() {
            return renderer.positionAt(line.getLongFramePosition());
        }

        /** Time played since the jam last started, continuing across loop boundaries. */
        public double playedSeconds() {
            return Math.max(0L, line.getLongFramePosition() - renderer.startFrame()) / (double) sampleRate;
        }

        /**
         * How long the external synth takes to sound a note it has received - its own audio buffer.
         * Melody notes are sent that much before their frame, so they are heard with the drums.
         */
        public void setExternalLatencyMillis(double millis) {
            externalLatencyMillis = millis;
        }

        /** Sounds a piece of audio now: a loop, or one slice of it, as it would sound in the jam. */
        public void audition(Sample audio, int from, int until, double rate, float gain, EffectSource channel) {
            renderer.audition(audio, from, until, rate, gain, channel);
        }

        /** Sounds a note through the synth's channel, whether the jam is playing or stopped. */
        public void audition(PitchSynth synth, int midiNote, double seconds, float velocity) {
            renderer.audition(synth, midiNote, seconds, velocity);
        }

        /** The drums and loops of the jam as it is now, heard from the next block rather than the next loop. */
        public void takeNow() {
            renderer.takeNow();
        }

        /** Retriggers events from a slice of the grid, in beats. Zero releases the repeat. */
        public void beatRepeat(double beats) {
            renderer.beatRepeat(beats);
        }

        /**
         * Captures the given milliseconds of the mix and repeats them at the current tempo.
         * Zero releases the slice according to its mode.
         */
        public void stutter(int millis) {
            renderer.stutter(millis);
        }

        /** Loops a slice of the mix at the current tempo and returns on a beat when released. */
        public void stutterBeats(double beats) {
            renderer.stutterBeats(beats);
        }

        /** Returns to the live mix without waiting for a beat. */
        public void cancelStutter() {
            renderer.cancelStutter();
        }

        /** Sets the probability of a scattered repeat on each step. Zero releases the effect. */
        public void scatter(double probability) {
            renderer.scatter(probability);
        }

        /** Sets the grid and subdivision range for upcoming Scatter steps. */
        public void scatterTiming(ScatterTiming timing) {
            renderer.scatterTiming(timing);
        }

        /** The effects held over everything that plays: Crush, Filter and the rest of the Perform screen. */
        public PerformanceFx performance() {
            return renderer.performance();
        }

        /** Actual levels of the most recently rendered block, safe for the window to read. */
        public MixLevels levels() { return renderer.levels(); }

        /** Sends the post-limiter master to a scope while it is visible. Pass null to detach it. */
        public void captureScope(AudioScope next) {
            scope = next;
        }

        /** Taps only the visible engine lanes. Passing null skips the copies altogether. */
        public void captureEngine(EngineMonitor next) {
            monitor = next;
        }

        /** Sends what each track sounds like to a scope while it is visible. Pass null to detach it. */
        public void captureTracks(TrackScope next) {
            renderer.captureTracks(next);
        }

        /** Reads the output line on demand. Render time is NaN until the first block is ready. */
        public AudioDiagnostics diagnostics() {
            int bufferBytes = line.getBufferSize();
            int queuedBytes = bufferBytes - Math.clamp(line.available(), 0, bufferBytes);
            int frameBytes = line.getFormat().getFrameSize();
            double frameMillis = 1_000.0 / sampleRate;
            int bufferFrames = bufferBytes / frameBytes;
            long elapsed = renderNanos;
            return new AudioDiagnostics(bufferFrames, bufferFrames * frameMillis,
                    queuedBytes / frameBytes * frameMillis, elapsed < 0 ? Double.NaN : elapsed / 1_000_000.0);
        }

        public Optional<Throwable> failure() {
            return Optional.ofNullable(failure.get());
        }

        /**
         * Stops the jam but keeps playing until what it left behind has died away: notes still in
         * their release, a delay's repeats, a reverb's tail. Returns at once — the tail rings on the
         * render thread, which closes the line itself when the sound falls silent (or after
         * {@link #MAX_TAIL_SECONDS}, so a delay set to repeat forever cannot hold the device).
         */
        public void release() {
            releasing = true;
            stop();
        }

        /** Stops everything now, tail and all. */
        @Override
        public void close() {
            running = false;
            sendingMelody = false;
            if (Thread.currentThread() != renderThread) {
                join(renderThread);
            }
            join(melodyThread);
            if (closed.compareAndSet(false, true)) {
                line.stop();
                line.flush();
                line.close();
            }
        }

        private void render() {
            float[] mix = new float[blockSize * CHANNELS];
            byte[] pcm = new byte[blockSize * CHANNELS * 2];
            // the last thing before the device, in place of the hard clip that used to be all there was
            Limiter limiter = new Limiter(sampleRate, CHANNELS);
            long tailFrames = 0;
            try {
                while (running) {
                    long start = System.nanoTime();
                    renderer.renderNext(mix);
                    limiter.process(mix, blockSize);
                    int bytes = encodePcm16(mix, blockSize, pcm);
                    renderNanos = System.nanoTime() - start;
                    AudioScope display = scope;
                    if (display != null) display.accept(mix);
                    // before the device, which blocks until it has room: the tape keeps time by
                    // when a block was made
                    WavTape recording = tape;
                    if (recording != null) {
                        recording.write(pcm, bytes);
                    }
                    writeFully(line, pcm, bytes);
                    // This block belongs to the queue only once the line has accepted it.
                    EngineMonitor observing = monitor;
                    if (observing != null) renderer.publishBlock(observing, pcm, limiter);
                    if (!releasing) {
                        continue;
                    }
                    tailFrames += blockSize;
                    if (silent(mix) || tailFrames > MAX_TAIL_SECONDS * sampleRate) {
                        running = false;
                    }
                }
                if (releasing) {
                    line.drain();
                    close();
                }
            } catch (RuntimeException exception) {
                failure.compareAndSet(null, exception);
                running = false;
            }
        }

        /** Quiet enough that nobody would hear the rest of the tail (about -80 dB). */
        private boolean silent(float[] mix) {
            for (float value : mix) {
                if (Math.abs(value) > 1e-4f) {
                    return false;
                }
            }
            return true;
        }

        private void sendMelody() {
            // each key a channel and a pitch, as the note-ons sent make them
            Set<Integer> sounding = new HashSet<>();
            PlaybackClock clock = new PlaybackClock(line::getLongFramePosition, System::nanoTime, sampleRate);
            PriorityBlockingQueue<ExternalNote> pendingMelody = renderer.externalMelody();
            try {
                while (running && sendingMelody) {
                    ExternalNote next = pendingMelody.peek();
                    long leadFrames = Math.round(externalLatencyMillis * sampleRate / 1000.0);
                    // placed in beats until now, so a note waiting here moves with a new tempo
                    if (next == null || renderer.frameAt(next.beat()) - leadFrames > clock.frameNow()) {
                        Thread.sleep(1);
                        continue;
                    }
                    ExternalNote note = pendingMelody.poll();
                    // a pitch on a channel: two tracks on two channels can hold the same note
                    int key = note.channel() * 128 + note.midiNote();
                    if (note.on()) {
                        int velocity = sentVelocity(note, renderer.trackGain(note.track()));
                        if (velocity > 0) {
                            externalMelody.noteOn(note.channel(), note.midiNote(), velocity);
                            sounding.add(key);
                        }
                    } else if (sounding.contains(key)) {
                        externalMelody.noteOff(note.channel(), note.midiNote());
                        sounding.remove(key);
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException exception) {
                failure.compareAndSet(null, exception);
                running = false;
            } finally {
                releaseAll(sounding);
            }
        }

        private void releaseAll(Set<Integer> sounding) {
            for (int key : sounding) {
                try {
                    externalMelody.noteOff(key / 128, key % 128);
                } catch (RuntimeException ignored) {
                    // Best effort: the device may already be gone.
                }
            }
        }

        private void join(Thread thread) {
            if (thread == null) {
                return;
            }
            try {
                thread.join();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private record BarHit(double beat, Sample sample, float velocity) {
    }

    private record SynthKey(int midiNote, int frameCount, Glide glide) {
    }

    private record ShapeKey(Sample sample, Envelope envelope, int heldFrames) {
    }

    /** A drum's sample, shaped by its note's envelope when it has one, rendered once per shape. */
    private Sample drumSample(Drum drum, Note note, Transport transport, Map<ShapeKey, Sample> cache) {
        Sample sample = samples.sample(drum);
        Envelope envelope = note.envelope();
        if (!envelope.shapes()) {
            return sample;
        }
        int heldFrames = envelope.releaseSeconds() > 0.0 ? (int) transport.frameAtBeat(note.durationBeats()) : -1;
        return cache.computeIfAbsent(new ShapeKey(sample, envelope, heldFrames),
                key -> key.sample().shaped(envelope, key.heldFrames(), sampleRate));
    }

    /** One sounding note: either a rendered {@link Sample} played back, or a live {@link VoiceSource}. */
    private static final class VoiceSlot {
        private LevelMeters meter;
        // where it is told again if it goes straight to the mix
        private LevelMeters heard;
        private Sample sample;
        private VoiceSource source;
        private long startFrame;
        private float gain;
        // what a voice writes into, one frame at a time: a stereo sample keeps its two channels
        private final float[] stereo = new float[CHANNELS];
        // the track the voice plays for, whose gain it follows; -1 for none
        private int track = -1;
        // the synth bus it plays into, or null for the mix itself
        private float[] out;
        private boolean active;

        private void trigger(Sample sample, long startFrame, float gain) {
            this.track = -1;
            this.out = null;
            this.sample = sample;
            this.source = null;
            this.startFrame = startFrame;
            this.gain = gain;
            this.active = true;
        }

        private boolean isLive() {
            return source != null;
        }

        private void trigger(VoiceSource source, long startFrame, float gain) {
            this.track = -1;
            this.out = null;
            this.sample = null;
            this.source = source;
            this.startFrame = startFrame;
            this.gain = gain;
            this.active = true;
        }

        private long remainingFrames(long position) {
            if (source != null) {
                // a live voice has no length to compare, so it is the last thing a new note steals
                return Long.MAX_VALUE;
            }
            long played = Math.max(0L, position - startFrame);
            return sample.frameCount() - played;
        }

        private void render(float[] mix, TrackGains gains, long blockStart, long fromFrame, long toFrame) {
            long firstFrame = Math.max(fromFrame, startFrame);
            if (source != null) {
                renderSource(mix, gains, blockStart, firstFrame, toFrame);
                return;
            }
            long sampleFrame = firstFrame - startFrame;
            for (long frame = firstFrame; frame < toFrame && sampleFrame < sample.frameCount();
                 frame++, sampleFrame++) {
                int outputFrame = (int) (frame - blockStart);
                float level = gain * trackGain(gains, outputFrame);
                float left = sample.leftAt((int) sampleFrame) * level;
                float right = sample.rightAt((int) sampleFrame) * level;
                mix[outputFrame * CHANNELS] += left;
                mix[outputFrame * CHANNELS + 1] += right;
                if (meter != null) meter.add(track, outputFrame, left, right);
                if (heard != null) heard.add(track, outputFrame, left, right);
            }
            if (sampleFrame >= sample.frameCount()) {
                active = false;
            }
        }

        /** The frames come one at a time and in order, which is all {@link VoiceSource} promises. */
        private void renderSource(float[] mix, TrackGains gains, long blockStart, long firstFrame, long toFrame) {
            for (long frame = firstFrame; frame < toFrame; frame++) {
                if (source.finished()) {
                    active = false;
                    source = null;
                    return;
                }
                int outputFrame = (int) (frame - blockStart);
                float level = gain * trackGain(gains, outputFrame);
                source.next(stereo);
                mix[outputFrame * CHANNELS] += stereo[0] * level;
                mix[outputFrame * CHANNELS + 1] += stereo[1] * level;
                if (meter != null) meter.add(track, outputFrame, stereo[0] * level, stereo[1] * level);
                if (heard != null) heard.add(track, outputFrame, stereo[0] * level, stereo[1] * level);
            }
        }

        private float trackGain(TrackGains gains, int offset) {
            return gains == null ? 1.0f : gains.at(track, offset);
        }
    }
}

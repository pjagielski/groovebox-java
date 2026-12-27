package io.groovebox.app;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.Control;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.spi.MixerProvider;

/**
 * An audio device that plays nothing, for filming the box. Its one line takes the engine's bytes
 * at the pace a sound card would, so the clock, the playhead and the meters move in real time,
 * while what is heard reaches the film only through the {@code WavTape} the take records to.
 *
 * <p>Java Sound finds it through the service file of the film source set, and picks it only when
 * {@link #select()} names it, so nothing else on the classpath ends up silent by accident.
 */
public final class SilentOutput extends MixerProvider {
    static final Mixer.Info INFO = new Mixer.Info("Groovebox film", "groovebox", "Silent output", "1") { };

    /** Makes every line Java Sound hands out from now on a silent one, and checks it took. */
    static void select() throws Exception {
        System.setProperty("javax.sound.sampled.SourceDataLine", SilentOutput.class.getName() + "#" + INFO.getName());
        var line = javax.sound.sampled.AudioSystem.getSourceDataLine(new AudioFormat(44100, 16, 2, true, false));
        if (!Proxy.isProxyClass(line.getClass())) {
            throw new IllegalStateException("the silent output was not picked, and a take would play out loud");
        }
    }

    @Override
    public Mixer.Info[] getMixerInfo() {
        return new Mixer.Info[] {INFO};
    }

    @Override
    public Mixer getMixer(Mixer.Info info) {
        return proxy(Mixer.class, (self, method, args) -> switch (method.getName()) {
            case "getMixerInfo" -> INFO;
            case "isLineSupported" -> true;
            case "getMaxLines" -> 1;
            case "getLine" -> proxy(SourceDataLine.class, new PacedLine());
            default -> plain(self, method, args);
        });
    }

    /** A line drained by the wall clock: what was written leaves at the frame rate once started. */
    private static final class PacedLine implements InvocationHandler {
        private AudioFormat format = new AudioFormat(44100, 16, 2, true, false);
        private int bufferBytes = 4096 * 4;
        private long started;
        private volatile long written;
        private boolean open;

        @Override
        public Object invoke(Object self, Method method, Object[] args) throws Exception {
            return switch (method.getName()) {
                case "open" -> {
                    if (args != null && args.length > 0) {
                        format = (AudioFormat) args[0];
                    }
                    if (args != null && args.length > 1) {
                        bufferBytes = (Integer) args[1];
                    }
                    open = true;
                    yield null;
                }
                case "start" -> {
                    if (started == 0) {
                        started = System.nanoTime();
                    }
                    yield null;
                }
                case "write" -> write((Integer) args[2]);
                case "getLongFramePosition" -> played();
                case "getFramePosition" -> (int) played();
                case "getMicrosecondPosition" -> (long) (played() * 1e6 / format.getFrameRate());
                case "available" -> bufferBytes - (int) ((written - played()) * format.getFrameSize());
                case "getBufferSize" -> bufferBytes;
                case "getFormat" -> format;
                case "getLineInfo" -> new DataLine.Info(SourceDataLine.class, format);
                case "isOpen" -> open;
                case "isRunning", "isActive" -> started != 0;
                case "drain" -> {
                    while (played() < written) {
                        Thread.sleep(1);
                    }
                    yield null;
                }
                case "flush" -> {
                    written = played();
                    yield null;
                }
                case "close" -> {
                    open = false;
                    yield null;
                }
                case "getControls" -> new Control[0];
                case "isControlSupported" -> false;
                default -> plain(self, method, args);
            };
        }

        /** Blocks while the buffer is full, as a real line does, which is what paces the engine. */
        private int write(int bytes) throws InterruptedException {
            int frameSize = format.getFrameSize();
            while ((written - played()) * frameSize + bytes > bufferBytes) {
                Thread.sleep(1);
            }
            written += bytes / frameSize;
            return bytes;
        }

        private long played() {
            if (started == 0) {
                return 0;
            }
            return Math.min(written, (long) ((System.nanoTime() - started) * format.getFrameRate() / 1e9));
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Line> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(SilentOutput.class.getClassLoader(), new Class<?>[] {type}, handler);
    }

    /** What any other call gets: the identity methods of an object, and nothing for the rest. */
    private static Object plain(Object self, Method method, Object[] args) {
        return switch (method.getName()) {
            case "equals" -> self == args[0];
            case "hashCode" -> System.identityHashCode(self);
            case "toString" -> "silent " + method.getDeclaringClass().getSimpleName();
            default -> {
                Class<?> type = method.getReturnType();
                if (type == boolean.class) {
                    yield false;
                } else if (type == int.class) {
                    yield 0;
                } else if (type == long.class) {
                    yield 0L;
                } else if (type == float.class) {
                    yield 0f;
                } else if (type.isArray()) {
                    yield java.lang.reflect.Array.newInstance(type.getComponentType(), 0);
                }
                yield null;
            }
        };
    }
}

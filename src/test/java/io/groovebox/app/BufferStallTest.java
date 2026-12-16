package io.groovebox.app;

import io.groovebox.audio.AudioEngine.OutputBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BufferStallTest {
    @Test
    void aFiftyMillisecondWritePauseEmptiesOnlyTheTwoSmallerBuffers() {
        var two = new BufferStall(OutputBuffer.TWO_BLOCKS);
        var four = new BufferStall(OutputBuffer.FOUR_BLOCKS);
        var eight = new BufferStall(OutputBuffer.EIGHT_BLOCKS);

        assertEquals(23.22, two.remaining(0), .01);
        assertEquals(13.22, two.remaining(10), .01);
        assertEquals(0, two.remaining(50));
        assertEquals(26.78, two.gap(), .01);
        assertEquals(3.56, four.gap(), .01);
        assertEquals(0, eight.gap());
        assertEquals(42.88, eight.remaining(50), .01);
    }
}

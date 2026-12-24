package demo.trailer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.jupiter.api.Test;

class VoiceTest {

    @Test
    void saysTitlesAsSentences() {
        assertEquals("Rule one: no windows.", Voice.sentence("RULE ONE: NO WINDOWS"));
        assertEquals("She and I. Forever?", Voice.sentence(" SHE AND I. FOREVER? "));
        assertEquals("", Voice.sentence(" "));
    }

    @Test
    void speaks() throws Exception {
        var voice = new Voice();
        voice.start(null);
        byte[] wav = voice.say("SOMEBODY WANTED A WINDOW").get();
        voice.stop(null);
        double seconds = (wav.length - 44) / 48000.0;
        assertTrue(seconds > 0.8 && seconds < 4, seconds + " seconds");
        var sound = ByteBuffer.wrap(wav, 44, wav.length - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        int loudest = 0;
        while (sound.hasRemaining()) {
            loudest = Math.max(loudest, Math.abs(sound.get()));
        }
        assertTrue(loudest > 3000, "loudest " + loudest);
    }
}

package demo.trailer;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import com.qxotic.jinfer.SpeechOptions;
import com.qxotic.jinfer.media.Media;
import com.qxotic.jinfer.models.inflect2.Inflect2;
import com.qxotic.jinfer.models.inflect2.InflectTTS;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jboss.logging.Logger;

/** The narrator: a small speech network in jinfer, on the CPU, so that the GPU is free for the film. The page makes the voice deeper. */
@ApplicationScoped
public class Voice {

    private static final Logger LOG = Logger.getLogger("Trailer");
    private static final int REMEMBERED = 64;

    private final ExecutorService thread = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("voice").daemon().factory());
    private final Map<String, byte[]> said = new LinkedHashMap<>(16, 0.75f, true) { // only the voice thread touches it
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > REMEMBERED;
        }
    };
    private InflectTTS speech;
    private Inflect2.State state;

    void start(@Observes StartupEvent event) {
        thread.execute(() -> {
            try {
                load(Files.VOICE.get(done -> { }), Files.LEXICON.get(done -> { }));
                long begin = System.nanoTime();
                byte[] first = speak("One film. One wish. One virtual machine.");
                LOG.infof("the narrator is ready after %d ms: %.1f s of speech in %d ms on the CPU", Start.millis(), (first.length - 44) / 2.0 / speech.sampleRate(), (System.nanoTime() - begin) / 1_000_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception | LinkageError e) { // a trailer works without a narrator
                LOG.warnf("no narrator: %s", e);
                speech = null;
            }
        });
    }

    void stop(@Observes ShutdownEvent event) {
        thread.shutdownNow();
    }

    /** @return a WAV file, or nothing if there is no narrator. Waits while the network loads. */
    CompletableFuture<byte[]> say(String title) {
        return CompletableFuture.supplyAsync(() -> speech == null ? new byte[0] : said.computeIfAbsent(sentence(title), this::speak), thread);
    }

    // tag::voice[]
    private void load(Path model, Path lexicon) throws IOException {
        speech = InflectTTS.load(model, Arena.ofAuto(), lexicon); // 10 MB of weights, used where they are in the file
        state = speech.newState();
    }

    private byte[] speak(String sentence) {
        int[] sounds = speech.phonemizer().phonemize(sentence);
        Media.Audio audio = speech.synthesize(state, sounds, SpeechOptions.speed(0.95));
        return wav(audio.pcm(), audio.sampleRate());
    }

    /** Titles are in capitals; the network should not spell them out. */
    static String sentence(String title) {
        String lower = title.strip().toLowerCase(Locale.ROOT).replaceAll("\\bi\\b", "I");
        if (lower.isEmpty()) {
            return "";
        }
        String line = Pattern.compile("(^|[.!?] )\\p{L}").matcher(lower).replaceAll(start -> start.group().toUpperCase(Locale.ROOT));
        return line.matches(".*[.!?]") ? line : line + ".";
    }
    // end::voice[]

    static byte[] wav(float[] sound, int rate) {
        var file = ByteBuffer.allocate(44 + 2 * sound.length).order(ByteOrder.LITTLE_ENDIAN);
        file.put("RIFF".getBytes()).putInt(36 + 2 * sound.length).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1);
        file.putInt(rate).putInt(2 * rate).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(2 * sound.length);
        for (float value : sound) {
            file.putShort((short) Math.round(Math.clamp(value, -1f, 1f) * 32767));
        }
        return file.array();
    }
}

package demo.trailer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The networks on the GPU. The numbers to compare with come from the tokenizers library and from ONNX Runtime. */
class EyeTest {

    private static Eye eye;

    @BeforeAll
    static void open() throws Exception {
        Tools.settings();
        eye = new Eye(Files.VISION.get(done -> { }), Files.TEXT.get(done -> { }), Files.TOKENIZER.get(done -> { }), Files.DEPTH.get(done -> { }));
    }

    @AfterAll
    static void close() {
        eye.close();
    }

    @Test
    void cutsSentencesAsClipDoes() throws Exception {
        var words = new Words(Files.TOKENIZER.get(done -> { }));
        int[] lonely = words.numbers("a lonely girl in the snow");
        assertArrayEquals(new int[] {49406, 320, 12368, 1611, 530, 518, 2583, 49407, 49407}, Arrays.copyOf(lonely, 9));
        assertArrayEquals(new int[] {49406, 320, 5471, 7321, 256, 49407}, Arrays.copyOf(words.numbers(" A dragon attacks! "), 6));
        assertEquals(Words.LENGTH, words.numbers("very ".repeat(200)).length);
    }

    @Test
    void readsAsOnnxRuntimeDoes() {
        float[] numbers = eye.read("a lonely girl in the snow");
        float[] expected = {0.02152f, 0.31321f, -0.02483f, 0.16589f, -0.14828f, 0.12523f, 0.27264f, 0.04971f};
        double scale = numbers[1] / expected[1]; // these are before the length is made 1
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i] * scale, numbers[i], 1e-4, "number " + i);
        }
    }

    @Test
    void knowsTheStyleOfAWish() {
        float[] kinds = eye.read(Style.sentences());
        var wishes = java.util.Map.ofEntries(java.util.Map.entry("a western", Style.WESTERN), java.util.Map.entry("a scary film about a haunted house", Style.HORROR),
                java.util.Map.entry("a romantic comedy", Style.ROMANCE), java.util.Map.entry("a film noir", Style.NOIR), java.util.Map.entry("a war film", Style.WAR),
                java.util.Map.entry("a cooking show", Style.COMEDY), java.util.Map.entry("an alien invasion", Style.SPACE), java.util.Map.entry("a wildlife documentary", Style.NATURE),
                java.util.Map.entry("a wizard and a dragon", Style.EPIC), java.util.Map.entry("a film about losing a friend", Style.DRAMA));
        int right = 0;
        for (var wish : wishes.entrySet()) {
            Style style = Style.of(eye.read("a film still from " + wish.getKey()), kinds);
            System.out.println(wish.getKey() + ": " + style);
            right += style == wish.getValue() ? 1 : 0;
        }
        assertTrue(right >= 8, right + " of 10");
    }

    @Test
    void seesWhatIsInAFilm() throws Exception {
        byte[][] sheet = Film.SPRITE_FRIGHT.sheet(5);
        var together = new byte[Eye.TOGETHER * 3 * Eye.SIDE * Eye.SIDE];
        for (int i = 0; i < Eye.TOGETHER; i++) {
            System.arraycopy(sheet[i], 0, together, i * sheet[i].length, sheet[i].length);
        }
        float[] seen = eye.look(together);
        double animation = mean(seen, eye.read("a still from an animated film with a forest"));
        double office = mean(seen, eye.read("a black and white photo of an office"));
        assertTrue(animation > office + 0.03, animation + " and " + office);
    }

    @Test
    void knowsThatTheGroundIsNear() {
        var picture = new byte[3 * Eye.WIDE * Eye.HIGH]; // a blue sky over a green field that gets lighter to the front
        for (int y = 0; y < Eye.HIGH; y++) {
            for (int x = 0; x < Eye.WIDE; x++) {
                int at = 3 * (y * Eye.WIDE + x);
                boolean sky = y < Eye.HIGH / 2;
                picture[at] = (byte) (sky ? 120 : y / 2);
                picture[at + 1] = (byte) (sky ? 170 : 60 + y / 2);
                picture[at + 2] = (byte) (sky ? 230 : 30);
            }
        }
        byte[] near = eye.near(picture);
        int top = near[20 * Eye.WIDE + 196] & 255;
        int bottom = near[(Eye.HIGH - 5) * Eye.WIDE + 196] & 255;
        assertTrue(bottom > top + 60, "sky " + top + ", ground " + bottom);
    }

    private static double mean(float[] seen, float[] sentence) {
        double sum = 0;
        for (int i = 0; i < seen.length; i++) {
            sum += seen[i] * sentence[i % Alike.NUMBERS];
        }
        return sum / Eye.TOGETHER;
    }
}

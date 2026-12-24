package demo.trailer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class CutTest {

    private static final Cut.Wish WISH = new Cut.Wish("a dog", "GOOD BOY");
    private static final Cut.Likeness NOTHING_ALIKE_BUT_NEIGHBOURS = (a, b) -> Math.abs(a - b) < 2 ? 1 : 0;

    @Test
    void readsWhatTheModelWrites() {
        var titles = Cut.titles("{\"cliches\":[\"a duel\"],\"name\":\"Dust and Debt\",\"titles\":[\"He broke it\",\"He broke it\",\"High noon\"]}");
        assertEquals("DUST AND DEBT", titles.name());
        assertEquals(List.of("HE BROKE IT", "HIGH NOON"), titles.titles());
        assertEquals("HIGH NOON", titles.at(2));
        assertEquals("", titles.at(1));
        assertEquals("DUST AND DEBT", titles.at(Cut.SHOTS - 1));
        assertEquals("a dog", Cut.see("\n{\"see\":\"a dog\"}"));
    }

    @Test
    void forgivesAForgottenBracketAndIgnoresTalk() {
        assertEquals(List.of("ONE", "TWO"), Cut.titles("{\"name\":\"X\",\"titles\":[\"One\",\"Two\"}").titles());
        assertNull(Cut.titles("Sure, here is your trailer}"));
        assertEquals("", Cut.see("Sure}"));
        assertEquals("", Cut.see("{\"see\": }"));
    }

    @Test
    void readsShotsAlsoWhenTheyAreAllInOneObject() {
        for (String text : List.of("{\"cliches\":[\"a\"],\"name\":\"X\",\"titles\":[\"One\",\"Two\"]}\n{\"see\":\"a dog\"}\n{\"see\":\"a cat\"}",
                "{\"cliches\": [\"a\"], \"name\": \"X\", \"titles\": [\"One\", \"Two\"], \"see\": \"a dog\", \"see\": \"a cat\"}", "{\"name\":\"X\",\"titles\":[\"One\",\"Two\"}\n{\"see\":\"a dog\"}{\"see\":\"a cat\"}")) {
            var line = new StringBuilder();
            var parts = new ArrayList<String>();
            for (char letter : text.toCharArray()) { // as it comes from the model
                line.append(letter);
                for (int end = Cut.end(line); end >= 0; end = Cut.end(line)) {
                    parts.add(line.substring(0, end));
                    line.delete(0, end);
                }
            }
            assertEquals(3, parts.size(), text);
            assertEquals(List.of("ONE", "TWO"), Cut.titles(parts.get(0)).titles());
            assertEquals("a dog", Cut.see(parts.get(1)));
            assertEquals("a cat", Cut.see(parts.get(2)));
        }
    }

    @Test
    void takesTheBestStillThatCanBeUsed() {
        var fits = new float[400];
        var usable = new boolean[400];
        Arrays.fill(usable, true);
        Arrays.fill(fits, 100, 110, 5); // the best, but these are credits
        Arrays.fill(usable, 100, 110, false);
        Arrays.fill(fits, 200, 210, 3);
        var shot = Cut.shot(0, WISH, fits, new float[400], usable, NOTHING_ALIKE_BUT_NEIGHBOURS, List.of(), 3.4, 0.5);
        assertTrue(shot.still() >= 198 && shot.still() <= 205, "still " + shot.still());
        assertEquals(7, shot.stills());
        assertEquals("GOOD BOY", shot.say());
        var next = Cut.shot(1, WISH, fits, new float[400], usable, NOTHING_ALIKE_BUT_NEIGHBOURS, List.of(shot.still()), 2.4, 0.5);
        assertTrue(Math.abs(next.still() - shot.still()) >= 6, "shots " + shot.still() + " and " + next.still());
    }

    @Test
    void fillsATrailerFromAShortVideo() {
        var usable = new boolean[50]; // 25 seconds
        Arrays.fill(usable, true);
        var used = new ArrayList<Integer>();
        for (int i = 0; i < Cut.SHOTS; i++) {
            var shot = Cut.shot(i, WISH, new float[50], new float[50], usable, NOTHING_ALIKE_BUT_NEIGHBOURS, used, Style.HORROR.rhythm[i], 0.5);
            assertNotNull(shot, "shot " + i);
            assertTrue(shot.still() + shot.stills() <= 50);
            used.add(shot.still());
        }
    }
}

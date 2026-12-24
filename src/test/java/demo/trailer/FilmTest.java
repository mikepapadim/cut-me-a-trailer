package demo.trailer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FilmTest {

    @Test
    void knowsWhereNamesAreOverThePicture() {
        assertTrue(Film.SINTEL.named(20));
        assertTrue(Film.SINTEL.named(180));
        assertFalse(Film.SINTEL.named(100));
        assertFalse(Film.SPRITE_FRIGHT.named(180));
    }

    @Test
    void hasAllItsStills() throws Exception {
        for (Film film : Film.values()) {
            int last = (film.stills - 1) / 100;
            assertEquals(film.stills - 100 * last, film.sheet(last).length);
        }
    }
}

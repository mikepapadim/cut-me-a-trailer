package demo.trailer;

import java.util.ArrayList;
import java.util.List;

/** How a kind of film looks, sounds and moves. The page has the colours and the music; here are the words for it, and the rhythm. */
enum Style {

    HORROR(new double[] {3.6, 2.8, 3.2, 2.4, 2.8, 1.8, 2.8, 1.6, 2.6, 0.8, 0.7, 0.7, 0.6, 4.8}, "a horror film", "a ghost story", "a zombie film", "a monster film"),
    NOIR(new double[] {3.4, 2.8, 3.0, 2.4, 2.8, 2.0, 2.8, 1.8, 2.6, 1.5, 1.4, 1.4, 1.3, 4.8}, "a film noir", "a crime thriller", "a detective mystery", "a spy film"),
    ROMANCE(new double[] {3.6, 2.8, 3.2, 2.6, 3.0, 2.4, 3.0, 2.2, 2.8, 1.7, 1.6, 1.6, 1.5, 4.8}, "a love story", "a romantic film", "a wedding"),
    COMEDY(new double[] {2.8, 1.8, 2.6, 1.6, 2.4, 1.4, 2.6, 1.2, 2.4, 1.0, 0.9, 0.9, 0.8, 4.4}, "a comedy", "a cooking show", "a film for small children", "a musical", "a holiday advertisement", "a silly parody"),
    WAR(new double[] {3.2, 2.0, 2.8, 1.6, 2.6, 1.2, 2.6, 1.2, 2.4, 0.7, 0.6, 0.6, 0.5, 4.6}, "a war film", "an action film", "a disaster film", "a sports film", "a heist film"),
    EPIC(new double[] {3.6, 2.6, 3.2, 2.2, 2.8, 1.8, 2.8, 1.6, 2.6, 1.1, 1.0, 1.0, 0.9, 5.0}, "an epic fantasy", "an adventure film", "a superhero film", "a film about knights and dragons"),
    SPACE(new double[] {3.4, 2.4, 3.0, 2.0, 2.6, 1.6, 2.6, 1.4, 2.4, 1.0, 0.9, 0.9, 0.8, 4.8}, "a science fiction film", "a film about robots", "a film about space and aliens"),
    NATURE(new double[] {4.0, 3.2, 3.4, 2.8, 3.0, 2.4, 3.0, 2.2, 2.8, 1.9, 1.8, 1.8, 1.7, 4.8}, "a nature documentary", "a film about animals", "a travel film"),
    WESTERN(new double[] {3.8, 2.6, 3.2, 2.2, 2.8, 1.8, 2.8, 1.6, 2.6, 1.0, 0.9, 0.9, 0.8, 4.8}, "a western", "a film about cowboys"),
    DRAMA(new double[] {4.0, 3.2, 3.4, 2.8, 3.2, 2.6, 3.0, 2.4, 2.8, 1.9, 1.8, 1.8, 1.7, 5.0}, "a sad drama", "a film about loneliness", "a tragedy");

    /** Seconds of each of the {@link Cut#SHOTS} shots. */
    final double[] rhythm;
    private final List<String> kinds;

    Style(double[] rhythm, String... kinds) {
        this.rhythm = rhythm;
        this.kinds = List.of(kinds);
    }

    /** All kinds of all styles, as sentences for {@link Eye#read}. */
    static List<String> sentences() {
        var all = new ArrayList<String>();
        for (Style style : values()) {
            style.kinds.forEach(kind -> all.add("a film still from " + kind));
        }
        return all;
    }

    /** The style whose kind means about the same as the wish. @param kinds 512 numbers for each of {@link #sentences()} */
    static Style of(float[] wish, float[] kinds) {
        Style best = DRAMA;
        double most = Double.NEGATIVE_INFINITY;
        int at = 0;
        for (Style style : values()) {
            for (int kind = 0; kind < style.kinds.size(); kind++, at += Alike.NUMBERS) {
                double like = 0;
                for (int i = 0; i < Alike.NUMBERS; i++) {
                    like += wish[i] * kinds[at + i];
                }
                if (like > most) {
                    most = like;
                    best = style;
                }
            }
        }
        return best;
    }
}

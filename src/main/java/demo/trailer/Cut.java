package demo.trailer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Chooses the stills where the shots of a trailer begin. */
final class Cut {

    /** What the language model wants to see and to say. */
    record Wish(String see, String say) {
    }

    /** @param still where the shot begins @param stills how many it takes @param others where else it could begin, the best first */
    record Shot(int number, String see, String say, int still, int stills, double seconds, double fit, List<Integer> others) {
    }

    /** The rhythm of every trailer: slow, then faster and faster, then the name. Seconds. */
    static final double[] RHYTHM = {3.4, 2.4, 3.0, 2.0, 2.6, 1.6, 2.4, 1.1, 1.1, 3.6};
    static final int OTHERS = 6;
    private static final double SAME_SHOT = 0.80; // neighbours that are less alike have a cut between them
    private static final int APART = 6; // stills between two shots
    private static final ObjectMapper JSON = new ObjectMapper();

    private Cut() {
    }

    /** One line of the model. @return null if it is not a shot */
    static Wish wish(String line) {
        int from = line.indexOf('{');
        int to = line.lastIndexOf('}');
        if (from < 0 || to < from) {
            return null;
        }
        try {
            var json = JSON.readTree(line.substring(from, to + 1));
            String see = clean(json.path("see").asText(""), 90);
            String say = clean(json.path("say").asText(""), 34).toUpperCase(Locale.ROOT);
            return see.isEmpty() ? null : new Wish(see, say);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String clean(String text, int most) {
        String clean = text.replaceAll("[\\p{Cntrl}<>{}\"]", "").strip();
        if (clean.length() <= most) {
            return clean;
        }
        int space = clean.lastIndexOf(' ', most);
        return clean.substring(0, space > 0 ? space : most);
    }

    // tag::cut[]
    /**
     * The still that fits the wish best, among those that can carry a shot: not black, not the credits, no cut in the middle, not
     * used, and not too much like what is used. The end of the film counts less: no spoilers.
     */
    static Shot shot(int number, Wish wish, float[] fits, boolean[] usable, Galaxy film, List<Integer> used, double step) {
        double seconds = RHYTHM[Math.min(number, RHYTHM.length - 1)];
        int stills = Math.max(1, (int) Math.round(seconds / step));
        int count = fits.length;
        double mean = IntStream.range(0, count).filter(i -> usable[i]).mapToDouble(i -> fits[i]).average().orElse(0);
        double spread = Math.sqrt(IntStream.range(0, count).filter(i -> usable[i]).mapToDouble(i -> (fits[i] - mean) * (fits[i] - mean)).average().orElse(1)) + 1e-9;
        var points = new double[count];
        for (int i = 0; i < count; i++) {
            points[i] = Double.NEGATIVE_INFINITY;
            if (i + stills > count) {
                continue;
            }
            double fit = 0;
            boolean good = true;
            int cuts = 0;
            for (int j = i; j < i + stills && good; j++) {
                good = usable[j];
                fit += (fits[j] - mean) / spread;
                cuts += j > i && film.alike(j - 1, j) < SAME_SHOT ? 1 : 0;
            }
            if (!good) {
                continue;
            }
            double repeats = 0;
            for (int other : used) {
                if (Math.abs(other - i) < APART + stills) {
                    good = false;
                    break;
                }
                repeats = Math.max(repeats, film.alike(i, other) - 0.75);
            }
            if (good) {
                points[i] = fit / stills - 0.9 * cuts - 6 * repeats - (i > 0.8 * count ? 0.5 : 0);
            }
        }
        var best = new ArrayList<Integer>();
        while (best.size() <= OTHERS) {
            int top = -1;
            for (int i = 0; i < count; i++) {
                int still = i;
                if (points[i] > (top < 0 ? Double.NEGATIVE_INFINITY : points[top]) && best.stream().noneMatch(b -> Math.abs(b - still) < APART)) {
                    top = i;
                }
            }
            if (top < 0) {
                break;
            }
            best.add(top);
        }
        if (best.isEmpty()) {
            return null;
        }
        int still = best.getFirst();
        return new Shot(number, wish.see(), wish.say(), still, stills, seconds, (fits[still] - mean) / spread, List.copyOf(best.subList(1, best.size())));
    }
    // end::cut[]
}

package demo.trailer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Chooses the stills where the shots of a trailer begin. */
final class Cut {

    /** What the language model wants to see and to say. */
    record Wish(String see, String say) {
    }

    /** The words on the screen: four titles, and the new name of the film. */
    record Titles(String name, List<String> titles) {

        /** Every second shot has a title, and the last one has the name. */
        String at(int shot) {
            return shot == RHYTHM.length - 1 ? name : shot % 2 == 0 && shot / 2 < titles.size() ? titles.get(shot / 2) : "";
        }
    }

    /** @param still where the shot begins @param stills how many it takes @param others where else it could begin, the best first */
    record Shot(int number, String see, String say, int still, int stills, double seconds, double fit, List<Integer> others) {
    }

    /** How alike two stills are; 1 is the same. */
    interface Likeness {
        float alike(int a, int b);
    }

    /** The rhythm of every trailer: slow, then faster and faster, then the name. Seconds. */
    static final double[] RHYTHM = {3.4, 2.4, 3.0, 2.0, 2.6, 1.6, 2.4, 1.1, 1.1, 3.6};
    static final int OTHERS = 6;
    private static final double SAME_SHOT = 0.80; // neighbours that are less alike have a cut between them
    private static final double MOOD = 0.5; // how much the feeling of a still counts, next to what it shows
    private static final java.util.Random CHANCE = new java.util.Random();
    private static final int APART = 6; // stills between two shots
    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");
    private static final ObjectMapper JSON = new ObjectMapper();

    private Cut() {
    }

    /** The first line of the model. @return null if it is something else */
    static Titles titles(String line) {
        var name = NAME.matcher(line);
        int from = line.indexOf("\"titles\"");
        if (!name.find() || from < 0) {
            return null;
        }
        var titles = new ArrayList<String>(); // read by hand: the model sometimes forgets a bracket
        var quoted = QUOTED.matcher(line.substring(from + 8));
        while (quoted.find() && titles.size() < 4) {
            String clean = clean(quoted.group(1), 38).toUpperCase(Locale.ROOT);
            if (!clean.isEmpty() && clean.length() == quoted.group(1).strip().length() && !titles.contains(clean) && !clean.equals("NAME")) {
                titles.add(clean);
            }
        }
        return new Titles(clean(name.group(1), 28).toUpperCase(Locale.ROOT), titles);
    }

    /** What a shot should show. @return empty if the line is something else */
    static String see(String line) {
        JsonNode json = json(line);
        return json == null ? "" : clean(json.path("see").asText(""), 90);
    }

    private static JsonNode json(String line) {
        int from = line.indexOf('{');
        int to = line.lastIndexOf('}');
        try {
            return from < 0 || to < from ? null : JSON.readTree(line.substring(from, to + 1));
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
    static Shot shot(int number, Wish wish, float[] shows, float[] feels, boolean[] usable, Likeness film, List<Integer> used, double step) {
        double seconds = RHYTHM[Math.min(number, RHYTHM.length - 1)];
        int stills = Math.max(1, (int) Math.round(seconds / step));
        int count = shows.length;
        double[] fits = standard(shows, usable);
        double[] moods = standard(feels, usable);
        var points = new double[count];
        for (int apart : new int[] {APART + stills, stills, 0}) { // a short video has no room for ten shots that are far apart
            if (points(points, stills, fits, moods, usable, film, used, apart)) {
                break;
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
        // the best few are all good: chance decides, so that no two trailers are the same
        int still = best.get(0);
        for (int other : best) {
            if (points[other] > points[best.get(0)] - 0.5 && CHANCE.nextInt(3) == 0) {
                still = other;
            }
        }
        int chosen = still;
        return new Shot(number, wish.see(), wish.say(), still, stills, seconds, fits[still], best.stream().filter(i -> i != chosen).toList());
    }

    /** What each still is worth as the beginning of a shot. @return whether there is one at all */
    private static boolean points(double[] points, int stills, double[] fits, double[] moods, boolean[] usable, Likeness film, List<Integer> used, int apart) {
        boolean some = false;
        int count = points.length;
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
                fit += fits[j] + MOOD * moods[j];
                cuts += j > i && film.alike(j - 1, j) < SAME_SHOT ? 1 : 0;
            }
            if (!good) {
                continue;
            }
            double repeats = 0;
            for (int other : used) {
                if (Math.abs(other - i) < apart) {
                    good = false;
                    break;
                }
                repeats = Math.max(repeats, film.alike(i, other) - 0.75);
            }
            if (good) {
                some = true;
                points[i] = fit / stills - 0.9 * cuts - 6 * repeats - (i > 0.8 * count ? 0.5 : 0);
            }
        }
        return some;
    }
    // end::cut[]

    /** So that 0 is an ordinary still, and 1 is a good one. */
    private static double[] standard(float[] values, boolean[] usable) {
        double mean = IntStream.range(0, values.length).filter(i -> usable[i]).mapToDouble(i -> values[i]).average().orElse(0);
        double spread = Math.sqrt(IntStream.range(0, values.length).filter(i -> usable[i]).mapToDouble(i -> (values[i] - mean) * (values[i] - mean)).average().orElse(1)) + 1e-9;
        return IntStream.range(0, values.length).mapToDouble(i -> (values[i] - mean) / spread).toArray();
    }
}

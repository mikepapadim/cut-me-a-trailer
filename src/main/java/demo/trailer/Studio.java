package demo.trailer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;
import uk.ac.manchester.tornado.api.enums.TornadoVMBackendType;
import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;

/** One thread owns the networks and the map. Everything that needs them waits in a queue. */
@ApplicationScoped
public class Studio {

    /** Hears what happens. */
    interface Page {
        void text(Map<String, ?> message);

        void bytes(byte[] message);
    }

    public record Status(boolean ready, boolean director, String problem, String doing, double progress, String device, String way, String film, int stills, double lookMillis) {
    }

    private static final Logger LOG = Logger.getLogger("Trailer");
    private static final int SETTLED = 700; // steps of the map
    private static final int THINGS_TOLD = 9;
    /** What the networks look for, to tell the director what is in a film. */
    private static final List<String> THINGS = List.of("a girl", "a boy", "a woman", "a man", "an old man", "a group of friends", "a crowd", "a baby", "a warrior", "a soldier", "a robot", "a monster",
            "a dragon", "a small dragon", "a dog", "a cat", "a bird", "a horse", "a llama", "an insect", "a fish", "mushrooms", "a mushroom creature", "an elf", "a skeleton", "a ghost", "a scared face",
            "a crying face", "a smiling face", "an angry face", "a surprised face", "a close-up of eyes", "hands", "a kiss", "a hug", "a dance", "a fight", "a chase", "someone running", "someone falling",
            "someone sleeping", "someone screaming", "a sword", "a knife", "a gun", "a phone", "a book", "a camera", "food", "a fire", "an explosion", "smoke", "blood", "a glowing light", "magic", "the moon",
            "the sun", "stars", "clouds", "a storm", "rain", "snow", "ice", "a mountain", "a desert", "a forest", "a dark forest at night", "a tree", "flowers", "grass", "a river", "the sea", "a beach", "a cave",
            "a city", "a street", "a market", "a village", "a castle", "ruins", "a house", "a room", "a kitchen", "an office", "a door", "a staircase", "a bridge", "a tent", "a car", "a train", "an airplane",
            "a boat", "a spaceship", "a computer", "a beautiful landscape", "a sunset", "a battlefield", "a party", "a concert", "a sport", "a temple", "a map", "a machine");
    private static final List<String> USELESS = List.of("a black picture", "the end credits of a film, with many names", "white text on a dark background",
            "the logo and the title of a film, in large letters");

    @Inject
    Director director;

    private final LinkedBlockingQueue<Runnable> work = new LinkedBlockingQueue<>();
    private final CopyOnWriteArraySet<Page> pages = new CopyOnWriteArraySet<>();
    private volatile Status status = new Status(false, false, "", "Starting", 0, "", "", "", 0, 0);
    private volatile boolean open = true;
    private Thread thread;

    // only the GPU thread touches these
    private Eye eye;
    private Galaxy galaxy;
    private float[] things;
    private float[] kinds; // of films, for the style
    private float[] useless;
    private float[] numbers = new float[0];
    private int looked;
    private int expected;
    private double step = Film.STEP;
    private boolean mapped;
    private Film film; // null for a video of the visitor

    // the film that is ready for a trailer
    private volatile boolean[] usable = new boolean[0];
    private volatile String shows = "";
    private volatile int[] seen = new int[0]; // which things are in the film, the most frequent first
    private volatile float[] places = new float[0];

    void start(@Observes StartupEvent event) {
        thread = Thread.ofPlatform().name("gpu").daemon().start(() -> {
            try {
                run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable e) { // TornadoVM reports a missing GPU as an Error
                LOG.error("the demo has stopped", e);
                status = new Status(false, false, String.valueOf(e.getMessage()).lines().findFirst().orElse("unknown"), "", 0, "", "", "", 0, 0);
                tell();
            }
        });
    }

    void stop(@Observes ShutdownEvent event) throws InterruptedException {
        open = false;
        if (thread != null) {
            thread.join(2000);
        }
    }

    private void run() throws Exception {
        var paths = new ArrayList<java.nio.file.Path>();
        for (Files file : List.of(Files.VISION, Files.TEXT, Files.TOKENIZER, Files.DEPTH)) {
            paths.add(file.get(done -> doing("Downloading the networks", done)));
        }
        doing("Compiling Java for the GPU", 0);
        var driver = TornadoRuntimeProvider.getTornadoRuntime().getBackend(0);
        var backend = TornadoRuntimeProvider.getTornadoRuntime().getBackendType(0);
        String device = driver.getDevice(0).getPhysicalDevice().getDeviceName();
        eye = new Eye(paths.get(0), paths.get(1), paths.get(2), paths.get(3));
        galaxy = Galaxy.open(backend == TornadoVMBackendType.CUDA, backend == TornadoVMBackendType.METAL);
        status = new Status(false, false, "", "Looking at the film", 0, device, galaxy.way().words, "", 0, 0);
        useless = eye.read(USELESS);
        things = eye.read(THINGS.stream().map(thing -> "a film still of " + thing).toList());
        kinds = eye.read(Style.sentences());
        look(Film.SPRITE_FRIGHT);
        eye.near(new byte[3 * Eye.WIDE * Eye.HIGH]);
        LOG.infof("the GPU has looked at a film after %d ms: %s, products by %s", Start.millis(), device, galaxy.way().words);
        Thread.ofPlatform().name("director").daemon().start(this::warm);
        while (open) {
            Runnable next = moving() ? work.poll() : work.poll(200, TimeUnit.MILLISECONDS);
            if (next != null) {
                next.run();
            } else if (moving()) {
                long begin = System.nanoTime();
                for (int i = 0; i < 4; i++) {
                    places = galaxy.step();
                }
                bytes(1, places);
                Thread.sleep(Math.max(0, 33 - (System.nanoTime() - begin) / 1_000_000));
            }
        }
        galaxy.close();
        eye.close();
    }

    /** The model loads with its first question. Better now than when somebody waits for it. */
    private void warm() {
        try {
            director.direct("a dog", "a comedy").collect().asList().await().indefinitely();
            Status s = status;
            status = new Status(s.ready, true, s.problem, "", 1, s.device, s.way, s.film, s.stills, s.lookMillis);
            LOG.infof("the director is ready after %d ms", Start.millis());
        } catch (RuntimeException e) {
            LOG.error("the language model does not work", e);
            Status s = status;
            status = new Status(s.ready, false, "The language model does not work: " + e.getMessage(), "", 1, s.device, s.way, s.film, s.stills, s.lookMillis);
        }
        tell();
    }

    private boolean moving() {
        return mapped && !pages.isEmpty() && galaxy.steps() < SETTLED;
    }

    private void doing(String what, double progress) {
        Status s = status;
        if (!what.equals(s.doing) || progress - s.progress > 0.01 || progress == 0) {
            status = new Status(s.ready, s.director, s.problem, what, progress, s.device, s.way, s.film, s.stills, s.lookMillis);
            tell();
        }
    }

    // ---- looking at films

    void open(Film film) {
        work.add(() -> {
            try {
                if (!film.title.equals(status.film)) {
                    look(film);
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void look(Film film) throws Exception {
        begin(film.title, film.stills, Film.STEP);
        this.film = film;
        double nanos = 0;
        var rest = new ArrayList<byte[]>();
        for (int sheet = 0; sheet * 100 < film.stills; sheet++) {
            rest.addAll(Arrays.asList(film.sheet(sheet)));
            boolean last = (sheet + 1) * 100 >= film.stills;
            while (rest.size() >= Eye.TOGETHER || last && !rest.isEmpty()) {
                var some = rest.subList(0, Math.min(Eye.TOGETHER, rest.size()));
                long start = System.nanoTime();
                add(some);
                nanos += System.nanoTime() - start;
                some.clear();
            }
        }
        finish(nanos / 1e6 / film.stills);
    }

    /** A film of the visitor: its stills come from the page. */
    void begin(String title, int stills, double step) {
        Status s = status;
        mapped = false;
        looked = 0;
        expected = Math.min(stills, Alike.STILLS);
        this.step = step;
        film = null;
        numbers = new float[expected * Alike.NUMBERS];
        status = new Status(false, s.director, "", "Looking at the film", 0, s.device, s.way, title, expected, 0);
        tell();
    }

    void own(String title, int stills, double step) {
        work.add(() -> begin(title, stills, step));
    }

    /** @param colours up to {@link Eye#TOGETHER} stills of the visitor, one after the other */
    void own(byte[] colours) {
        work.add(() -> {
            int size = 3 * Eye.SIDE * Eye.SIDE;
            var some = new ArrayList<byte[]>();
            for (int at = 0; at + size <= colours.length && looked + some.size() < expected; at += size) {
                some.add(Arrays.copyOfRange(colours, at, at + size));
            }
            if (some.isEmpty()) {
                return;
            }
            long start = System.nanoTime();
            add(some);
            if (looked == expected) {
                finish((System.nanoTime() - start) / 1e6 / some.size());
            }
        });
    }

    private void add(List<byte[]> stills) {
        var together = new byte[Eye.TOGETHER * 3 * Eye.SIDE * Eye.SIDE];
        for (int i = 0; i < stills.size(); i++) {
            System.arraycopy(stills.get(i), 0, together, i * 3 * Eye.SIDE * Eye.SIDE, 3 * Eye.SIDE * Eye.SIDE);
        }
        float[] found = eye.look(together);
        System.arraycopy(found, 0, numbers, looked * Alike.NUMBERS, stills.size() * Alike.NUMBERS);
        looked += stills.size();
        send("looked", Map.of("stills", looked));
    }

    private void finish(double millis) {
        long start = System.nanoTime();
        galaxy.load(numbers, expected);
        double load = (System.nanoTime() - start) / 1e6;
        float[][] bad = galaxy.search(useless);
        var found = new float[THINGS.size()][];
        for (int from = 0; from < THINGS.size(); from += Galaxy.LINES) {
            int to = Math.min(from + Galaxy.LINES, THINGS.size());
            float[][] some = galaxy.search(Arrays.copyOfRange(things, from * Alike.NUMBERS, to * Alike.NUMBERS));
            System.arraycopy(some, 0, found, from, some.length);
        }
        var good = new boolean[expected];
        var votes = new int[THINGS.size()];
        for (int still = 0; still < expected; still++) {
            int best = 0;
            for (int thing = 1; thing < THINGS.size(); thing++) {
                best = found[thing][still] > found[best][still] ? thing : best;
            }
            float worst = -1;
            for (float[] fits : bad) {
                worst = Math.max(worst, fits[still]);
            }
            good[still] = worst < found[best][still] && (film == null || !film.named(still));
            if (good[still]) {
                votes[best]++;
            }
        }
        usable = good;
        seen = IntStream.range(0, votes.length).filter(i -> votes[i] > 1 && sure(found[i])).boxed().sorted(Collections.reverseOrder(java.util.Comparator.comparingInt(i -> votes[i]))).limit(24)
                .mapToInt(i -> i).toArray();
        shows = Arrays.stream(seen).mapToObj(THINGS::get).collect(Collectors.joining(", "));
        mapped = true;
        Status s = status;
        status = new Status(true, s.director, "", s.director ? "" : "Waking the director", 1, s.device, s.way, s.film, expected, millis);
        LOG.infof("%s: %d stills, %.1f ms each; map ready in %.0f ms; it shows %s", s.film, expected, millis, load, shows);
        tell();
        send("shows", Map.of("things", shows, "usable", good));
    }

    /** Whether the stills that fit a thing best fit it well. */
    private static boolean sure(float[] fits) {
        float[] sorted = fits.clone();
        Arrays.sort(sorted);
        return sorted.length < 5 || sorted[sorted.length - 5] > 0.27f;
    }

    // ---- trailers

    /** Some of the things in the film, by chance, but rather those that go with the wish. In another order each time: the model likes to follow a list. */
    private String some(float[] mood) {
        var chance = new java.util.SplittableRandom();
        return Arrays.stream(seen).boxed().sorted(java.util.Comparator.comparingDouble((Integer thing) -> {
            double like = 0;
            for (int i = 0; i < Alike.NUMBERS; i++) {
                like += mood[i] * things[thing * Alike.NUMBERS + i];
            }
            return -(14 * like + chance.nextDouble());
        })).limit(THINGS_TOLD).sorted(java.util.Comparator.comparingInt(thing -> chance.nextInt())).map(THINGS::get).collect(Collectors.joining(", "));
    }

    /** From a wish to a trailer. Each shot goes to the page as soon as its line is written. Runs on the thread of the request. */
    void direct(String wish, Page page) {
        if (!status.ready || !status.director) {
            page.text(message("problem", Map.of("text", "One moment, not everything is ready yet.")));
            return;
        }
        long start = System.nanoTime();
        var used = new ArrayList<Integer>();
        var line = new StringBuilder();
        var written = new StringBuilder();
        var titles = new Cut.Titles[] {new Cut.Titles("", List.of())};
        float[] mood = ask(() -> eye.read("a film still from " + wish));
        String told = ask(() -> some(mood));
        Style style = ask(() -> Style.of(mood, kinds));
        page.text(message("begin", Map.of("wish", wish, "things", told, "style", style.name().toLowerCase(java.util.Locale.ROOT))));
        for (int attempt = 0; attempt < 3 && used.size() < Cut.SHOTS; attempt++) { // now and then the model stops in the middle
            if (attempt > 0) {
                LOG.infof("the model stopped after %d shots; asking again", used.size());
            }
            line.setLength(0);
            String list = attempt == 0 ? told : ask(() -> some(mood)); // the same question gets the same answer
            director.direct(list, wish).subscribe().asStream().forEach(piece -> {
                written.append(piece);
                line.append(piece);
                int end;
                while ((end = Cut.end(line)) >= 0) {
                    take(line.substring(0, end), titles, mood, style, used, page, start);
                    line.delete(0, end);
                }
            });
        }
        page.text(message("cut", Map.of("shots", used.size(), "millis", (System.nanoTime() - start) / 1e6)));
        if (used.size() < Cut.SHOTS) {
            LOG.warnf("only %d shots for \"%s\": %s", used.size(), wish, written);
        }
    }

    private void take(String line, Cut.Titles[] titles, float[] mood, Style style, List<Integer> used, Page page, long start) {
        Cut.Titles words = Cut.titles(line);
        if (words != null && !titles[0].titles().isEmpty()) {
            return; // from an earlier attempt
        }
        if (words != null) {
            titles[0] = words;
            page.text(message("titles", Map.of("name", words.name(), "titles", words.titles(), "millis", (System.nanoTime() - start) / 1e6)));
            return;
        }
        String see = Cut.see(line);
        if (!see.isEmpty() && used.size() < Cut.SHOTS) {
            Cut.Shot shot = choose(used.size(), new Cut.Wish(see, titles[0].at(used.size())), mood, used, style.rhythm[used.size()]);
            if (shot != null) {
                used.add(shot.still());
                page.text(message("shot", Map.of("shot", shot, "millis", (System.nanoTime() - start) / 1e6)));
            }
        }
    }

    // tag::choose[]
    /** Every still of the film is measured twice: does it show what the director wants, and does it feel like the wish? */
    private Cut.Shot choose(int number, Cut.Wish wish, float[] mood, List<Integer> used, double seconds) {
        return ask(() -> {
            float[] both = Arrays.copyOf(eye.read("a film still of " + wish.see()), 2 * Alike.NUMBERS);
            System.arraycopy(mood, 0, both, Alike.NUMBERS, Alike.NUMBERS);
            float[][] fits = galaxy.search(both);
            return Cut.shot(number, wish, fits[0], fits[1], usable, galaxy::alike, used, seconds, step);
        });
    }
    // end::choose[]

    /** Another shot for one place in the trailer, in the words of the visitor. */
    void replace(int number, String see, String say, List<Integer> used, double seconds, Page page) {
        var shot = choose(number, new Cut.Wish(see, say), ask(() -> eye.read("a film still of " + see)), used, seconds);
        if (shot != null) {
            page.text(message("shot", Map.of("shot", shot, "millis", 0)));
        }
    }

    /** The stills that fit some words, the best first. */
    List<Integer> find(String words) {
        return ask(() -> {
            float[] fits = galaxy.search(eye.read("a film still of " + words))[0];
            return IntStream.range(0, fits.length).filter(i -> usable[i]).boxed().sorted((a, b) -> Float.compare(fits[b], fits[a])).limit(60).toList();
        });
    }

    byte[] near(byte[] colours) {
        return ask(() -> eye.near(colours));
    }

    private <T> T ask(Callable<T> question) {
        var answer = new CompletableFuture<T>();
        work.add(() -> {
            try {
                answer.complete(question.call());
            } catch (Throwable e) {
                answer.completeExceptionally(e);
            }
        });
        return answer.join();
    }

    // ---- pages

    void watch(Page page) {
        pages.add(page);
        page.text(message("status", Map.of("status", status)));
        if (status.ready) {
            page.text(message("looked", Map.of("stills", status.stills)));
            page.text(message("shows", Map.of("things", shows, "usable", usable)));
            if (places.length > 0) {
                page.bytes(pack(1, places));
            }
        }
    }

    void leave(Page page) {
        pages.remove(page);
    }

    Status status() {
        return status;
    }

    private void tell() {
        send("status", Map.of("status", status));
    }

    private void send(String kind, Map<String, ?> content) {
        var message = message(kind, content);
        pages.forEach(page -> page.text(message));
    }

    private void bytes(int kind, float[] values) {
        byte[] message = pack(kind, values);
        pages.forEach(page -> page.bytes(message));
    }

    private static Map<String, ?> message(String kind, Map<String, ?> content) {
        var message = new LinkedHashMap<String, Object>(content);
        message.put("kind", kind);
        return message;
    }

    /** A number that says what it is, and then the values. */
    private static byte[] pack(int kind, float[] values) {
        var bytes = java.nio.ByteBuffer.allocate(4 + 4 * values.length).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(kind);
        bytes.asFloatBuffer().put(values);
        return bytes.array();
    }
}

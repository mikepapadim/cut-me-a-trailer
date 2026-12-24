package demo.trailer;

import java.util.Arrays;

import org.jboss.logging.Logger;
import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.WorkerGrid2D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.HalfFloat;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.HalfFloatArray;

/** The film as a map: stills that are alike move together (t-SNE). It also finds the stills that fit a sentence. Belongs to one thread. */
final class Galaxy implements AutoCloseable {

    static final int LINES = 16; // sentences in one search
    private static final int N = Alike.STILLS;
    private static final float NEIGHBOURS = 3.4f; // the logarithm of 30: about as many neighbours count for a still
    private static final Logger LOG = Logger.getLogger("Trailer");

    // settings of a step
    private static final int COUNT = 0;
    private static final int SUM = 1;
    private static final int PULL = 2;
    private static final int KEEP = 3;
    private static final int RATE = 4;

    private final FloatArray seen = new FloatArray(N * Alike.NUMBERS);
    private final HalfFloatArray half = new HalfFloatArray(N * Alike.NUMBERS);
    private final FloatArray alike = new FloatArray(N * N);
    private final FloatArray close = new FloatArray(N * N);
    private final FloatArray pull = new FloatArray(N * N);
    private final FloatArray places = new FloatArray(2 * N);
    private final FloatArray speeds = new FloatArray(2 * N);
    private final FloatArray forces = new FloatArray(2 * N);
    private final FloatArray parts = new FloatArray(N);
    private final FloatArray settings = new FloatArray(5);
    private final FloatArray lines = new FloatArray(LINES * Alike.NUMBERS);
    private final FloatArray fits = new FloatArray(LINES * N);
    private final TornadoExecutionPlan plan;
    private final Alike.Way way;
    private int step;

    // tag::kernels[]
    /** One GPU thread for each still: how close are the others, counted so that about 30 of them matter? */
    static void close(KernelContext gpu, FloatArray alike, FloatArray close, FloatArray settings, int n, float neighbours) {
        int me = gpu.globalIdx;
        int count = (int) settings.get(COUNT);
        float sharp = 40f;
        float least = 0f;
        float most = 100000f;
        float sum = 1f;
        for (int attempt = 0; attempt < 24; attempt++) { // the right sharpness is found by halving
            sum = 1e-9f;
            float mean = 0f;
            for (int other = 0; other < count; other++) {
                if (other != me) {
                    float far = 1f - alike.get(me * n + other);
                    float p = TornadoMath.exp(-far * sharp);
                    sum += p;
                    mean += far * p;
                }
            }
            float spread = TornadoMath.log(sum) + sharp * mean / sum;
            if (spread > neighbours) {
                least = sharp;
            } else {
                most = sharp;
            }
            sharp = most > 99999f ? sharp * 2f : (least + most) * 0.5f;
        }
        for (int other = 0; other < n; other++) {
            float p = other == me || other >= count || me >= count ? 0f : TornadoMath.exp(-(1f - alike.get(me * n + other)) * sharp) / sum;
            close.set(me * n + other, p);
        }
    }

    static void both(KernelContext gpu, FloatArray close, FloatArray pull, FloatArray settings, int n) {
        int x = gpu.globalIdx;
        int y = gpu.globalIdy;
        pull.set(y * n + x, (close.get(y * n + x) + close.get(x * n + y)) / (2f * settings.get(COUNT)));
    }

    /** All stills push each other away; those that are alike pull. */
    static void force(KernelContext gpu, FloatArray places, FloatArray pull, FloatArray forces, FloatArray parts, FloatArray settings, int n) {
        int me = gpu.globalIdx;
        int count = (int) settings.get(COUNT);
        float sum = settings.get(SUM);
        float strong = settings.get(PULL);
        float x = places.get(2 * me);
        float y = places.get(2 * me + 1);
        float fx = 0f;
        float fy = 0f;
        float part = 0f;
        if (me < count) {
            for (int other = 0; other < count; other++) {
                float dx = x - places.get(2 * other);
                float dy = y - places.get(2 * other + 1);
                float q = 1f / (1f + dx * dx + dy * dy);
                float f = (strong * pull.get(me * n + other) - q / sum) * q;
                fx += f * dx;
                fy += f * dy;
                part += q;
            }
        }
        forces.set(2 * me, 4f * fx);
        forces.set(2 * me + 1, 4f * fy);
        parts.set(me, part - 1f);
    }

    static void move(KernelContext gpu, FloatArray places, FloatArray speeds, FloatArray forces, FloatArray settings) {
        int i = gpu.globalIdx;
        float speed = settings.get(KEEP) * speeds.get(i) - settings.get(RATE) * forces.get(i);
        speeds.set(i, speed);
        places.set(i, places.get(i) + speed);
    }

    /** How well each still fits each of 16 sentences. */
    static void fit(KernelContext gpu, FloatArray seen, FloatArray lines, FloatArray fits, int n, int numbers) {
        int still = gpu.globalIdx;
        int line = gpu.globalIdy;
        float sum = 0f;
        for (int i = 0; i < numbers; i++) {
            sum += seen.get(still * numbers + i) * lines.get(line * numbers + i);
        }
        fits.set(line * n + still, sum);
    }
    // end::kernels[]

    Galaxy(Alike.Way way) {
        this.way = way;
        var gpu = new KernelContext();
        var grids = new GridScheduler();
        var film = new TaskGraph("film").transferToDevice(DataTransferMode.EVERY_EXECUTION, seen, places, speeds, settings);
        if (way == Alike.Way.TILE) {
            film.transferToDevice(DataTransferMode.EVERY_EXECUTION, half);
        }
        Alike.add(film, grids, "alike", way, gpu, seen, half, alike);
        film.task("close", Galaxy::close, gpu, alike, close, settings, N, NEIGHBOURS)
                .task("both", Galaxy::both, gpu, close, pull, settings, N)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, alike)
                .persistOnDevice(seen, pull, places, speeds);
        var steps = new TaskGraph("step").consumeFromDevice("film", pull, places, speeds)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, settings)
                .task("force", Galaxy::force, gpu, places, pull, forces, parts, settings, N)
                .task("move", Galaxy::move, gpu, places, speeds, forces, settings)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, places, parts)
                .persistOnDevice(pull, places, speeds);
        var search = new TaskGraph("search").consumeFromDevice("film", seen)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, lines)
                .task("fit", Galaxy::fit, gpu, seen, lines, fits, N, Alike.NUMBERS)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, fits)
                .persistOnDevice(seen);
        grids.addWorkerGrid("film.close", new WorkerGrid1D(N));
        grids.addWorkerGrid("film.both", new WorkerGrid2D(N, N));
        grids.addWorkerGrid("step.force", new WorkerGrid1D(N));
        grids.addWorkerGrid("step.move", new WorkerGrid1D(2 * N));
        grids.addWorkerGrid("search.fit", new WorkerGrid2D(N, LINES));
        plan = new TornadoExecutionPlan(film.snapshot(), steps.snapshot(), search.snapshot()).withGridScheduler(grids);
    }

    /** The fastest way that works on this computer. */
    static Galaxy open(boolean cuda, boolean metal) throws TornadoExecutionPlanException {
        var ways = new java.util.ArrayList<Alike.Way>();
        if (cuda && Tools.tiles()) {
            ways.add(Alike.Way.TILE);
        }
        if (cuda) {
            ways.add(Alike.Way.CUBLAS);
        }
        if (metal) {
            ways.add(Alike.Way.MLX);
        }
        ways.add(Alike.Way.KERNEL);
        for (Alike.Way way : ways) {
            var galaxy = new Galaxy(way);
            try {
                galaxy.load(probe(), 64);
                float same = galaxy.alike(5, 5);
                float other = galaxy.alike(5, 6);
                if (Math.abs(same - 1) < 1e-2 && Math.abs(other) < 1e-2) {
                    return galaxy;
                }
                LOG.warnf("%s gives wrong answers here; trying another way", way.words);
            } catch (RuntimeException | Error e) {
                LOG.warnf("%s does not work here (%s); trying another way", way.words, String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
            }
            galaxy.close();
        }
        throw new IllegalStateException("no kernel works on this GPU");
    }

    /** Stills that have nothing in common, to see whether the product is right. */
    private static float[] probe() {
        var numbers = new float[64 * Alike.NUMBERS];
        for (int i = 0; i < 64; i++) {
            numbers[i * Alike.NUMBERS + i] = 1;
        }
        return numbers;
    }

    /** @param numbers what the network says about each still, one after the other */
    void load(float[] numbers, int count) {
        for (int i = 0; i < N * Alike.NUMBERS; i++) {
            float value = i < count * Alike.NUMBERS ? numbers[i] : 0;
            seen.set(i, value);
            if (way == Alike.Way.TILE) {
                half.set(i, new HalfFloat(value));
            }
        }
        for (int i = 0; i < N; i++) { // the film starts as a spiral
            double turn = 0.05 * i;
            double far = 1e-3 * (1 + (double) i / count);
            places.set(2 * i, (float) (far * Math.cos(turn)));
            places.set(2 * i + 1, (float) (far * Math.sin(turn)));
        }
        speeds.init(0);
        settings.set(COUNT, count);
        settings.set(SUM, (float) count * count);
        step = 0;
        plan.withGraph(0).execute();
    }

    /** One step of the map. @return x and y of each still */
    float[] step() {
        int count = (int) settings.get(COUNT);
        boolean early = step < 120;
        settings.set(PULL, early ? 8 : 1);
        settings.set(KEEP, early ? 0.5f : 0.8f);
        settings.set(RATE, Math.max(count / 12f, 20f));
        plan.withGraph(1).execute();
        float sum = 0;
        for (int i = 0; i < count; i++) {
            sum += parts.get(i);
        }
        settings.set(SUM, Math.max(sum, 1e-6f));
        step++;
        return Arrays.copyOf(places.toHeapArray(), 2 * count);
    }

    int steps() {
        return step;
    }

    /** @param sentences 512 numbers for each, at most {@link #LINES}. @return for each sentence, how well each still fits */
    float[][] search(float[] sentences) {
        int count = (int) settings.get(COUNT);
        int asked = sentences.length / Alike.NUMBERS;
        for (int i = 0; i < LINES * Alike.NUMBERS; i++) {
            lines.set(i, i < sentences.length ? sentences[i] : 0);
        }
        plan.withGraph(2).execute();
        var found = new float[asked][count];
        for (int line = 0; line < asked; line++) {
            for (int still = 0; still < count; still++) {
                found[line][still] = fits.get(line * N + still);
            }
        }
        return found;
    }

    float alike(int a, int b) {
        return alike.get(a * N + b);
    }

    Alike.Way way() {
        return way;
    }

    @Override
    public void close() throws TornadoExecutionPlanException {
        plan.close();
    }
}

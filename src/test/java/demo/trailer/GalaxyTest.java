package demo.trailer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.manchester.tornado.api.enums.TornadoVMBackendType;
import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;

/** The kernels on the GPU against the same sums in plain Java. */
class GalaxyTest {

    private static final int COUNT = 300;
    private static final int GROUPS = 5;
    private static final float[] SEEN = new float[COUNT * Alike.NUMBERS];

    @BeforeAll
    static void someStills() {
        Tools.settings();
        var random = new Random(7);
        var middles = new float[GROUPS * Alike.NUMBERS];
        for (int i = 0; i < middles.length; i++) {
            middles[i] = (float) random.nextGaussian();
        }
        for (int still = 0; still < COUNT; still++) {
            double sum = 0;
            for (int i = 0; i < Alike.NUMBERS; i++) {
                float value = middles[still % GROUPS * Alike.NUMBERS + i] + 0.5f * (float) random.nextGaussian();
                SEEN[still * Alike.NUMBERS + i] = value;
                sum += value * value;
            }
            for (int i = 0; i < Alike.NUMBERS; i++) {
                SEEN[still * Alike.NUMBERS + i] /= (float) Math.sqrt(sum);
            }
        }
    }

    @Test
    void thePlainKernelIsRight() throws Exception {
        try (var galaxy = new Galaxy(Alike.Way.KERNEL)) {
            check(galaxy);
        }
    }

    @Test
    void theFastestWayIsRight() throws Exception {
        var backend = TornadoRuntimeProvider.getTornadoRuntime().getBackendType(0);
        try (var galaxy = Galaxy.open(backend == TornadoVMBackendType.CUDA, backend == TornadoVMBackendType.METAL)) {
            System.out.println("products by " + galaxy.way().words);
            assertTrue(galaxy.way() != Alike.Way.KERNEL, "neither cuBLAS nor MLX works here");
            check(galaxy);
        }
    }

    private static void check(Galaxy galaxy) {
        galaxy.load(SEEN, COUNT);
        for (int a = 0; a < COUNT; a += 7) {
            for (int b = 0; b < COUNT; b++) {
                assertEquals(product(SEEN, a, SEEN, b), galaxy.alike(a, b), 2e-3, a + " and " + b);
            }
        }
        var lines = java.util.Arrays.copyOfRange(SEEN, 10 * Alike.NUMBERS, 13 * Alike.NUMBERS);
        float[][] fits = galaxy.search(lines);
        assertEquals(3, fits.length);
        for (int line = 0; line < 3; line++) {
            for (int still = 0; still < COUNT; still++) {
                assertEquals(product(lines, line, SEEN, still), fits[line][still], 1e-4);
            }
        }
        float[] places = null;
        for (int i = 0; i < 400; i++) {
            places = galaxy.step();
        }
        int together = 0; // is the nearest still on the map one of the same group?
        for (int a = 0; a < COUNT; a++) {
            int nearest = -1;
            double least = Double.MAX_VALUE;
            for (int b = 0; b < COUNT; b++) {
                double far = Math.hypot(places[2 * a] - places[2 * b], places[2 * a + 1] - places[2 * b + 1]);
                if (a != b && far < least) {
                    least = far;
                    nearest = b;
                }
            }
            together += nearest % GROUPS == a % GROUPS ? 1 : 0;
        }
        assertTrue(together > 0.98 * COUNT, together + " of " + COUNT + " are next to one of their group");
    }

    private static float product(float[] a, int i, float[] b, int j) {
        float sum = 0;
        for (int n = 0; n < Alike.NUMBERS; n++) {
            sum += a[i * Alike.NUMBERS + n] * b[j * Alike.NUMBERS + n];
        }
        return sum;
    }
}

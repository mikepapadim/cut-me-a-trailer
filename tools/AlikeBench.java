package demo.trailer;

import java.util.Arrays;
import java.util.SplittableRandom;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.enums.ProfilerMode;
import uk.ac.manchester.tornado.api.types.HalfFloat;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.HalfFloatArray;

/** Times the ways to multiply, one by one, and checks each against plain Java. Arguments: the ways. */
public class AlikeBench {

    public static void main(String[] args) throws Exception {
        int size = Alike.STILLS * Alike.NUMBERS;
        var random = new SplittableRandom(1);
        float[] numbers = new float[size];
        for (int still = 0; still < Alike.STILLS; still++) {
            double length = 0;
            for (int i = 0; i < Alike.NUMBERS; i++) {
                float value = (float) random.nextGaussian() + 1;
                numbers[still * Alike.NUMBERS + i] = value;
                length += value * value;
            }
            for (int i = 0; i < Alike.NUMBERS; i++) {
                numbers[still * Alike.NUMBERS + i] /= (float) Math.sqrt(length);
            }
        }
        var seen = FloatArray.fromArray(numbers);
        var half = new HalfFloatArray(size);
        for (int i = 0; i < size; i++) {
            half.set(i, new HalfFloat(numbers[i]));
        }
        for (String name : args) {
            var way = Alike.Way.valueOf(name);
            var alike = new FloatArray(Alike.STILLS * Alike.STILLS);
            var grids = new GridScheduler();
            var graph = new TaskGraph("bench").transferToDevice(DataTransferMode.FIRST_EXECUTION, seen, half);
            Alike.add(graph, grids, "alike", way, new KernelContext(), seen, half, alike);
            graph.transferToHost(DataTransferMode.UNDER_DEMAND, alike);
            try (var plan = new TornadoExecutionPlan(graph.snapshot())) {
                if (way == Alike.Way.TILE || way == Alike.Way.KERNEL) {
                    plan.withGridScheduler(grids);
                }
                plan.withProfiler(ProfilerMode.SILENT);
                long start = System.nanoTime();
                var result = plan.execute();
                double first = (System.nanoTime() - start) / 1e6;
                double[] kernel = new double[40];
                double[] wall = new double[40];
                for (int run = 0; run < 40; run++) {
                    start = System.nanoTime();
                    result = plan.execute();
                    wall[run] = (System.nanoTime() - start) / 1e6;
                    kernel[run] = result.getProfilerResult().getDeviceKernelTime() / 1e6;
                }
                result.transferToHost(alike);
                Arrays.sort(kernel);
                Arrays.sort(wall);
                double worst = 0;
                for (int check = 0; check < 5000; check++) {
                    int a = random.nextInt(Alike.STILLS);
                    int b = random.nextInt(Alike.STILLS);
                    double sum = 0;
                    for (int i = 0; i < Alike.NUMBERS; i++) {
                        sum += (double) numbers[a * Alike.NUMBERS + i] * numbers[b * Alike.NUMBERS + i];
                    }
                    worst = Math.max(worst, Math.abs(sum - alike.get(a * Alike.STILLS + b)));
                }
                System.out.printf("%-7s first %6.0f ms, kernel %.3f ms, whole run %.3f ms (medians of 40), worst error %.5f%n", way, first, kernel[20], wall[20], worst);
            }
        }
        System.exit(0);
    }
}

package demo.trailer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import ai.beestream.jitnn.onnx.OnnxModel;
import ai.beestream.jitnn.onnx.OnnxModel.Graph;
import ai.beestream.jitnn.onnx.OnnxModel.TensorData;

/** Prepares Depth Anything V2 for pictures of another size. */
final class Model {

    static final int PATCH = 14; // the network looks at squares of 14 x 14 dots

    private Model() {
    }

    // tag::model[]
    /**
     * The network has learned where each of its 37 x 37 squares is. A picture of another size needs that map in another size. The
     * exported file does this in every run, with a cubic resize that jitNN does not have; here it is done once, before the first.
     */
    static OnnxModel fit(OnnxModel model, int width, int height) {
        Graph graph = model.graph();
        var nodes = new ArrayList<>(graph.nodes());
        var weights = new LinkedHashMap<>(graph.initializers());
        var resize = nodes.stream().filter(node -> node.opType().equals("Resize") && node.attrString("mode", "").equals("cubic")).findFirst().orElseThrow();
        TensorData places = weights.get(resize.input(0)); // 1 x 384 x 37 x 37
        String result = resize.outputs().getFirst();
        weights.put(result, cubic(result, places, width / PATCH, height / PATCH));
        nodes.remove(resize);
        return OnnxModel.of(new Graph(graph.name(), nodes, weights, graph.inputs(), graph.outputs()), Map.of("", model.opset("")));
    }

    private static TensorData cubic(String name, TensorData from, int width, int height) {
        int planes = (int) from.dims()[1];
        int side = (int) from.dims()[2];
        float[] values = from.floats();
        var to = ByteBuffer.allocateDirect(4 * planes * width * height).order(ByteOrder.LITTLE_ENDIAN);
        for (int plane = 0; plane < planes; plane++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    double v = (y + 0.5) * side / height - 0.5;
                    double u = (x + 0.5) * side / width - 0.5;
                    int top = (int) Math.floor(v);
                    int left = (int) Math.floor(u);
                    double sum = 0;
                    for (int j = top - 1; j <= top + 2; j++) {
                        for (int i = left - 1; i <= left + 2; i++) {
                            sum += share(v - j) * share(u - i) * values[(plane * side + Math.clamp(j, 0, side - 1)) * side + Math.clamp(i, 0, side - 1)];
                        }
                    }
                    to.putFloat((float) sum);
                }
            }
        }
        return new TensorData(name, new long[] {1, planes, height, width}, OnnxModel.FLOAT, to.flip().order(ByteOrder.LITTLE_ENDIAN));
    }
    // end::model[]

    /** How much a value counts at some distance: cubic convolution, as in PyTorch. */
    private static double share(double distance) {
        double d = Math.abs(distance);
        double a = -0.75;
        return d < 1 ? ((a + 2) * d - (a + 3)) * d * d + 1 : d < 2 ? a * (((d - 5) * d + 8) * d - 4) : 0;
    }
}

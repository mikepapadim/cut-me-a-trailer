package demo.trailer;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

/** A film that comes with the demo: its stills are part of the repository, the film itself is downloaded. */
enum Film {

    SPRITE_FRIGHT("sprite-fright", "Sprite Fright", 1260, Files.SPRITE_FRIGHT, "© Blender Foundation, studio.blender.org, CC BY 4.0", 0, 18),
    SINTEL("sintel", "Sintel", 1776, Files.SINTEL, "© Blender Foundation, durian.blender.org, CC BY 3.0", 0, 48, 180, 196);

    static final double STEP = 0.5; // seconds between two stills
    private static final int ACROSS = 10; // stills on a sheet, and down
    private static final int WIDTH = 320;
    private static final int HEIGHT = 134;

    final String id;
    final String title;
    final int stills;
    final Files file;
    final String credit;
    private final int[] names;

    Film(String id, String title, int stills, Files file, String credit, int... names) {
        this.id = id;
        this.title = title;
        this.stills = stills;
        this.file = file;
        this.credit = credit;
        this.names = names;
    }

    /** Whether the names of the makers, or that of the film, are over the picture. A new name would not go with them. */
    boolean named(int still) {
        for (int i = 0; i < names.length; i += 2) {
            if (still >= names[i] && still <= names[i + 1]) {
                return true;
            }
        }
        return false;
    }

    static Film of(String id) {
        for (Film film : values()) {
            if (film.id.equals(id)) {
                return film;
            }
        }
        return SPRITE_FRIGHT;
    }

    /** The stills of one sheet, as the network wants them: squeezed to a square, red, green and blue of each dot. */
    byte[][] sheet(int sheet) throws IOException {
        BufferedImage all;
        try (InputStream in = Film.class.getResourceAsStream("/META-INF/resources/stills/%s/%02d.jpg".formatted(id, sheet + 1))) {
            all = ImageIO.read(in);
        }
        int first = sheet * ACROSS * ACROSS;
        var stills = new byte[Math.min(ACROSS * ACROSS, this.stills - first)][];
        java.util.stream.IntStream.range(0, stills.length).parallel().forEach(i -> {
            int x = i % ACROSS * WIDTH;
            int y = i / ACROSS * HEIGHT;
            var square = new BufferedImage(Eye.SIDE, Eye.SIDE, BufferedImage.TYPE_3BYTE_BGR);
            var pen = square.createGraphics();
            pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            pen.drawImage(all, 0, 0, Eye.SIDE, Eye.SIDE, x, y, x + WIDTH, y + HEIGHT, null);
            pen.dispose();
            byte[] dots = ((java.awt.image.DataBufferByte) square.getRaster().getDataBuffer()).getData();
            for (int d = 0; d < dots.length; d += 3) { // blue comes first in there
                byte blue = dots[d];
                dots[d] = dots[d + 2];
                dots[d + 2] = blue;
            }
            stills[i] = dots;
        });
        return stills;
    }
}

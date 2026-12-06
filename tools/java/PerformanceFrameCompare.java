import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** Reports exact RGBA differences between two actual-GL fixture directories. */
public final class PerformanceFrameCompare {
    public static void main(String[] args) throws Exception {
        File before = new File(args[0]), after = new File(args[1]);
        File[] images = before.listFiles((directory, name) -> name.endsWith(".png"));
        if (images == null || images.length == 0) throw new AssertionError("No baseline screenshots");
        Arrays.sort(images); StringBuilder report = new StringBuilder("capture\tdifferent_pixels\tmin_x\tmin_y\tmax_x\tmax_y\tmax_channel_delta\tpixels_above_1\tpixels_above_4\n");
        int totalDifferent = 0;
        for (File source : images) {
            BufferedImage a = ImageIO.read(source), b = ImageIO.read(new File(after, source.getName()));
            if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) throw new AssertionError("Size mismatch: " + source);
            int changes = 0, minX = a.getWidth(), minY = a.getHeight(), maxX = -1, maxY = -1;
            int maximumDelta = 0, aboveOne = 0, aboveFour = 0;
            for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) {
                changes++; minX = Math.min(x, minX); minY = Math.min(y, minY); maxX = Math.max(x, maxX); maxY = Math.max(y, maxY);
                int first = a.getRGB(x, y), second = b.getRGB(x, y), delta = 0;
                for (int shift = 0; shift <= 24; shift += 8)
                    delta = Math.max(delta, Math.abs(((first >>> shift) & 255) - ((second >>> shift) & 255)));
                maximumDelta = Math.max(maximumDelta, delta);
                if (delta > 1) aboveOne++;
                if (delta > 4) aboveFour++;
            }
            report.append(source.getName()).append('\t').append(changes).append('\t').append(minX).append('\t').append(minY).append('\t').append(maxX).append('\t').append(maxY)
                .append('\t').append(maximumDelta).append('\t').append(aboveOne).append('\t').append(aboveFour).append('\n');
            totalDifferent += changes;
        }
        Files.write(new File(args[2]).toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
        System.out.print(report); System.out.println("TOTAL_DIFFERENT_PIXELS=" + totalDifferent);
        if (totalDifferent != 0 && args.length > 3 && "strict".equals(args[3])) throw new AssertionError("Framebuffers differ");
    }
}

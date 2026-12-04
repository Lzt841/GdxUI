import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;

/** Packs Twemoji 72px PNG files into small, lazily loadable UI atlas pages. */
public final class EmojiAtlasBaker {
    private static final int EMOJI_SIZE = 72;
    private static final int TEXTURE_SIZE = 1024;
    private static final int GUTTER = 2;
    private static final int CELL_SIZE = EMOJI_SIZE + GUTTER * 2;
    private static final int COLUMNS = TEXTURE_SIZE / CELL_SIZE;
    private static final int ROWS = TEXTURE_SIZE / CELL_SIZE;
    private static final int PER_PAGE = COLUMNS * ROWS;

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException(
            "EmojiAtlasBaker Twemoji-72x72-directory output-atlas-directory");
        File input = new File(args[0]);
        File output = new File(args[1]);
        if (!input.isDirectory()) throw new IllegalArgumentException("Emoji source directory does not exist: " + input);
        if (!output.isDirectory() && !output.mkdirs()) throw new IOException("Could not create output directory: " + output);

        File[] files = input.listFiles(file -> file.isFile() && file.getName().toLowerCase().endsWith(".png"));
        if (files == null || files.length == 0) throw new IllegalArgumentException("No emoji PNG files found in " + input);
        List<File> images = new ArrayList<File>();
        Collections.addAll(images, files);
        Collections.sort(images, (a, b) -> a.getName().compareTo(b.getName()));

        int pageCount = (images.size() + PER_PAGE - 1) / PER_PAGE;
        StringBuilder index = new StringBuilder(images.size() * 28);
        index.append("# gdxui emoji atlas v1; pageSize=").append(TEXTURE_SIZE)
            .append(" cellSize=").append(CELL_SIZE).append(" emojiSize=").append(EMOJI_SIZE).append('\n');
        for (int page = 0; page < pageCount; page++) {
            BufferedImage atlas = new BufferedImage(TEXTURE_SIZE, TEXTURE_SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = atlas.createGraphics();
            try {
                int first = page * PER_PAGE;
                int end = Math.min(images.size(), first + PER_PAGE);
                for (int i = first; i < end; i++) {
                    BufferedImage emoji = ImageIO.read(images.get(i));
                    if (emoji == null) throw new IOException("Invalid PNG: " + images.get(i));
                    int col = (i - first) % COLUMNS;
                    int row = (i - first) / COLUMNS;
                    int cellX = col * CELL_SIZE;
                    int cellY = row * CELL_SIZE;
                    int x = cellX + GUTTER;
                    int y = cellY + GUTTER;
                    graphics.drawImage(emoji, x, y, EMOJI_SIZE, EMOJI_SIZE, null);
                    extrude(atlas, emoji, cellX, cellY);
                    String key = images.get(i).getName().substring(0, images.get(i).getName().length() - 4);
                    index.append(key).append(' ').append(page).append(' ').append(x).append(' ').append(y).append('\n');
                    emoji.flush();
                }
            } finally {
                graphics.dispose();
            }
            File atlasFile = new File(output, pageName(page));
            if (!ImageIO.write(atlas, "png", atlasFile)) throw new IOException("No PNG writer available");
            atlas.flush();
        }
        try (FileWriter writer = new FileWriter(new File(output, "index.txt"))) {
            writer.write(index.toString());
        }
        removeStalePages(output, pageCount);
        System.out.println("Packed " + images.size() + " emoji into " + pageCount + " " + TEXTURE_SIZE + "px atlas pages");
    }

    private static void extrude(BufferedImage atlas, BufferedImage emoji, int cellX, int cellY) {
        int left = cellX + GUTTER;
        int top = cellY + GUTTER;
        int right = left + EMOJI_SIZE - 1;
        int bottom = top + EMOJI_SIZE - 1;
        int sourceWidth = emoji.getWidth();
        int sourceHeight = emoji.getHeight();
        for (int y = 0; y < EMOJI_SIZE; y++) {
            int sy = Math.min(sourceHeight - 1, y * sourceHeight / EMOJI_SIZE);
            int leftColor = emoji.getRGB(Math.min(sourceWidth - 1, 0), sy);
            int rightColor = emoji.getRGB(sourceWidth - 1, sy);
            atlas.setRGB(left - 1, top + y, leftColor);
            atlas.setRGB(left - 2, top + y, leftColor);
            atlas.setRGB(right + 1, top + y, rightColor);
            atlas.setRGB(right + 2, top + y, rightColor);
        }
        for (int x = -GUTTER; x < EMOJI_SIZE + GUTTER; x++) {
            int ax = left + x;
            int sx = Math.max(0, Math.min(sourceWidth - 1, x * sourceWidth / EMOJI_SIZE));
            atlas.setRGB(ax, top - 1, emoji.getRGB(sx, 0));
            atlas.setRGB(ax, top - 2, emoji.getRGB(sx, 0));
            atlas.setRGB(ax, bottom + 1, emoji.getRGB(sx, sourceHeight - 1));
            atlas.setRGB(ax, bottom + 2, emoji.getRGB(sx, sourceHeight - 1));
        }
    }

    private static String pageName(int page) {
        return page < 10 ? "emoji-0" + page + ".png" : "emoji-" + page + ".png";
    }

    private static void removeStalePages(File output, int pageCount) {
        File[] files = output.listFiles(file -> file.getName().matches("emoji-[0-9]+\\.png"));
        if (files == null) return;
        for (File file : files) {
            String number = file.getName().substring(6, file.getName().length() - 4);
            if (Integer.parseInt(number) >= pageCount) file.delete();
        }
    }
}

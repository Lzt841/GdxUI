import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import javax.imageio.ImageIO;

/** Offline BMFont atlas generator. Usage documented in tools/font-source/README.md. */
public final class FontBaker {
    private static final int SIZE = 32, ATLAS_WIDTH = 1024, PADDING = 3;

    public static void main(String[] args) throws Exception {
        if (args.length < 3) throw new IllegalArgumentException("FontBaker input.ttf output-directory font-name [medium] [extra-glyphs.txt]");
        Path directory = new File(args[1]).toPath();
        Files.createDirectories(directory);
        Font original = Font.createFont(Font.TRUETYPE_FONT, new File(args[0]));
        Map<TextAttribute, Object> attributes = new HashMap<TextAttribute, Object>();
        attributes.put(TextAttribute.SIZE, Float.valueOf(SIZE));
        attributes.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
        if (args.length > 3 && "medium".equals(args[3])) attributes.put(TextAttribute.WEIGHT, TextAttribute.WEIGHT_MEDIUM);
        Font font = original.deriveFont(attributes);
        FontRenderContext context = new FontRenderContext(null, true, true);
        Set<Character> characters = new LinkedHashSet<Character>();
        for (char c = 32; c <= 126; c++) characters.add(c);
        for (char c = 160; c <= 383; c++) characters.add(c);
        for (char c : ("\u2013\u2014\u2018\u2019\u201C\u201D\u2026\u2022\u00B7\u00D7\u00F7"
            + "\u2190\u2191\u2192\u2193\u21B5\u21E7\u2318\u2325\u232B\u2713\u25CF\u25CB\u25A1\u25C9\u25B6\u2264\u2265\u221E").toCharArray()) characters.add(c);
        if (args.length > 4) for (char c : new String(Files.readAllBytes(new File(args[4]).toPath()), StandardCharsets.UTF_8).toCharArray())
            if (!Character.isISOControl(c)) characters.add(c);
        List<Glyph> glyphs = new ArrayList<Glyph>();
        int x = PADDING, y = PADDING, shelf = 0;
        for (Character character : characters) {
            char c = character.charValue();
            if (!font.canDisplay(c)) continue;
            GlyphVector vector = font.createGlyphVector(context, new char[] { c });
            Rectangle bounds = vector.getPixelBounds(context, 0, 0);
            if (x + bounds.width + PADDING >= ATLAS_WIDTH) { x = PADDING; y += shelf + PADDING * 2; shelf = 0; }
            Glyph glyph = new Glyph();
            glyph.c = c; glyph.x = x; glyph.y = y; glyph.bounds = bounds; glyph.vector = vector;
            glyph.advance = Math.round(vector.getGlyphMetrics(0).getAdvanceX());
            glyphs.add(glyph);
            x += bounds.width + PADDING * 2;
            shelf = Math.max(shelf, bounds.height);
        }
        int atlasHeight = 64;
        while (atlasHeight < y + shelf + PADDING) atlasHeight *= 2;
        BufferedImage image = new BufferedImage(ATLAS_WIDTH, atlasHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        graphics.setColor(Color.WHITE);
        graphics.setFont(font);
        int ascent = graphics.getFontMetrics().getAscent();
        int lineHeight = graphics.getFontMetrics().getHeight();
        for (Glyph glyph : glyphs) graphics.drawGlyphVector(glyph.vector, glyph.x - glyph.bounds.x, glyph.y - glyph.bounds.y);
        graphics.dispose();
        String name = args[2];
        ImageIO.write(image, "png", directory.resolve(name + ".png").toFile());
        StringBuilder text = new StringBuilder();
        text.append("info face=\"").append(font.getFamily()).append("\" size=").append(SIZE)
            .append(" bold=0 italic=0 charset=\"\" unicode=1 stretchH=100 smooth=1 aa=1 padding=0,0,0,0 spacing=0,0\n");
        text.append("common lineHeight=").append(lineHeight).append(" base=").append(ascent)
            .append(" scaleW=").append(ATLAS_WIDTH).append(" scaleH=").append(atlasHeight).append(" pages=1 packed=0\n");
        text.append("page id=0 file=\"").append(name).append(".png\"\nchars count=").append(glyphs.size()).append('\n');
        for (Glyph glyph : glyphs) text.append("char id=").append((int) glyph.c).append(" x=").append(glyph.x)
            .append(" y=").append(glyph.y).append(" width=").append(glyph.bounds.width).append(" height=").append(glyph.bounds.height)
            .append(" xoffset=").append(glyph.bounds.x).append(" yoffset=").append(ascent + glyph.bounds.y)
            .append(" xadvance=").append(glyph.advance).append(" page=0 chnl=15\n");
        List<String> kernings = new ArrayList<String>();
        for (Glyph first : glyphs) for (Glyph second : glyphs) {
            if (first.c > 126 || second.c > 126) continue;
            char[] pair = { first.c, second.c };
            GlyphVector vector = font.layoutGlyphVector(context, pair, 0, 2, Font.LAYOUT_LEFT_TO_RIGHT);
            float single = first.vector.getGlyphMetrics(0).getAdvanceX() + second.vector.getGlyphMetrics(0).getAdvanceX();
            int amount = Math.round((float) vector.getGlyphPosition(vector.getNumGlyphs()).getX() - single);
            if (amount != 0) kernings.add("kerning first=" + (int) first.c + " second=" + (int) second.c + " amount=" + amount);
        }
        text.append("kernings count=").append(kernings.size()).append('\n');
        for (String line : kernings) text.append(line).append('\n');
        Files.write(directory.resolve(name + ".fnt"), text.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println(name + ": " + glyphs.size() + " glyphs, " + ATLAS_WIDTH + "x" + atlasHeight + ", " + kernings.size() + " kerning pairs");
    }

    private static final class Glyph {
        char c; int x, y, advance; Rectangle bounds; GlyphVector vector;
    }
}

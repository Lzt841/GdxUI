import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

/** Builds independent, lazily loadable Noto Sans SC glyph pages and a compact index. */
public final class CjkFontBaker {
    private static final int SIZE = 32, PAGE_SIZE = 1024, PADDING = 2;

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("CjkFontBaker NotoSansSC.ttf output-directory");
        Font font = Font.createFont(Font.TRUETYPE_FONT, new File(args[0])).deriveFont((float) SIZE);
        FontRenderContext context = new FontRenderContext(null, true, true);
        CharsetDecoder decoder = Charset.forName("GB2312").newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        Set<Character> characters = new LinkedHashSet<Character>();
        for (int high = 0xA1; high <= 0xF7; high++) for (int low = 0xA1; low <= 0xFE; low++) {
            try {
                CharBuffer decoded = decoder.decode(ByteBuffer.wrap(new byte[] {(byte) high, (byte) low}));
                while (decoded.hasRemaining()) characters.add(decoded.get());
            } catch (CharacterCodingException ignored) { }
        }
        for (char c = 0x3000; c <= 0x303F; c++) characters.add(c);
        for (char c = 0xFF01; c <= 0xFFEF; c++) characters.add(c);
        characters.add('\uFFFD');
        List<Glyph> glyphs = new ArrayList<Glyph>();
        List<BufferedImage> pages = new ArrayList<BufferedImage>();
        pages.add(new BufferedImage(PAGE_SIZE, PAGE_SIZE, BufferedImage.TYPE_INT_ARGB));
        int x = PADDING, y = PADDING, shelf = 0;
        int han = 0;
        for (Character value : characters) {
            char c = value.charValue();
            if (!font.canDisplay(c)) continue;
            GlyphVector vector = font.createGlyphVector(context, new char[] { c });
            Rectangle bounds = vector.getPixelBounds(context, 0, 0);
            if (x + bounds.width + PADDING >= PAGE_SIZE) { x = PADDING; y += shelf + PADDING * 2; shelf = 0; }
            if (y + bounds.height + PADDING >= PAGE_SIZE) {
                pages.add(new BufferedImage(PAGE_SIZE, PAGE_SIZE, BufferedImage.TYPE_INT_ARGB));
                x = PADDING; y = PADDING; shelf = 0;
            }
            Glyph glyph = new Glyph();
            glyph.c=c; glyph.x=x; glyph.y=y; glyph.bounds=bounds; glyph.vector=vector;
            glyph.page=pages.size();
            glyph.advance=Math.round(vector.getGlyphMetrics(0).getAdvanceX());
            glyphs.add(glyph);
            if (c >= 0x4E00 && c <= 0x9FFF) han++;
            x += bounds.width + PADDING * 2;
            shelf = Math.max(shelf, bounds.height);
        }
        for (int page=0;page<pages.size();page++) {
            Graphics2D graphics=pages.get(page).createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            graphics.setColor(Color.WHITE); graphics.setFont(font);
            for (Glyph glyph:glyphs) if (glyph.page==page+1)
                graphics.drawGlyphVector(glyph.vector,glyph.x-glyph.bounds.x,glyph.y-glyph.bounds.y);
            graphics.dispose();
            ImageIO.write(pages.get(page),"png",new File(args[1],"noto-sc-"+(page+1)+".png"));
            writePageFont(new File(args[1], "noto-sc-" + (page+1) + ".fnt").toPath(), glyphs, page);
        }
        writeIndex(new File(args[1], "noto-sc-index.txt").toPath(), glyphs, pages.size());
        System.out.println("Noto Sans SC: "+glyphs.size()+" glyphs ("+han+" Han), "+pages.size()+" shared "+PAGE_SIZE+"x"+PAGE_SIZE+" pages");
    }

    private static void writePageFont(Path file, List<Glyph> glyphs, int page) throws Exception {
        List<Glyph> pageGlyphs = new ArrayList<Glyph>();
        for (Glyph glyph : glyphs) if (glyph.page == page + 1) pageGlyphs.add(glyph);
        StringBuilder result=new StringBuilder();
        result.append("info face=\"Noto Sans SC\" size=").append(SIZE)
            .append(" bold=0 italic=0 charset=\"\" unicode=1 stretchH=100 smooth=1 aa=1 padding=0,0,0,0 spacing=0,0\n");
        result.append("common lineHeight=39 base=31 scaleW=").append(PAGE_SIZE)
            .append(" scaleH=").append(PAGE_SIZE).append(" pages=1 packed=0\n");
        result.append("page id=0 file=\"noto-sc-").append(page + 1).append(".png\"\n");
        result.append("chars count=").append(pageGlyphs.size()).append('\n');
        for (Glyph glyph : pageGlyphs) {
            result.append("char id=").append((int)glyph.c).append(" x=").append(glyph.x).append(" y=").append(glyph.y)
                .append(" width=").append(glyph.bounds.width).append(" height=").append(glyph.bounds.height)
                .append(" xoffset=").append(glyph.bounds.x).append(" yoffset=").append(31+glyph.bounds.y)
                .append(" xadvance=").append(glyph.advance).append(" page=0 chnl=15\n");
        }
        result.append("kernings count=0\n");
        Files.write(file,result.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void writeIndex(Path file, List<Glyph> glyphs, int pageCount) throws Exception {
        List<List<Integer>> byPage = new ArrayList<List<Integer>>();
        for (int i = 0; i < pageCount; i++) byPage.add(new ArrayList<Integer>());
        for (Glyph glyph : glyphs) byPage.get(glyph.page - 1).add((int)glyph.c);
        StringBuilder result = new StringBuilder("# Unicode BMP code point to Noto CJK page (one-based).\n");
        for (int page = 0; page < byPage.size(); page++) {
            for (Integer codePoint : byPage.get(page)) result.append(Integer.toHexString(codePoint).toUpperCase())
                .append(' ').append(page + 1).append('\n');
        }
        Files.write(file, result.toString().getBytes(StandardCharsets.US_ASCII));
    }
    private static final class Glyph {
        char c; int x,y,page,advance; Rectangle bounds; GlyphVector vector;
    }
}

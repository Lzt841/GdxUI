package com.lzt841.gdxui.svg.batik;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatikSvgRasterizerTest {
    private final BatikSvgRasterizer rasterizer = new BatikSvgRasterizer();

    @Test void rendersTransparentSvgToPng() throws IOException {
        byte[] png = rasterizer.rasterize("<svg xmlns='http://www.w3.org/2000/svg' width='10' height='10'>"
            + "<defs><linearGradient id='g'><stop stop-color='#f00'/><stop offset='1' stop-color='#00f'/></linearGradient></defs>"
            + "<path d='M1 1 H9 V9 H1 Z' fill='url(#g)' stroke='#fff' stroke-width='.5'/></svg>", 30, 20);
        assertTrue(png.length > 8);
        assertEquals(0x89, png[0] & 0xff);
        assertEquals('P', png[1] & 0xff);
        assertEquals('N', png[2] & 0xff);
        assertEquals('G', png[3] & 0xff);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(30, image.getWidth());
        assertEquals(20, image.getHeight());
        assertEquals(0, image.getRGB(0, 0) >>> 24);
        assertTrue((image.getRGB(15, 10) >>> 24) > 0);
    }

    @Test void rejectsDoctypeAndExternalEntities() {
        String unsafe = "<!DOCTYPE svg [<!ENTITY xxe SYSTEM 'file:///nope'>]>"
            + "<svg xmlns='http://www.w3.org/2000/svg'><text>&xxe;</text></svg>";
        assertThrows(IllegalArgumentException.class, () -> rasterizer.rasterize(unsafe, 16, 16));
    }

    @Test void rejectsOversizedOutput() {
        assertThrows(IllegalArgumentException.class,
            () -> rasterizer.rasterize("<svg xmlns='http://www.w3.org/2000/svg'/>", 9000, 4));
    }

    @Test void samplesSmilAnimationAtRequestedTimelineTime() throws IOException {
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='20' height='10'>"
            + "<rect x='0' y='2' width='4' height='4' fill='#00f'>"
            + "<animate attributeName='x' from='0' to='12' dur='2s' fill='freeze'/>"
            + "</rect></svg>";
        BufferedImage start = ImageIO.read(new ByteArrayInputStream(rasterizer.rasterize(svg, 20, 10, 0f)));
        BufferedImage middle = ImageIO.read(new ByteArrayInputStream(rasterizer.rasterize(svg, 20, 10, 1f)));
        assertTrue((start.getRGB(1, 4) >>> 24) > 0);
        assertEquals(0, middle.getRGB(1, 4) >>> 24);
        assertTrue((middle.getRGB(7, 4) >>> 24) > 0);
    }

    @Test void rejectsInvalidAnimationTime() {
        assertThrows(IllegalArgumentException.class,
            () -> rasterizer.rasterize("<svg xmlns='http://www.w3.org/2000/svg'/>", 16, 16, Float.NaN));
        assertThrows(IllegalArgumentException.class,
            () -> rasterizer.rasterize("<svg xmlns='http://www.w3.org/2000/svg'/>", 16, 16, -1f));
    }
}

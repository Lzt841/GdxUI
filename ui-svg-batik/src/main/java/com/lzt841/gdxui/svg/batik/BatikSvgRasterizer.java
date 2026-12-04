package com.lzt841.gdxui.svg.batik;

import com.lzt841.gdxui.svg.SvgRasterizer;
import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.PNGTranscoder;
import org.apache.batik.transcoder.SVGAbstractTranscoder;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;

/**
 * Apache Batik based SVG renderer for desktop Java. It renders SVG documents,
 * including paths, CSS, transforms, gradients, patterns, clipping, masks and
 * SVG filter effects, to transparent PNG images. SMIL documents can be sampled
 * at a timeline position with {@link #rasterize(String, int, int, float)}.
 *
 * <p>Remote resources and script execution are disabled deliberately. Embed any
 * image resources as data URIs if the document needs them.</p>
 */
public final class BatikSvgRasterizer implements SvgRasterizer {
    private static final int MAX_SOURCE_CHARS = 16 * 1024 * 1024;
    private static final int MAX_DIMENSION = 8192;
    private static final long MAX_PIXELS = 64L * 1024L * 1024L;

    @Override public byte[] rasterize(String svg, int width, int height) {
        return rasterize(svg, width, height, 0f, false);
    }

    /**
     * Renders an SVG frame at a SMIL timeline position, in seconds. This is a
     * frame-snapshot operation, not an automatically advancing animation
     * player; callers should render at their desired frame rate and cache or
     * upload frames according to their own performance budget.
     */
    public byte[] rasterize(String svg, int width, int height, float timeSeconds) {
        return rasterize(svg, width, height, timeSeconds, true);
    }

    private byte[] rasterize(String svg, int width, int height, float timeSeconds, boolean snapshot) {
        if (svg == null || svg.trim().length() == 0) throw new IllegalArgumentException("SVG markup is empty");
        if (svg.length() > MAX_SOURCE_CHARS) throw new IllegalArgumentException("SVG source is too large");
        if (Float.isNaN(timeSeconds) || Float.isInfinite(timeSeconds) || timeSeconds < 0f)
            throw new IllegalArgumentException("SVG snapshot time must be finite and non-negative");
        if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION
            || (long) width * (long) height > MAX_PIXELS)
            throw new IllegalArgumentException("SVG raster dimensions are outside safe limits");

        try {
            Document document = parseSecurely(svg);
            if (snapshot) stripExecutableContent(document);
            if (document.getDocumentElement() == null
                || !"svg".equals(document.getDocumentElement().getLocalName()))
                throw new IllegalArgumentException("Root XML element must be <svg>");

            PNGTranscoder transcoder = new PNGTranscoder();
            transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_WIDTH, Float.valueOf(width));
            transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_HEIGHT, Float.valueOf(height));
            transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_ALLOW_EXTERNAL_RESOURCES, Boolean.FALSE);
            transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_EXECUTE_ONLOAD, Boolean.valueOf(snapshot));
            if (snapshot) {
                // Batik only seeks the SMIL engine after dispatching load. SVG
                // scripts and handlers are removed and the allowed type set is
                // empty before enabling that lifecycle event.
                transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_ALLOWED_SCRIPT_TYPES, "");
                transcoder.addTranscodingHint(SVGAbstractTranscoder.KEY_SNAPSHOT_TIME, Float.valueOf(timeSeconds));
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(width * height, 1024 * 1024));
            transcoder.transcode(new TranscoderInput(document), new TranscoderOutput(output));
            return output.toByteArray();
        } catch (TranscoderException exception) {
            throw new IllegalArgumentException("Unable to rasterize SVG document", exception);
        } catch (Exception exception) {
            if (exception instanceof IllegalArgumentException) throw (IllegalArgumentException) exception;
            throw new IllegalArgumentException("Invalid or unsafe SVG document", exception);
        }
    }

    private static void stripExecutableContent(Document document) {
        NodeList scripts = document.getElementsByTagNameNS("*", "script");
        for (int i = scripts.getLength() - 1; i >= 0; i--) {
            Node script = scripts.item(i);
            script.getParentNode().removeChild(script);
        }
        NodeList elements = document.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            Element element = (Element) elements.item(i);
            NamedNodeMap attributes = element.getAttributes();
            for (int a = attributes.getLength() - 1; a >= 0; a--) {
                Node attribute = attributes.item(a);
                String name = attribute.getLocalName();
                if (name == null) name = attribute.getNodeName();
                if (name.regionMatches(true, 0, "on", 0, 2)) element.removeAttributeNode((org.w3c.dom.Attr) attribute);
            }
        }
    }

    private static Document parseSecurely(String svg) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(svg)));
    }
}

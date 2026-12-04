package com.lzt841.gdxui.svg.batik;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.lzt841.gdxui.svg.SvgVectorDocument;
import org.apache.batik.anim.dom.SAXSVGDocumentFactory;
import org.apache.batik.bridge.BridgeContext;
import org.apache.batik.bridge.GVTBuilder;
import org.apache.batik.bridge.SVGAnimationEngine;
import org.apache.batik.bridge.UserAgentAdapter;
import org.apache.batik.gvt.CompositeGraphicsNode;
import org.apache.batik.gvt.GraphicsNode;
import org.apache.batik.gvt.ProxyGraphicsNode;
import org.apache.batik.gvt.event.GraphicsNodeChangeEvent;
import org.apache.batik.gvt.event.GraphicsNodeChangeListener;
import org.apache.batik.util.ParsedURL;
import org.apache.batik.util.XMLResourceDescriptor;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;

/**
 * Desktop SVG path renderer. Batik resolves CSS, paths, strokes, transforms,
 * clipping, text outlines and SMIL into a live vector scene; an OpenGL stencil
 * renderer fills those paths directly. No document-sized bitmap is generated.
 *
 * <p>Requires an eight-bit stencil framebuffer; use MSAA for edge antialiasing.
 * Raster images, patterns, filters, masks, non-source-over composites and group
 * opacity below one are reported as unsupported, so applications can explicitly
 * select {@code UiSvgImage} for those SVGs. Scripts and external resources are
 * disabled. This desktop backend uses Java2D/Batik, and is not an Android/GWT
 * implementation.</p>
 *
 * <p>Construction and timeline seeking need no GL context. Drawing and disposal
 * after drawing must run on the rendering thread. Each instance owns its own
 * timeline and GPU resources.</p>
 */
public final class BatikSvgVectorDocument implements SvgVectorDocument {
    private final BridgeContext context;
    private final GraphicsNode root;
    private final SVGAnimationEngine animation;
    private final boolean animated;
    private final float width, height;
    private final List<VectorShape> shapes = new ArrayList<VectorShape>();
    private final Map<GraphicsNode, SceneCache> sceneCache = new IdentityHashMap<GraphicsNode, SceneCache>();
    private final GraphicsNodeChangeListener changes = new GraphicsNodeChangeListener() {
        @Override public void changeStarted(GraphicsNodeChangeEvent event) { invalidateScene((GraphicsNode)event.getSource()); }
        @Override public void changeCompleted(GraphicsNodeChangeEvent event) { invalidateScene((GraphicsNode)event.getSource()); }
    };
    private VectorPathRenderer renderer;
    private float time;
    private float sampledTime;
    private boolean disposed;
    private boolean sceneDirty = true;
    private long recordedLeafCount;

    public BatikSvgVectorDocument(String source) {
        if (source == null || source.trim().isEmpty()) throw new IllegalArgumentException("SVG markup is empty");
        if (source.length() > 16 * 1024 * 1024) throw new IllegalArgumentException("SVG source is too large");
        BridgeContext bridge = null;
        try {
            String clean = sanitize(source);
            SAXSVGDocumentFactory factory = new SAXSVGDocumentFactory(XMLResourceDescriptor.getXMLParserClassName());
            Document document = factory.createSVGDocument("urn:gdxui:vector", new StringReader(clean));
            animated = hasAnimation(document);
            UserAgentAdapter agent = new UserAgentAdapter() {
                @Override public void checkLoadExternalResource(ParsedURL resource, ParsedURL document) {
                    throw new SecurityException("External SVG resources are disabled");
                }
                @Override public void checkLoadScript(String type, ParsedURL script, ParsedURL document) {
                    throw new SecurityException("SVG scripts are disabled");
                }
                @Override public void displayError(Exception exception) { throw new IllegalArgumentException("Invalid SVG vector scene", exception); }
                @Override public void displayError(String message) { throw new IllegalArgumentException(message); }
            };
            bridge = new BridgeContext(agent);
            agent.setBridgeContext(bridge);
            bridge.setDynamicState(animated ? BridgeContext.DYNAMIC : BridgeContext.STATIC);
            root = new GVTBuilder().build(bridge, document);
            context = bridge;
            width = (float)context.getDocumentSize().getWidth();
            height = (float)context.getDocumentSize().getHeight();
            if (width <= 0 || height <= 0) throw new IllegalArgumentException("SVG viewport must have a positive size");
            animation = animated ? context.getAnimationEngine() : null;
            if (animation != null) {
                // No UpdateManager/thread is installed: Scene2D drives the
                // engine deterministically through setCurrentTime().
                animation.start(System.currentTimeMillis());
                animation.pause();
                animation.setCurrentTime(0);
            }
            recordScene();
            if (root.getRoot() != null) root.getRoot().addTreeGraphicsNodeChangeListener(changes);
        } catch (Exception exception) {
            if (bridge != null) bridge.dispose();
            if (exception instanceof RuntimeException) throw (RuntimeException)exception;
            throw new IllegalArgumentException("Unable to parse SVG vector document", exception);
        }
    }

    @Override public float getWidth() { return width; }
    @Override public float getHeight() { return height; }
    @Override public boolean isAnimated() { return animated; }
    @Override public float getTime() { return time; }
    public int getShapeCount() { sampleScene(); return shapes.size(); }
    /** Number of Java2D leaf recordings, for profiling static-scene cache reuse. */
    public long getRecordedLeafCount() { sampleScene(); return recordedLeafCount; }
    /** Path vertex uploads; unchanged paths stay in GPU vertex buffers. */
    public long getGeometryUploadCount() { return renderer == null ? 0 : renderer.geometryUploads(); }

    /** Returns a copy for visual-test diagnostics, in the SVG viewport coordinate system. */
    public Rectangle2D getContentBounds() {
        sampleScene();
        Rectangle2D bounds = null;
        for (VectorShape shape : shapes) bounds = bounds == null ? (Rectangle2D)shape.bounds.clone() : bounds.createUnion(shape.bounds);
        return bounds == null ? new Rectangle2D.Float() : bounds;
    }

    @Override public void setTime(float seconds) {
        checkOpen();
        if (Float.isNaN(seconds) || Float.isInfinite(seconds) || seconds < 0)
            throw new IllegalArgumentException("SVG time must be finite and non-negative");
        if (seconds == time) return;
        time = seconds;
        // Scene2D still acts off-screen children. Timeline scheduling is cheap;
        // sample only when visible drawing (or an explicit geometry read) needs
        // it, coalescing seeks while a document is scrolled out of view.
    }

    @Override public void draw(Batch batch, float x, float y, float width, float height, Color tint, float alpha) {
        checkOpen();
        if (width <= 0 || height <= 0 || alpha <= 0) return;
        sampleScene();
        if (renderer == null) renderer = new VectorPathRenderer();
        renderer.draw(batch, shapes, this.width, this.height, x, y, width, height, tint, alpha);
    }

    private void sampleScene() {
        checkOpen();
        if (animation != null && sampledTime != time) {
            animation.setCurrentTime(time);
            sampledTime = time;
        }
        // A failed recording leaves the scene dirty. Retrying the same time
        // must report the unsupported scene again, never expose a partial one.
        if (sceneDirty) recordScene();
    }

    private void recordScene() {
        shapes.clear();
        shapes.addAll(recordNode(root, new AffineTransform(), null, 1));
        sceneDirty = false;
    }

    private void invalidateScene(GraphicsNode node) {
        sceneDirty = true;
        // A parent's transform, clip or opacity affects its descendants. A
        // changed leaf invalidates only its ancestors' concatenated draw lists,
        // retaining all unrelated shapes and their flattened path geometry.
        invalidateSubtree(node);
        for (GraphicsNode parent = node.getParent(); parent != null; parent = parent.getParent()) {
            SceneCache cache = sceneCache.get(parent);
            if (cache != null) cache.valid = false;
        }
    }

    private void invalidateSubtree(GraphicsNode node) {
        SceneCache cache = sceneCache.get(node);
        if (cache != null) { cache.valid = false; cache.stateValid = false; }
        if (node instanceof CompositeGraphicsNode) {
            for (Object child : ((CompositeGraphicsNode)node).getChildren()) invalidateSubtree((GraphicsNode)child);
        } else if (node instanceof ProxyGraphicsNode) {
            GraphicsNode source = ((ProxyGraphicsNode)node).getSource();
            if (source != null) invalidateSubtree(source);
        }
    }

    private List<VectorShape> recordNode(GraphicsNode node, AffineTransform parent, Shape parentClip, float parentAlpha) {
        if (node == null) return java.util.Collections.emptyList();
        SceneCache cached = sceneCache.get(node);
        if (cached != null && cached.valid && cached.parentTransform.equals(parent)
            && cached.parentClip == parentClip && cached.parentAlpha == parentAlpha) return cached.shapes;
        if (cached == null) { cached = new SceneCache(); sceneCache.put(node, cached); }
        // Reuse parent state references when only a descendant has changed.
        // In particular, a new Area instance would invalidate every child clip.
        boolean sameState = cached.stateValid && cached.parentTransform != null && cached.parentTransform.equals(parent)
            && cached.parentClip == parentClip && cached.parentAlpha == parentAlpha
            && cached.ownTransform.equals(node.getTransform() == null ? new AffineTransform() : node.getTransform())
            && cached.ownClip == node.getClip();
        List<VectorShape> result = cached.shapes;
        cached.parentTransform = new AffineTransform(parent);
        cached.parentClip = parentClip;
        cached.parentAlpha = parentAlpha;
        cached.ownTransform = node.getTransform() == null ? new AffineTransform() : new AffineTransform(node.getTransform());
        cached.ownClip = node.getClip();
        if (!node.isVisible()) { result.clear(); cached.valid = true; return result; }
        if (node.getFilter() != null) throw VectorGraphicsRecorder.unsupported("SVG filters");
        if (node.getMask() != null) throw VectorGraphicsRecorder.unsupported("SVG masks");
        AffineTransform transform = new AffineTransform(parent);
        if (node.getTransform() != null) transform.concatenate(node.getTransform());
        float alpha = parentAlpha;
        Composite composite = node.getComposite();
        if (composite != null) {
            if (!(composite instanceof AlphaComposite) || ((AlphaComposite)composite).getRule() != AlphaComposite.SRC_OVER)
                throw VectorGraphicsRecorder.unsupported("SVG compositing rule");
            float ownAlpha = ((AlphaComposite)composite).getAlpha();
            if (ownAlpha < 1 && node instanceof CompositeGraphicsNode)
                throw VectorGraphicsRecorder.unsupported("isolated group opacity");
            alpha *= ownAlpha;
        }
        if (alpha <= 0) { result.clear(); cached.valid = true; return result; }
        Shape clip = sameState ? cached.worldClip : parentClip;
        if (!sameState && node.getClip() != null) {
            Area own = new Area(transform.createTransformedShape(node.getClip().getClipPath()));
            if (clip != null) own.intersect(new Area(clip));
            clip = own;
        }
        cached.worldClip = clip;
        cached.stateValid = true;
        if (node instanceof CompositeGraphicsNode) {
            result.clear();
            for (Object child : ((CompositeGraphicsNode)node).getChildren())
                result.addAll(recordNode((GraphicsNode)child, transform, clip, alpha));
        } else if (node instanceof ProxyGraphicsNode) {
            result.clear();
            result.addAll(recordNode(((ProxyGraphicsNode)node).getSource(), transform, clip, alpha));
        } else {
            List<VectorShape> previous = result;
            result = cached.spareShapes;
            result.clear();
            VectorGraphicsRecorder graphics = new VectorGraphicsRecorder(result, alpha);
            recordedLeafCount++;
            try {
                graphics.setClip(clip);
                graphics.transform(transform);
                node.primitivePaint(graphics);
                if (alpha < 1 && result.size() > 1)
                    throw VectorGraphicsRecorder.unsupported("isolated opacity across overlapping fill/stroke operations");
            } finally { graphics.dispose(); }
            for (int i = 0, count = Math.min(result.size(), previous.size()); i < count; i++)
                result.get(i).reuseGeometry(previous.get(i));
            cached.shapes = result;
            cached.spareShapes = previous;
            previous.clear();
        }
        cached.valid = true;
        return result;
    }

    private static final class SceneCache {
        List<VectorShape> shapes = new ArrayList<VectorShape>();
        List<VectorShape> spareShapes = new ArrayList<VectorShape>();
        AffineTransform parentTransform, ownTransform = new AffineTransform();
        Shape parentClip, worldClip;
        Object ownClip;
        float parentAlpha;
        boolean valid, stateValid;
    }

    private static boolean hasAnimation(Document document) {
        NodeList nodes = document.getElementsByTagNameNS("*", "*");
        for (int i = 0; i < nodes.getLength(); i++) {
            String name = nodes.item(i).getLocalName();
            if ("animate".equals(name) || "animateTransform".equals(name) || "animateMotion".equals(name) || "set".equals(name)) return true;
        }
        return false;
    }

    private static String sanitize(String source) throws Exception {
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
        Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(source)));
        if (document.getDocumentElement() == null || !"svg".equals(document.getDocumentElement().getLocalName()))
            throw new IllegalArgumentException("Root XML element must be <svg>");
        NodeList scripts = document.getElementsByTagNameNS("*", "script");
        for (int i = scripts.getLength() - 1; i >= 0; i--) { Node node = scripts.item(i); node.getParentNode().removeChild(node); }
        NodeList elements = document.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            Element element = (Element)elements.item(i);
            NamedNodeMap attributes = element.getAttributes();
            for (int j = attributes.getLength() - 1; j >= 0; j--) {
                Node attribute = attributes.item(j);
                String name = attribute.getLocalName();
                if (name == null) name = attribute.getNodeName();
                if (name.regionMatches(true, 0, "on", 0, 2)) element.removeAttributeNode((org.w3c.dom.Attr)attribute);
            }
        }
        TransformerFactory transformers = TransformerFactory.newInstance();
        transformers.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        transformers.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        transformers.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        Transformer transformer = transformers.newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter clean = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(clean));
        return clean.toString();
    }

    private void checkOpen() { if (disposed) throw new IllegalStateException("SVG vector document has been disposed"); }
    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        if (root.getRoot() != null) root.getRoot().removeTreeGraphicsNodeChangeListener(changes);
        if (renderer != null) renderer.dispose();
        context.dispose();
        shapes.clear();
        sceneCache.clear();
    }
}

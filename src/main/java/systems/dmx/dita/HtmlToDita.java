package systems.dmx.dita;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;



/**
 * Writes the HTML of a DMX text field as the content of a DITA topic's &lt;body&gt;.
 * <p>
 * HTML and DITA share only some element names. An element DITA doesn't know makes the topic invalid, and DITA-OT then
 * drops the topic from the publication. So only elements valid in DITA are written here. Text is never lost: of an
 * element without a DITA counterpart the content is kept.
 */
class HtmlToDita {

    // ------------------------------------------------------------------------------------------------------- Constants

    private static final Map<String, String> INLINE = new HashMap<>();
    static {
        String[][] names = {
            {"b", "b"}, {"strong", "b"}, {"i", "i"}, {"em", "i"}, {"u", "u"}, {"sub", "sub"}, {"sup", "sup"},
            {"s", "line-through"}, {"strike", "line-through"}, {"del", "line-through"}, {"code", "codeph"}
        };
        for (String[] name : names) {
            INLINE.put(name[0], name[1]);
        }
    }

    // Elements which start a new block. All other elements are treated as inline.
    private static final Set<String> BLOCKS = new HashSet<>(Arrays.asList(
        "address", "article", "aside", "blockquote", "center", "dd", "div", "dl", "dt", "figcaption", "figure",
        "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "li", "main", "nav", "ol", "p", "pre",
        "section", "table", "ul"
    ));

    private static final Set<String> IGNORED = new HashSet<>(Arrays.asList("script", "style", "template", "title"));

    private static final Set<String> SCHEMES = new HashSet<>(Arrays.asList("http", "https", "mailto", "ftp"));

    // ---------------------------------------------------------------------------------------------- Instance Variables

    private final XMLStreamWriter writer;

    // ---------------------------------------------------------------------------------------------------- Constructors

    HtmlToDita(XMLStreamWriter writer) {
        this.writer = writer;
    }

    // ----------------------------------------------------------------------------------------- Package Private Methods

    /**
     * @param   html    may be null or empty
     */
    void write(String html) throws XMLStreamException {
        // A DITA body has no headings. Each heading starts a <section>; DITA sections can't be nested, so the level of
        // the heading is kept as "outputclass".
        boolean inSection = false;
        List<Node> run = new ArrayList<>();
        for (Node node : flatten(Jsoup.parseBodyFragment(html == null ? "" : html).body())) {
            if (isHeading(node)) {
                writeBlocks(run);
                run.clear();
                if (!isBlank(node)) {
                    if (inSection) {
                        writer.writeEndElement();
                    }
                    writer.writeStartElement("section");
                    writer.writeAttribute("outputclass", name(node));
                    writer.writeStartElement("title");
                    writeInlines(node.childNodes(), false);
                    writer.writeEndElement();
                    inSection = true;
                }
            } else {
                run.add(node);
            }
        }
        writeBlocks(run);
        if (inSection) {
            writer.writeEndElement();
        }
    }

    /**
     * Writes text, leaving out characters which are not allowed in XML 1.0. These make the file unreadable, even if
     * escaped.
     */
    static void writeText(XMLStreamWriter writer, String text) throws XMLStreamException {
        StringBuilder buffer = new StringBuilder();
        for (int c : text.codePoints().toArray()) {
            if (c > 0xFFFF) {
                // Note: the XMLStreamWriter of Java 8 writes only one half of such a character, e.g. an emoji
                writer.writeCharacters(buffer.toString());
                buffer.setLength(0);
                writer.writeEntityRef("#" + c);
            } else if (c >= 0x20 && c < 0xD800 || c >= 0xE000 && c < 0xFFFE || c == '\t' || c == '\n' || c == '\r') {
                buffer.append((char) c);
            }
        }
        writer.writeCharacters(buffer.toString());
    }

    // ------------------------------------------------------------------------------------------------- Private Methods

    /**
     * The nodes at body level, looking through elements which only group others.
     */
    private List<Node> flatten(Element parent) {
        List<Node> nodes = new ArrayList<>();
        for (Node node : parent.childNodes()) {
            if (isGroup(node)) {
                nodes.addAll(flatten((Element) node));
            } else {
                nodes.add(node);
            }
        }
        return nodes;
    }

    private boolean isGroup(Node node) {
        return Arrays.asList("article", "aside", "div", "footer", "header", "main", "nav", "section")
            .contains(name(node)) && containsBlock(node);
    }

    // --- Blocks ---

    private void writeBlocks(List<Node> nodes) throws XMLStreamException {
        List<Node> inlines = new ArrayList<>();
        for (Node node : nodes) {
            // Note: DITA has no line break; the text after a <br> becomes a paragraph of its own
            boolean lineBreak = name(node).equals("br");
            if (lineBreak || containsBlock(node) || BLOCKS.contains(name(node))) {
                writeParagraph(inlines);
                inlines.clear();
                if (!lineBreak) {
                    writeBlock((Element) node);
                }
            } else {
                inlines.add(node);
            }
        }
        writeParagraph(inlines);
    }

    private void writeBlock(Element element) throws XMLStreamException {
        switch (element.normalName()) {
        case "ul":
        case "ol":
            writeList(element.normalName(), items(element), 0);
            break;
        case "blockquote":
            if (!isBlank(element)) {
                writer.writeStartElement("lq");
                writeBlocks(element.childNodes());
                writer.writeEndElement();
            }
            break;
        case "pre":
            writer.writeStartElement("codeblock");
            writeInlines(element.childNodes(), true);
            writer.writeEndElement();
            break;
        case "table":
            writeTable(element);
            break;
        case "h1": case "h2": case "h3": case "h4": case "h5": case "h6":
            // a heading inside e.g. a list item or a quote
            if (!isBlank(element)) {
                writer.writeStartElement("p");
                writer.writeStartElement("b");
                writeInlines(element.childNodes(), false);
                writer.writeEndElement();
                writer.writeEndElement();
            }
            break;
        default:
            writeBlocks(element.childNodes());
        }
    }

    private void writeParagraph(List<Node> inlines) throws XMLStreamException {
        if (inlines.stream().allMatch(this::isBlank)) {
            return;
        }
        writer.writeStartElement("p");
        writeInlines(inlines, false);
        writer.writeEndElement();
    }

    // --- Lists ---

    private List<Element> items(Element list) {
        List<Element> items = new ArrayList<>();
        for (Element child : list.children()) {
            if (child.normalName().equals("li")) {
                items.add(child);
            }
        }
        return items;
    }

    /**
     * The DMX text editor writes a nested list as a flat one. The level is only in the item's class "ql-indent-N".
     */
    private void writeList(String listName, List<Element> items, int level) throws XMLStreamException {
        if (items.isEmpty()) {
            return;
        }
        writer.writeStartElement(listName);
        int i = 0;
        while (i < items.size()) {
            Element item = items.get(i++);
            int from = i;
            while (i < items.size() && indent(items.get(i)) > level) {
                i++;
            }
            writer.writeStartElement("li");
            writeBlocks(item.childNodes());
            writeList(listName, items.subList(from, i), level + 1);
            writer.writeEndElement();
        }
        writer.writeEndElement();
    }

    private int indent(Element item) {
        for (String className : item.classNames()) {
            if (className.matches("ql-indent-\\d")) {
                return className.charAt(className.length() - 1) - '0';
            }
        }
        return 0;
    }

    // --- Tables ---

    private void writeTable(Element table) throws XMLStreamException {
        List<Element> rows = new ArrayList<>();
        for (Element row : table.select("tr")) {
            if (row.closest("table") == table && !row.children().isEmpty()) {
                rows.add(row);
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        writer.writeStartElement("simpletable");
        for (Element row : rows) {
            writer.writeStartElement("strow");
            for (Element cell : row.children()) {
                writer.writeStartElement("stentry");
                writeBlocks(cell.childNodes());
                writer.writeEndElement();
            }
            writer.writeEndElement();
        }
        writer.writeEndElement();
    }

    // --- Inlines ---

    private void writeInlines(List<Node> nodes, boolean preformatted) throws XMLStreamException {
        for (Node node : nodes) {
            if (node instanceof TextNode) {
                TextNode text = (TextNode) node;
                writeText(writer, preformatted ? text.getWholeText() : text.text());
            } else if (node instanceof Element && !IGNORED.contains(name(node))) {
                writeInline((Element) node, preformatted);
            }
        }
    }

    private void writeInline(Element element, boolean preformatted) throws XMLStreamException {
        String name = element.normalName();
        if (name.equals("br")) {
            writer.writeCharacters(preformatted ? "\n" : " ");
        } else if (name.equals("img")) {
            writeImage(element, preformatted);
        } else if (name.equals("a") || name.equals("iframe")) {
            writeLink(element, element.attr(name.equals("a") ? "href" : "src"), preformatted);
        } else if (INLINE.containsKey(name) && !preformatted && !isBlank(element)) {
            writer.writeStartElement(INLINE.get(name));
            writeInlines(element.childNodes(), false);
            writer.writeEndElement();
        } else {
            writeInlines(element.childNodes(), preformatted);
        }
    }

    private void writeLink(Element element, String address, boolean preformatted) throws XMLStreamException {
        String href = externalAddress(address);
        // Note: DITA's <xref> can't be nested
        if (href == null || preformatted || element.parents().is("a")) {
            writeInlines(element.childNodes(), preformatted);
            return;
        }
        writer.writeStartElement("xref");
        writer.writeAttribute("href", href);
        writer.writeAttribute("scope", "external");
        writer.writeAttribute("format", "html");
        if (isBlank(element)) {
            writer.writeCharacters(href);
        } else {
            writeInlines(element.childNodes(), false);
        }
        writer.writeEndElement();
    }

    private void writeImage(Element element, boolean preformatted) throws XMLStreamException {
        String href = externalAddress(element.attr("src"));
        String alt = element.attr("alt");
        if (href == null || preformatted) {
            writeText(writer, alt);
            return;
        }
        writer.writeStartElement("image");
        writer.writeAttribute("href", href);
        writer.writeAttribute("scope", "external");
        if (!alt.isEmpty()) {
            writer.writeStartElement("alt");
            writeText(writer, alt);
            writer.writeEndElement();
        }
        writer.writeEndElement();
    }

    /**
     * @return  the address if it is still valid in the publication, otherwise null.
     *          That is a web or mail address, or a path on the DMX server, e.g. "/filerepo/...".
     */
    private String externalAddress(String address) {
        try {
            URI uri = new URI(address.trim().replace(" ", "%20"));
            boolean valid = uri.getScheme() != null ? SCHEMES.contains(uri.getScheme().toLowerCase())
                                                    : address.trim().startsWith("/");
            return valid ? uri.toASCIIString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    // --- Helper ---

    private String name(Node node) {
        return node instanceof Element ? ((Element) node).normalName() : "";
    }

    private boolean isHeading(Node node) {
        return name(node).matches("h[1-6]");
    }

    private boolean containsBlock(Node node) {
        return node instanceof Element && ((Element) node).getAllElements().stream()
            .anyMatch(e -> e != node && BLOCKS.contains(e.normalName()));
    }

    private boolean isBlank(Node node) {
        if (node instanceof TextNode) {
            return ((TextNode) node).isBlank();
        }
        return !(node instanceof Element) || IGNORED.contains(name(node)) ||
            !((Element) node).hasText() && ((Element) node).select("img, iframe").isEmpty();
    }
}

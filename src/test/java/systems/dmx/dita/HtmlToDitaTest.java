package systems.dmx.dita;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.io.StringWriter;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamWriter;

/** Run by: mvn test -DskipTests=false */
class HtmlToDitaTest {

    @Test
    void formattedText() throws Exception {
        check("<p>Ein <strong>b</strong> <em>i</em> <s>s</s> <code>c</code></p>",
            "<p>Ein <b>b</b> <i>i</i> <line-through>s</line-through> <codeph>c</codeph></p>");
        check("nur Text", "<p>nur Text</p>");
        check("<p>eins<br>zwei</p><p><br></p>", "<p>eins</p><p>zwei</p>");
        check("<blockquote>Zitat</blockquote><pre>a\nb</pre>", "<lq><p>Zitat</p></lq><codeblock>a\nb</codeblock>");
    }

    @Test
    void headingsStartSections() throws Exception {
        check("<p>vor</p><h2>A</h2><p>a</p><h3>B</h3>", "<p>vor</p><section outputclass=\"h2\"><title>A</title>" +
            "<p>a</p></section><section outputclass=\"h3\"><title>B</title></section>");
    }

    @Test
    void listsAreNestedByIndent() throws Exception {
        check("<ul><li>a</li><li class=\"ql-indent-1\">b</li><li>c</li></ul>",
            "<ul><li><p>a</p><ul><li><p>b</p></li></ul></li><li><p>c</p></li></ul>");
    }

    @Test
    void onlyAddressesValidInThePublicationAreLinked() throws Exception {
        check("<p><a href=\"https://e.org/\">x</a><a href=\"javascript:alert(1)\">y</a></p>",
            "<p><xref href=\"https://e.org/\" scope=\"external\" format=\"html\">x</xref>y</p>");
        check("<p><img src=\"/filerepo/a b.png\" alt=\"c\"></p>",
            "<p><image href=\"/filerepo/a%20b.png\" scope=\"external\"><alt>c</alt></image></p>");
    }

    @Test
    void emptyBody() throws Exception {
        check(null, "");
        check("", "");
        check("<ul></ul><h2></h2>", "");
    }

    @Test
    void characters() throws Exception {
        check("<p>Prüfen \uD83D\uDE00 &lt;\u0001&gt;</p>", "<p>Prüfen &#128512; &lt;&gt;</p>");
    }

    private void check(String html, String dita) throws Exception {
        StringWriter buffer = new StringWriter();
        XMLStreamWriter writer = XMLOutputFactory.newFactory().createXMLStreamWriter(buffer);
        writer.writeStartElement("body");
        writer.writeCharacters("");
        new HtmlToDita(writer).write(html);
        writer.writeEndElement();
        writer.close();
        assertEquals("<body>" + dita + "</body>", buffer.toString());
    }
}

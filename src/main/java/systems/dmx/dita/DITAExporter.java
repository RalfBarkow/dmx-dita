package systems.dmx.dita;

import systems.dmx.core.ChildTopics;
import systems.dmx.core.Topic;

import java.io.File;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamWriter;



class DITAExporter {

    // ------------------------------------------------------------------------------------------------------- Constants

    public static final String DOCTYPE_TOPIC = "<!DOCTYPE topic PUBLIC \"-//OASIS//DTD DITA Topic//EN\" \"topic.dtd\">";
    public static final String DOCTYPE_MAP   = "<!DOCTYPE map PUBLIC \"-//OASIS//DTD DITA Map//EN\" \"map.dtd\">";

    private static final XMLOutputFactory xmlFactory = XMLOutputFactory.newFactory();

    // ---------------------------------------------------------------------------------------------- Instance Variables

    private File outputDir;

    // ---------------------------------------------------------------------------------------------------- Constructors

    DITAExporter(File outputDir) {
        this.outputDir = outputDir;
    }

    // ----------------------------------------------------------------------------------------- Package Private Methods

    void export(Topic topicmap, List<Topic> topics) {
        topics.stream().forEach(this::exportTopic);
        exportTopicmap(topicmap, topics);
    }

    // ------------------------------------------------------------------------------------------------- Private Methods

    private void exportTopic(Topic topic) {
        try {
            writeFile(topic.getId() + ".xml", writer -> {
                ChildTopics ct = topic.getChildTopics();
                writer.writeStartDocument();
                writer.writeDTD(DOCTYPE_TOPIC);
                writer.writeStartElement("topic");
                writer.writeAttribute("id", "topic-" + topic.getId());
                writer.writeStartElement("title");
                HtmlToDita.writeText(writer, ct.getString("dmx.dita.title", ""));
                writer.writeEndElement();
                writer.writeStartElement("body");
                new HtmlToDita(writer).write(ct.getString("dmx.dita.body", ""));
                writer.writeEndElement();
                writer.writeEndElement();
                writer.writeEndDocument();
            });
        } catch (Exception e) {
            throw new RuntimeException("Writing XML file for topic " + topic.getId() + " failed", e);
        }
    }

    private void exportTopicmap(Topic topicmap, List<Topic> topics) {
        try {
            writeFile(topicmap.getId() + ".xml", writer -> {
                writer.writeStartDocument();
                writer.writeDTD(DOCTYPE_MAP);
                writer.writeStartElement("map");
                writer.writeStartElement("title");
                HtmlToDita.writeText(writer, topicmap.getSimpleValue().toString());
                writer.writeEndElement();
                topics.stream().forEach(topic -> writeTopicref(topic, writer));
                writer.writeEndElement();
                writer.writeEndDocument();
            });
        } catch (Exception e) {
            throw new RuntimeException("Writing XML file for topicmap " + topicmap.getId() + " failed", e);
        }
    }

    private void writeTopicref(Topic topic, XMLStreamWriter writer) {
        try {
            writer.writeStartElement("topicref");
            writer.writeAttribute("href", topic.getId() + ".xml");
            writer.writeAttribute("type", "topic");
            writer.writeEndElement();
        } catch (Exception e) {
            throw new RuntimeException("Writing <topicref> element for topic " + topic.getId() + " failed", e);
        }
    }

    /**
     * XML without an encoding declaration is UTF-8, whatever the platform's default charset is.
     */
    private void writeFile(String filename, XMLContent content) throws Exception {
        StringWriter buffer = new StringWriter();
        XMLStreamWriter writer = xmlFactory.createXMLStreamWriter(buffer);
        content.write(writer);
        writer.close();
        Files.write(new File(outputDir, filename).toPath(), buffer.toString().getBytes(StandardCharsets.UTF_8));
    }

    private interface XMLContent {
        void write(XMLStreamWriter writer) throws Exception;
    }
}

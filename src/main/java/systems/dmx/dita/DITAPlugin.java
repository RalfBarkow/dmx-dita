package systems.dmx.dita;

import static systems.dmx.dita.Constants.*;

import systems.dmx.core.model.AssocModel;
import systems.dmx.core.model.ChildTopicsModel;
import systems.dmx.core.model.SimpleValue;
import systems.dmx.core.model.TopicModel;
import systems.dmx.core.osgi.PluginActivator;
import systems.dmx.core.service.Inject;
import systems.dmx.core.service.event.PreCreateAssoc;
import systems.dmx.core.service.event.PreCreateTopic;
import systems.dmx.core.storage.spi.DMXTransaction;
import systems.dmx.core.util.DMXUtils;
import systems.dmx.topicmaps.TopicmapsService;

import org.codehaus.jettison.json.JSONObject;

import javax.ws.rs.GET;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.Consumes;
import javax.ws.rs.core.Response;

import java.io.File;
import java.io.FileInputStream;
import java.net.URLConnection;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;



@Path("/dita")
@Consumes("application/json")
@Produces("application/json")
public class DITAPlugin extends PluginActivator implements PreCreateTopic, PreCreateAssoc {

    // ---------------------------------------------------------------------------------------------- Instance Variables

    @Inject
    private TopicmapsService tmService;

    private Logger logger = Logger.getLogger(getClass().getName());

    // -------------------------------------------------------------------------------------------------- Public Methods

    // DITA Service

    @PUT
    @Path("/process/{id}/topicmap/{topicmapId}")
    public String process(@PathParam("id") long processorId, @PathParam("topicmapId") long topicmapId) {
        try {
            String startFile = new DITAProcess(processorId, topicmapId, tmService, dmx).run();
            return new JSONObject().put("url", "/dita/process/" + processorId + "/topicmap/" + topicmapId +
                "/output/" + startFile).toString();
        } catch (Exception e) {
            throw new RuntimeException("DITA processing failed, processorId=" + processorId + ", topicmapId=" +
                topicmapId, e);
        }
    }

    @GET
    @Path("/process/{id}/topicmap/{topicmapId}/output/{path:.+}")
    @Produces("*/*")
    public Response getOutput(@PathParam("id") long processorId, @PathParam("topicmapId") long topicmapId,
                              @PathParam("path") String path) {
        try {
            File file = new DITAProcess(processorId, topicmapId, tmService, dmx).getOutputFile(path);
            if (file == null) {
                return Response.status(404).build();
            }
            // The pages show texts written by users: no scripts
            return Response.ok(new FileInputStream(file), mediaType(file.getName()))
                .header("Content-Security-Policy", "script-src 'none'; object-src 'none'; base-uri 'none'")
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, no-cache")
                .build();
        } catch (Exception e) {
            throw new RuntimeException("Reading DITA output failed, processorId=" + processorId + ", topicmapId=" +
                topicmapId + ", path=\"" + path + "\"", e);
        }
    }

    // Hooks

    @Override
    public void init() {
        DMXTransaction tx = dmx.beginTx();
        try {
            // init() runs at each start of DMX. A second "html5" topic makes creating a DITA Processor fail.
            Set<String> existing = dmx.getTopicsByType(DITA_OUTPUT_FORMAT).stream()
                .map(topic -> topic.getSimpleValue().toString()).collect(Collectors.toSet());
            DITAProcess.getTranstypes().stream().filter(transtype -> !existing.contains(transtype)).forEach(transtype -> {
                dmx.createTopic(mf.newTopicModel(DITA_OUTPUT_FORMAT, new SimpleValue(transtype)));
            });
            tx.success();
        } catch (Exception e) {
            logger.warning("ROLLBACK! (" + this + ")");
            throw new RuntimeException("Creating \"Output Format\" topics failed", e);
        } finally {
            tx.finish();
        }
    }

    // Listeners

    @Override
    public void preCreateTopic(TopicModel topic) {
        if (topic.getTypeUri().equals(DITA_PROCESSOR)) {
            ChildTopicsModel ctm = topic.getChildTopics();
            if (ctm.getString(DITA_OUTPUT_FORMAT, "").equals("")) {
                ctm.set(DITA_OUTPUT_FORMAT, "html5");
            }
        }
    }

    @Override
    public void preCreateAssoc(AssocModel assoc) {
        // DITA Topic <-> DITA Topic
        DMXUtils.assocAutoTyping(assoc, DITA_TOPIC, DITA_TOPIC, SEQUENCE, ROLE_PREDECESSOR, ROLE_SUCCESSOR);
    }

    // ------------------------------------------------------------------------------------------------- Private Methods

    private String mediaType(String fileName) {
        String type = fileName.endsWith(".css") ? "text/css" : URLConnection.guessContentTypeFromName(fileName);
        return type == null ? "application/octet-stream" : type.startsWith("text/") ? type + ";charset=utf-8" : type;
    }
}

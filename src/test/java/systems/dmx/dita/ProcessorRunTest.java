package systems.dmx.dita;

import java.lang.reflect.*;
import java.util.*;
import systems.dmx.core.*;
import systems.dmx.core.model.SimpleValue;
import systems.dmx.core.service.CoreService;
import systems.dmx.topicmaps.TopicmapsService;
import static systems.dmx.dita.Constants.*;

// Standalone integration fixture. Run each case in a fresh output directory.
public class ProcessorRunTest extends DITAPlugin {
    private final List<RelatedTopic> links = new ArrayList<>();

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, handler));
    }

    private RelatedTopic topic(long id, String type) {
        return stub(RelatedTopic.class, (obj, method, args) -> {
            switch (method.getName()) {
            case "getId": return id;
            case "getTypeUri": return type;
            case "getSimpleValue": return new SimpleValue("Test map");
            case "getRelatingAssoc": return stub(Assoc.class, (o, m, a) -> id + 100);
            case "getChildTopics": return stub(ChildTopics.class, (o, m, a) -> {
                if (DITA_OUTPUT_FORMAT.equals(a[0])) return "html5";
                if ("dmx.dita.title".equals(a[0])) return "Rollout";
                return "<p>Fixture body</p>";
            });
            case "getRelatedTopics":
                List<RelatedTopic> matches = new ArrayList<>();
                if (id == 1 && PROCESSOR_START.equals(args[0])) {
                    for (RelatedTopic link : links) {
                        if (args[3] == null || args[3].equals(link.getTypeUri())) matches.add(link);
                    }
                }
                return matches;
            default: throw new AssertionError(method);
            }
        });
    }

    private void runCase(String mode) throws Exception {
        links.add(topic(3, DITA_TOPIC));
        if ("note".equals(mode)) links.add(topic(4, "dmx.notes.note"));
        if ("two".equals(mode)) links.add(topic(5, DITA_TOPIC));
        dmx = stub(CoreService.class, (o, m, a) -> topic((Long) a[0], DITA_PROCESSOR));
        Field field = DITAPlugin.class.getDeclaredField("tmService");
        field.setAccessible(true);
        field.set(this, stub(TopicmapsService.class, (o, m, a) -> stub(Assoc.class, (p, q, r) -> a[1])));
        try {
            process(1, 2);
            if ("two".equals(mode)) throw new AssertionError("Accepted two starts");
        } catch (RuntimeException e) {
            Throwable cause = e;
            while (cause.getCause() != null) cause = cause.getCause();
            if (!"two".equals(mode) || !cause.getMessage().contains("2 DITA start topics")) throw e;
            System.out.println(cause.getMessage());
        }
    }

    public static void main(String[] args) throws Exception {
        new ProcessorRunTest().runCase(args[0]);
    }
}

package systems.dmx.dita;

import static systems.dmx.dita.Constants.*;

import systems.dmx.core.Topic;
import systems.dmx.core.service.CoreService;
import systems.dmx.topicmaps.TopicmapsService;

import org.dita.dost.Processor;
import org.dita.dost.ProcessorFactory;
import org.dita.dost.util.Configuration;

import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;



class DITAProcess {

    // ------------------------------------------------------------------------------------------------------- Constants

    private static final File DITA_DIR = resolveDir("dmx.dita.install_dir", "dita-ot");
    private static final File OUTPUT_DIR = resolveDir("dmx.dita.output_dir", "dita-output");
    private static final File TEMP_DIR = resolveDir("dmx.dita.temp_dir", "dita-temp");

    private static final ProcessorFactory pf;

    // DITA-OT writes one file per topic for these formats, named like the input file
    private static final List<String> ONE_FILE_PER_TOPIC = Arrays.asList("html5", "xhtml");

    static {
        ensureDitaOtAvailable();
        pf = ProcessorFactory.newInstance(DITA_DIR);
        pf.setBaseTempDir(TEMP_DIR);
    }

    // ---------------------------------------------------------------------------------------------- Instance Variables

    private long processorId;
    private long topicmapId;
    private TopicmapNavigation tmNav;
    private CoreService dmx;

    private Logger logger = Logger.getLogger(getClass().getName());

    // ---------------------------------------------------------------------------------------------------- Constructors

    DITAProcess(long processorId, long topicmapId, TopicmapsService tmService, CoreService dmx) {
        this.processorId = processorId;
        this.topicmapId = topicmapId;
        this.tmNav = new TopicmapNavigation(topicmapId, tmService, dmx);
        this.dmx = dmx;
    }

    // ----------------------------------------------------------------------------------------- Package Private Methods

    /**
     * @return  the name of the publication's start file, relative to the publication's directory.
     */
    String run() {
        List<Topic> sequence = findTopicSequence(processorId);
        logger.info("Topics in sequence: " + sequence.size());
        String outputFormat = getOutputFormat();
        // Each publication has its own directories. Files of a previous run must not be mistaken for a result.
        // Note: DITA-OT keeps settings in static fields, so publications are created one after the other.
        synchronized (DITAProcess.class) {
            File inputDir = emptyDir(inputDir());
            File outputDir = emptyDir(outputDir());
            new DITAExporter(inputDir).export(dmx.getTopic(topicmapId), sequence);
            List<String> errors = runProcessor(outputFormat, inputDir, outputDir);
            checkResult(outputFormat, sequence, outputDir, errors);
            return startFile(outputDir);
        }
    }

    /**
     * @return  the publication's file with the given name, or null if there is no such file.
     */
    File getOutputFile(String path) throws IOException {
        // The publication contains the texts of the processed topics. It is available only for users who can read the
        // processor, the topicmap and all these topics. getTopic() throws if the user can't.
        dmx.getTopic(processorId);
        String[] inputFiles = inputDir().list();
        if (inputFiles == null) {
            return null;
        }
        for (String inputFile : inputFiles) {
            dmx.getTopic(Long.parseLong(inputFile.replace(".xml", "")));
        }
        File outputDir = outputDir().getCanonicalFile();
        File file = new File(outputDir, path).getCanonicalFile();
        return file.toPath().startsWith(outputDir.toPath()) && file.isFile() ? file : null;
    }

    static List<String> getTranstypes() {
        return Configuration.transtypes;
    }

    // ------------------------------------------------------------------------------------------------- Private Methods

    /**
     * @return  the errors reported by DITA-OT. DITA-OT doesn't necessarily fail on errors.
     */
    private List<String> runProcessor(String outputFormat, File inputDir, File outputDir) {
        List<String> errors = new ArrayList<>();
        ClassLoader currentClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            ClassLoader bundleClassloader = getClass().getClassLoader();
            Thread.currentThread().setContextClassLoader(bundleClassloader);
            logDebugInfo(currentClassLoader, bundleClassloader);
            //
            pf.newProcessor(outputFormat)
                .setInput(new File(inputDir, topicmapId + ".xml"))
                .setOutputDir(outputDir)
                .setLogger(errorCollector(errors))
                .run();
            return errors;
        } catch (Exception e) {
            throw new RuntimeException("DITA-OT processing failed" + describe(errors), e);
        } finally {
            Thread.currentThread().setContextClassLoader(currentClassLoader);
        }
    }

    /**
     * DITA-OT leaves out a topic it can't read, and reports success nevertheless.
     */
    private void checkResult(String outputFormat, List<Topic> sequence, File outputDir, List<String> errors) {
        if (ONE_FILE_PER_TOPIC.contains(outputFormat)) {
            String missing = sequence.stream().filter(topic -> !new File(outputDir, topic.getId() + ".html").isFile())
                .map(topic -> topic.getId() + " \"" + topic.getSimpleValue() + "\"").collect(Collectors.joining(", "));
            if (!missing.isEmpty()) {
                throw new RuntimeException("DITA-OT created no page for topic " + missing + describe(errors));
            }
        } else if (outputDir.list().length == 0) {
            throw new RuntimeException("DITA-OT created no \"" + outputFormat + "\" file" + describe(errors));
        }
        logger.info("DITA-OT processing successful" + describe(errors));
    }

    private String startFile(File outputDir) {
        String[] files = outputDir.list();
        Arrays.sort(files);
        return Arrays.stream(files).filter(name -> name.equals("index.html")).findFirst().orElseGet(() ->
            Arrays.stream(files).filter(name -> name.startsWith(topicmapId + ".")).findFirst().orElse(files[0])
        );
    }

    private String describe(List<String> errors) {
        return errors.isEmpty() ? "" : ". DITA-OT reported: " + String.join(" | ", errors);
    }

    /**
     * A logger which passes everything on, and collects the error messages.
     */
    private org.slf4j.Logger errorCollector(List<String> errors) {
        org.slf4j.Logger delegate = LoggerFactory.getLogger(DITAProcess.class);
        return (org.slf4j.Logger) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class[] {org.slf4j.Logger.class}, (proxy, method, args) -> {
                if (method.getName().equals("error")) {
                    Arrays.stream(args).filter(arg -> arg instanceof String).findFirst()
                        .ifPresent(message -> errors.add((String) message));
                }
                try {
                    return method.invoke(delegate, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
        );
    }

    // ---

    private File inputDir() {
        return new File(TEMP_DIR, "input-" + processorId + "-" + topicmapId);
    }

    private File outputDir() {
        return new File(OUTPUT_DIR, processorId + "-" + topicmapId);
    }

    // ---

    private List<Topic> findTopicSequence(long processorId) {
        List<Topic> sequence = new ArrayList<>();
        Topic topic = findStartTopic(processorId);
        Set<Long> ids = new HashSet<>();
        while (topic != null) {
            if (!ids.add(topic.getId())) {
                throw new RuntimeException("The sequence is a circle: it leads back to topic " + topic.getId() + " \"" +
                    topic.getSimpleValue() + "\"");
            }
            sequence.add(topic);
            topic = findNextTopic(topic.getId());
        }
        return sequence;
    }

    private Topic findStartTopic(long processorId) {
        try {
            Topic topic = tmNav.getRelatedTopic(processorId, PROCESSOR_START, ROLE_PROCESSOR, ROLE_START, DITA_TOPIC);
            if (topic == null) {
                throw new RuntimeException("No start topic defined");
            }
            return topic;
        } catch (Exception e) {
            throw new RuntimeException("Finding start topic failed", e);
        }
    }

    private Topic findNextTopic(long topicId) {
        try {
            return tmNav.getRelatedTopic(topicId, SEQUENCE, ROLE_PREDECESSOR, ROLE_SUCCESSOR, DITA_TOPIC);
        } catch (Exception e) {
            throw new RuntimeException("Finding next topic in sequence failed", e);
        }
    }

    // ---

    private String getOutputFormat() {
        String outputFormat = dmx.getTopic(processorId).getChildTopics().getString(DITA_OUTPUT_FORMAT, null);
        if (outputFormat == null) {
            throw new RuntimeException("Output format not set");
        }
        return outputFormat;
    }

    // ---

    private void logDebugInfo(ClassLoader currentClassLoader, ClassLoader bundleClassloader) {
        logger.info("org.osgi.framework.bootdelegation=" + System.getProperty("org.osgi.framework.bootdelegation") +
            "\n      org.osgi.framework.system.packages.extra=" +
            System.getProperty("org.osgi.framework.system.packages.extra") +
            "\n      Current ClassLoader=" + currentClassLoader + ", parent=" + currentClassLoader.getParent() +
            "\n      Bundle ClassLoader=" + bundleClassloader + ", parent=" + bundleClassloader.getParent() +
            "\n      Available transtypes=" + Configuration.transtypes);
    }

    // ------------------------------------------------------------------------------------------------- Static helpers

    private static File resolveDir(String property, String fallbackName) {
        String raw = System.getProperty(property, "").trim();
        File dir = raw.isEmpty()
            ? new File(System.getProperty("java.io.tmpdir"), "dmx-dita/" + fallbackName)
            : new File(raw);
        if (!dir.isAbsolute()) {
            dir = dir.getAbsoluteFile();
        }
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Could not create directory " + dir);
        }
        return dir;
    }

    private static File emptyDir(File dir) {
        delete(dir);
        if (!dir.mkdirs()) {
            throw new IllegalStateException("Could not create directory " + dir);
        }
        return dir;
    }

    private static void delete(File file) {
        File[] files = Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
        if (files != null) {
            Arrays.stream(files).forEach(DITAProcess::delete);
        }
        if (file.exists() && !file.delete()) {
            throw new IllegalStateException("Could not delete " + file);
        }
    }

    private static void ensureDitaOtAvailable() {
        // If a proper install dir is configured and looks valid, keep it.
        if (new File(DITA_DIR, "config").isDirectory()) {
            return;
        }
        // Otherwise unpack the embedded DITA-OT distribution (dost-3.7.3.jar) into the install dir.
        try (InputStream in = DITAProcess.class.getClassLoader().getResourceAsStream("dost-3.7.3.jar")) {
            if (in == null) {
                throw new IllegalStateException("Embedded DITA-OT (dost-3.7.3.jar) not found on the bundle classpath");
            }
            unzip(in, DITA_DIR);
        } catch (IOException e) {
            throw new RuntimeException("Failed to unpack embedded DITA-OT into " + DITA_DIR, e);
        }
    }

    private static void unzip(InputStream data, File targetDir) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(data)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File out = new File(targetDir, entry.getName());
                if (entry.isDirectory()) {
                    if (!out.exists() && !out.mkdirs()) {
                        throw new IOException("Failed to create directory " + out);
                    }
                } else {
                    File parent = out.getParentFile();
                    if (!parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Failed to create directory " + parent);
                    }
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        byte[] buffer = new byte[8192];
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
            }
        }
    }
}

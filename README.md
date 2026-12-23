DMX-DITA
========

[DITA](https://en.wikipedia.org/wiki/Darwin_Information_Typing_Architecture) publishing for the [DMX](https://git.dmx.systems/dmx-platform/dmx-platform) platform.

Use DMX topicmaps to author DITA content.  
Generate publications in various output formats (HTML5, PDF, ...) by the means of [DITA Open Toolkit](https://www.dita-ot.org).

### Install

1. Install the [DMX-DITA plugin](https://download.dmx.systems/ci/dmx-dita/).

2. Install [DITA Open Toolkit](https://www.dita-ot.org) (DITA-OT) **3.7.3**. The plugin contains the matching library;
   with another version DITA-OT misses classes or files.

### Configure

Add 3 settings to DMX's `conf/config.properties`:
```properties
# absolute directory where DITA-OT is installed
dmx.dita.install_dir = /path/to/dita-ot

# absolute output directory; if not exists this directory is created
dmx.dita.output_dir = /path/to/output/dir

# absolute directory for temporary files and debug logs; this directory must exist
dmx.dita.temp_dir = /path/to/temp/dir
```

### Use

1. Create "DITA Topic"s.
2. Create a sequence of DITA Topics by drawing associations *from* predecessor *to* successor.  
   The associations will be typed automatically.
3. Create a "DITA Processor".
4. Associate the DITA Processor with the sequence's 1st DITA Topic.  
   (Leave the association's type and role types as is; direction doesn't matter.)
5. Choose the DITA Processor's "Run" command (from context menu).  
   A publication (in HTML5 format) will be generated, and opened in a new browser tab.
   It is available only for users who can read the processor, the topicmap, and all the DITA Topics.
   In the configured output directory each publication has its own directory, named `PROCESSOR-TOPICMAP` after the IDs.

Output formats other than HTML5 may need libraries of DITA-OT plugins the DMX plugin doesn't load; PDF is one of them.


## Version History

**0.2.3** -- unreleased

- Fix: each run failed because Logback was not found, and Saxon 11 doesn't fit DITA-OT 3.7.3
- Fix: formatted texts are converted to valid DITA, so their pages are no longer missing
- Fix: DITA Topics without a body; circular sequences; duplicate output formats after a restart
- A run fails if DITA-OT created no page for a topic
- The publication opens in the DMX Webclient

**0.2.1** -- Aug 17, 2020

- Compatible with DMX 5.0

**0.2** -- Feb 26, 2020

* Output format selectable by user

**0.1** -- Feb 18, 2020

* Content types: "DITA Topic"
* Structures: sequence
* Output formats: HTML5

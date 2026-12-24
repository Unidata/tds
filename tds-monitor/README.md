# TdsMonitor

TdsMonitor is a desktop (Swing) application for TDS administrators.
It downloads a server's access and servlet logs and shows them as tables and charts.
It reads the logs through the TDS `/admin/log/` endpoints, so the user needs the `tdsMonitor` role and the server must be reachable over HTTPS.
See "Using TdsMonitor" in the TDS administrator guide for how to set up the server.

TdsMonitor used to be part of the netCDF-Java ToolsUI jar.
The code was moved here from [Unidata/netcdf-java](https://github.com/Unidata/netcdf-java) at commit [`60ca3e4ea2`](https://github.com/Unidata/netcdf-java/commit/60ca3e4ea28774c3a653ed4d27e26e86211c0103).
Java 17 or later is required.

## Running from the repository

~~~shell
./gradlew :tds-monitor:run
~~~

## Building the jar

~~~shell
./gradlew :tds-monitor:assemble
~~~

This writes the following to `build/downloads/` at the top of the repository (not `tds-monitor/build/`):

* `tdsMonitor-<version>.jar`: a self-contained jar, with all dependencies included
* `tdsMonitor-<version>-sbom.xml` and `tdsMonitor-<version>-sbom.json`: the CycloneDX software bill of materials
* `.md5`, `.sha1` and `.sha256` checksums for each of the above

Run the jar with:

~~~shell
java -Xmx4g -jar build/downloads/tdsMonitor-<version>.jar
~~~

## Where TdsMonitor keeps its files

* Downloaded logs go in `$HOME/tdsMonitor/`, one directory per server.
  To use a different directory, set the `tdsMonitor.dataDir` system property:

  ~~~shell
  java -DtdsMonitor.dataDir=/path/to/dir -jar tdsMonitor-<version>.jar
  ~~~

  The `run` task does not pass `-D` options through from the Gradle command line, so use the jar to set this property.
* Preferences, such as window sizes and table layouts, are saved in `$HOME/.unidata/TdsMonitor.xml`.

Both locations are the same as when TdsMonitor was part of ToolsUI, so existing logs and preferences are reused.

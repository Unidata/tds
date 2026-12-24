/*
 * Copyright (c) 2019-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.logs;

import static com.google.common.truth.Truth.assertThat;

import com.google.re2j.Matcher;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.io.File;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Formatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

public class TestAccessLogParser {

  // Sample in the AccessLogValve pattern recommended by the TDS docs (ModifyingTomcatAccessLogs.md):
  // %h %l %u %t "%r" %s %b "%{Referer}i" "%{User-Agent}i" %D
  // where %D is in microseconds (Tomcat 10.0 and later), plus one line in the Tomcat default pattern (%h %l %u %t "%r"
  // %s %b) and one line that is not a log entry.
  private static final String SAMPLE = "/thredds/logs/access/access.sample.log";

  /** Log times are kept as the clock time written in the log, stored as if UTC (LogReader.LOG_TIME_ZONE). */
  private static long asLogged(String clockTime) {
    return Instant.parse(clockTime + "Z").toEpochMilli();
  }

  private static List<AccessLogParser.AccessLog> readSample(LogReader.LogFilter filter, LogReader.Stats stats)
      throws Exception {
    File file = Paths.get(TestAccessLogParser.class.getResource(SAMPLE).toURI()).toFile();
    List<AccessLogParser.AccessLog> logs = new ArrayList<>();
    new LogReader(new AccessLogParser()).scanLogFile(file, log -> logs.add((AccessLogParser.AccessLog) log), filter,
        stats);
    return logs;
  }

  @Test
  public void parsesEnhancedLogLine() throws Exception {
    String line =
        "24.18.236.132 - - [04/Feb/2011:17:49:03 -0700] \"GET /thredds/fileServer//nexrad/level3/N0R/YUX/20110205/Level3_YUX_N0R_20110205_0011.nids \" 200 10409 \"-\" \"-\" 17342";
    Matcher m = AccessLogParser.regPattern.matcher(line);
    assertThat(m.matches()).isTrue();

    AccessLogParser.AccessLog log = new AccessLogParser().parseLog(line);
    assertThat(log).isNotNull();
    assertThat(log.getIp()).isEqualTo("24.18.236.132");
    assertThat(log.getDateMillisec()).isEqualTo(asLogged("2011-02-04T17:49:03"));
    assertThat(log.getDate()).isEqualTo("2011-02-04T17:49:03");
    assertThat(log.verb).isEqualTo("GET");
    assertThat(log.getPath())
        .isEqualTo("/thredds/fileServer//nexrad/level3/N0R/YUX/20110205/Level3_YUX_N0R_20110205_0011.nids");
    assertThat(log.http).isNull(); // the request line has no protocol
    assertThat(log.getStatus()).isEqualTo(200);
    assertThat(log.getBytes()).isEqualTo(10409);
    assertThat(log.getReferrer()).isEqualTo("-");
    assertThat(log.getClient()).isEqualTo("-");
    assertThat(log.getMicrosecs()).isEqualTo(17342);
  }

  @Test
  public void readsSampleFileAndSkipsNonLogLines() throws Exception {
    LogReader.Stats stats = new LogReader.Stats();
    List<AccessLogParser.AccessLog> logs = readSample(null, stats);

    assertThat(stats.total).isEqualTo(4);
    assertThat(stats.passed).isEqualTo(4);
    assertThat(logs).hasSize(4);

    AccessLogParser.AccessLog ok = logs.get(0);
    assertThat(ok.getIp()).isEqualTo("192.0.2.10");
    assertThat(ok.getDateMillisec()).isEqualTo(asLogged("2026-11-17T12:22:10"));
    assertThat(ok.getDate()).isEqualTo("2026-11-17T12:22:10");
    assertThat(ok.verb).isEqualTo("GET");
    assertThat(ok.getPath()).isEqualTo("/thredds/catalog/catalog.html");
    assertThat(ok.http).isEqualTo("HTTP/1.1");
    assertThat(ok.getStatus()).isEqualTo(200);
    assertThat(ok.getBytes()).isEqualTo(3519);
    assertThat(ok.getReferrer()).isEqualTo("-");
    assertThat(ok.getClient()).isEqualTo("Mozilla/5.0 (X11; Linux x86_64)");
    assertThat(ok.getMicrosecs()).isEqualTo(273418);

    AccessLogParser.AccessLog noBody = logs.get(1);
    assertThat(noBody.getStatus()).isEqualTo(302);
    assertThat(noBody.getBytes()).isEqualTo(0); // "-"
    assertThat(noBody.getClient()).isEqualTo("curl/8.7.1");
    assertThat(noBody.getMicrosecs()).isEqualTo(27104);

    AccessLogParser.AccessLog notFound = logs.get(2);
    assertThat(notFound.getIp()).isEqualTo("192.0.2.11");
    assertThat(notFound.getStatus()).isEqualTo(404);
    assertThat(notFound.getReferrer()).isEqualTo("https://example.com/data.html");
    assertThat(notFound.getMicrosecs()).isEqualTo(5162);
  }

  @Test
  public void parsesTomcatDefaultPattern() throws Exception {
    AccessLogParser.AccessLog log = readSample(null, null).get(3);

    assertThat(log.getIp()).isEqualTo("127.0.0.1");
    assertThat(log.getDateMillisec()).isEqualTo(asLogged("2015-06-17T13:48:32"));
    assertThat(log.getDate()).isEqualTo("2015-06-17T13:48:32");
    assertThat(log.getPath()).isEqualTo("/thredds/");
    assertThat(log.getStatus()).isEqualTo(302);
    assertThat(log.getBytes()).isEqualTo(0);
    assertThat(log.getReferrer()).isEqualTo("-");
    assertThat(log.getClient()).isEqualTo("-");
    assertThat(log.getMicrosecs()).isEqualTo(-1);
  }

  @Test
  public void errorOnlyFilterKeepsFailedRequests() throws Exception {
    LogReader.Stats stats = new LogReader.Stats();
    List<AccessLogParser.AccessLog> logs = readSample(new LogReader.ErrorOnlyFilter(null), stats);

    assertThat(stats.total).isEqualTo(4);
    assertThat(stats.passed).isEqualTo(1);
    assertThat(logs.get(0).getStatus()).isEqualTo(404);
  }

  @Test
  public void infoTextShowsMicroseconds() throws Exception {
    AccessLogParser.AccessLog ok = readSample(null, null).get(0);

    Formatter f = new Formatter();
    ok.toString(f);
    assertThat(f.toString()).contains("took = 273418 \u00B5secs");
    assertThat(ok.toString()).endsWith(" 273418 \u00B5secs");
  }

  @Test
  public void tableHeaderUsesMicroSign() throws Exception {
    Map<String, String> displayNames =
        Arrays.stream(Introspector.getBeanInfo(AccessLogParser.AccessLog.class, Object.class).getPropertyDescriptors())
            .collect(Collectors.toMap(PropertyDescriptor::getName, PropertyDescriptor::getDisplayName));

    assertThat(displayNames).containsEntry("microsecs", "\u00B5secs");
    assertThat(displayNames).doesNotContainKey("msecs");
    // the BeanInfo keeps the other columns
    assertThat(displayNames).containsEntry("ip", "ip");
    assertThat(displayNames).containsEntry("path", "path");
    assertThat(displayNames).containsEntry("status", "status");
    assertThat(displayNames).containsEntry("bytes", "bytes");
  }
}

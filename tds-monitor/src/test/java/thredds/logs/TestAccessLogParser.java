/*
 * Copyright (c) 2019-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.logs;

import static com.google.common.truth.Truth.assertThat;

import com.google.re2j.Matcher;
import java.io.File;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

public class TestAccessLogParser {

  // Sample in the AccessLogValve pattern recommended by the TDS docs (ModifyingTomcatAccessLogs.md):
  // %h %l %u %t "%r" %s %b "%{Referer}i" "%{User-Agent}i" %D
  // plus one line in the Tomcat default pattern (%h %l %u %t "%r" %s %b) and one line that is not a log entry.
  private static final String SAMPLE = "/thredds/logs/access/access.sample.log";

  private static long epochMillis(String instant) {
    return Instant.parse(instant).toEpochMilli();
  }

  private static List<LogReader.Log> readSample(LogReader.LogFilter filter, LogReader.Stats stats) throws Exception {
    File file = Paths.get(TestAccessLogParser.class.getResource(SAMPLE).toURI()).toFile();
    List<LogReader.Log> logs = new ArrayList<>();
    new LogReader(new AccessLogParser()).scanLogFile(file, logs::add, filter, stats);
    return logs;
  }

  @Test
  public void parsesEnhancedLogLine() throws Exception {
    String line =
        "24.18.236.132 - - [04/Feb/2011:17:49:03 -0700] \"GET /thredds/fileServer//nexrad/level3/N0R/YUX/20110205/Level3_YUX_N0R_20110205_0011.nids \" 200 10409 \"-\" \"-\" 17";
    Matcher m = AccessLogParser.regPattern.matcher(line);
    assertThat(m.matches()).isTrue();

    LogReader.Log log = new AccessLogParser().parseLog(line);
    assertThat(log).isNotNull();
    assertThat(log.getIp()).isEqualTo("24.18.236.132");
    assertThat(log.getDateMillisec()).isEqualTo(epochMillis("2011-02-05T00:49:03Z"));
    assertThat(log.verb).isEqualTo("GET");
    assertThat(log.getPath())
        .isEqualTo("/thredds/fileServer//nexrad/level3/N0R/YUX/20110205/Level3_YUX_N0R_20110205_0011.nids");
    assertThat(log.http).isNull(); // the request line has no protocol
    assertThat(log.getStatus()).isEqualTo(200);
    assertThat(log.getBytes()).isEqualTo(10409);
    assertThat(log.getReferrer()).isEqualTo("-");
    assertThat(log.getClient()).isEqualTo("-");
    assertThat(log.getMsecs()).isEqualTo(17);
  }

  @Test
  public void readsSampleFileAndSkipsNonLogLines() throws Exception {
    LogReader.Stats stats = new LogReader.Stats();
    List<LogReader.Log> logs = readSample(null, stats);

    assertThat(stats.total).isEqualTo(4);
    assertThat(stats.passed).isEqualTo(4);
    assertThat(logs).hasSize(4);

    LogReader.Log ok = logs.get(0);
    assertThat(ok.getIp()).isEqualTo("192.0.2.10");
    assertThat(ok.getDateMillisec()).isEqualTo(epochMillis("2026-11-17T19:22:10Z"));
    assertThat(ok.verb).isEqualTo("GET");
    assertThat(ok.getPath()).isEqualTo("/thredds/catalog/catalog.html");
    assertThat(ok.http).isEqualTo("HTTP/1.1");
    assertThat(ok.getStatus()).isEqualTo(200);
    assertThat(ok.getBytes()).isEqualTo(3519);
    assertThat(ok.getReferrer()).isEqualTo("-");
    assertThat(ok.getClient()).isEqualTo("Mozilla/5.0 (X11; Linux x86_64)");
    assertThat(ok.getMsecs()).isEqualTo(273);

    LogReader.Log noBody = logs.get(1);
    assertThat(noBody.getStatus()).isEqualTo(302);
    assertThat(noBody.getBytes()).isEqualTo(0); // "-"
    assertThat(noBody.getClient()).isEqualTo("curl/8.7.1");

    LogReader.Log notFound = logs.get(2);
    assertThat(notFound.getIp()).isEqualTo("192.0.2.11");
    assertThat(notFound.getStatus()).isEqualTo(404);
    assertThat(notFound.getReferrer()).isEqualTo("https://example.com/data.html");
    assertThat(notFound.getMsecs()).isEqualTo(5);
  }

  @Test
  public void parsesTomcatDefaultPattern() throws Exception {
    LogReader.Log log = readSample(null, null).get(3);

    assertThat(log.getIp()).isEqualTo("127.0.0.1");
    assertThat(log.getDateMillisec()).isEqualTo(epochMillis("2015-06-17T19:48:32Z"));
    assertThat(log.getPath()).isEqualTo("/thredds/");
    assertThat(log.getStatus()).isEqualTo(302);
    assertThat(log.getBytes()).isEqualTo(0);
    assertThat(log.getReferrer()).isEqualTo("-");
    assertThat(log.getClient()).isEqualTo("-");
    assertThat(log.getMsecs()).isEqualTo(-1);
  }

  @Test
  public void errorOnlyFilterKeepsFailedRequests() throws Exception {
    LogReader.Stats stats = new LogReader.Stats();
    List<LogReader.Log> logs = readSample(new LogReader.ErrorOnlyFilter(null), stats);

    assertThat(stats.total).isEqualTo(4);
    assertThat(stats.passed).isEqualTo(1);
    assertThat(logs.get(0).getStatus()).isEqualTo(404);
  }
}

/*
 * Copyright (c) 2019-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.logs;

import static com.google.common.truth.Truth.assertThat;

import java.util.regex.Matcher;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.io.File;
import java.net.URISyntaxException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import thredds.logs.ServletLogParser.ServletLog;

public class TestServletLogParser {

  // Sample in the format written by the threddsServlet appender in the TDS log4j2.xml:
  // %d{yyyy-MM-dd'T'HH:mm:ss.SSS Z} [%10r][%8X{ID}] %-5p - %c - %m%n
  private static final String SAMPLE_DIR = "/thredds/logs/servlet";

  private static File sampleDir() throws URISyntaxException {
    return Paths.get(TestServletLogParser.class.getResource(SAMPLE_DIR).toURI()).toFile();
  }

  private static List<ServletLog> readSample(LogReader.LogFilter filter, LogReader.Stats stats) throws Exception {
    List<ServletLog> logs = new ArrayList<>();
    new LogReader(new ServletLogParser()).readAll(sampleDir(), null, log -> logs.add((ServletLog) log), filter, stats);
    return logs;
  }

  @Test
  public void readAllParsesEveryEntryInDirectory() throws Exception {
    LogReader.Stats stats = new LogReader.Stats();
    List<ServletLog> logs = readSample(null, stats);

    assertThat(stats.total).isEqualTo(8);
    assertThat(stats.passed).isEqualTo(8);
    assertThat(logs).hasSize(8);
  }

  @Test
  public void parsesRequestStartAndCompletion() throws Exception {
    List<ServletLog> logs = readSample(null, null);

    ServletLog start = logs.get(1);
    assertThat(start.isStart()).isTrue();
    assertThat(start.isDone()).isFalse();
    assertThat(start.getIp()).isEqualTo("0:0:0:0:0:0:0:1");
    assertThat(start.verb).isEqualTo("GET");
    assertThat(start.getPath()).isEqualTo("/thredds/");
    assertThat(start.getLevel()).isEqualTo("INFO");
    assertThat(start.where).isEqualTo("threddsServlet");
    assertThat(start.getReqTime()).isEqualTo(34275);
    assertThat(start.getReqSeq()).isEqualTo(1);
    // kept as logged: the clock time, without the UTC offset
    assertThat(start.getDate()).isEqualTo("2026-11-17T12:22:10");
    assertThat(start.getDateMillisec()).isEqualTo(java.time.Instant.parse("2026-11-17T12:22:10Z").toEpochMilli());

    ServletLog done = logs.get(2);
    assertThat(done.isDone()).isTrue();
    assertThat(done.isStart()).isFalse();
    assertThat(done.getStatus()).isEqualTo(302);
    assertThat(done.getBytes()).isEqualTo(-1);
    assertThat(done.getMsecs()).isEqualTo(27);
    assertThat(done.getReqSeq()).isEqualTo(1);

    ServletLog completedWithSize = logs.get(4);
    assertThat(completedWithSize.getStatus()).isEqualTo(200);
    assertThat(completedWithSize.getBytes()).isEqualTo(3519);
    assertThat(completedWithSize.getMsecs()).isEqualTo(273);
  }

  @Test
  public void decodesRequestPath() throws Exception {
    ServletLog start = readSample(null, null).get(5);

    assertThat(start.isStart()).isTrue();
    assertThat(start.getIp()).isEqualTo("192.0.2.10");
    assertThat(start.getPath()).isEqualTo("/thredds/dodsC/scanLocal/dapGolden_corrupt.nc4.dods?b_corrupt[0:1:15]");
  }

  @Test
  public void attachesContinuationLinesToPreviousEntry() throws Exception {
    List<ServletLog> logs = readSample(null, null);

    ServletLog other = logs.get(0);
    assertThat(other.isStart()).isFalse();
    assertThat(other.isDone()).isFalse();
    assertThat(other.getLevel()).isEqualTo("WARN");
    assertThat(other.where).isEqualTo("org.apache.velocity.deprecation");
    assertThat(other.isExtra()).isTrue();
    assertThat(other.extra.toString()).startsWith("configuration key 'resource.loader'");

    ServletLog error = logs.get(6);
    assertThat(error.getLevel()).isEqualTo("ERROR");
    assertThat(error.where).isEqualTo("thredds.server.opendap.OpendapServlet");
    assertThat(error.extra.toString()).isEqualTo("request= ReqState:\n" + "  serverClassName:    'null'\n"
        + "  dataSet:            'scanLocal/dapGolden_corrupt.nc4'\n" + "  requestSuffix:      'dods'\n");

    // the entry after the continuation lines is still parsed, and so is the last entry in the file
    ServletLog last = logs.get(7);
    assertThat(last.isDone()).isTrue();
    assertThat(last.getStatus()).isEqualTo(500);
    assertThat(last.getMsecs()).isEqualTo(16);
  }

  @Test
  public void errorOnlyFilterKeepsFailedRequests() throws Exception {
    LogReader.Stats stats = new LogReader.Stats();
    List<ServletLog> logs = readSample(new LogReader.ErrorOnlyFilter(null), stats);

    assertThat(stats.total).isEqualTo(8);
    assertThat(stats.passed).isEqualTo(1);
    assertThat(logs).hasSize(1);
    assertThat(logs.get(0).getStatus()).isEqualTo(500);
  }

  @Test
  public void commonPatternMatchesOlderFormat() {
    // format written by TDS 4.x (2009): the logger name is the servlet class
    String start =
        "2009-03-10T16:08:55.184 -0600 [  16621850][  162233] INFO  - thredds.server.opendap.NcDODSServlet - Remote host: 128.117.140.71 - Request: \"GET /thredds/dodsC/model/NCEP/NAM/CONUS_80km/NAM_CONUS_80km_20090309_0000.grib1.dods?Geopotential_height%5B7:1:7%5D%5B0:10:10%5D%5B0:1:64%5D%5B0:1:92%5D HTTP/1.1\"";
    String done =
        "2009-03-10T16:08:54.617 -0600 [  16621283][  162230] INFO  - thredds.server.opendap.NcDODSServlet - Request Completed - 200 - -1 - 47";

    Matcher m = ServletLogParser.commonPattern.matcher(start);
    assertThat(m.matches()).isTrue();
    assertThat(m.group(1)).isEqualTo("2009-03-10T16:08:55.184 -0600");
    assertThat(m.group(2).trim()).isEqualTo("16621850");
    assertThat(m.group(3).trim()).isEqualTo("162233");
    assertThat(m.group(4)).isEqualTo("INFO");
    assertThat(m.group(5)).isEqualTo("thredds.server.opendap.NcDODSServlet");
    assertThat(m.group(6)).startsWith("Remote host: 128.117.140.71 - Request: \"GET ");

    m = ServletLogParser.commonPattern.matcher(done);
    assertThat(m.matches()).isTrue();
    assertThat(m.group(1)).isEqualTo("2009-03-10T16:08:54.617 -0600");
    assertThat(m.group(6)).isEqualTo("Request Completed - 200 - -1 - 47");
  }

  @Test
  public void startPatternMatchesLongQuery() {
    String rest =
        "Remote host: 128.117.140.75 - Request: \"GET /thredds/dodsC/fmrc/NCEP/NAM/CONUS_20km/surface/forecast/NCEP-NAM-CONUS_20km-surface_ConstantForecast_2009-04-04T15:00:00Z.dods?time,time_run,time_offset,Lambert_Conformal,pressure_difference_layer_bounds,depth_below_surface_layer_bounds,pressure_difference_layer1_bounds,depth_below_surface_layer1_bounds,depth_below_surface_layer2_bounds,pressure_difference_layer2_bounds,pressure_difference_layer3_bounds,pressure_difference_layer4_bounds,pressure_difference_layer5_bounds,height_above_ground_layer1_bounds,pressure_layer_bounds,height_above_ground_layer_bounds,y,x,height_above_ground1,height_above_ground2,pressure_difference_layer,depth_below_surface_layer,pressure_difference_layer1,depth_below_surface_layer1,depth_below_surface_layer2,height_above_ground,pressure_difference_layer2,height_above_ground3,pressure,depth_below_surface,pressure1,pressure_difference_layer3,pressure_difference_layer4,pressure_difference_layer5,height_above_ground_layer1,pressure2,pressure_layer,height_above_ground_layer HTTP/1.1\"";
    String line = "2009-04-03T21:48:54.000 -0600 [   4432114][    1184] INFO  - thredds.servlet.ServletUtil - " + rest;

    Matcher m = ServletLogParser.commonPattern.matcher(line);
    assertThat(m.matches()).isTrue();
    assertThat(m.group(6)).isEqualTo(rest);

    m = ServletLogParser.startPattern.matcher(rest);
    assertThat(m.matches()).isTrue();
    assertThat(m.group(1)).isEqualTo("128.117.140.75");
    assertThat(m.group(2)).isEqualTo("GET");
    assertThat(m.group(3)).startsWith("/thredds/dodsC/fmrc/NCEP/NAM/CONUS_20km/surface/forecast/");
    assertThat(m.group(3)).endsWith(",pressure_layer,height_above_ground_layer");
    assertThat(m.group(4)).isEqualTo("HTTP/1.1\"");
  }

  @Test
  public void timesStayInMilliseconds() throws Exception {
    // the TDS logs milliseconds; only the Tomcat access log uses microseconds
    ServletLog completedWithSize = readSample(null, null).get(4);
    assertThat(completedWithSize.took()).isEqualTo(273);
    assertThat(completedWithSize.tookUnit()).isEqualTo("msecs");

    Map<String, String> displayNames =
        Arrays.stream(Introspector.getBeanInfo(ServletLog.class, Object.class).getPropertyDescriptors())
            .collect(Collectors.toMap(PropertyDescriptor::getName, PropertyDescriptor::getDisplayName));
    assertThat(displayNames).containsEntry("msecs", "msecs");
    assertThat(displayNames).doesNotContainKey("microsecs");
  }
}

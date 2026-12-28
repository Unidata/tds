/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.ui.monitor;

import static com.google.common.truth.Truth.assertThat;

import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.io.File;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jfree.data.time.Minute;
import org.jfree.data.time.TimeSeries;
import org.junit.jupiter.api.Test;
import thredds.logs.AccessLogParser;
import thredds.logs.AccessLogParser.AccessLog;
import thredds.logs.LogReader;

public class TestAccessLogTable {
  private static final String SAMPLE = "/thredds/logs/access/access.sample.log";

  private static Map<String, String> displayNames(Class<?> beanClass) throws Exception {
    return Arrays.stream(Introspector.getBeanInfo(beanClass, Object.class).getPropertyDescriptors())
        .collect(Collectors.toMap(PropertyDescriptor::getName, PropertyDescriptor::getDisplayName));
  }

  // the sample's three %D times, in microseconds; its fourth entry is in Tomcat's default pattern, with no time (-1)
  private static final long TIMED_TOTAL = 273418 + 27104 + 5162;

  private static List<AccessLog> readSample(Predicate<AccessLog> keep) throws Exception {
    File file = Paths.get(TestAccessLogTable.class.getResource(SAMPLE).toURI()).toFile();
    List<AccessLog> logs = new ArrayList<>();
    new LogReader(new AccessLogParser()).scanLogFile(file, log -> {
      if (keep.test((AccessLog) log)) {
        logs.add((AccessLog) log);
      }
    }, null, null);
    return logs;
  }

  @Test
  public void accumAveragesOnlyLoggedTimes() throws Exception {
    AccessLogTable.Accum accum = new AccessLogTable.Accum("all");
    for (AccessLog log : readSample(log -> true)) {
      accum.add(log);
    }

    assertThat(accum.getCount()).isEqualTo(4); // every request is counted
    assertThat(accum.getMicrosecs()).isEqualTo(TIMED_TOTAL); // the -1 is not added
    assertThat(accum.getMicrosecsPerRequest()).isEqualTo(TIMED_TOTAL / 3); // averaged over the 3 timed requests
  }

  @Test
  public void accumWithNoLoggedTimesShowsMinusOne() throws Exception {
    AccessLogTable.Accum accum = new AccessLogTable.Accum("untimed");
    for (AccessLog log : readSample(log -> log.getMicrosecs() < 0)) {
      accum.add(log);
    }

    assertThat(accum.getCount()).isEqualTo(1);
    assertThat(accum.getMicrosecs()).isEqualTo(-1);
    assertThat(accum.getMicrosecsPerRequest()).isEqualTo(-1);
  }

  private static final long FIVE_MINUTES = 5 * 60 * 1000;

  @Test
  public void chartLatencyAveragesOnlyLoggedTimes() throws Exception {
    // the sample is not in time order, so all four entries fall in one window
    TimeSeries bytes = new TimeSeries("Bytes Sent"), latency = new TimeSeries("Average Latency"),
        requests = new TimeSeries("Number of Requests");
    boolean anyTimed = AccessLogTable.fillTimeSeries(readSample(log -> true), FIVE_MINUTES, bytes, latency, requests);

    assertThat(anyTimed).isTrue();
    assertThat(requests.getItemCount()).isEqualTo(1);
    assertThat(requests.getValue(0).doubleValue()).isEqualTo(4.0);
    assertThat(latency.getValue(0).doubleValue()).isWithin(1e-12).of(TIMED_TOTAL / 3.0 / 1.0e6); // seconds
  }

  @Test
  public void chartWindowWithNoLoggedTimesHasNoLatency() throws Exception {
    TimeSeries bytes = new TimeSeries("Bytes Sent"), latency = new TimeSeries("Average Latency"),
        requests = new TimeSeries("Number of Requests");
    boolean anyTimed = AccessLogTable.fillTimeSeries(readSample(log -> log.getMicrosecs() < 0), FIVE_MINUTES, bytes,
        latency, requests);

    assertThat(anyTimed).isFalse(); // so showTimeSeriesAll leaves the latency series off the chart
    assertThat(requests.getValue(0).doubleValue()).isEqualTo(1.0);
    assertThat(latency.getValue(0)).isNull(); // a gap, not a negative latency
  }

  @Test
  public void chartDrawsALatencyGap() throws Exception {
    TimeSeries bytes = new TimeSeries("Bytes Sent"), latency = new TimeSeries("Average Latency"),
        requests = new TimeSeries("Number of Requests");
    // two windows: the untimed entry (2015), then a timed one (2026)
    List<AccessLog> timed = readSample(log -> log.getMicrosecs() >= 0);
    List<AccessLog> untimed = readSample(log -> log.getMicrosecs() < 0);
    List<AccessLog> logs = new ArrayList<>(List.of(untimed.get(0), timed.get(0)));
    AccessLogTable.fillTimeSeries(logs, FIVE_MINUTES, bytes, latency, requests);
    assertThat(latency.getItemCount()).isEqualTo(2);
    assertThat(latency.getValue(0)).isNull();
    assertThat(latency.getValue(1)).isNotNull();

    MultipleAxisChart chart =
        new MultipleAxisChart("Access Logs", "window", "Mbytes Sent", bytes, thredds.logs.LogReader.LOG_TIME_ZONE);
    chart.addSeries("Number of Requests", requests);
    chart.addSeries("Average Latency (secs)", latency);
    chart.finish(new java.awt.Dimension(600, 400));
    assertThat(chart.chart.createBufferedImage(600, 400).getWidth()).isEqualTo(600);
  }

  @Test
  public void accumulatesMicroseconds() throws Exception {
    File file = Paths.get(TestAccessLogTable.class.getResource(SAMPLE).toURI()).toFile();
    AccessLogTable.Accum accum = new AccessLogTable.Accum("all");
    // the first three sample entries have a %D time: 273418, 27104 and 5162 microseconds
    new LogReader(new AccessLogParser()).scanLogFile(file, log -> {
      if (((AccessLog) log).getMicrosecs() >= 0) {
        accum.add((AccessLog) log);
      }
    }, null, null);

    assertThat(accum.getCount()).isEqualTo(3);
    assertThat(accum.getMicrosecs()).isEqualTo(273418 + 27104 + 5162);
    assertThat(accum.getMicrosecsPerRequest()).isEqualTo((273418 + 27104 + 5162) / 3);
  }

  @Test
  public void accumulateTableHeadersUseMicroSign() throws Exception {
    // the User, Dataroot, Service and Client tables all show Accum subclasses
    for (Class<?> beanClass : new Class<?>[] {AccessLogTable.User.class, AccessLogTable.Dataroot.class,
        AccessLogTable.Service.class, AccessLogTable.Client.class}) {
      Map<String, String> names = displayNames(beanClass);
      assertThat(names).containsEntry("microsecs", "\u00B5secs");
      assertThat(names).containsEntry("microsecsPerRequest", "\u00B5secsPerRequest");
      assertThat(names).doesNotContainKey("msecs");
      assertThat(names).containsEntry("count", "count");
      assertThat(names).containsEntry("kbytes", "kbytes");
    }
  }
}

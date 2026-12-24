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
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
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

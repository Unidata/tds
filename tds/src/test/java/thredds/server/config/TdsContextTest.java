/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.config;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import thredds.mock.web.MockTdsContextLoader;
import ucar.unidata.util.test.category.NeedsContentRoot;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import ucar.unidata.util.test.category.NeedsExternalResource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsContentRoot
@NeedsExternalResource
public class TdsContextTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private TdsUpdateConfigBean tdsUpdateConfig;

  @Autowired
  private TdsContext tdsContext;

  @Test
  public void testVersionRetrieval() {
    String version = tdsContext.getVersionInfo();
    Map<String, String> latestVersionInfo = tdsUpdateConfig.getLatestVersionInfo(version);

    assertThat(latestVersionInfo).isNotEmpty();

    String releaseKey = "release";
    assertThat(latestVersionInfo).containsKey(releaseKey);
    assertThat(latestVersionInfo.get(releaseKey)).isNotEmpty();

    String developmentKey = "development";
    assertThat(latestVersionInfo).containsKey(developmentKey);
    assertThat(latestVersionInfo.get(developmentKey)).isNotEmpty();
  }
}

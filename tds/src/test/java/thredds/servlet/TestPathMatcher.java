/*
 * Copyright (c) 2013-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet;

import static com.google.common.truth.Truth.assertThat;

import java.lang.invoke.MethodHandles;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.server.catalog.DataRoot;
import thredds.server.catalog.DataRootPathMatcher;
import thredds.server.catalog.tracker.DataRootExt;
import thredds.server.catalog.tracker.DataRootTracker;

/**
 * Test PathMatcher
 *
 * @author caron
 * @since 10/30/13
 */
public class TestPathMatcher {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private static final String[] DATA_ROOTS = new String[] {"/thredds/dods/test/longer", "/thredds/dods/test",
      "/thredds-test/dods/test", "/thredds/dods/tester", "/thredds/dods/short", "/actionable", "myworld", "mynot",
      "ncmodels", "ncmodels/bzipped"};

  private static DataRootPathMatcher matcher;

  public static Object[][] getTestParameters() {
    return new Object[][] {{"nope", null}, {"/thredds/dods/test", "/thredds/dods/test"},
        {"/thredds/dods/test/lo", "/thredds/dods/test"}, {"/thredds-test/dods/test/longer", "/thredds-test/dods/test"},
        {"/thredds/dods/test/longer/donger", "/thredds/dods/test/longer"}, {"myworldly", null}, {"/my", null},
        {"mysnot", null}, {"ncmodels/canonical", "ncmodels"}};
  }

  @BeforeAll
  public static void before() {
    final DataRootTracker tracker = new DataRootTracker("path", true, null);
    for (String dataRoot : DATA_ROOTS) {
      final DataRootExt dataRootExt = new DataRootExt(new DataRoot(dataRoot, null, null), null);
      tracker.trackDataRoot(dataRootExt);
    }
    matcher = new DataRootPathMatcher(null, tracker);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnLongestMatchingPath(String path, String match) {
    final String result = matcher.findLongestPathMatch(path);
    assertThat(result).isEqualTo(match);
  }
}

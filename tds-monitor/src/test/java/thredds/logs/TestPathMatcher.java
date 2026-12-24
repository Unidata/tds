/*
 * Copyright (c) 2019-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.logs;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;

public class TestPathMatcher {

  private static String matchRoot(PathMatcher m, String path) {
    PathMatcher.Match match = m.match(path);
    return match == null ? null : match.root;
  }

  @Test
  public void findsLongestMatchingPrefix() {
    PathMatcher m = new PathMatcher();
    m.put("/thredds/dods/test/longer");
    m.put("/thredds/dods/test");
    m.put("/thredds/dods/tester");
    m.put("/thredds/dods/short");
    m.put("/actionable");
    m.put("myworld");
    m.put("mynot");
    m.put("ncmodels");
    m.put("ncmodels/bzipped");

    assertThat(matchRoot(m, "nope")).isNull();
    assertThat(matchRoot(m, "/thredds/dods/test")).isEqualTo("/thredds/dods/test");
    assertThat(matchRoot(m, "/thredds/dods/test/lo")).isEqualTo("/thredds/dods/test");
    assertThat(matchRoot(m, "/thredds/dods/test/longer/donger")).isEqualTo("/thredds/dods/test/longer");
    assertThat(matchRoot(m, "myworldly")).isEqualTo("myworld");
    assertThat(matchRoot(m, "/my")).isNull();
    assertThat(matchRoot(m, "mysnot")).isNull();
    assertThat(matchRoot(m, "ncmodels/canonical")).isEqualTo("ncmodels");
  }
}

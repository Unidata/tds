/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

public class TestDatasetPaths {

  @Test
  public void shouldReturnNullForNull() {
    assertThat(DatasetPaths.canonical(null)).isNull();
  }

  @Test
  public void shouldLeaveCanonicalPathAlone() {
    final String path = "testRestrictedDataset/testData2.nc";
    assertThat(DatasetPaths.canonical(path)).isSameInstanceAs(path);
    assertThat(DatasetPaths.canonical("a")).isEqualTo("a");
    assertThat(DatasetPaths.canonical("")).isEqualTo("");
  }

  @Test
  public void shouldRemoveTrailingSlashes() {
    assertThat(DatasetPaths.canonical("a/b.nc/")).isEqualTo("a/b.nc");
    assertThat(DatasetPaths.canonical("a/b.nc///")).isEqualTo("a/b.nc");
  }

  @Test
  public void shouldRemoveLeadingSlashes() {
    assertThat(DatasetPaths.canonical("/a/b.nc")).isEqualTo("a/b.nc");
    assertThat(DatasetPaths.canonical("///a/b.nc")).isEqualTo("a/b.nc");
  }

  @Test
  public void shouldCollapseRepeatedSlashes() {
    assertThat(DatasetPaths.canonical("a//b.nc")).isEqualTo("a/b.nc");
    assertThat(DatasetPaths.canonical("//a//b///c.nc//")).isEqualTo("a/b/c.nc");
  }

  @Test
  public void shouldReduceSlashesOnlyToEmpty() {
    assertThat(DatasetPaths.canonical("/")).isEqualTo("");
    assertThat(DatasetPaths.canonical("///")).isEqualTo("");
  }

  @Test
  public void shouldKeepCaseAndEscapes() {
    assertThat(DatasetPaths.canonical("A/B.NC")).isEqualTo("A/B.NC");
    assertThat(DatasetPaths.canonical("a/b%2Fc.nc")).isEqualTo("a/b%2Fc.nc");
  }

  @Test
  public void shouldKeepDotsInsideNames() {
    assertThat(DatasetPaths.canonical("a/.hidden/b..nc/...")).isEqualTo("a/.hidden/b..nc/...");
  }

  @Test
  public void shouldRejectDotSegments() {
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("a/./b.nc"));
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("./a/b.nc"));
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("a/b.nc/."));
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("a/../b.nc"));
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("a/b/.."));
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical(".."));
  }

  @Test
  public void shouldRejectBackslash() {
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("a\\b.nc"));
    assertThrows(IllegalArgumentException.class, () -> DatasetPaths.canonical("a/b.nc\\"));
  }

  @Test
  public void shouldBeIdempotent() {
    for (String path : new String[] {"a/b.nc", "/a//b.nc/", "a", "", "//"}) {
      final String once = DatasetPaths.canonical(path);
      assertThat(DatasetPaths.canonical(once)).isEqualTo(once);
    }
  }
}

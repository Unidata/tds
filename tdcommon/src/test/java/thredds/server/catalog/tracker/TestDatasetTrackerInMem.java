/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog.tracker;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static thredds.server.catalog.tracker.TestDatasetTrackerDiskPersistedCache.SPELLINGS;
import static thredds.server.catalog.tracker.TestDatasetTrackerDiskPersistedCache.restrictedDataset;

import java.util.Set;
import org.junit.jupiter.api.Test;
import thredds.client.catalog.ServiceType;

public class TestDatasetTrackerInMem {

  @Test
  public void shouldFindRestrictionAndServicesForEverySpellingOfThePath() {
    final DatasetTrackerInMem datasetTracker = new DatasetTrackerInMem();
    datasetTracker.trackDataset(1, restrictedDataset("a/b.nc", "role"), Set.of(ServiceType.HTTPServer), null);
    for (String spelling : SPELLINGS) {
      assertWithMessage(spelling).that(datasetTracker.findResourceControl(spelling)).isEqualTo("role");
      assertWithMessage(spelling).that(datasetTracker.findAllowedServices(spelling))
          .containsExactly(ServiceType.HTTPServer);
    }
    assertThat(datasetTracker.findResourceControl("a/c.nc")).isNull();
  }

  @Test
  public void shouldStoreCatalogPathWithExtraSlashesCanonically() {
    final DatasetTrackerInMem datasetTracker = new DatasetTrackerInMem();
    datasetTracker.trackDataset(1, restrictedDataset("/a/b.nc/", "role"), Set.of(ServiceType.HTTPServer), null);
    for (String spelling : SPELLINGS) {
      assertWithMessage(spelling).that(datasetTracker.findResourceControl(spelling)).isEqualTo("role");
      assertWithMessage(spelling).that(datasetTracker.findAllowedServices(spelling))
          .containsExactly(ServiceType.HTTPServer);
    }
  }

  @Test
  public void shouldNotTrackInvalidPath() {
    final DatasetTrackerInMem datasetTracker = new DatasetTrackerInMem();
    datasetTracker.trackDataset(1, restrictedDataset("a/../b.nc", "role"), null, null);
    datasetTracker.trackDataset(1, restrictedDataset("c/d.nc", "role"), null, null);
    assertThat(datasetTracker.findResourceControl("b.nc")).isNull();
    assertThat(datasetTracker.findResourceControl("c/d.nc")).isEqualTo("role");
  }

  @Test
  public void shouldRejectLookupOfInvalidPath() {
    final DatasetTrackerInMem datasetTracker = new DatasetTrackerInMem();
    datasetTracker.trackDataset(1, restrictedDataset("a/b.nc", "role"), null, null);
    assertThrows(IllegalArgumentException.class, () -> datasetTracker.findResourceControl("a/./b.nc"));
  }
}

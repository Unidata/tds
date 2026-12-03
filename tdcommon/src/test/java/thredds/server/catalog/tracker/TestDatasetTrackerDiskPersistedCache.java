/*
 * Copyright (c) 2025 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog.tracker;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Set;
import org.jdom2.Element;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.client.catalog.Dataset;
import thredds.client.catalog.ServiceType;

public class TestDatasetTrackerDiskPersistedCache {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Rule
  public final TemporaryFolder tempFolder = new TemporaryFolder();

  @Test
  public void shouldNotTrackDatasetWithoutNcmlAndRestrictions() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 1)) {
      assertThat(datasetTracker.getCount()).isEqualTo(0);

      final Dataset dataset = Dataset.makeStandalone("path", "featureType", "dataFormat", "serviceType");
      datasetTracker.trackDataset(1, dataset, null);
      assertThat(datasetTracker.getCount()).isEqualTo(0);
    }
  }

  @Test
  public void shouldTrackDatasetWithShortNcml() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 1)) {
      assertThat(datasetTracker.getCount()).isEqualTo(0);

      datasetTracker.trackDataset(1, mockDataset(100, "path"), null);
      assertThat(datasetTracker.getCount()).isEqualTo(1);
    }
  }

  @Test
  public void shouldTrackDatasetWithLongNcml() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 1)) {
      assertThat(datasetTracker.getCount()).isEqualTo(0);
      datasetTracker.trackDataset(1, mockDataset(10_000, "path"), null);
      assertThat(datasetTracker.getCount()).isEqualTo(1);
    }
  }

  @Test
  public void shouldTrackMultipleDatasetsWithNcml() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 10)) {
      assertThat(datasetTracker.getCount()).isEqualTo(0);

      datasetTracker.trackDataset(1, mockDataset(100, "path1"), null);
      datasetTracker.trackDataset(1, mockDataset(1_000, "path2"), null);
      datasetTracker.trackDataset(1, mockDataset(10_000, "path3"), null);
      assertThat(datasetTracker.getCount()).isEqualTo(3);
    }
  }

  @Test
  public void shouldReturnNcml() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 1)) {
      datasetTracker.trackDataset(1, mockDataset(100, "path"), null);

      final XMLOutputter xmlOut = new XMLOutputter(Format.getCompactFormat());
      final String expectedNcml = xmlOut.outputString(createNcml(100));
      final String ncml = datasetTracker.findNcml("path");
      assertThat(ncml).isEqualTo(expectedNcml);
      assertThat(ncml.length()).isEqualTo(139);
    }
  }

  @Test
  public void shouldFindRestrictionForEverySpellingOfThePath() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 10)) {
      datasetTracker.trackDataset(1, restrictedDataset("a/b.nc", "role"), null);
      for (String spelling : SPELLINGS) {
        assertWithMessage(spelling).that(datasetTracker.findResourceControl(spelling)).isEqualTo("role");
      }
      assertThat(datasetTracker.findResourceControl("a/c.nc")).isNull();
    }
  }

  @Test
  public void shouldStoreCatalogPathWithExtraSlashesCanonically() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 10)) {
      // e.g. a Zarr store declared with a trailing slash
      datasetTracker.trackDataset(1, restrictedDataset("/a/b.nc/", "role"), null);
      for (String spelling : SPELLINGS) {
        assertWithMessage(spelling).that(datasetTracker.findResourceControl(spelling)).isEqualTo("role");
      }
    }
  }

  @Test
  public void shouldFindNcmlAndServicesForEverySpellingOfThePath() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 10)) {
      datasetTracker.trackDataset(1, mockDataset(100, "a/b.nc"), Set.of(ServiceType.HTTPServer), null);
      for (String spelling : SPELLINGS) {
        assertWithMessage(spelling).that(datasetTracker.findNcml(spelling)).isNotNull();
        assertWithMessage(spelling).that(datasetTracker.findAllowedServices(spelling))
            .containsExactly(ServiceType.HTTPServer);
      }
    }
  }

  @Test
  public void shouldNotTrackInvalidPath() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 10)) {
      assertThat(datasetTracker.trackDataset(1, restrictedDataset("a/../b.nc", "role"), null)).isFalse();
      assertThat(datasetTracker.getCount()).isEqualTo(0);
    }
  }

  @Test
  public void shouldRejectLookupOfInvalidPath() throws IOException {
    try (DatasetTrackerDiskPersistedCache datasetTracker =
        new DatasetTrackerDiskPersistedCache(tempFolder.getRoot().getAbsolutePath(), 10)) {
      datasetTracker.trackDataset(1, restrictedDataset("a/b.nc", "role"), null);
      assertThrows(IllegalArgumentException.class, () -> datasetTracker.findResourceControl("a/./b.nc"));
    }
  }

  static final String[] SPELLINGS = {"a/b.nc", "/a/b.nc", "a/b.nc/", "a/b.nc///", "a//b.nc", "//a//b.nc//"};

  static Dataset restrictedDataset(String path, String role) {
    final Dataset dataset = mock(Dataset.class);
    when(dataset.getUrlPath()).thenReturn(path);
    when(dataset.getRestrictAccess()).thenReturn(role);
    when(dataset.getName()).thenReturn("restricted " + path);
    return dataset;
  }

  private static Dataset mockDataset(int ncmlLength, String path) {
    final Dataset dataset = mock(Dataset.class);
    when(dataset.getNcmlElement()).thenReturn(createNcml(ncmlLength));
    when(dataset.getUrlPath()).thenReturn(path);
    return dataset;
  }

  private static Element createNcml(int ncmlLength) {
    final Element element = new Element("name", "namespace");
    element.setAttribute("attribute", "a".repeat(ncmlLength));
    return element;
  }
}

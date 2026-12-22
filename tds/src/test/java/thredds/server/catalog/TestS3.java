/*
 * Copyright (c) 2022-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import thredds.client.catalog.Catalog;
import thredds.client.catalog.Dataset;
import java.io.IOException;
import java.util.List;

public class TestS3 {
  private static final String CATALOG = "../tds/src/test/content/thredds/tds-s3.xml";

  @Test
  public void shouldCreateCatalogWithS3Data() throws IOException {
    final Catalog catalog = TestConfigCatalogBuilder.open("file:" + CATALOG);
    Assertions.assertNotNull(catalog);

    final List<Dataset> datasets = catalog.getDatasetsLocal();
    Assertions.assertFalse(datasets.isEmpty());

    final Dataset s3Dataset = catalog.findDatasetByName("S3 Dataset");
    Assertions.assertEquals("s3-thredds-test-data/ncml/nc/namExtract/20060925_0600.nc", s3Dataset.getUrlPath());

    final Dataset aggregation = catalog.findDatasetByName("S3 Example NcML Aggregation");
    Assertions.assertEquals("S3ExampleNcML/Agg.nc", aggregation.getUrlPath());

    final Dataset featureCollectionWithFolders = catalog.findDatasetByName("S3 Feature Collection With Folders");
    Assertions.assertNotNull(featureCollectionWithFolders);

    final Dataset featureCollectionWithoutFolders = catalog.findDatasetByName("S3 Feature Collection Without Folders");
    Assertions.assertNotNull(featureCollectionWithoutFolders);
  }
}

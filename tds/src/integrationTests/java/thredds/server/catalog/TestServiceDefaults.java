/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.client.catalog.*;
import ucar.nc2.constants.FeatureType;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.IOException;
import java.lang.invoke.MethodHandles;

/**
 * Test services are properly added and overridden
 *
 * @author caron
 * @since 6/29/2015
 */
public class TestServiceDefaults {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Test
  public void testStandardServices() throws IOException {
    String catalog = "/catalog/catalogs5/testServices.xml"; // serviceName ="cdmremoteOnly" from local catalog
    Catalog cat = TdsLocalCatalog.open(catalog);

    Dataset ds = cat.findDatasetByID("testSingleGridDataset");
    Assertions.assertNotNull(ds);
    FeatureType ft = ds.getFeatureType();
    Assertions.assertNotNull(ft);
    Assertions.assertEquals(FeatureType.GRID, ft);

    Service s = ds.getServiceDefault();
    Assertions.assertNotNull(s);
    Assertions.assertTrue(s.getType() == ServiceType.Compound);
    Assertions.assertEquals(10, s.getNestedServices().size());
  }

  @Test
  public void testStandardServicesForNestedDataset() {
    String catalog = "/catalog/catalogs5/testServices.xml";
    Catalog cat = TdsLocalCatalog.open(catalog);
    Dataset ds = cat.findDatasetByID("testInnerGridDataset");
    assertThat(ds.getFeatureType()).isEqualTo(FeatureType.GRID);

    Service service = ds.getServiceDefault();
    assertThat(service.getType()).isEqualTo(ServiceType.Compound);
    assertThat(service.getNestedServices().size()).isEqualTo(10);
  }

  // Relies on:
  // <datasetScan name="Test Scan Grid Dataset" location="${cdmUnitTest}/ncss/CONUS_80km_nc/"
  // path="datasetScan/ncss/CONUS_80km_nc/" dataType="Grid"/>
  // In tds/src/test/content/thredds/catalogs5/testServices.xml
  @Test
  @NeedsCdmUnitTest
  public void testStandardServicesDatasetScan() throws IOException {
    String catalog = "/catalog/datasetScan/ncss/CONUS_80km_nc/catalog.xml";
    Catalog cat = TdsLocalCatalog.open(catalog);

    Dataset ds = cat.findDatasetByID("datasetScan/ncss/CONUS_80km_nc/GFS_CONUS_80km_20120418_1200.nc");
    Assertions.assertNotNull(ds);
    FeatureType ft = ds.getFeatureType();
    Assertions.assertNotNull(ft);
    Assertions.assertEquals(FeatureType.GRID, ft);

    Service s = ds.getServiceDefault();
    Assertions.assertNotNull(s);

    Assertions.assertTrue(s.getType() == ServiceType.Compound);
    Assertions.assertEquals(10, s.getNestedServices().size());
  }

  @Test
  public void testUserDefinedServices() throws IOException {
    String catalog = "/catalog/catalogs5/testServices.xml"; // serviceName ="cdmremoteOnly" from local catalog
    Catalog cat = TdsLocalCatalog.open(catalog);
    Assertions.assertEquals(3, cat.getServices().size());

    check(cat, "all", 11);
    check(cat, "GridServices", 10);
    check(cat, "opendapOnly", 1);

    Service localServices = cat.findService("opendapOnly");
    Assertions.assertNotNull(localServices);
    Assertions.assertEquals(ServiceType.OPENDAP, localServices.getType());

    for (Dataset ds : cat.getDatasetsLocal()) {
      if (ds.getId() != null && ds.getId().equals("testNestedGridDataset")) {
        continue;
      }
      if (!(ds instanceof CatalogRef)) {
        Assertions.assertTrue(ds.hasAccess());

      } else {
        CatalogRef catref = (CatalogRef) ds;
        Catalog cat2 = TdsLocalCatalog.openFromURI(catref.getURI());
        localServices = cat2.findService(ServiceType.CdmRemote);
        Assertions.assertNotNull(localServices);
        Assertions.assertEquals(ServiceType.CdmRemote, localServices.getType());
        Assertions.assertNull(cat2.findService(ServiceType.Resolver));
        break;
      }
    }
  }

  private void check(Catalog cat, String serviceName, int count) {
    Service allServices = cat.findService(serviceName);
    Assertions.assertNotNull(allServices);
    if (count > 1) {
      Assertions.assertEquals(ServiceType.Compound, allServices.getType());
      Assertions.assertNotNull(allServices.getNestedServices());
      Assertions.assertEquals(count, allServices.getNestedServices().size());
    }
  }



}

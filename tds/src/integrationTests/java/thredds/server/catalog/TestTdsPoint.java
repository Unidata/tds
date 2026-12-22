/*
 * Copyright (c) 2015-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.client.catalog.*;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * Catalog processing for point Features type collections
 *
 * @author caron
 * @since 7/1/2015
 */
// These tests all rely on collections defined in tds/src/test/content/thredds/catalogs5/pointCatalog5.xml
// In turn, those collections all have "${cdmUnitTest}" in their spec.
@NeedsCdmUnitTest
public class TestTdsPoint {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  ///////////////////////////////////////////////////
  // work with catalogs with service elements removed

  @Test
  public void testDefaultPointCollectionServices() throws IOException {
    String catalog = "/catalog/testStationFeatureCollection.v5/catalog.xml"; // no service name, should use
                                                                             // PointCollection default
    Catalog cat = TdsLocalCatalog.open(catalog);
    List<Service> services = cat.getServices();
    Assertions.assertEquals(1, services.size());

    Service service = cat.getServices().get(0);
    Assertions.assertEquals(ServiceType.Compound, service.getType());
    Assertions.assertEquals("PointCollectionServices", service.getName());

    List<Service> nested = service.getNestedServices();
    Assertions.assertEquals(1, nested.size());
    Service nestedOne = nested.get(0);
    Assertions.assertEquals(ServiceType.NetcdfSubset, nestedOne.getType());
  }

  @Test
  public void testDefaultPointFileServices() throws IOException {
    String catalog = "/catalog/testStationFeatureCollection.v5/files/catalog.xml";
    Catalog cat = TdsLocalCatalog.open(catalog);
    List<Service> services = cat.getServices();
    Assertions.assertEquals(2, services.size());

    Service service = cat.findService(ServiceType.CdmRemote);
    Assertions.assertNotNull(service, ServiceType.CdmRemote.toString());

    service = cat.findService(ServiceType.Resolver);
    Assertions.assertNotNull(service, ServiceType.Resolver.toString());
  }

  @Test
  public void testGlobalServices() throws IOException {
    String catalog = "/catalog/testSurfaceSynopticFeatureCollection.v5/files/catalog.xml"; // serviceName ="opendapOnly"
                                                                                           // from root catalog
    Catalog cat = TdsLocalCatalog.open(catalog);
    testCat(cat, 0, true, "opendapOnly", 1);

    Dataset top = cat.getDatasetsLocal().get(0);
    Assertions.assertTrue(!top.hasAccess());
    for (Dataset ds : top.getDatasetsLocal()) {
      if (!(ds instanceof CatalogRef)) {
        Assertions.assertTrue(ds.hasAccess());

      } else {
        CatalogRef catref = (CatalogRef) ds;
        Catalog cat2 = TdsLocalCatalog.openFromURI(catref.getURI());
        testCat(cat2, 0, true, "opendapOnly", 1);
        break;
      }
    }

  }

  @Test
  public void testUserDefinedServices() throws IOException {
    String catalog = "/catalog/testBuoyFeatureCollection.v5/files/catalog.xml"; // serviceName ="cdmremoteOnly" from
                                                                                // local catalog
    Catalog cat = TdsLocalCatalog.open(catalog);
    Service localServices = cat.findService("cdmremoteOnly");
    Assertions.assertNotNull(localServices);
    Assertions.assertEquals(ServiceType.CdmRemote, localServices.getType());

    Dataset top = cat.getDatasetsLocal().get(0);
    Assertions.assertTrue(!top.hasAccess());
    for (Dataset ds : top.getDatasetsLocal()) {
      if (!(ds instanceof CatalogRef)) {
        Assertions.assertTrue(ds.hasAccess());

      } else {
        CatalogRef catref = (CatalogRef) ds;
        Catalog cat2 = TdsLocalCatalog.openFromURI(catref.getURI());
        localServices = cat2.findService("cdmremoteOnly");
        Assertions.assertNotNull(localServices);
        Assertions.assertEquals(ServiceType.CdmRemote, localServices.getType());
        Assertions.assertNotNull(cat2.findService("Resolver"));
        break;
      }
    }
  }

  private void testCat(Catalog cat, int virtCount, boolean hasResolver, String orgName, int orgCount)
      throws IOException {
    if (virtCount > 0) {
      Service virtualServices = cat.findService("VirtualServices");
      Assertions.assertNotNull(virtualServices);
      Assertions.assertEquals(ServiceType.Compound, virtualServices.getType());
      Assertions.assertNotNull(virtualServices.getNestedServices());
      Assertions.assertEquals(virtCount, virtualServices.getNestedServices().size());
      for (Service sn : virtualServices.getNestedServices())
        Assertions.assertNotEquals(ServiceType.HTTPServer, sn.getType());
    }

    if (hasResolver) {
      Service resolverService = cat.findService("Resolver");
      Assertions.assertNotNull(resolverService);
      Assertions.assertEquals(ServiceType.Resolver, resolverService.getType());
    } else {
      Assertions.assertNull(cat.findService("Resolver"));
    }

    if (orgName != null) {
      Service orgServices = cat.findService(orgName);
      Assertions.assertNotNull(orgServices);
      if (orgCount > 1) {
        Assertions.assertEquals(ServiceType.Compound, orgServices.getType());
        Assertions.assertNotNull(orgServices.getNestedServices());
        Assertions.assertEquals(orgCount, orgServices.getNestedServices().size());
        boolean hasFileServer = false;
        for (Service sn : orgServices.getNestedServices())
          if (ServiceType.HTTPServer == sn.getType())
            hasFileServer = true;
        Assertions.assertTrue(hasFileServer);
      }
    }
  }

}

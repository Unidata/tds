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
import thredds.test.util.TestOnLocalServer;
import thredds.client.catalog.*;
import ucar.httpservices.HTTPFactory;
import ucar.httpservices.HTTPMethod;
import ucar.nc2.units.DateType;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * it tests for GRIB data served through TDS
 *
 * @author caron
 * @since 4/20/2015
 */
@NeedsCdmUnitTest

public class TestTdsGrib {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Test
  public void testGribCatRefs() throws IOException {
    String catalog = "/catalog/grib/NDFD/CONUS_5km/catalog.xml";
    Catalog cat = TdsLocalCatalog.open(catalog);

    Set<String> ss = new HashSet<>();
    for (Service s : cat.getServices()) {
      assert !ss.contains(s.getName()) : "already has " + s;
      ss.add(s.getName());
    }

    Dataset top = cat.getDatasetsLocal().get(0);
    for (Dataset ds : top.getDatasetsLocal()) {
      if (ds instanceof CatalogRef) {
        CatalogRef catref = (CatalogRef) ds;
        String name = catref.getName();
        assert name != null : "name is null";
        assert name.length() > 0 : "name is empty";
      }
    }
  }

  @Test
  public void testOneFilePartition() throws IOException {
    String catalog = "/catalog/gribCollection/GFS_CONUS_80km/GFS_CONUS_80km_20120227_0000.grib1/catalog.xml";
    Catalog cat = TdsLocalCatalog.open(catalog);
    Assertions.assertEquals(1, cat.getDatasetsLocal().size());

    Dataset top = cat.getDatasetsLocal().get(0);
    Assertions.assertTrue(0 < top.getDataSize());

    DateType dt = top.getLastModifiedDate();
    Assertions.assertNotNull(dt);
    Assertions.assertEquals("modified", dt.getType());
    Assertions.assertTrue(dt.getCalendarDate().getMillis() > 0);

    Service all = top.getServiceDefault();
    Assertions.assertNotNull(all);
    Assertions.assertEquals(ServiceType.Compound, all.getType());

    boolean gotHttp = false;
    for (Service s : all.getNestedServices()) {
      if (s.getType() == ServiceType.HTTPServer)
        gotHttp = true;
    }
    Assertions.assertTrue(gotHttp);
  }

  @Test
  public void testTPanalyis() throws IOException {
    String catalog = "catalog/HRRR/analysis/catalog.xml";
    Catalog cat = TdsLocalCatalog.open(catalog);
    Assertions.assertEquals(1, cat.getDatasetsLocal().size());

    Dataset full = cat.findDatasetByID("HRRR/analysis/TP");
    Assertions.assertNotNull(full);
    Assertions.assertEquals(9, full.getAccess().size());
    Assertions.assertNull(full.getAccess(ServiceType.Resolver));
    Assertions.assertNull(full.getAccess(ServiceType.HTTPServer));
    Assertions.assertNotNull(full.getAccess(ServiceType.CdmRemote));
    Assertions.assertNotNull(full.getAccess(ServiceType.JupyterNotebook));

    Dataset latest = cat.findDatasetByID("latest.xml");
    Assertions.assertNotNull(latest);
    Assertions.assertEquals(1, latest.getAccess().size());
    Assertions.assertNotNull(latest.getAccess(ServiceType.Resolver));
    Assertions.assertNull(latest.getAccess(ServiceType.HTTPServer));
    Assertions.assertNull(latest.getAccess(ServiceType.CdmRemote));
  }

  @Test
  public void testMissingCollection() throws IOException {
    String catalogPath = TestOnLocalServer.withHttpPath("catalog/Grib/Nonexist/catalog.xml");
    try (HTTPMethod method = HTTPFactory.Get(null, catalogPath)) {
      int statusCode = method.execute();
      assertThat(statusCode).isEqualTo(404);
    }
  }

  @Test
  public void testEmptyCollection() throws IOException {
    String catalogPath = TestOnLocalServer.withHttpPath("catalog/Grib/Emptiness/catalog.xml");
    try (HTTPMethod method = HTTPFactory.Get(null, catalogPath)) {
      int statusCode = method.execute();
      assertThat(statusCode).isEqualTo(404);
    }
  }

  ///////////////////////////////////////////////////
  // work with catalogs useing declared services
  /*
   * <service name="some" base="" serviceType="compound">
   * <service name="odap" serviceType="OpenDAP" base="/thredds/dodsC/"/>
   * <service name="http" serviceType="HTTPServer" base="/thredds/fileServer/"/>
   * <service name="ncss" serviceType="NetcdfSubset" base="/thredds/ncss/grid/"/>
   * <service name="cdmremote" serviceType="CdmRemote" base="/thredds/cdmremote/"/>
   * </service>
   */

  @Test
  public void testDeclaredServices() throws IOException {
    String catUrl = "/catalog/grib/NDFD/CONUS_5km/catalog.xml"; // service name "some"
    Catalog cat = TdsLocalCatalog.open(catUrl);
    Assertions.assertNotNull(cat, catUrl);

    String id = "grib/NDFD/CONUS_5km/TwoD";
    Dataset ds = cat.findDatasetByID(id);
    Assertions.assertNotNull(id, "cant find dataset id=" + id);
    List<Access> accesses = ds.getAccess();

    Assertions.assertEquals(4, accesses.size());
    Assertions.assertNull(ds.getAccess(ServiceType.HTTPServer), "should not have servicetype HTTP");
  }

  @Test
  public void testDeclaredServicesInNestedDatasets() throws IOException {
    String catUrl = "catalog/grib/NDFD/CONUS_5km/NDFD_CONUS_5km_20131212_0000.grib2/catalog.xml"; // service name "some"
    Catalog cat = TdsLocalCatalog.open(catUrl);
    Assertions.assertNotNull(cat, catUrl);

    String id = "grib/NDFD/CONUS_5km/NDFD_CONUS_5km_20131212_0000.grib2";
    Dataset ds = cat.findDatasetByID(id);
    Assertions.assertNotNull(id, "cant find dataset id=" + id);
    List<Access> accesses = ds.getAccess();

    Assertions.assertEquals(5, accesses.size());
    Assertions.assertNotNull(ds.getAccess(ServiceType.HTTPServer), "should have servicetype HTTP");
  }


  ///////////////////////////////////////////////////
  // work with catalogs ussing default services

  @Test
  public void testDefaultGribServices() throws IOException {
    String catalog = "/catalog/grib.v5/NDFD/CONUS_5km/catalog.xml"; // no service name, should use GRID default
    Catalog cat = TdsLocalCatalog.open(catalog);
    testCat(cat, 9, true, null, 0);

    Dataset top = cat.getDatasetsLocal().get(0);
    Assertions.assertTrue(!top.hasAccess());
    for (Dataset ds : top.getDatasetsLocal()) {
      if (!(ds instanceof CatalogRef)) {
        Assertions.assertTrue(ds.hasAccess());

      } else {
        CatalogRef catref = (CatalogRef) ds;
        Catalog cat2 = TdsLocalCatalog.openFromURI(catref.getURI());
        testCat(cat2, 9, false, "GridServices", 10);
        break;
      }
    }

  }

  @Test
  public void testGlobalServices() throws IOException {
    String catalog = "/catalog/gribCollection.v5/GFS_CONUS_80km/catalog.xml"; // serviceName ="all" from root catalog
    Catalog cat = TdsLocalCatalog.open(catalog);
    testCat(cat, 10, true, null, 0);
    testCat(cat, 10, true, null, 0);

    Dataset top = cat.getDatasetsLocal().get(0);
    Assertions.assertTrue(!top.hasAccess());
    for (Dataset ds : top.getDatasetsLocal()) {
      if (!(ds instanceof CatalogRef)) {
        Assertions.assertTrue(ds.hasAccess());

      } else {
        CatalogRef catref = (CatalogRef) ds;
        Catalog cat2 = TdsLocalCatalog.openFromURI(catref.getURI());
        testCat(cat2, 10, false, "all", 11);
        break;
      }
    }

  }

  @Test
  public void testUserDefinedServices() throws IOException {
    String catalog = "/catalog/restrictCollection.v5/GFS_CONUS_80km/catalog.xml"; // serviceName ="cdmremoteOnly" from
                                                                                  // local catalog
    Catalog cat = TdsLocalCatalog.open(catalog);
    Service localServices = cat.findService("cdmremoteOnly");
    Assertions.assertNotNull(localServices);
    Assertions.assertEquals(ServiceType.CdmRemote, localServices.getType());

    Service resolverService = cat.findService("Resolver");
    Assertions.assertNotNull(resolverService);
    Assertions.assertEquals(ServiceType.Resolver, resolverService.getType());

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
        Assertions.assertNull(cat2.findService("Resolver"));
        break;
      }
    }
  }

  private void testCat(Catalog cat, int virtCount, boolean hasResolver, String orgName, int orgCount)
      throws IOException {
    Service virtualServices = cat.findService("VirtualServices");
    Assertions.assertNotNull(virtualServices);
    Assertions.assertEquals(ServiceType.Compound, virtualServices.getType());
    Assertions.assertNotNull(virtualServices.getNestedServices());
    Assertions.assertEquals(virtCount, virtualServices.getNestedServices().size());
    for (Service sn : virtualServices.getNestedServices())
      Assertions.assertNotEquals(ServiceType.HTTPServer, sn.getType());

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


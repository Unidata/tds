/*
 * Copyright (c) 2015-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import thredds.util.ContentType;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.Collection;

/**
 * Sanity check opening Feature Collection catalogs
 *
 * @author caron
 * @since 4/20/2015
 */
@NeedsCdmUnitTest
public class TestTdsFCcatalogs {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static Collection<Object[]> getTestParameters() {
    return Arrays.asList(new Object[][] {{"catalogGrib", ""}, {"grib/NDFD/CONUS_5km/catalog", ""},
        {"grib/NDFD/CONUS_5km/latest", ""},

        {"catalogFmrc", ""}, {"testGFSfmrc/catalog", ""},
        {"testGFSfmrc/catalog", "?dataset=testGFSfmrc/GFS_CONUS_80km_nc_best.ncd"}, {"testNAMfmrc/runs/catalog", ""},
        {"testNAMfmrc/runs/catalog", "?dataset=testNAMfmrc/runs/NAM_FMRC_RUN_2006-09-26T00:00:00Z"},

        {"catalogs5/pointCatalog5", ""},
        {"testStationScan.v5/catalog", "?dataset=testStationScan.v5/Surface_METAR_20130823_0000.nc"}, // datasetScan
        {"testStationFeatureCollection.v5/files/catalog",
            "?dataset=testStationFeatureCollection.v5/files/Surface_METAR_20060328_0000.nc"}, // point fc
    });
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}{1}")
  @MethodSource("getTestParameters")
  public void testOpenXml(String path, String query) {
    String endpoint = TestOnLocalServer.withHttpPath("catalog/" + path + ".xml" + query);
    byte[] response = TestOnLocalServer.getContent(endpoint, 200, ContentType.xml);
    Assertions.assertNotNull(response);
    logger.debug(new String(response, StandardCharsets.UTF_8));
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}{1}")
  @MethodSource("getTestParameters")
  public void testOpenHtml(String path, String query) {
    String endpoint = TestOnLocalServer.withHttpPath("catalog/" + path + ".html" + query);
    byte[] response = TestOnLocalServer.getContent(endpoint, 200, ContentType.html);
    Assertions.assertNotNull(response);
    logger.debug(new String(response, StandardCharsets.UTF_8));
  }
}

/*
 * Copyright (c) 1998-2026 John Caron and University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */
package thredds.server.catalog;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import thredds.client.catalog.ServiceType;
import thredds.client.catalog.tools.DataFactory;
import ucar.nc2.constants.FeatureType;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.Collection;

/**
 * Use DataFactory on various URLs
 *
 * @author caron
 * @since 2/18/2016.
 */
@NeedsCdmUnitTest
public class TestDataFactory {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static Collection<Object[]> getTestParameters() {
    return Arrays.asList(new Object[][] {
        /// GRIB feature collections
        {TestOnLocalServer.withProtocolAndPath("thredds:resolve:http", "catalog/grib/NDFD/CONUS_5km/latest.xml"),
            FeatureType.GRID, ServiceType.CdmRemote},
        // dataset or datasetScan
        {TestOnLocalServer.withProtocolAndPath("thredds:http", "catalog/catalog.xml#testDataset"), FeatureType.GRID,
            ServiceType.OPENDAP},
        {TestOnLocalServer.withProtocolAndPath("thredds:http",
            "catalog/testEnhanced/catalog.xml#testEnhanced/2004050412_eta_211.nc"), FeatureType.GRID,
            ServiceType.OPENDAP},
        // test that cdmRemote takes precedence over OpenDAP
        // {TestOnLocalServer.withProtocolAndPath("thredds:http",
        // "catalog/hioos/model/wav/swan/oahu/catalog.xml#hioos/model/wav/swan/oahu/SWAN_Oahu_Regional_Wave_Model_(500m)_fmrc.ncd"),
        // FeatureType.GRID, ServiceType.CdmRemote},
        //
        // point data
        {TestOnLocalServer.withProtocolAndPath("thredds:http",
            "catalog/testStationScan/catalog.xml#testStationScan/Surface_METAR_20130824_0000.nc"), FeatureType.STATION,
            ServiceType.CdmRemote},
        {TestOnLocalServer.withProtocolAndPath("thredds:resolve:http",
            "catalog/testStationFeatureCollection/files/latest.xml"), FeatureType.STATION, ServiceType.CdmRemote},
        {TestOnLocalServer.withProtocolAndPath("thredds:http",
            "catalog/testStationFeatureCollection/files/catalog.xml#testStationFeatureCollection/files/Surface_METAR_20060328_0000.nc"),
            FeatureType.STATION, ServiceType.CdmRemote},});
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testOpenFromDataFactory(String path, FeatureType expectFeature, ServiceType expectService)
      throws IOException {
    DataFactory fac = new DataFactory();
    try (DataFactory.Result result = fac.openFeatureDataset(path, null)) {
      if (result.fatalError) {
        logger.debug("Dataset fatalError = {}", result.errLog);
        assert false;
      } else {
        logger.debug("Dataset '{}' opened as type = {}", path, result.featureDataset.getFeatureType());
        Assertions.assertEquals(expectService, result.accessUsed.getService().getType());
        Assertions.assertEquals(expectFeature, result.featureDataset.getFeatureType());
      }
    }
  }
}

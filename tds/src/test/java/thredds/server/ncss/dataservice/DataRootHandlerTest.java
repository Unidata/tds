/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.dataservice;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import thredds.mock.params.GridPathParams;
import thredds.mock.web.MockTdsContextLoader;
import thredds.core.DataRootManager;
import thredds.server.ncss.controller.AbstractNcssController;
import thredds.server.ncss.controller.NcssDiskCache;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.lang.invoke.MethodHandles;
import java.util.List;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsCdmUnitTest
public class DataRootHandlerTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  NcssDiskCache ncssDiskCache;

  @Autowired
  DataRootManager matcher;

  public static List<String[]> getTestParameters() {
    return GridPathParams.getPathInfoAsListOfArrays();
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testAllRoots(String pathInfo) {
    System.out.printf("pathInfo=%s%n", pathInfo);
    String datasetPath = AbstractNcssController.getDatasetPath(pathInfo);
    DataRootManager.DataRootMatch match = matcher.findDataRootMatch(datasetPath);
    assertNotNull(match);
  }

  /*
   * @Test
   * public void testAliasExpandersDatasetScan(){
   * 
   * //datasetScan request path
   * //reqPath ="/opendapTest/GFS_Puerto_Rico_191km_20100515_0000.grib1";
   * reqPath =PathInfoParams.getPathInfo().get(1);
   * System.out.printf("reqPath=%s%n", reqPath);
   * DataRootHandler.DataRootMatch match = DataRootHandler.getInstance().findDataRootMatch(reqPath);
   * assertNotNull(match);
   * 
   * }
   * 
   * @Test
   * public void testAliasExpandersDatasetFeaturecollection(){
   * //featureCollection request path
   * reqPath =PathInfoParams.getPathInfo().get(3);
   * System.out.printf("reqPath=%s%n", reqPath);
   * DataRootHandler.DataRootMatch match = DataRootHandler.getInstance().findDataRootMatch(reqPath);
   * assertNotNull(match);
   * }
   */

}

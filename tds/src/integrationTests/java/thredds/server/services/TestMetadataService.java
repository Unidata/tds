/*
 * Copyright (c) 2015-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.services;

import java.nio.charset.StandardCharsets;
import org.apache.http.HttpStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import thredds.util.ContentType;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Test Metadata Service
 *
 * @author caron
 * @since 6/24/2015
 */
@NeedsCdmUnitTest
public class TestMetadataService {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static List<Object[]> getTestParameters() {

    List<Object[]> result = new ArrayList<>(10);
    result.add(new Object[] {
        "metadata/gribCollection/GFS_CONUS_80km/GFS_CONUS_80km_20120227_0000.grib1?metadata=variableMap", null});
    result.add(new Object[] {"metadata/gribCollection/GFS_CONUS_80km/Best?metadata=variableMap", null});
    // TODO Fix S3 FeatureCollection index path
    // result.add(new Object[] {"metadata/S3GribCollectionWithFolders/Best?metadata=variableMap", null});
    result.add(new Object[] {"metadata/restrictCollection/GFS_CONUS_80km/TwoD?metadata=variableMap",
        new int[] {HttpStatus.SC_UNAUTHORIZED, HttpStatus.SC_FORBIDDEN}});

    return result;
  }

  private static final boolean show = true;

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testOpenXml(String url, int[] statusCodes) {
    String endpoint = TestOnLocalServer.withHttpPath(url + "&accept=xml");
    byte[] response = TestOnLocalServer.getContent(endpoint, statusCodes, ContentType.xml);
    if (show && response != null)
      System.out.printf("%s%n", new String(response, StandardCharsets.UTF_8));
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testOpenHtml(String url, int[] statusCodes) {
    String endpoint = TestOnLocalServer.withHttpPath(url);
    byte[] response = TestOnLocalServer.getContent(endpoint, statusCodes, ContentType.html);
    if (show && response != null)
      System.out.printf("%s%n", new String(response, StandardCharsets.UTF_8));
  }
}


/*
 * Copyright (c) 2013-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import thredds.client.catalog.Catalog;
import ucar.nc2.util.IO;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Read different kinds of catalogs to make sure the mappings are correct
 *
 * @author caron
 * @since 10/23/13
 */
@NeedsCdmUnitTest
public class TestCatalogMapping {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static List<Object[]> getTestParameters() {

    List<Object[]> result = new ArrayList<>(10);
    result.add(new Object[] {""});
    result.add(new Object[] {"/"});
    result.add(new Object[] {"catalog.xml"});
    result.add(new Object[] {"catalog.html"});
    result.add(new Object[] {"/catalog.html"});
    result.add(new Object[] {"catalog/scanLocal/catalog.html"});
    result.add(new Object[] {"catalog/scanLocal/catalog.xml"});
    result.add(new Object[] {"catalog/scanCdmUnitTests/formats/netcdf3/catalog.xml"});
    result.add(new Object[] {"catalog/scanCdmUnitTests/formats/netcdf3/catalog.html"});
    result.add(new Object[] {"catalog/somedir/somecat.xml"});
    result.add(new Object[] {"catalog/somedir/somecat.html"});
    result.add(new Object[] {"catalog/somedir/anotherdir/anothercat.xml"});
    result.add(new Object[] {"catalog/somedir/anotherdir/anothercat.html"});
    return result;
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testRead(String catPath) throws IOException {

    if (catPath.endsWith(".xml")) {
      Catalog cat = TdsLocalCatalog.open(catPath);
      assert cat != null;

    } else {
      catPath = TestOnLocalServer.withHttpPath(catPath);
      System.out.printf("Open html page %s%n", catPath);
      IO.readURLcontentsWithException(catPath);
    }
  }
}

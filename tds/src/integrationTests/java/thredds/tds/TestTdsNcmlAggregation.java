/*
 * Copyright (c) 2022-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.tds;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import ucar.ma2.Array;
import ucar.ma2.DataType;
import ucar.nc2.NetcdfFile;
import ucar.nc2.Variable;
import ucar.nc2.dataset.NetcdfDatasets;
import ucar.nc2.write.Ncdump;
import ucar.unidata.util.test.Assert2;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Collection;
import java.util.List;

@NeedsCdmUnitTest
public class TestTdsNcmlAggregation {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static Collection<String> getTestParameters() {
    return List.of("dodsC/ExampleNcML/Agg.nc", "dodsC/S3ExampleNcML/Agg.nc");
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testAggregationExisting(String path) throws IOException {
    final String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.debug("{}", endpoint);

    try (NetcdfFile ncfile = NetcdfDatasets.openFile(endpoint, null)) {
      final Variable time = ncfile.findVariable("time");
      Assertions.assertNotNull(time);
      Assertions.assertEquals(DataType.DOUBLE, time.getDataType());

      final String units = time.getUnitsString();
      Assertions.assertNotNull(units);
      Assertions.assertEquals("Hour since 2006-09-25T06:00:00Z", units);

      int count = 0;
      Array data = time.read();
      logger.debug(Ncdump.printArray(data, "time", null));

      while (data.hasNext()) {
        Assert2.assertNearlyEquals(data.nextInt(), (count + 1) * 3);
        count++;
      }

      // test attributes added in NcML
      final String testAtt = ncfile.getRootGroup().findAttributeString("ncmlAdded", null);
      Assertions.assertNotNull(testAtt);
      Assertions.assertEquals("stuff", testAtt);

      final Variable lat = ncfile.findVariable("lat");
      Assertions.assertNotNull(lat);
      final String latTestAtt = lat.findAttributeString("ncmlAdded", null);
      Assertions.assertNotNull(latTestAtt);
      Assertions.assertEquals("lat_stuff", latTestAtt);
    }
  }
}

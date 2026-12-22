/*
 * Copyright (c) 2022-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss;

import static com.google.common.truth.Truth.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import thredds.test.util.TestOnLocalServer;
import thredds.util.ContentType;
import ucar.ma2.Array;
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.Variable;

public class TestNcssGridWithSwappedDimensions {

  private static final String FILENAME = "localContent/testDimensionOrder.nc";

  public static List<Object[]> getTestParameters() {
    List<Object[]> testCases = new ArrayList<>();

    testCases.add(new Object[] {"lat_lon", 2, 6});
    testCases.add(new Object[] {"lon_lat", 2, 6});
    testCases.add(new Object[] {"time_lat_lon", 3, 6});
    testCases.add(new Object[] {"time_lon_lat", 3, 6});
    testCases.add(new Object[] {"time_z_lat_lon", 4, 12});
    testCases.add(new Object[] {"time_z_lon_lat", 4, 12});
    testCases.add(new Object[] {"time_lat_lon_z", 4, 12});
    testCases.add(new Object[] {"time_lon_lat_z", 4, 12});
    testCases.add(new Object[] {"time_ensemble_lat_lon", 4, 24});
    testCases.add(new Object[] {"ensemble_time_lat_lon", 4, 24});

    return testCases;
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnDataWhenDimensionsAreSwapped(String variableName, int rank, int size) throws IOException {
    final String endpoint = TestOnLocalServer.withHttpPath("/ncss/grid/" + FILENAME + "?var=" + variableName);

    final byte[] content = TestOnLocalServer.getContent(endpoint, HttpServletResponse.SC_OK, ContentType.netcdf);

    try (NetcdfFile netcdfFile = NetcdfFiles.openInMemory("test_data.nc", content)) {
      final Variable variable = netcdfFile.findVariable(variableName);
      assertThat(variable != null).isTrue();
      assertThat(variable.getRank()).isEqualTo(rank);

      final Array values = variable.read();
      assertThat(values.getSize()).isEqualTo(size);

      for (int i = 0; i < values.getSize(); i++) {
        assertThat(values.getInt(i)).isEqualTo(i);
      }
    }
  }
}

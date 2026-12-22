/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.controller.grid;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.apache.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import thredds.mock.web.MockTdsContextLoader;
import ucar.ma2.Array;
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.Variable;
import ucar.nc2.util.IO;
import ucar.unidata.geoloc.ProjectionRect;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.Collection;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsCdmUnitTest
public class GridCoverageSubsettingTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @TempDir
  public File tempFolder;

  @Autowired
  private WebApplicationContext wac;

  private MockMvc mockMvc;

  public static Collection<Object[]> getTestParameters() {

    return Arrays.asList(new Object[][] {
        {"/ncss/grid/scanCdmUnitTests/tds/ncep/RR_CONUS_13km_20121028_0000.grib2", "Pressure_surface", false, 700.0,
            2700.0, -2000, 666,
            new Expected(new int[] {1, 149, 198}, new ProjectionRect(-2004.745, 697.882, 663.620, 2702.542))},
        {"/ncss/grid/scanCdmUnitTests/tds/ncep/RR_CONUS_13km_20121028_0000.grib2", "Pressure_surface", false, 0, 4000.0,
            1234, 4000,
            new Expected(new int[] {1, 294, 114},
                new ProjectionRect(1232.509766, -6.457754, 2763.094727, 3962.227295))},
        {"/ncss/grid/scanCdmUnitTests/tds/ncep/RR_CONUS_13km_20121028_0000.grib2", "Pressure_surface", false, -4000,
            444, 1234, 4000,
            new Expected(new int[] {1, 77, 114}, new ProjectionRect(1232.510, -588.893, 2763.095, 440.527))},
        {"/ncss/grid/scanCdmUnitTests/tds/ncep/RR_CONUS_13km_20121028_0000.grib2", "Pressure_surface", false, 2000,
            4000, -4000, -833.102753,
            new Expected(new int[] {1, 146, 186}, new ProjectionRect(-3332.155, 1998.202, -826.330, 3962.227))},

        {"/ncss/grid/scanLocal/GFS_Global_onedeg_20120515_1200.grib2.nc", "Temperature_surface", true, -90, 90, -180,
            180, new Expected(new int[] {1, 181, 360}, new ProjectionRect(-90, 0, 90, 359))},
        {"/ncss/grid/scanLocal/GFS_Global_onedeg_20120515_1200.grib2.nc", "Temperature_surface", true, -90, 90, 0, 360,
            new Expected(new int[] {1, 181, 360}, new ProjectionRect(-90, 0, 90, 359))},
        {"/ncss/grid/scanLocal/GFS_Global_onedeg_20120515_1200.grib2.nc", "Temperature_surface", true, 0, 90, -180, 180,
            new Expected(new int[] {1, 91, 360}, new ProjectionRect(0, 0, 90, 359))},
        {"/ncss/grid/scanLocal/GFS_Global_onedeg_20120515_1200.grib2.nc", "Temperature_surface", true, 0, 90, 0, 360,
            new Expected(new int[] {1, 91, 360}, new ProjectionRect(0, 0, 90, 359))},

    });
  }

  private static class Expected {
    int[] shape;
    ProjectionRect rect;

    public Expected(int[] shape, ProjectionRect rect) {
      this.shape = shape;
      this.rect = rect;
    }
  }

  @BeforeEach
  public void setUp() throws IOException {
    mockMvc = MockMvcBuilders.webAppContextSetup(this.wac).build();
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0} {1} [{3}, {4}, {5}, {6}]")
  @MethodSource("getTestParameters")
  public void shouldSubsetGrid(String pathInfo, String vars, boolean isLatLon, double south, double north, double west,
      double east, Expected expect) throws Exception {
    RequestBuilder requestBuilder;
    if (isLatLon) {
      requestBuilder = MockMvcRequestBuilders.get(pathInfo).servletPath(pathInfo).param("var", vars)
          .param("north", Double.valueOf(north).toString()).param("south", Double.valueOf(south).toString())
          .param("east", Double.valueOf(east).toString()).param("west", Double.valueOf(west).toString());
    } else {
      requestBuilder = MockMvcRequestBuilders.get(pathInfo).servletPath(pathInfo).param("var", vars)
          .param("maxy", Double.valueOf(north).toString()).param("miny", Double.valueOf(south).toString())
          .param("maxx", Double.valueOf(east).toString()).param("minx", Double.valueOf(west).toString());
    }

    MvcResult mvc = this.mockMvc.perform(requestBuilder).andReturn();
    assertThat(mvc.getResponse().getStatus()).isEqualTo(HttpStatus.SC_OK);

    // Save the result
    String fileOut = File.createTempFile("temp", null, tempFolder).getAbsolutePath();
    try (FileOutputStream fout = new FileOutputStream(fileOut)) {
      ByteArrayInputStream bis = new ByteArrayInputStream(mvc.getResponse().getContentAsByteArray());
      IO.copy(bis, fout);
    }

    // Open the binary response in memory
    NetcdfFile nf = NetcdfFiles.open(fileOut);
    Variable v = nf.getRootGroup().findVariableLocal(isLatLon ? "lat" : "x");
    assertThat((Object) v).isNotNull();
    Array x = v.read();
    v = nf.getRootGroup().findVariableLocal(isLatLon ? "lon" : "y");
    assertThat((Object) v).isNotNull();
    Array y = v.read();

    int nx = (int) x.getSize();
    int ny = (int) y.getSize();
    ProjectionRect prect = new ProjectionRect(x.getDouble(0), y.getDouble(0), x.getDouble(nx - 1), y.getDouble(ny - 1));

    v = nf.getRootGroup().findVariableLocal(vars);
    assertArrayEquals(expect.shape, v.getShape());
    assertThat(expect.rect.nearlyEquals(prect, 1e-3)).isTrue();
  }
}

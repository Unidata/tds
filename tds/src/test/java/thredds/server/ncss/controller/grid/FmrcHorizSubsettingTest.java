/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.controller.grid;

import com.beust.jcommander.internal.Lists;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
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
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.dataset.NetcdfDataset;
import ucar.nc2.dataset.NetcdfDatasets;
import ucar.nc2.dt.grid.GeoGrid;
import ucar.unidata.geoloc.ProjectionRect;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsCdmUnitTest
public class FmrcHorizSubsettingTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private WebApplicationContext wac;

  private MockMvc mockMvc;

  public static Collection<Object[]> getTestParameters() {

    return Arrays.asList(new Object[][] {
        {"/ncss/grid/testGFSfmrc/files/GFS_CONUS_80km_20120418_1200.nc",
            Lists.newArrayList("Pressure", "Pressure_reduced_to_MSL"), new int[][] {{1, 2, 2}, {1, 2, 2}},
            // No vertical levels
            new ProjectionRect(-4226.106971141345, -832.6983183345455, -4126.106971141345, -732.6983183345455)},

        {"/ncss/grid/testGFSfmrc/GFS_CONUS_80km_nc_best.ncd",
            Lists.newArrayList("Relative_humidity_height_above_ground", "Temperature_height_above_ground"),
            // Same vertical level (one level)
            new int[][] {{1, 1, 16, 15}, {1, 1, 16, 15}}, new ProjectionRect(-600, -600, 600, 600)},

        {"/ncss/grid/testGFSfmrc/GFS_CONUS_80km_nc_best.ncd", Lists.newArrayList("Temperature", "Relative_humidity"),
            new int[][] {{1, 29, 2, 93}, {1, 29, 2, 93}},
            // Same vertical level (multiple level)
            new ProjectionRect(-4226.106971141345, 4268.6456816654545, 3250.825028858655, 4368.6456816654545)},

        {"/ncss/grid/testGFSfmrc/GFS_CONUS_80km_nc_best.ncd",
            Lists.newArrayList("Pressure", "Temperature", "Relative_humidity_height_above_ground"),
            new int[][] {{1, 2, 93}, {1, 29, 2, 93}, {1, 1, 2, 93}},
            // No vertical levels and vertical levels
            new ProjectionRect(-4226.106971141345, 4268.6456816654545, 3250.825028858655, 4368.6456816654545)},

        {"/ncss/grid/testGFSfmrc/GFS_CONUS_80km_nc_best.ncd",
            Lists.newArrayList("Relative_humidity_height_above_ground", "Temperature"),
            new int[][] {{1, 1, 65, 93}, {1, 29, 65, 93}},
            // Full extension
            new ProjectionRect(-4264.248291015625, -872.8428344726562, 3293.955078125, 4409.772216796875)},

        {"/ncss/grid/testGFSfmrc/GFS_CONUS_80km_nc_best.ncd",
            Lists.newArrayList("Relative_humidity_height_above_ground", "Temperature"),
            new int[][] {{1, 1, 11, 53}, {1, 29, 11, 53}},
            new ProjectionRect(-4864.248291015625, -1272.8428344726562, 0, 0)} // Intersection
    });
  }

  @BeforeEach
  public void setUp() throws IOException {
    mockMvc = MockMvcBuilders.webAppContextSetup(this.wac).build();
  }

  ////////////////////////////////////////////////////////

  @ParameterizedTest(name = "{displayName} [{index}] {0} {1} {3}")
  @MethodSource("getTestParameters")
  public void shouldSubsetGrid(String pathInfo, List<String> vars, int[][] result, ProjectionRect prect)
      throws Exception {
    System.out.printf("path=%s rect=%s%n", pathInfo, prect.toString2(4));

    Iterator<String> it = vars.iterator();
    String varParamVal = it.next();
    while (it.hasNext()) {
      String next = it.next();
      varParamVal = varParamVal + "," + next;
    }

    RequestBuilder requestBuilder = MockMvcRequestBuilders.get(pathInfo).servletPath(pathInfo).param("var", varParamVal)
        .param("minx", Double.toString(prect.getMinX())).param("miny", Double.toString(prect.getMinY()))
        .param("maxx", Double.toString(prect.getMaxX())).param("maxy", Double.toString(prect.getMaxY()));

    System.out.printf("Request=%s%n", requestBuilder);
    System.out.printf("%n%s vars=%s%n", pathInfo, varParamVal);

    MvcResult mvc = this.mockMvc.perform(requestBuilder).andReturn();
    SpatialSubsettingTest.showRequest(mvc.getRequest());
    assertEquals(200, mvc.getResponse().getStatus());

    // Open the binary response in memory
    try (NetcdfFile nf = NetcdfFiles.openInMemory("test_data.ncs", mvc.getResponse().getContentAsByteArray())) {
      check(new ucar.nc2.dt.grid.GridDataset(NetcdfDatasets.enhance(nf, NetcdfDataset.getDefaultEnhanceMode(), null)),
          vars, result);
    }
  }

  private void check(ucar.nc2.dt.grid.GridDataset gdsDataset, List<String> vars, int[][] expectedShapes) {
    assertTrue(gdsDataset.getCalendarDateRange().isPoint());

    int count = 0;
    for (String varName : vars) {
      GeoGrid grid = gdsDataset.findGridByShortName(varName);
      System.out.printf("%s grid.getShape()=%s%n", varName, Arrays.toString(grid.getShape()));
      System.out.printf("%s        expected=%s%n", varName, Arrays.toString(expectedShapes[count]));
      assertArrayEquals(expectedShapes[count], grid.getShape());
      count++;
    }
  }
}

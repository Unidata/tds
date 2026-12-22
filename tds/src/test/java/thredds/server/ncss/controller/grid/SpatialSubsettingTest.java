/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.controller.grid;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import thredds.mock.params.GridDataParameters;
import thredds.mock.params.GridPathParams;
import thredds.mock.web.MockTdsContextLoader;
import thredds.server.ncss.controller.AbstractNcssController;
import thredds.server.ncss.dataservice.DatasetHandlerAdapter;
import thredds.server.ncss.format.SupportedFormat;
import thredds.util.TestUtils;
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.dataset.NetcdfDataset;
import ucar.nc2.dataset.NetcdfDatasets;
import ucar.nc2.dt.GridDataset;
import ucar.unidata.geoloc.LatLonPoint;
import ucar.unidata.geoloc.LatLonRect;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author marcos
 *
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsCdmUnitTest
public class SpatialSubsettingTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private WebApplicationContext wac;

  private MockMvc mockMvc;
  private RequestBuilder requestBuilder;

  private LatLonRect requestedBBOX;
  private LatLonRect datasetBBOX;

  public static Collection<Object[]> getTestParameters() {

    return Arrays.asList(new Object[][] {
        {SupportedFormat.NETCDF3, GridPathParams.getPathInfo().get(4), GridDataParameters.getVars().get(0),
            GridDataParameters.getLatLonRect().get(0)}, // bounding box contained in the declared dataset bbox
        {SupportedFormat.NETCDF3, GridPathParams.getPathInfo().get(4), GridDataParameters.getVars().get(0),
            GridDataParameters.getLatLonRect().get(1)}, // bounding box that intersects the declared bbox

        {SupportedFormat.NETCDF4, GridPathParams.getPathInfo().get(4), GridDataParameters.getVars().get(0),
            GridDataParameters.getLatLonRect().get(0)}, // bounding box contained in the declared dataset bbox
        {SupportedFormat.NETCDF4, GridPathParams.getPathInfo().get(4), GridDataParameters.getVars().get(0),
            GridDataParameters.getLatLonRect().get(1)}, // bounding box that intersects the declared bbox

    });
  }

  @BeforeEach
  public void setUp() throws IOException {
    mockMvc = MockMvcBuilders.webAppContextSetup(this.wac).build();
  }

  private void setUpRequest(SupportedFormat format, String pathInfo, List<String> vars, double[] latlonRectParams)
      throws IOException {
    String accept = format.getAliases().get(0);
    String servletPath = pathInfo;

    // Creates values for param var
    Iterator<String> it = vars.iterator();
    String varParamVal = it.next();
    while (it.hasNext()) {
      String next = it.next();
      varParamVal = varParamVal + "," + next;
    }

    requestBuilder = MockMvcRequestBuilders.get(servletPath).servletPath(servletPath).param("var", varParamVal)
        .param("west", String.valueOf(latlonRectParams[0])).param("south", String.valueOf(latlonRectParams[1]))
        .param("east", String.valueOf(latlonRectParams[2])).param("north", String.valueOf(latlonRectParams[3]))
        .param("accept", accept);

    String datasetPath = AbstractNcssController.getDatasetPath(pathInfo);
    GridDataset gds = DatasetHandlerAdapter.openGridDataset(datasetPath);
    assert (gds != null);

    requestedBBOX = new LatLonRect(LatLonPoint.create(latlonRectParams[1], latlonRectParams[0]),
        LatLonPoint.create(latlonRectParams[3], latlonRectParams[2]));
    datasetBBOX = gds.getBoundingBox();
    gds.close();
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0} {1} {3}")
  @MethodSource("getTestParameters")
  public void shouldGetVariablesSubset(SupportedFormat format, String pathInfo, List<String> vars,
      double[] latlonRectParams) throws Exception {
    setUpRequest(format, pathInfo, vars, latlonRectParams);
    TestUtils.skipTestIfNetCDF4NotPresent(format);

    // gridDataController.getGridSubset(params, validationResult, response);

    this.mockMvc.perform(requestBuilder).andExpect(MockMvcResultMatchers.status().isOk())
        .andExpect(new ResultMatcher() {
          public void match(MvcResult result) throws Exception {
            NetcdfFile nf = NetcdfFile.openInMemory("test_data.ncs", result.getResponse().getContentAsByteArray());
            ucar.nc2.dt.grid.GridDataset gdsDataset = new ucar.nc2.dt.grid.GridDataset(new NetcdfDataset(nf));
            // Open the binary response in memory
            nf = NetcdfFiles.openInMemory("test_data.ncs", result.getResponse().getContentAsByteArray());
            gdsDataset = new ucar.nc2.dt.grid.GridDataset(
                NetcdfDatasets.enhance(nf, NetcdfDataset.getDefaultEnhanceMode(), null));
            LatLonRect responseBBox = gdsDataset.getBoundingBox();

            assertTrue(
                responseBBox.intersect((datasetBBOX)) != null && responseBBox.intersect((requestedBBOX)) != null);
            assertTrue(!responseBBox.equals(datasetBBOX));
          }
        });
  }

  public static void showRequest(MockHttpServletRequest req) {
    Formatter f = new Formatter();
    Enumeration<String> params = req.getParameterNames();
    while (params.hasMoreElements()) {
      String name = params.nextElement();
      f.format(" %s=%s%n", name, req.getParameter(name));
    }
    System.out.printf("%s%n%s%n", req.getRequestURI(), f);
  }
}

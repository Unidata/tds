/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.controller.grid;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import thredds.mock.web.MockTdsContextLoader;
import thredds.server.ncss.format.SupportedFormat;
import java.lang.invoke.MethodHandles;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Tests NCSS's "/datasetBoundaries.*" endpoints. They are implemented in NcssGridController.
 *
 * @author mhermida
 * @author cwardgar
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
public class DatasetBoundariesTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private WebApplicationContext wac;

  private MockMvc mockMvc;
  private static final String datasetPath = "/ncss/grid/scanLocal/crossSeamLatLon1D.ncml";

  private static final String expectedWKT =
      "POLYGON((" + "130.000 0.000, 150.000 0.000, 170.000 0.000, 190.000 0.000, 210.000 0.000, " + // Bottom edge
          "230.000 0.000, 230.000 10.000, 230.000 20.000, 230.000 30.000, 230.000 40.000, " + // Right edge
          "230.000 50.000, 210.000 50.000, 190.000 50.000, 170.000 50.000, 150.000 50.000, " + // Top edge
          "130.000 50.000, 130.000 40.000, 130.000 30.000, 130.000 20.000, 130.000 10.000" + // Left edge
          "))";

  private static final String expectedGeoJSON = "{ 'type': 'Polygon', 'coordinates': [ [ "
      + "[130.000, 0.000], [150.000, 0.000], [170.000, 0.000], [190.000, 0.000], [210.000, 0.000], "
      + "[230.000, 0.000], [230.000, 10.000], [230.000, 20.000], [230.000, 30.000], [230.000, 40.000], "
      + "[230.000, 50.000], [210.000, 50.000], [190.000, 50.000], [170.000, 50.000], [150.000, 50.000], "
      + "[130.000, 50.000], [130.000, 40.000], [130.000, 30.000], [130.000, 20.000], [130.000, 10.000]" + " ] ] }";

  @BeforeEach
  public void setup() {
    this.mockMvc = MockMvcBuilders.webAppContextSetup(this.wac).build();
  }

  private static Object[] parameters() {
    return new Object[] {
        new Object[] {"/datasetBoundaries.xml", MockMvcRequestBuilders.get(datasetPath + "/datasetBoundaries.xml"),
            SupportedFormat.WKT, expectedWKT},
        new Object[] {"/datasetBoundaries.xml?accept=wkt",
            MockMvcRequestBuilders.get(datasetPath + "/datasetBoundaries.xml").param("accept", "wkt"),
            SupportedFormat.WKT, expectedWKT},
        new Object[] {"/datasetBoundaries.xml?accept=json",
            MockMvcRequestBuilders.get(datasetPath + "/datasetBoundaries.xml").param("accept", "json"),
            SupportedFormat.JSON, expectedGeoJSON},
        new Object[] {"/datasetBoundaries.wkt", MockMvcRequestBuilders.get(datasetPath + "/datasetBoundaries.wkt"),
            SupportedFormat.WKT, expectedWKT},
        new Object[] {"/datasetBoundaries.json", MockMvcRequestBuilders.get(datasetPath + "/datasetBoundaries.json"),
            SupportedFormat.JSON, expectedGeoJSON}};
  }

  @ParameterizedTest(name = "{displayName} [{index}] ''{0}''")
  @MethodSource("parameters")
  public void test(String testName, RequestBuilder requestBuilder, SupportedFormat expectedFormat,
      String expectedResponse) throws Exception {
    mockMvc.perform(requestBuilder).andExpect(status().isOk())
        .andExpect(content().contentType(expectedFormat.getMimeType())).andExpect(content().string(expectedResponse));
  }
}

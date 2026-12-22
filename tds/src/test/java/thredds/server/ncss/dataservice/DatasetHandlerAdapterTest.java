/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.dataservice;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.List;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import thredds.mock.params.GridPathParams;
import thredds.mock.web.MockTdsContextLoader;
import thredds.server.ncss.dataservice.DatasetHandlerAdapter;
import ucar.nc2.dt.GridDataset;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
@NeedsCdmUnitTest
public class DatasetHandlerAdapterTest {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static List<String[]> getTestParameters() {

    return GridPathParams.getPathInfoAsListOfArrays();

  }


  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldGetGridDataset(String pathInfo) throws IOException {

    GridDataset gds = DatasetHandlerAdapter.openGridDataset(pathInfo);

    assertNotNull(gds);

    gds.close();
  }
}

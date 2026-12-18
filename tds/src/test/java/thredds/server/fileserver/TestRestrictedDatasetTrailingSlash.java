/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.fileserver;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import org.apache.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import thredds.mock.web.MockTdsContextLoader;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * A dataset with restrictAccess must stay restricted when the request path ends with a slash.
 * Uses the dataset urlPath="testRestrictedDataset/testData2.nc" restrictAccess="tiggeData" from the test catalog.
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
public class TestRestrictedDatasetTrailingSlash {
  private static final String RESTRICTED = "/fileServer/testRestrictedDataset/testData2.nc";

  private MockMvc mockMvc;

  @BeforeEach
  public void setup() {
    this.mockMvc = MockMvcBuilders.standaloneSetup(new FileServerController()).build();
  }

  private MvcResult get(String path) throws Exception {
    // The spring servlet is mapped to "/", so the container puts the whole path, with any trailing slash, in
    // servletPath and leaves pathInfo null. The MockMvc builder refuses a servletPath that ends with "/", so set it
    // on the request.
    RequestBuilder rb = MockMvcRequestBuilders.get(path).with(request -> {
      request.setServletPath(path);
      request.setPathInfo(null);
      return request;
    });
    return mockMvc.perform(rb).andReturn();
  }

  @Test
  public void restrictedDatasetIsRefusedWithoutRole() throws Exception {
    MvcResult result = get(RESTRICTED);
    assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.SC_TEMPORARY_REDIRECT);
    assertThat(result.getResponse().getHeader("Location")).endsWith("/restrictedAccess/tiggeData");
    assertThat(result.getResponse().getContentAsByteArray()).isEmpty();
  }

  @Test
  public void restrictedDatasetIsRefusedWithTrailingSlash() throws Exception {
    MvcResult result = get(RESTRICTED + "/");
    byte[] body = result.getResponse().getContentAsByteArray();
    assertWithMessage("response body is %s bytes", body.length).that(result.getResponse().getStatus())
        .isEqualTo(HttpStatus.SC_TEMPORARY_REDIRECT);
    assertThat(result.getResponse().getHeader("Location")).endsWith("/restrictedAccess/tiggeData");
    assertThat(body).isEmpty();
  }
}

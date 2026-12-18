/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.wms;

import static com.google.common.truth.Truth.assertThat;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import thredds.mock.web.MockTdsContextLoader;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** A restricted dataset must be authorized on every WMS request, including requests using a cached catalogue. */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
public class TestWmsRestrictedDataset {
  private static final String RESTRICTED_PATH = "testRestrictedDataset/testData2.nc";
  private static final String ROLE = "tiggeData";
  private static final String[] WMS_REQUESTS =
      {"GetCapabilities", "GetMap", "GetFeatureInfo", "GetLegendGraphic", "GetMetadata"};

  private final ThreddsWmsServlet threddsWmsServlet = new ThreddsWmsServlet();

  @BeforeEach
  public void resetCacheBeforeTest() {
    ThreddsWmsServlet.resetCache();
  }

  @AfterEach
  public void resetCacheAfterTest() {
    ThreddsWmsServlet.resetCache();
  }

  @Test
  public void shouldRedirectAnonymousRequestWhenCatalogueIsNotCached() throws ServletException, IOException {
    long loads = ThreddsWmsServlet.getCacheLoads();

    assertRestrictedRedirect(performWmsRequest(RESTRICTED_PATH, "GetCapabilities", null));

    assertThat(ThreddsWmsServlet.containsCachedCatalogue(RESTRICTED_PATH)).isFalse();
    assertThat(ThreddsWmsServlet.getCacheLoads()).isEqualTo(loads);
  }

  @Test
  public void shouldRecheckAuthorizationForEveryWmsRequestWhenCatalogueIsCached() throws ServletException, IOException {
    assertThat(performWmsRequest(RESTRICTED_PATH, "GetCapabilities", ROLE).getStatus())
        .isEqualTo(HttpServletResponse.SC_OK);
    assertThat(ThreddsWmsServlet.containsCachedCatalogue(RESTRICTED_PATH)).isTrue();
    long loads = ThreddsWmsServlet.getCacheLoads();

    for (String request : WMS_REQUESTS) {
      assertRestrictedRedirect(performWmsRequest(RESTRICTED_PATH, request, null));
      assertThat(ThreddsWmsServlet.getCacheLoads()).isEqualTo(loads);
    }
  }

  @Test
  public void shouldServeAuthorizedRequestFromCachedCatalogue() throws ServletException, IOException {
    assertThat(performWmsRequest(RESTRICTED_PATH, "GetCapabilities", ROLE).getStatus())
        .isEqualTo(HttpServletResponse.SC_OK);
    long loads = ThreddsWmsServlet.getCacheLoads();

    assertThat(performWmsRequest(RESTRICTED_PATH, "GetCapabilities", ROLE).getStatus())
        .isEqualTo(HttpServletResponse.SC_OK);
    assertThat(ThreddsWmsServlet.containsCachedCatalogue(RESTRICTED_PATH)).isTrue();
    assertThat(ThreddsWmsServlet.getCacheLoads()).isEqualTo(loads);
  }

  @Test
  public void shouldRedirectUserWithoutRequiredRoleWhenCatalogueIsCached() throws ServletException, IOException {
    assertThat(performWmsRequest(RESTRICTED_PATH, "GetCapabilities", ROLE).getStatus())
        .isEqualTo(HttpServletResponse.SC_OK);
    long loads = ThreddsWmsServlet.getCacheLoads();

    assertRestrictedRedirect(performWmsRequest(RESTRICTED_PATH, "GetCapabilities", "otherRole"));
    assertThat(ThreddsWmsServlet.getCacheLoads()).isEqualTo(loads);
  }

  @Test
  public void shouldServePublicDatasetToAnonymousUser() throws ServletException, IOException {
    final String publicPath = "localContent/testData2.nc";

    assertThat(performWmsRequest(publicPath, "GetCapabilities", null).getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    assertThat(ThreddsWmsServlet.containsCachedCatalogue(publicPath)).isTrue();
  }

  private MockHttpServletResponse performWmsRequest(String path, String wmsRequest, String role)
      throws ServletException, IOException {
    final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/thredds/wms/" + path);
    request.setParameter("service", "WMS");
    request.setParameter("version", "1.3.0");
    request.setParameter("request", wmsRequest);
    request.setPathInfo(path);
    if (role != null) {
      request.addUserRole(role);
    }

    final MockHttpServletResponse response = new MockHttpServletResponse();
    threddsWmsServlet.service(request, response);
    return response;
  }

  private void assertRestrictedRedirect(MockHttpServletResponse response) throws IOException {
    assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_TEMPORARY_REDIRECT);
    assertThat(response.getHeader("Location")).endsWith("/restrictedAccess/" + ROLE);
    assertThat(response.getContentAsByteArray()).isEmpty();
  }
}

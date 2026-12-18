/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import thredds.core.AllowedServices;
import thredds.core.StandardService;
import thredds.mock.web.MockTdsContextLoader;
import thredds.server.wms.ThreddsWmsServlet;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * A restricted dataset must stay restricted however the request spells its path, for every service.
 * <br>
 * Uses {@code testRestrictedDataset/testData2.nc} (restrictAccess="tiggeData") from {@code content/thredds/catalog.xml}
 * and the datasets in {@code content/thredds/restrictedPaths.xml}.
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
public class TestRestrictedDatasetPaths {
  private static final String ROLE = "tiggeData";
  private static final String RESTRICTED = "testRestrictedDataset/testData2.nc";
  private static final String RESTRICTED_DOUBLE_SLASH = "testRestrictedDataset//testData2.nc";
  private static final long RESTRICTED_SIZE = 57280; // size of content/testdata/testData2.nc

  @Autowired
  private WebApplicationContext wac;

  @Autowired
  private AllowedServices allowedServices;

  private MockMvc mockMvc;

  @BeforeEach
  public void setup() {
    this.mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
    ThreddsWmsServlet.resetCache();
  }

  @AfterEach
  public void restore() {
    allowedServices.setAllowService(StandardService.wfs, false);
    allowedServices.setAllowOnlyDeclared(true);
    ThreddsWmsServlet.resetCache();
  }

  //////////////////////////////////////////////////////////////////////////////
  // HTTPServer

  @Test
  public void shouldRestrictFileServerForEverySpelling() throws Exception {
    assertRestricted("/fileServer/" + RESTRICTED, null);
    assertRestricted("/fileServer/" + RESTRICTED + "/", null); // the reported case
    assertRestricted("/fileServer/" + RESTRICTED + "///", null);
    assertRestricted("/fileServer/" + RESTRICTED_DOUBLE_SLASH, null);
    assertRestricted("/fileServer//" + RESTRICTED, null);
  }

  @Test
  public void shouldRejectDotSegment() throws Exception {
    final MockHttpServletResponse response = perform("/fileServer/testRestrictedDataset/./testData2.nc", null, null);
    assertThat(response.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    assertThat(response.getContentAsByteArray()).isEmpty();
  }

  @Test
  public void shouldServeRestrictedFileToUserWithRole() throws Exception {
    final MockHttpServletResponse response = perform("/fileServer/" + RESTRICTED, null, ROLE);
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat((long) response.getContentAsByteArray().length).isEqualTo(RESTRICTED_SIZE);
  }

  @Test
  public void shouldNotServeFileWithTrailingSlashEvenWithRole() throws Exception {
    final MockHttpServletResponse response = perform("/fileServer/" + RESTRICTED + "/", null, ROLE);
    assertThat(response.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
  }

  @Test
  public void shouldServePublicFile() throws Exception {
    final MockHttpServletResponse response = perform("/fileServer/localContent/testData2.nc", null, null);
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat((long) response.getContentAsByteArray().length).isEqualTo(RESTRICTED_SIZE);
  }

  @Test
  public void shouldNotServePublicFileWithTrailingSlash() throws Exception {
    final MockHttpServletResponse response = perform("/fileServer/localContent/testData2.nc/", null, null);
    assertThat(response.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
  }

  //////////////////////////////////////////////////////////////////////////////
  // a dataset declared in the catalog with a trailing slash, as is done for Zarr stores in object stores

  @Test
  public void shouldRestrictDatasetDeclaredWithTrailingSlash() throws Exception {
    final String zarr = "restrictedPaths/zarr/zarr_test_data.zarr";
    assertRestricted("/fileServer/" + zarr, null);
    assertRestricted("/fileServer/" + zarr + "/", null);
    assertRestricted("/dodsC/" + zarr + ".dds", null);
  }

  //////////////////////////////////////////////////////////////////////////////
  // an unrestricted data root nested inside a restricted datasetScan

  @Test
  public void shouldRestrictDatasetScan() throws Exception {
    assertRestricted("/fileServer/restrictedScan/testData2.nc", null);
  }

  @Test
  public void shouldServeFromUnrestrictedNestedDataRoot() throws Exception {
    final MockHttpServletResponse response = perform("/fileServer/restrictedScan/zarr/testData2.nc", null, null);
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  @Test
  public void shouldRestrictSpellingThatResolvesUnderRestrictedDataRoot() throws Exception {
    // canonically this is restrictedScan/zarr/zarr_test_data.zip, under the unrestricted data root, but the
    // file is resolved from the path as requested, which matches the restricted datasetScan:
    // content/testdata/zarr/zarr_test_data.zip
    assertRestricted("/fileServer/restrictedScan//zarr/zarr_test_data.zip", null);
  }

  //////////////////////////////////////////////////////////////////////////////
  // other services

  @Test
  public void shouldRestrictOpendap() throws Exception {
    assertRestricted("/dodsC/" + RESTRICTED + ".dds", null);
    assertRestricted("/dodsC/" + RESTRICTED_DOUBLE_SLASH + ".dds", null);
    assertNotServed("/dodsC/" + RESTRICTED + "/.dds", null);
  }

  @Test
  public void shouldRestrictDap4() throws Exception {
    // DAP4 writes an error document after the redirect, but no DMR
    assertRedirectedWithoutDmr("/dap4/" + RESTRICTED + ".dmr.xml");
    assertRedirectedWithoutDmr("/dap4/" + RESTRICTED_DOUBLE_SLASH + ".dmr.xml");
    assertNotServed("/dap4/" + RESTRICTED + "/.dmr.xml", null);
  }

  @Test
  public void shouldRestrictNcss() throws Exception {
    assertRestricted("/ncss/grid/" + RESTRICTED + "/dataset.xml", null);
    assertRestricted("/ncss/grid/" + RESTRICTED_DOUBLE_SLASH + "/dataset.xml", null);
    assertNotServed("/ncss/grid/" + RESTRICTED + "//dataset.xml", null);
  }

  @Test
  public void shouldRestrictCdmRemote() throws Exception {
    assertRestricted("/cdmremote/" + RESTRICTED, "req=header");
    assertRestricted("/cdmremote/" + RESTRICTED + "/", "req=header");
    assertRestricted("/cdmremote/" + RESTRICTED_DOUBLE_SLASH, "req=header");
  }

  @Test
  public void shouldRestrictWcs() throws Exception {
    final String query = "service=WCS&version=1.0.0&request=GetCapabilities";
    assertRestricted("/wcs/" + RESTRICTED, query);
    assertRestricted("/wcs/" + RESTRICTED + "/", query);
    assertRestricted("/wcs/" + RESTRICTED_DOUBLE_SLASH, query);
  }

  @Test
  public void shouldRestrictWms() throws Exception {
    assertRestricted(wmsGetCapabilities(RESTRICTED, null), RESTRICTED);
    assertRestricted(wmsGetCapabilities(RESTRICTED + "/", null), RESTRICTED + "/");
    assertRestricted(wmsGetCapabilities(RESTRICTED_DOUBLE_SLASH, null), RESTRICTED_DOUBLE_SLASH);
  }

  @Test
  public void shouldRestrictWmsAfterAuthorizedRequestWasCached() throws Exception {
    // the WMS catalogue of a dataset is cached by path; a cached catalogue must not skip the restriction check
    assertThat(wmsGetCapabilities(RESTRICTED, ROLE).getStatus()).isEqualTo(HttpStatus.OK.value());
    assertRestricted(wmsGetCapabilities(RESTRICTED, null), RESTRICTED);
  }

  @Test
  public void shouldRestrictWfs() throws Exception {
    // WFS is off by default, and the "all" service of the test catalog does not include it
    allowedServices.setAllowService(StandardService.wfs, true);
    allowedServices.setAllowOnlyDeclared(false);
    final String query = "service=WFS&version=2.0.0&request=GetCapabilities";
    assertRestricted("/wfs/" + RESTRICTED, query); // the leading slash of the dataset path was not removed
    assertRestricted("/wfs/" + RESTRICTED + "/", query);
    assertRestricted("/wfs/" + RESTRICTED_DOUBLE_SLASH, query);
  }

  //////////////////////////////////////////////////////////////////////////////

  /** The request must be redirected to the login for the role, with no data. */
  private void assertRestricted(String path, String query) throws Exception {
    assertRestricted(perform(path, query, null), path);
  }

  private static void assertRestricted(MockHttpServletResponse response, String path) throws Exception {
    assertWithMessage("%s: body is %s bytes", path, response.getContentAsByteArray().length).that(response.getStatus())
        .isEqualTo(HttpStatus.TEMPORARY_REDIRECT.value());
    assertWithMessage(path).that(response.getHeader("Location")).endsWith("/restrictedAccess/" + ROLE);
    assertWithMessage(path).that(response.getContentAsByteArray()).isEmpty();
  }

  private void assertRedirectedWithoutDmr(String path) throws Exception {
    final MockHttpServletResponse response = perform(path, null, null);
    assertWithMessage(path).that(response.getStatus()).isEqualTo(HttpStatus.TEMPORARY_REDIRECT.value());
    assertWithMessage(path).that(response.getHeader("Location")).endsWith("/restrictedAccess/" + ROLE);
    assertWithMessage(path).that(response.getContentAsString()).doesNotContain("<Dataset");
  }

  /** The WMS servlet is mapped to /wms/*, so the dataset path is in pathInfo. */
  private static MockHttpServletResponse wmsGetCapabilities(String datasetPath, String role) throws Exception {
    final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/thredds/wms/" + datasetPath);
    request.setServletPath("/wms");
    request.setPathInfo("/" + datasetPath);
    request.setParameter("service", "WMS");
    request.setParameter("version", "1.3.0");
    request.setParameter("request", "GetCapabilities");
    if (role != null) {
      request.setUserPrincipal(() -> "user");
      request.addUserRole(role);
    }
    final MockHttpServletResponse response = new MockHttpServletResponse();
    new ThreddsWmsServlet().service(request, response);
    return response;
  }

  /** The request may be refused in any way (redirect, bad request, not found), but must not succeed. */
  private void assertNotServed(String path, String query) throws Exception {
    final MockHttpServletResponse response = perform(path, query, null);
    assertWithMessage("%s: body is %s bytes", path, response.getContentAsByteArray().length).that(response.getStatus())
        .isAtLeast(300);
  }

  private MockHttpServletResponse perform(String path, String query, String role) throws Exception {
    // The spring servlet is mapped to "/", so the container puts the whole path, with any extra slashes, in
    // servletPath and leaves pathInfo null. The MockMvc builder refuses such a servletPath, so set it on the request.
    final RequestBuilder rb = get(query == null ? path : path + "?" + query).with(request -> {
      request.setServletPath(path);
      request.setPathInfo(null);
      if (role != null) {
        request.setUserPrincipal(() -> "user");
        request.addUserRole(role);
      }
      return request;
    });
    return mockMvc.perform(rb).andReturn().getResponse();
  }
}

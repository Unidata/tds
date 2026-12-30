/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.WebApplicationContext;
import thredds.core.DataRootManager;
import thredds.core.DatasetManager;
import thredds.mock.web.MockTdsContextLoader;
import thredds.server.wms.ThreddsWmsServlet;
import thredds.servlet.restrict.CidrRange;
import thredds.servlet.restrict.TrustedNetworks;

/**
 * Requests from a trusted network skip authentication for restricted datasets of the trusted role only.
 * <br>
 * The test {@code threddsConfig.xml}, through the file it names, {@code trustedNetworksConfig.xml}, trusts the loopback
 * addresses for the roles {@code trustedNetworkTest} and
 * {@code trustedNetworkTest2}, used only by the datasets in {@code content/thredds/trustedNetworks.xml}. Mock requests
 * come from 127.0.0.1 unless set otherwise.
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(locations = {"/WEB-INF/applicationContext.xml", "/WEB-INF/spring-servlet.xml"},
    loader = MockTdsContextLoader.class)
public class TestTrustedNetworksRestrictedAccess {
  private static final String ROLE = "trustedNetworkTest";
  private static final String ROLE2 = "trustedNetworkTest2";
  private static final String TRUSTED = "trustedNetworks/testData2.nc";
  private static final String TRUSTED_SCAN = "trustedNetworksScan/testData2.nc";
  private static final String OTHER_ROLE = "tiggeData";
  private static final String OTHER_ROLE_DATASET = "testRestrictedDataset/testData2.nc"; // tiggeData
  private static final long SIZE = 57280; // size of content/testdata/testData2.nc
  // Restriction trustedNetworkTest, under the tiggeData datasetScan restrictedScan
  private static final String OVERLAP_UNTRUSTED = "restrictedScan/testgrid1.nc";
  // Restriction trustedNetworkTest2, under the trustedNetworkTest datasetScan trustedNetworksScan
  private static final String OVERLAP_TRUSTED = "trustedNetworksScan/testgrid1.nc";
  private static final String RESTRICTED_COLLECTION = "restrictCollection/GFS_CONUS_80km/Best"; // tiggeData

  private static final String LOOPBACK_V4 = "127.0.0.1";
  private static final String LOOPBACK_V6 = "0:0:0:0:0:0:0:1"; // as Tomcat reports it
  private static final String UNTRUSTED = "192.0.2.10";

  @Autowired
  private WebApplicationContext wac;

  @Autowired
  private TrustedNetworks trustedNetworks;

  @Autowired
  private DatasetManager datasetManager;

  @Autowired
  private DataRootManager dataRootManager;

  private MockMvc mockMvc;

  private final ListAppender<ILoggingEvent> bypassEvents = new ListAppender<>();
  private final Logger bypassLogger = (Logger) LoggerFactory.getLogger("thredds.restrict.bypass");
  private Level bypassLevel;

  @BeforeEach
  public void setup() {
    this.mockMvc = MockMvcBuilders.webAppContextSetup(wac).build();
    ThreddsWmsServlet.resetCache();
    // capture the bypass log at INFO, without printing it
    bypassLevel = bypassLogger.getLevel();
    bypassLogger.setLevel(Level.INFO);
    bypassLogger.setAdditive(false);
    bypassEvents.start();
    bypassLogger.addAppender(bypassEvents);
  }

  @AfterEach
  public void restore() {
    ThreddsWmsServlet.resetCache();
    bypassLogger.detachAppender(bypassEvents);
    bypassLogger.setLevel(bypassLevel);
    bypassLogger.setAdditive(true);
  }

  @Test
  public void configurationIsReadFromThreddsConfig() {
    assertThat(trustedNetworks.isEnabled()).isTrue();
    final List<CidrRange> loopback = List.of(CidrRange.parse("127.0.0.1/32"), CidrRange.parse("::1/128"));
    assertThat(trustedNetworks.getRangesByRole()).containsExactly(ROLE, loopback, ROLE2, loopback);
  }

  //////////////////////////////////////////////////////////////////////////////
  // reloading

  @Test
  public void shouldReloadFromThreddsConfig() throws Exception {
    final List<CidrRange> loopback = List.of(CidrRange.parse("127.0.0.1/32"), CidrRange.parse("::1/128"));
    MvcResult result = mockMvc.perform(post("/admin/trustedNetworks/reload").with(r -> {
      r.setRemoteUser("admin");
      r.setRemoteAddr(UNTRUSTED);
      return r;
    })).andReturn();

    MockHttpServletResponse response = result.getResponse();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(response.getContentType()).startsWith("text/plain");
    assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    String body = response.getContentAsString();
    assertThat(body).startsWith("TrustedNetworks ENABLED\n");
    assertThat(body).contains("INFO TrustedNetworks: networks read from ");
    assertThat(body).contains("trustedNetworksConfig.xml\n");
    assertThat(body).contains("INFO TrustedNetworks ENABLED: role=" + ROLE + " ranges=" + loopback);
    assertThat(body).endsWith("Changes:\n  none\n");
    assertThat(bypassEvents.list.stream().map(ILoggingEvent::getFormattedMessage))
        .contains("configuration reloaded (user=admin remote=" + UNTRUSTED + "): ENABLED");

    // the same configuration still applies
    assertThat(trustedNetworks.getRangesByRole()).containsExactly(ROLE, loopback, ROLE2, loopback);
    assertThat(perform("/fileServer/" + TRUSTED, null, LOOPBACK_V4).getResponse().getStatus())
        .isEqualTo(HttpStatus.OK.value());
  }

  @Test
  public void shouldNotReloadOnGet() throws Exception {
    MvcResult result = mockMvc.perform(get("/admin/trustedNetworks/reload")).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED.value());
    assertThat(bypassEvents.list).isEmpty();
  }

  //////////////////////////////////////////////////////////////////////////////
  // HTTPServer

  @Test
  public void shouldServeTrustedRoleToLoopback() throws Exception {
    for (String remote : List.of(LOOPBACK_V4, LOOPBACK_V6)) {
      MvcResult result = perform("/fileServer/" + TRUSTED, null, remote);
      MockHttpServletResponse response = result.getResponse();
      assertWithMessage(remote).that(response.getStatus()).isEqualTo(HttpStatus.OK.value());
      assertWithMessage(remote).that((long) response.getContentAsByteArray().length).isEqualTo(SIZE);
      assertWithMessage(remote).that(response.getHeader("Cache-Control")).isEqualTo("private");
      assertWithMessage(remote).that(result.getRequest().getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE))
          .isEqualTo(ROLE);
      assertWithMessage(remote).that(result.getRequest().getSession(false)).isNull();
    }
  }

  @Test
  public void shouldRestrictTrustedRoleFromOtherNetworks() throws Exception {
    MvcResult result = perform("/fileServer/" + TRUSTED, null, UNTRUSTED);
    assertRestricted(result.getResponse(), TRUSTED, ROLE);
    assertThat(result.getResponse().getHeader("Cache-Control")).isNull();
    assertThat(result.getRequest().getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isNull();
  }

  @Test
  public void shouldRestrictOtherRolesFromLoopback() throws Exception {
    assertRestricted(perform("/fileServer/" + OTHER_ROLE_DATASET, null, LOOPBACK_V4).getResponse(), OTHER_ROLE_DATASET,
        OTHER_ROLE);
    assertRestricted(perform("/fileServer/" + OTHER_ROLE_DATASET, null, LOOPBACK_V6).getResponse(), OTHER_ROLE_DATASET,
        OTHER_ROLE);
  }

  @Test
  public void shouldServeDatasetScanToLoopback() throws Exception {
    MockHttpServletResponse response = perform("/fileServer/" + TRUSTED_SCAN, null, LOOPBACK_V4).getResponse();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat((long) response.getContentAsByteArray().length).isEqualTo(SIZE);
    assertRestricted(perform("/fileServer/" + TRUSTED_SCAN, null, UNTRUSTED).getResponse(), TRUSTED_SCAN, ROLE);
  }

  //////////////////////////////////////////////////////////////////////////////
  // non-canonical spellings

  @Test
  public void shouldRestrictNonCanonicalSpellingFromOtherNetworks() throws Exception {
    final String path = "trustedNetworks//testData2.nc";
    assertRestricted(perform("/fileServer/" + path, null, UNTRUSTED).getResponse(), path, ROLE);
  }

  @Test
  public void shouldHoldSpellingUnderAnotherRestrictedRootToThatRole() throws Exception {
    // canonically restrictedScan/trusted/testData2.nc, under the trusted scan, but as spelled it matches the
    // tiggeData datasetScan "restrictedScan", which loopback is not trusted for. The network is not trusted for every
    // role, so the normal login applies to both, starting with the canonical root's.
    final String path = "restrictedScan//trusted/testData2.nc";
    assertRestricted(perform("/fileServer/" + path, null, LOOPBACK_V4).getResponse(), path, ROLE);
    // a user with the canonical root's role still needs the role of the root as spelled
    assertRestricted(perform("/fileServer/" + path, null, LOOPBACK_V4, ROLE).getResponse(), path, OTHER_ROLE);
  }

  @Test
  public void shouldNotRecordSpellingThatEndsInALoginAsABypass() throws Exception {
    // the canonical root is trusted from loopback, the root as spelled is not: nothing is recorded as let through
    final MvcResult result = perform("/fileServer/restrictedScan//trusted/testData2.nc", null, LOOPBACK_V4);
    assertRestricted(result.getResponse(), "restrictedScan//trusted/testData2.nc", ROLE);
    assertThat(result.getResponse().getHeader("Cache-Control")).isNull();
    assertThat(result.getRequest().getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isNull();
    assertThat(bypassEvents.list).isEmpty();
  }

  @Test
  public void shouldServeNestedTrustedScanToLoopback() throws Exception {
    MockHttpServletResponse response =
        perform("/fileServer/restrictedScan/trusted/testData2.nc", null, LOOPBACK_V4).getResponse();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  //////////////////////////////////////////////////////////////////////////////
  // a dataset with its own restriction under a restricted data root: every request must satisfy both

  @Test
  public void shouldRequireBothRolesOfLoggedInUser() throws Exception {
    // the data root's role is checked first, then the dataset's own
    assertRestricted(perform("/fileServer/" + OVERLAP_UNTRUSTED, null, UNTRUSTED, OTHER_ROLE).getResponse(),
        OVERLAP_UNTRUSTED, ROLE);
    assertRestricted(perform("/fileServer/" + OVERLAP_UNTRUSTED, null, UNTRUSTED, ROLE).getResponse(),
        OVERLAP_UNTRUSTED, OTHER_ROLE);
    assertThat(perform("/fileServer/" + OVERLAP_UNTRUSTED, null, UNTRUSTED, OTHER_ROLE, ROLE).getResponse().getStatus())
        .isEqualTo(HttpStatus.OK.value());
  }

  @Test
  public void shouldRequireNetworkTrustedForBothRoles() throws Exception {
    // loopback is trusted for the dataset's own role, but not for the data root's
    final MvcResult result = perform("/fileServer/" + OVERLAP_UNTRUSTED, null, LOOPBACK_V4);
    assertRestricted(result.getResponse(), OVERLAP_UNTRUSTED, OTHER_ROLE);
    assertThat(result.getResponse().getHeader("Cache-Control")).isNull();
    assertThat(result.getRequest().getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE)).isNull();
    assertThat(bypassEvents.list).isEmpty();
  }

  @Test
  public void shouldServeNetworkTrustedForBothRoles() throws Exception {
    final MvcResult result = perform("/fileServer/" + OVERLAP_TRUSTED, null, LOOPBACK_V4);
    assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("private");
    assertThat(result.getRequest().getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE))
        .isEqualTo(ROLE + "," + ROLE2);
    assertThat(result.getRequest().getSession(false)).isNull();
    assertThat(bypassEvents.list).hasSize(1);
    assertThat(bypassEvents.list.get(0).getFormattedMessage()).contains("role=" + ROLE + "," + ROLE2);

    assertRestricted(perform("/fileServer/" + OVERLAP_TRUSTED, null, UNTRUSTED).getResponse(), OVERLAP_TRUSTED, ROLE);
  }

  //////////////////////////////////////////////////////////////////////////////
  // web browsers

  @Test
  public void shouldNotServeTrustedRoleToBrowser() throws Exception {
    for (String[] header : List.of(new String[] {"Sec-Fetch-Site", "none"},
        new String[] {"Origin", "https://example.com"})) {
      final MvcResult result = perform("/fileServer/" + TRUSTED, null, LOOPBACK_V4, request -> {
        request.addHeader(header[0], header[1]);
      });
      assertRestricted(result.getResponse(), header[0], ROLE);
      assertWithMessage(header[0]).that(result.getResponse().getHeader("Cache-Control")).isNull();
      assertWithMessage(header[0]).that(result.getRequest().getAttribute(TrustedNetworks.BYPASS_REQUEST_ATTRIBUTE))
          .isNull();
    }
    assertThat(bypassEvents.list).isEmpty();
  }

  //////////////////////////////////////////////////////////////////////////////
  // featureCollections

  @Test
  public void shouldHoldFeatureCollectionToEveryRestrictionForThePath() throws Exception {
    final DataRootManager.DataRootMatch match = dataRootManager.findDataRootMatch(RESTRICTED_COLLECTION);
    assertThat(match).isNotNull();
    assertThat(match.dataRoot.getFeatureCollection()).isNotNull();

    MockHttpServletResponse response = new MockHttpServletResponse();
    assertThat(datasetManager.openGridDataset(request(LOOPBACK_V4), response, RESTRICTED_COLLECTION)).isNull();
    assertRestricted(response, RESTRICTED_COLLECTION, OTHER_ROLE);

    response = new MockHttpServletResponse();
    assertThat(datasetManager.openPointDataset(request(LOOPBACK_V4), response, RESTRICTED_COLLECTION)).isNull();
    assertRestricted(response, RESTRICTED_COLLECTION, OTHER_ROLE);

    response = new MockHttpServletResponse();
    assertThat(datasetManager.openSimpleGeometryDataset(request(LOOPBACK_V4), response, RESTRICTED_COLLECTION))
        .isNull();
    assertRestricted(response, RESTRICTED_COLLECTION, OTHER_ROLE);

    // a spelling that cannot be a dataset path is refused before any data is opened
    response = new MockHttpServletResponse();
    assertThat(datasetManager.openGridDataset(request(LOOPBACK_V4), response, RESTRICTED_COLLECTION + "/../x"))
        .isNull();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
  }

  private static MockHttpServletRequest request(String remoteAddr) {
    final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/thredds/wcs/" + RESTRICTED_COLLECTION);
    request.setRemoteAddr(remoteAddr);
    return request;
  }

  //////////////////////////////////////////////////////////////////////////////
  // other services

  @Test
  public void shouldServeOpendapToLoopback() throws Exception {
    MockHttpServletResponse response = perform("/dodsC/" + TRUSTED + ".dds", null, LOOPBACK_V4).getResponse();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(response.getContentAsString()).contains("Dataset");
    assertRestricted(perform("/dodsC/" + TRUSTED + ".dds", null, UNTRUSTED).getResponse(), TRUSTED, ROLE);
  }

  @Test
  public void shouldServeNcssToLoopback() throws Exception {
    final String path = "/ncss/grid/" + TRUSTED + "/dataset.xml";
    assertThat(perform(path, null, LOOPBACK_V4).getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertRestricted(perform(path, null, UNTRUSTED).getResponse(), TRUSTED, ROLE);
  }

  @Test
  public void shouldServeWmsToLoopback() throws Exception {
    assertThat(wmsGetCapabilities(TRUSTED, LOOPBACK_V4).getStatus()).isEqualTo(HttpStatus.OK.value());
    assertRestricted(wmsGetCapabilities(TRUSTED, UNTRUSTED), TRUSTED, ROLE);
  }

  @Test
  public void shouldRestrictWmsFromOtherNetworksAfterTrustedRequestWasCached() throws Exception {
    // the WMS catalogue of a dataset is cached by path; a cached catalogue must not skip the check
    assertThat(wmsGetCapabilities(TRUSTED, LOOPBACK_V4).getStatus()).isEqualTo(HttpStatus.OK.value());
    assertRestricted(wmsGetCapabilities(TRUSTED, UNTRUSTED), TRUSTED, ROLE);
  }

  //////////////////////////////////////////////////////////////////////////////

  // The request must be redirected to the login for the role, with no data.
  private static void assertRestricted(MockHttpServletResponse response, String path, String role) throws Exception {
    assertWithMessage("%s: body is %s bytes", path, response.getContentAsByteArray().length).that(response.getStatus())
        .isEqualTo(HttpStatus.TEMPORARY_REDIRECT.value());
    assertWithMessage(path).that(response.getHeader("Location")).endsWith("/restrictedAccess/" + role);
    assertWithMessage(path).that(response.getContentAsByteArray()).isEmpty();
  }

  // The WMS servlet is mapped to /wms/*, so the dataset path is in pathInfo.
  private static MockHttpServletResponse wmsGetCapabilities(String datasetPath, String remoteAddr) throws Exception {
    final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/thredds/wms/" + datasetPath);
    request.setServletPath("/wms");
    request.setPathInfo("/" + datasetPath);
    request.setRemoteAddr(remoteAddr);
    request.setParameter("service", "WMS");
    request.setParameter("version", "1.3.0");
    request.setParameter("request", "GetCapabilities");
    final MockHttpServletResponse response = new MockHttpServletResponse();
    new ThreddsWmsServlet().service(request, response);
    return response;
  }

  private MvcResult perform(String path, String query, String remoteAddr, String... userRoles) throws Exception {
    return perform(path, query, remoteAddr, request -> {
      for (String role : userRoles)
        request.addUserRole(role);
    });
  }

  private MvcResult perform(String path, String query, String remoteAddr, Consumer<MockHttpServletRequest> customize)
      throws Exception {
    // The spring servlet is mapped to "/", so the container puts the whole path, with any extra slashes, in
    // servletPath and leaves pathInfo null. The MockMvc builder refuses such a servletPath, so set it on the request.
    final RequestBuilder rb = get(query == null ? path : path + "?" + query).with(request -> {
      request.setServletPath(path);
      request.setPathInfo(null);
      request.setRemoteAddr(remoteAddr);
      customize.accept(request);
      return request;
    });
    return mockMvc.perform(rb).andReturn();
  }
}

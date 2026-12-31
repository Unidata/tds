/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.tds;

import static com.google.common.truth.Truth.assertWithMessage;
import static thredds.test.util.TestOnLocalServer.clearCredentials;

import java.lang.invoke.MethodHandles;
import java.util.Optional;
import org.apache.http.HttpStatus;
import org.apache.http.auth.Credentials;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import ucar.httpservices.HTTPFactory;
import ucar.httpservices.HTTPMethod;
import ucar.httpservices.HTTPSession;

/**
 * Requests from a trusted network skip authentication for restricted datasets of the trusted role only.
 */
public class TestTrustedNetworks {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  // Has the tiggeData role, but neither of the trusted test roles
  private static final Credentials TIGGE_USER = new UsernamePasswordCredentials("tds", "secret666");

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @ValueSource(strings = {"/dodsC/trustedNetworks/testData2.nc.dds", "/fileServer/trustedNetworks/testData2.nc",
      "/ncss/grid/trustedNetworks/testData2.nc/dataset.xml", "/cdmremote/trustedNetworks/testData2.nc?req=header",
      "/wms/trustedNetworks/testData2.nc?service=WMS&version=1.3.0&request=GetCapabilities",
      "/fileServer/trustedNetworksScan/testData2.nc", "/dodsC/trustedNetworksScan/testData2.nc.dds",
      // Its own role and the role of the datasetScan above it are both trusted
      "/fileServer/trustedNetworksScan/testgrid1.nc"})
  public void shouldServeTrustedRoleWithoutCredentials(String path) throws Exception {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info("trusted network request = '{}'", endpoint);

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      clearCredentials(session);
      HTTPMethod method = HTTPFactory.Get(session);
      int statusCode = method.execute();

      assertWithMessage(path).that(statusCode).isEqualTo(HttpStatus.SC_OK);
      assertWithMessage(path).that(method.getResponseHeaderValue("Cache-Control")).isEqualTo(Optional.of("private"));
      Optional<String> cookie = method.getResponseHeaderValue("Set-Cookie");
      assertWithMessage(path).that(cookie.orElse("")).doesNotContain("JSESSIONID");
    }
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @ValueSource(strings = {"/dodsC/testRestrictedDataset/testData2.nc.dds",
      "/fileServer/testRestrictedDataset/testData2.nc", "/fileServer/restrictedScan/testData2.nc",
      // Its own role is trusted, but the role of the datasetScan above it is not
      "/fileServer/restrictedScan/testgrid1.nc"})
  public void shouldStillRestrictOtherRoles(String path) throws Exception {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info("other role request = '{}'", endpoint);

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      clearCredentials(session);
      HTTPMethod method = HTTPFactory.Get(session);
      int statusCode = method.execute();

      assertWithMessage(path).that(statusCode).isAnyOf(HttpStatus.SC_UNAUTHORIZED, HttpStatus.SC_FORBIDDEN);
    }
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}: {1}")
  @CsvSource({"Sec-Fetch-Site, none", "Sec-Fetch-Mode, navigate", "Origin, https://example.com"})
  public void shouldNotServeTrustedRoleToBrowser(String header, String value) throws Exception {
    String endpoint = TestOnLocalServer.withHttpPath("/fileServer/trustedNetworks/testData2.nc");

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      clearCredentials(session);
      HTTPMethod method = HTTPFactory.Get(session);
      method.setRequestHeader(header, value);
      int statusCode = method.execute();

      // The client follows the redirect to the login, so this is the login's response. (Tomcat marks responses for
      // resources under a security constraint Cache-Control: private, so that header shows nothing here.)
      assertWithMessage(header).that(statusCode).isAnyOf(HttpStatus.SC_UNAUTHORIZED, HttpStatus.SC_FORBIDDEN);
    }
  }

  @Test
  public void shouldRequireEveryRoleOfLoggedInUser() throws Exception {
    // The user has the role of the datasetScan above the dataset, and logs in for it, but not the dataset's own role.
    TestOnLocalServer.getContent(TIGGE_USER, TestOnLocalServer.withHttpPath("/fileServer/restrictedScan/testData2.nc"),
        new int[] {HttpStatus.SC_OK}, (String) null);
    TestOnLocalServer.getContent(TIGGE_USER, TestOnLocalServer.withHttpPath("/fileServer/restrictedScan/testgrid1.nc"),
        new int[] {HttpStatus.SC_FORBIDDEN}, (String) null);
  }
}

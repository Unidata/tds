/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.tds;

import static com.google.common.truth.Truth.assertThat;
import static thredds.test.util.TestOnLocalServer.clearCredentials;

import java.nio.charset.StandardCharsets;
import org.apache.http.HttpStatus;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.Credentials;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.junit.jupiter.api.Test;
import thredds.test.util.TestOnLocalServer;
import ucar.httpservices.HTTPFactory;
import ucar.httpservices.HTTPMethod;
import ucar.httpservices.HTTPSession;
import ucar.unidata.util.test.category.NotPullRequest;

/**
 * Reloading the trusted networks from threddsConfig.xml, through the {@code /admin/} security constraint (the
 * {@code tdsConfig} role and HTTPS). The test configuration files are not changed, so the reload changes nothing. The
 * networks are in {@code trustedNetworksConfig.xml}, named by the test threddsConfig.xml.
 */
@NotPullRequest
public class TestTrustedNetworksReload {
  private static final String RELOAD = "https://localhost:8443/thredds/admin/trustedNetworks/reload";
  // has the tdsConfig role
  private static final Credentials ADMIN = new UsernamePasswordCredentials("tds", "secret666");
  private static final Credentials BAD = new UsernamePasswordCredentials("bad", "worse");

  @Test
  public void shouldReloadForAdministrator() throws Exception {
    try (HTTPSession session = HTTPFactory.newSession(RELOAD)) {
      setCredentials(session, ADMIN);
      HTTPMethod method = HTTPFactory.Post(session);
      assertThat(method.execute()).isEqualTo(HttpStatus.SC_OK);
      String body = new String(method.getResponseAsBytes(), StandardCharsets.UTF_8);
      assertThat(body).startsWith("TrustedNetworks ENABLED\n");
      assertThat(body).contains("INFO TrustedNetworks: networks read from ");
      assertThat(body).contains("trustedNetworksConfig.xml\n");
      assertThat(body).contains("INFO TrustedNetworks ENABLED: role=trustedNetworkTest ");
      assertThat(body).endsWith("Changes:\n  none\n");
    }

    // still trusted after the reload
    String endpoint = TestOnLocalServer.withHttpPath("/fileServer/trustedNetworks/testData2.nc");
    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      clearCredentials(session);
      assertThat(HTTPFactory.Get(session).execute()).isEqualTo(HttpStatus.SC_OK);
    }
  }

  @Test
  public void shouldRefuseWithoutTheRole() throws Exception {
    try (HTTPSession session = HTTPFactory.newSession(RELOAD)) {
      setCredentials(session, BAD);
      assertThat(HTTPFactory.Post(session).execute()).isAnyOf(HttpStatus.SC_UNAUTHORIZED, HttpStatus.SC_FORBIDDEN);
    }
    try (HTTPSession session = HTTPFactory.newSession(RELOAD)) {
      clearCredentials(session);
      assertThat(HTTPFactory.Post(session).execute()).isAnyOf(HttpStatus.SC_UNAUTHORIZED, HttpStatus.SC_FORBIDDEN);
    }
  }

  @Test
  public void shouldRefuseGet() throws Exception {
    try (HTTPSession session = HTTPFactory.newSession(RELOAD)) {
      setCredentials(session, ADMIN);
      assertThat(HTTPFactory.Get(session).execute()).isEqualTo(HttpStatus.SC_METHOD_NOT_ALLOWED);
    }
  }

  private static void setCredentials(HTTPSession session, Credentials cred) throws Exception {
    BasicCredentialsProvider bcp = new BasicCredentialsProvider();
    bcp.setCredentials(AuthScope.ANY, cred);
    session.setCredentialsProvider(bcp);
  }
}

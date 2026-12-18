/*
 * Copyright (c) 1998-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */
package thredds.tds;

import org.apache.http.HttpStatus;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.Credentials;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import thredds.test.util.TestOnLocalServer;
import ucar.httpservices.*;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.Collection;

import static thredds.test.util.TestOnLocalServer.clearCredentials;

/**
 * Test restricted datasets
 *
 * @author caron
 * @since 3/16/2015
 */
@NeedsCdmUnitTest
public class TestRestrictDataset {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static Collection<Object[]> getTestParameters() {
    return Arrays.asList(new Object[][] {
        // These first 6 actually don't require cdmUnitTest/. Could be broken out into separate class that can
        // run on GitHub Actions.
        // explicit services
        {"/dodsC/testRestrictedDataset/testData2.nc.dds"}, {"/cdmremote/testRestrictedDataset/testData2.nc?req=header"},
        {"/fileServer/testRestrictedDataset/testData2.nc"},
        // default services
        {"/dodsC/testRestrictedDataset/testData.nc.dds"}, {"/cdmremote/testRestrictedDataset/testData.nc?req=header"},
        {"/fileServer/testRestrictedDataset/testData.nc"},
        // {"/wms/testRestrictedDataset/testData2.nc?service=WMS&version=1.3.0&request=GetCapabilities"},

        // restricted DatasetScan
        {"/dodsC/testRestrictedScan/20131102/PROFILER_wind_06min_20131102_2354.nc.html"},
        {"/cdmremote/testRestrictedScan/20131102/PROFILER_wind_06min_20131102_2354.nc?req=header"},
        {"/fileServer/testRestrictedScan/20131102/PROFILER_wind_06min_20131102_2354.nc"},
        // {"/wms/testRestrictedScan/20131102/PROFILER_wind_06min_20131102_2354.nc?service=WMS&version=1.3.0&request=GetCapabilities"},

        // restricted GRIB collections
        {"/dodsC/restrictCollection/GFS_CONUS_80km/TwoD.dds"},
        {"/ncss/grid/restrictCollection/GFS_CONUS_80km/TwoD/dataset.html"},
        {"/cdmremote/restrictCollection/GFS_CONUS_80km/TwoD?req=header"},});
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testFailNoAuth(String path) {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info(String.format("testRestriction req = '%s'", endpoint));

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      clearCredentials(session);
      HTTPMethod method = HTTPFactory.Get(session);
      int statusCode = method.execute();

      Assertions.assertTrue(statusCode == HttpStatus.SC_UNAUTHORIZED || statusCode == HttpStatus.SC_FORBIDDEN);

    } catch (ucar.httpservices.HTTPException e) {
      Assertions.fail(e.getMessage());
    } catch (Exception e) {
      e.printStackTrace();
      Assertions.fail(e.getMessage());
    }
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testFailBadUser(String path) {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info(String.format("testRestriction req = '%s'", endpoint));

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      Credentials bp = new UsernamePasswordCredentials("baadss", "changeme");
      BasicCredentialsProvider bcp = new BasicCredentialsProvider();
      bcp.setCredentials(AuthScope.ANY, bp);
      session.setCredentialsProvider(bcp);

      HTTPMethod method = HTTPFactory.Get(session);
      int statusCode = method.execute();
      Assertions.assertTrue(statusCode == HttpStatus.SC_UNAUTHORIZED || statusCode == HttpStatus.SC_FORBIDDEN);

    } catch (ucar.httpservices.HTTPException e) {
      Assertions.fail(e.getMessage());
    } catch (Exception e) {
      e.printStackTrace();
      Assertions.fail(e.getMessage());
    }
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testFailBadPassword(String path) {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info(String.format("testRestriction req = '%s'", endpoint));

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      Credentials bp = new UsernamePasswordCredentials("tiggeUser", "changeme");
      BasicCredentialsProvider bcp = new BasicCredentialsProvider();
      bcp.setCredentials(AuthScope.ANY, bp);
      session.setCredentialsProvider(bcp);

      HTTPMethod method = HTTPFactory.Get(session);
      int statusCode = method.execute();

      // if (statusCode != HttpStatus.SC_UNAUTHORIZED && statusCode != HttpStatus.SC_FORBIDDEN)
      // assert false;
      Assertions.assertTrue(statusCode == HttpStatus.SC_UNAUTHORIZED || statusCode == HttpStatus.SC_FORBIDDEN);

    } catch (ucar.httpservices.HTTPException e) {
      Assertions.fail(e.getMessage());
    } catch (Exception e) {
      e.printStackTrace();
      Assertions.fail(e.getMessage());
    }
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testSuccess(String path) {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info(String.format("testRestriction req = '%s'", endpoint));

    try (HTTPSession session = HTTPFactory.newSession(endpoint)) {
      Credentials bp = new UsernamePasswordCredentials("tds", "secret666");
      BasicCredentialsProvider bcp = new BasicCredentialsProvider();
      bcp.setCredentials(AuthScope.ANY, bp);
      session.setCredentialsProvider(bcp);

      HTTPMethod method = HTTPFactory.Get(session);
      int statusCode = method.execute();

      Assertions.assertEquals(200, statusCode);

    } catch (ucar.httpservices.HTTPException e) {
      Assertions.fail(e.getMessage());
    } catch (Exception e) {
      e.printStackTrace();
      Assertions.fail(e.getMessage());
    }
  }

  // from 4.6
  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testRestriction(String path) {
    String endpoint = TestOnLocalServer.withHttpPath(path);
    logger.info(String.format("testRestriction req = '%s'", endpoint));
    try {
      try (HTTPMethod method = HTTPFactory.Get(endpoint)) {
        HTTPSession session = method.getSession();
        clearCredentials(session);
        int statusCode = method.execute();
        if (statusCode != HttpStatus.SC_UNAUTHORIZED && statusCode != HttpStatus.SC_FORBIDDEN) {
          logger.error(String.format("statuscode=%d expected HttpStatus.SC_UNAUTHORIZED or HttpStatus.SC_FORBIDDEN",
              statusCode));
          assert false;
        }
      }
    } catch (Exception e) {
      e.printStackTrace();
      Assertions.fail(e.getMessage());
    }
  }
}


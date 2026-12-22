/*
 * Copyright (c) 2021-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package ucar.nc2.util.net;

import org.apache.http.HttpResponse;
import org.apache.http.conn.ConnectionPoolTimeoutException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TdsUnitTestCommon;
import thredds.test.util.TestOnLocalServer;
import ucar.httpservices.HTTPException;
import ucar.httpservices.HTTPFactory;
import ucar.httpservices.HTTPMethod;
import ucar.httpservices.HTTPSession;
import ucar.nc2.dataset.DatasetUrl;
import ucar.nc2.util.EscapeStrings;

import java.lang.invoke.MethodHandles;
import java.util.List;

public class TestMisc extends TdsUnitTestCommon {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  static {
    HTTPSession.TESTING = true;
  }

  //////////////////////////////////////////////////

  // Define the test sets

  int passcount = 0;
  int xfailcount = 0;
  int failcount = 0;
  boolean verbose = true;
  boolean pass = false;

  String datadir = null;
  String threddsroot = null;

  public TestMisc() {
    setTitle("HTTP Session tests");
  }

  static protected final String server = "http://" + TestOnLocalServer.server;

  static final String[] esinputs = {server + "/dts/test.01", server + "///xx/", server + "/<>^/`/",};
  static final String[] esoutputs = {server + "/dts/test.01", server + "///xx/", server + "/%3c%3e%5e/%60/",};

  @Test
  public void testEscapeStrings() throws Exception {
    pass = true;
    assert (esinputs.length == esoutputs.length);
    for (int i = 0; i < esinputs.length && pass; i++) {
      String result = EscapeStrings.escapeURL(esinputs[i]);
      System.err.printf("input= |%s|\n", esinputs[i]);
      System.err.printf("result=|%s|\n", result);
      System.err.printf("output=|%s|\n", esoutputs[i]);
      if (!result.equals(esoutputs[i]))
        pass = false;
      System.err.printf("input=%s output=%s pass=%s\n", esinputs[i], result, pass);
    }
    Assertions.assertTrue(pass, "TestMisc.testEscapeStrings");
  }

  @Test
  public void testUTF8Stream() throws Exception {
    pass = true;

    String catalogName = "http://" + TestOnLocalServer.server + "catalog.xml";

    try (HTTPMethod m = HTTPFactory.Get(catalogName)) {
      int statusCode = m.execute();
      System.err.printf("status = %d%n", statusCode);
      try {
        String content = m.getResponseAsString("ASCII");
        System.err.printf("cat = %s%n", content);
      } catch (Throwable t) {
        t.printStackTrace();
        assert false;
      }
    }

  }

  protected boolean protocheck(String path, String expected) {
    if (expected == null)
      expected = "";
    List<String> protocols = DatasetUrl.getProtocols(path);
    StringBuilder buf = new StringBuilder();
    for (String s : protocols) {
      buf.append(s);
      buf.append(":");
    }
    String result = buf.toString();
    boolean ok = expected.equals(result);
    System.err.printf("path=|%s| result=|%s| pass=%s\n", path, result, (ok ? "true" : "false"));
    System.err.flush();
    return ok;
  }

  @Test
  public void testGetProtocols() {
    String tag = "TestMisc.testGetProtocols";
    Assertions.assertTrue(protocheck("http://server/thredds/dodsC/", "http:"), tag);
    Assertions.assertTrue(
        protocheck("dods://" + TestOnLocalServer.server + "dodsC/grib/NCEP/NAM/CONUS_12km/best", "dods:"), tag);
    Assertions.assertTrue(protocheck("dap4://ucar.edu:8080/x/y/z", "dap4:"), tag);
    Assertions.assertTrue(protocheck("dap4:https://ucar.edu:8080/x/y/z", "dap4:https:"), tag);
    Assertions.assertTrue(protocheck("file:///x/y/z", "file:"), tag);
    Assertions.assertTrue(protocheck("file://c:/x/y/z", "file:"), tag);
    Assertions.assertTrue(protocheck("file:c:/x/y/z", "file:"), tag);
    Assertions.assertTrue(protocheck("file:/blah/blah/some_file_2014-04-13_16:00:00.nc.dds", "file:"), tag);
    Assertions.assertTrue(protocheck("/blah/blah/some_file_2014-04-13_16:00:00.nc.dds", ""), tag);
    Assertions.assertTrue(protocheck("c:/x/y/z", null), tag);
    Assertions.assertTrue(protocheck("x::a/y/z", null), tag);
    Assertions.assertTrue(protocheck("x::/y/z", null), tag);
    Assertions.assertTrue(protocheck("::/y/z", ""), tag);
    Assertions.assertTrue(protocheck("dap4:&/y/z", null), tag);
    Assertions.assertTrue(protocheck("file:x/z::a", "file:"), tag);
    Assertions.assertTrue(protocheck("x/z::a", null), tag);
  }

  @Test
  public void testByteRange() {
    String file = "http://" + TestOnLocalServer.server + "fileServer/scanLocal/testData.nc";
    try {
      try (HTTPMethod m = HTTPFactory.Get(file)) {
        m.setRange(0, 9);
        int statusCode = m.execute();
        System.err.printf("status = %d%n", statusCode);
        Assertions.assertTrue(statusCode == 206, "Unexpected return code: " + statusCode);
        byte[] result = m.getResponseAsBytes();
        Assertions.assertTrue(result.length == 10, "Wrong size result");
      }
    } catch (Exception e) {
    }
  }

  /**
   * Test that a large number of open/close does not lose connections.
   * This test uses a single HTTPSession.
   */

  static String CLOSEFILE = "http://" + TestOnLocalServer.server + "fileServer/scanLocal/testData.nc";
  // "http://rdavm.ucar.edu:8443/thredds/admin/collection/trigger?trigger=never&collection=ds083.2_Grib1";

  @Test
  public void testClosing1() throws HTTPException {
    try (HTTPSession s = HTTPFactory.newSession(CLOSEFILE)) {
      for (int i = 0; i < 500; i++) {
        HTTPMethod m = HTTPFactory.Head(s);
        int statusCode = m.execute();
        Assertions.assertTrue(statusCode == 200, "Unexpected return code: " + statusCode);
        m.close();
      }
    }
  }

  /**
   * Test that a large number of open/close does not lose connections;
   * check for null response.
   * This test uses an implicit HTTPSession.
   */

  @Test
  public void testClosing2() throws HTTPException {
    // Set max # of connections
    HTTPSession.setGlobalMaxConnections(201);
    for (int i = 0; i < 200; i++) {
      HTTPMethod m = HTTPFactory.Get(CLOSEFILE);
      HttpResponse res = null;
      try {
        res = m.executeRaw();
      } catch (HTTPException e) {
        if (e.getCause() instanceof ConnectionPoolTimeoutException) {
          System.err.println("TestMisc: timeout: " + i);
        } else
          throw e;
      }
      Assertions.assertFalse(res == null, "Null response");
      m.close();
    }
  }
}


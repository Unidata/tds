/*
 * Copyright (c) 2024-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.radar;

import jakarta.servlet.http.HttpServletResponse;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.filter.Filters;
import org.jdom2.xpath.XPathExpression;
import org.jdom2.xpath.XPathFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import thredds.test.util.TestOnLocalServer;
import thredds.util.xml.XmlUtil;
import ucar.unidata.util.test.category.NeedsCdmUnitTest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static com.google.common.truth.Truth.assertThat;

@NeedsCdmUnitTest
public class TestRadarServerQuery {
  private static final Namespace NS =
      Namespace.getNamespace("ns", "http://www.unidata.ucar.edu/namespaces/thredds/InvCatalog/v1.0");

  public static List<String> getTestParameters() {
    return Arrays.asList("", "s3/");
  }

  private static String l2Url(String datasetPathPrefix) {
    return "/radarServer/" + datasetPathPrefix + "nexrad/level2/IDD";
  }

  private static String l3Url(String datasetPathPrefix) {
    return "/radarServer/" + datasetPathPrefix + "nexrad/level3/IDD";
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnAllDatasetsForStation(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?stn=KDGX&temporal=all";
    verifyNumberOfDatasets(endpoint, 3);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnZeroDatasetsForNonOverlappingTimeRange(String datasetPathPrefix)
      throws IOException, JDOMException {
    String endpoint =
        l2Url(datasetPathPrefix) + "?stn=KDGX&time_start=2000-01-01T12:00:00&time_end=2001-01-01T12:00:00";
    verifyNumberOfDatasets(endpoint, 0);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnOneDatasetForOverlappingTimeRange(String datasetPathPrefix)
      throws IOException, JDOMException {
    String endpoint =
        l2Url(datasetPathPrefix) + "?stn=KDGX&time_start=2014-06-02T23:52:00&time_end=2014-06-02T23:53:00";
    verifyNumberOfDatasets(endpoint, 1);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnOneDatasetForOverlappingTimeDuration(String datasetPathPrefix)
      throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?stn=KDGX&time_start=2014-06-02T23:52:00&time_duration=PT1M";
    verifyNumberOfDatasets(endpoint, 1);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnOneDatasetForTime(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?stn=KDGX&time=2014-06-02T23:52:00";
    verifyNumberOfDatasets(endpoint, 1);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnZeroDatasetsForNonExistentStation(String datasetPathPrefix)
      throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?stn=ABCD&temporal=all";
    verifyNumberOfDatasets(endpoint, 0);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnErrorForNonOverlappingBox(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?north=10&south=0&west=-100&east=-80&temporal=all";
    byte[] result = TestOnLocalServer.getContent(TestOnLocalServer.withHttpPath(endpoint), HttpServletResponse.SC_OK,
        "text/plain;charset=iso-8859-1");
    assertThat(new String(result, StandardCharsets.UTF_8)).isEqualTo("No stations found for specified coordinates.");
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnAllDatasetsForOverlappingBox(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?north=50&south=30&west=-100&east=-80&temporal=all";
    verifyNumberOfDatasets(endpoint, 3);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnAllDatasetsForLonLat(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l2Url(datasetPathPrefix) + "?latitude=30&longitude=-90&temporal=all";
    verifyNumberOfDatasets(endpoint, 3);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnAllLevel3Datasets(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l3Url(datasetPathPrefix) + "?temporal=all&var=N0R&stn=UDX";
    verifyNumberOfDatasets(endpoint, 329);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnErrorWithoutVar(String datasetPathPrefix) throws IOException, JDOMException {
    String endpoint = l3Url(datasetPathPrefix) + "?temporal=all&stn=UDX";
    byte[] result = TestOnLocalServer.getContent(TestOnLocalServer.withHttpPath(endpoint), HttpServletResponse.SC_OK,
        "text/plain;charset=iso-8859-1");
    assertThat(new String(result, StandardCharsets.UTF_8)).isEqualTo("One or more variables required.");
  }

  private static void verifyNumberOfDatasets(String endpoint, int expectedNumber) throws IOException, JDOMException {
    byte[] result = TestOnLocalServer.getContent(TestOnLocalServer.withHttpPath(endpoint), HttpServletResponse.SC_OK,
        "application/xml");

    Document doc = XmlUtil.getStringResponseAsDoc(result);

    XPathExpression<Element> xpathDoc = XPathFactory.instance()
        .compile("ns:catalog/ns:dataset/ns:metadata/ns:documentation", Filters.element(), null, NS);
    Element documentation = xpathDoc.evaluateFirst(doc);
    assertThat(documentation.getTextTrim()).isEqualTo(expectedNumber + " datasets found for query");

    XPathExpression<Element> xpathDatasets =
        XPathFactory.instance().compile("ns:catalog/ns:dataset/ns:dataset", Filters.element(), null, NS);
    List<Element> datasets = xpathDatasets.evaluate(doc);
    assertThat(datasets.size()).isEqualTo(expectedNumber);
  }
}

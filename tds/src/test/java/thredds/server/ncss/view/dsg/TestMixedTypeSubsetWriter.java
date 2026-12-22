/*
 * Copyright (c) 2022-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.ncss.view.dsg;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import thredds.server.ncss.format.SupportedFormat;
import ucar.nc2.ft.FeatureDatasetPoint;
import ucar.nc2.ft2.coverage.CoverageCollection;
import ucar.nc2.ft2.coverage.CoverageDatasetFactory;
import ucar.nc2.ft2.coverage.SubsetParams;
import ucar.nc2.ft2.coverage.writer.CoverageAsPoint;
import ucar.unidata.geoloc.LatLonPoint;

import java.io.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TestMixedTypeSubsetWriter {
  @TempDir
  public File tempFolder;

  public static List<Object[]> getTestParameters() {
    return Arrays.asList(
        new Object[][] {{SupportedFormat.CSV_FILE, "outputAll.csv"}, {SupportedFormat.XML_FILE, "outputAll.xml"},});
  }

  private static SubsetParams subsetParams;
  private static FeatureDatasetPoint fdPoint;

  @BeforeEach
  public void setUp() throws IOException {
    CoverageCollection gds = CoverageDatasetFactory.open("src/test/content/thredds/public/testdata/testGridAsPoint.nc")
        .getCoverageCollections().get(0);

    final double lat = 3.0;
    final double lon = 5.0;
    final LatLonPoint latlon = LatLonPoint.create(lat, lon);
    List<String> varNames = new ArrayList<>();
    // y, x
    varNames.add("2D");
    // z, y, x
    varNames.add("3D");
    varNames.add("full3");
    // t, y, x
    varNames.add("T1noZ");
    // t, z, y, x
    varNames.add("4D");
    varNames.add("full4");

    subsetParams = new SubsetParams();
    subsetParams.setVariables(varNames);
    subsetParams.setLatLonPoint(latlon);
    fdPoint = new CoverageAsPoint(gds, varNames, subsetParams).asFeatureDatasetPoint();
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void testMixedPointTypeWithCoverageAsPoint(SupportedFormat format, String expectedResultResource)
      throws Exception {
    File expectedResultFile = new File(
        getClass().getResource("any_point/" + format.name().toLowerCase() + "/" + expectedResultResource).toURI());
    File actualResultFile = File.createTempFile("temp", null, tempFolder);

    try (OutputStream outFileStream = new BufferedOutputStream(new FileOutputStream(actualResultFile))) {
      DsgSubsetWriter subsetWriterFile =
          DsgSubsetWriterFactory.newInstance(fdPoint, subsetParams, null, outFileStream, format);
      subsetWriterFile.write();
    }
    Assertions.assertTrue(DsgSubsetTestUtils.compareText(expectedResultFile, actualResultFile),
        String.format("Files differed:\n\texpected: %s\n\tactual: %s", expectedResultFile, actualResultFile));
  }
}

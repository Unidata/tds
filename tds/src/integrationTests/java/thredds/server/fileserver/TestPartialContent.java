/*
 * Copyright (c) 2022-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.fileserver;

import static com.google.common.truth.Truth.assertThat;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import thredds.test.util.TestOnLocalServer;
import thredds.util.ContentType;

public class TestPartialContent {
  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  static public List<long[]> getTestParameters() {
    final List<long[]> result = new ArrayList<>();

    result.add(new long[] {0, 0});
    result.add(new long[] {0, 1});
    result.add(new long[] {42, 1000});
    result.add(new long[] {0, 1000000000});

    return result;
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnPartialContent(long[] byteRange) {
    final String path = "fileServer/scanLocal/mydata1.nc";
    final long maxSize = 66832;
    final String contentType = ContentType.netcdf.toString();
    checkPartialContent(path, maxSize, contentType, byteRange);
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}")
  @MethodSource("getTestParameters")
  public void shouldReturnPartialContentOfZip(long[] byteRange) {
    final String path = "fileServer/scanLocal/twoFiles.zip";
    final long maxSize = 667;
    final String contentType = "application/zip";
    checkPartialContent(path, maxSize, contentType, byteRange);
  }

  private void checkPartialContent(String path, long maxSize, String contentType, long[] byteRange) {
    final String endpoint = TestOnLocalServer.withHttpPath(path);

    final byte[] content = TestOnLocalServer.getContent(null, endpoint,
        new int[] {HttpServletResponse.SC_PARTIAL_CONTENT}, contentType, byteRange);
    assertThat(content).isNotNull();

    final long expectedLength = Math.min(byteRange[1] - byteRange[0] + 1, maxSize - byteRange[0]);
    assertThat(content.length).isEqualTo(expectedLength);
  }
}

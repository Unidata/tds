/*
 * Copyright (c) 2023-2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import static com.google.common.truth.Truth.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

public class TestDataRoot {

  public static List<Object[]> getTestParameters() {
    return Arrays.asList(
        // Negative cases
        new Object[] {"notAMatchingRoot/file.txt", "root", "/file/path/", false, null},

        // Local files
        new Object[] {"root/file.txt", "root", "/file/path/", false, "/file/path/file.txt"},
        new Object[] {"root/subDir/file.txt", "root", "/file/path/", false, "/file/path/subDir/file.txt"},
        new Object[] {"root/file.txt", "root", "/path/", false, "/path/file.txt"},
        new Object[] {"root/file.txt", "root", "/path", false, "/path/file.txt"},
        new Object[] {"/root/file.txt", "root", "/path/", false, "/path/file.txt"},

        // Feature collections
        new Object[] {"root/file.txt", "root", "/path/", true, "/path/file.txt"},
        new Object[] {"root/files/file.txt", "root", "/path/", true, "/path/file.txt"},

        // S3
        new Object[] {"/root/foo/", "root", "cdms3:bucket", false, "cdms3:bucket?foo/"},
        new Object[] {"root/foo", "root", "cdms3:bucket", false, "cdms3:bucket?foo"},
        new Object[] {"root/foo", "root", "cdms3:bucket?key/", false, "cdms3:bucket?key/foo"},
        new Object[] {"root/foo", "root", "cdms3:bucket?key", false, "cdms3:bucket?keyfoo"},
        new Object[] {"root/foo", "root", "cdms3:bucket#delimiter=/", false, "cdms3:bucket?foo#delimiter=/"},
        new Object[] {"root/foo", "root", "cdms3:bucket?key/#delimiter=/", false, "cdms3:bucket?key/foo#delimiter=/"},
        new Object[] {"root/foo", "root", "cdms3:bucket?key#delimiter=/", false, "cdms3:bucket?key/foo#delimiter=/"});
  }

  @ParameterizedTest(name = "{displayName} [{index}] {0}, {1}, {2}, {3}")
  @MethodSource("getTestParameters")
  public void shouldGetFileLocation(String requestPath, String rootPath, String rootLocation,
      boolean isFeatureCollection, String expectedFileLocation) {
    final String location =
        DataRoot.getFileLocationFromRequestPath(requestPath, rootPath, rootLocation, isFeatureCollection);
    assertThat(location).isEqualTo(expectedFileLocation);
  }
}

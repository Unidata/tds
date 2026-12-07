/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.server.catalog;

import javax.annotation.Nullable;

/**
 * The canonical form of a dataset path, used as the identity of a dataset when deciding whether a request for it is
 * allowed (restrictAccess, NcML, declared services).
 * <br>
 * The same dataset can be spelled several ways in a request, for example with a trailing slash or a doubled slash,
 * and the file lookup treats those spellings as the same file. Anything that looks up a dataset by its path must
 * therefore use the same form, both when the configuration catalogs are tracked and when a request is checked.
 */
public final class DatasetPaths {

  private DatasetPaths() {}

  /**
   * The canonical form of a dataset path:
   * <ul>
   * <li>leading and trailing slashes are removed,</li>
   * <li>runs of slashes are collapsed to one,</li>
   * <li>letter case and percent escapes are left as they are.</li>
   * </ul>
   * A path containing a {@code .} or {@code ..} segment, or a backslash, is rejected: there is no single dataset it
   * names.
   *
   * @param path a request path or a catalog urlPath, may be null
   * @return the canonical path, or null if path is null
   * @throws IllegalArgumentException if the path contains a dot segment or a backslash
   */
  @Nullable
  public static String canonical(@Nullable String path) {
    if (path == null)
      return null;
    if (path.indexOf('\\') >= 0)
      throw new IllegalArgumentException("dataset path cannot contain '\\'");

    final StringBuilder sb = new StringBuilder(path.length());
    int start = 0;
    final int len = path.length();
    while (start <= len) {
      int end = path.indexOf('/', start);
      if (end < 0)
        end = len;
      if (end > start) {
        final String segment = path.substring(start, end);
        if (segment.equals(".") || segment.equals(".."))
          throw new IllegalArgumentException("dataset path cannot contain '.' or '..' segments");
        if (sb.length() > 0)
          sb.append('/');
        sb.append(segment);
      }
      start = end + 1;
    }
    return sb.length() == len ? path : sb.toString();
  }
}

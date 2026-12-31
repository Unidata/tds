/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet.restrict;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;

/**
 * Finds the range in a list that contains an address.
 * <p>
 * The ranges are grouped by address family and prefix length. Each group holds its network numbers in a sorted array,
 * so a lookup masks the address once per group and binary searches it. The cost is about one binary search per
 * distinct prefix length, and a lookup allocates nothing. When more than one range contains the address, the one
 * listed first is found, the same as scanning the list in order.
 * <p>
 * Immutable and safe to share between threads.
 */
final class CidrMatcher {
  private final List<CidrRange> ranges;
  private final Group[] ipv4Groups;
  private final Group[] ipv6Groups;

  /**
   * @param ranges the ranges, in the order they are listed, without duplicates
   */
  CidrMatcher(List<CidrRange> ranges) {
    this.ranges = List.copyOf(ranges);
    this.ipv4Groups = groups(this.ranges, true);
    this.ipv6Groups = groups(this.ranges, false);
  }

  /**
   * The first listed range that contains an address.
   *
   * @param address the address bytes: 4 for IPv4, 16 for IPv6
   * @return the range, or null if none contains the address, or it has another length
   */
  @Nullable
  CidrRange find(byte[] address) {
    Group[] groups;
    long high;
    long low;
    if (address.length == 4) {
      groups = ipv4Groups;
      high = toLong(address, 0, 4);
      low = 0;
    } else if (address.length == 16) {
      groups = ipv6Groups;
      high = toLong(address, 0, 8);
      low = toLong(address, 8, 8);
    } else {
      return null;
    }

    int best = Integer.MAX_VALUE;
    for (Group group : groups) {
      int order = group.find(high & group.highMask, low & group.lowMask);
      if (order < best)
        best = order;
    }
    return best == Integer.MAX_VALUE ? null : ranges.get(best);
  }

  private static Group[] groups(List<CidrRange> ranges, boolean ipv4) {
    // list positions of the ranges of this family, by prefix length
    Map<Integer, List<Integer>> byPrefix = new TreeMap<>();
    for (int i = 0; i < ranges.size(); i++) {
      CidrRange range = ranges.get(i);
      if (range.isIpv4() == ipv4)
        byPrefix.computeIfAbsent(range.getPrefixLength(), p -> new ArrayList<>()).add(i);
    }
    List<Group> groups = new ArrayList<>();
    byPrefix.forEach((prefix, positions) -> groups.add(new Group(ranges, positions, prefix, ipv4)));
    return groups.toArray(new Group[0]);
  }

  /** The ranges of one family and prefix length. */
  private static final class Group {
    private final long highMask;
    private final long lowMask;
    // network numbers sorted by (high, low); order[i] is the list position of the range at i
    private final long[] high;
    private final long[] low;
    private final int[] order;

    Group(List<CidrRange> ranges, List<Integer> positions, int prefix, boolean ipv4) {
      if (ipv4) {
        highMask = mask(prefix, 32);
        lowMask = 0;
      } else {
        highMask = mask(Math.min(prefix, 64), 64);
        lowMask = mask(Math.max(prefix - 64, 0), 64);
      }

      int n = positions.size();
      long[][] keys = new long[n][];
      for (int i = 0; i < n; i++) {
        int position = positions.get(i);
        byte[] network = ranges.get(position).networkBytes();
        long h = ipv4 ? toLong(network, 0, 4) : toLong(network, 0, 8);
        long l = ipv4 ? 0 : toLong(network, 8, 8);
        keys[i] = new long[] {h, l, position};
      }
      Arrays.sort(keys,
          Comparator.<long[]>comparingLong(k -> k[0]).thenComparingLong(k -> k[1]).thenComparingLong(k -> k[2]));

      high = new long[n];
      low = new long[n];
      order = new int[n];
      for (int i = 0; i < n; i++) {
        high[i] = keys[i][0];
        low[i] = keys[i][1];
        order[i] = (int) keys[i][2];
      }
    }

    /** The list position of the range with this network number, or Integer.MAX_VALUE if there is none. */
    int find(long h, long l) {
      int lo = 0;
      int hi = high.length - 1;
      while (lo <= hi) {
        int mid = (lo + hi) >>> 1;
        int c = Long.compare(high[mid], h);
        if (c == 0)
          c = Long.compare(low[mid], l);
        if (c < 0)
          lo = mid + 1;
        else if (c > 0)
          hi = mid - 1;
        else
          return order[mid];
      }
      return Integer.MAX_VALUE;
    }
  }

  /** A mask of the top bits of a field of width bits (32 or 64), held in the low bits of a long. */
  private static long mask(int bits, int width) {
    if (bits == 0)
      return 0;
    long ones = width == 64 ? -1L : (1L << width) - 1;
    return (-1L << (width - bits)) & ones;
  }

  /** Big-endian bytes as an unsigned number; length is 4 or 8. */
  private static long toLong(byte[] bytes, int offset, int length) {
    long value = 0;
    for (int i = 0; i < length; i++)
      value = (value << 8) | (bytes[offset + i] & 0xFF);
    return value;
  }
}

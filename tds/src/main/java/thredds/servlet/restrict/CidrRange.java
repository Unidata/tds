/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet.restrict;

import com.google.common.net.InetAddresses;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.Arrays;

/**
 * An immutable block of IP addresses, written in CIDR notation, such as {@code 10.20.0.0/16} or
 * {@code 2001:db8:42::/48}.
 * <p>
 * Parsing is strict, because these ranges grant access:
 * <ul>
 * <li>Only IP address literals are accepted. Host names are refused, and no DNS lookup is ever made.</li>
 * <li>The prefix length is required, and must fit the address family.</li>
 * <li>The host bits must be zero. {@code 10.1.2.3/8} is refused rather than silently read as {@code 10.0.0.0/8},
 * because it is almost always a typo.</li>
 * <li>IPv6 zone ids ({@code fe80::1%eth0}) and IPv4-mapped IPv6 ranges ({@code ::ffff:10.0.0.0/104}) are refused.
 * Write the IPv4 range instead: an IPv4-mapped client address matches it.</li>
 * </ul>
 * Addresses only match a range of the same family. 6to4 and Teredo addresses are not unwrapped, because the client
 * chooses the IPv4 address embedded in them.
 *
 * @see TrustedNetworks
 */
public final class CidrRange {
  private final byte[] network;
  private final int prefixLength;

  private CidrRange(byte[] network, int prefixLength) {
    this.network = network;
    this.prefixLength = prefixLength;
  }

  /**
   * Parse a range in strict CIDR notation.
   *
   * @param text such as {@code 192.168.50.0/24}
   * @return the range
   * @throws IllegalArgumentException if text is not a valid CIDR range
   */
  public static CidrRange parse(String text) {
    if (text == null || text.isEmpty())
      throw new IllegalArgumentException("empty network");

    // validation
    int slash = text.indexOf('/');
    if (slash < 0)
      throw new IllegalArgumentException("'" + text + "' has no prefix length (expected address/length)");
    if (text.indexOf('/', slash + 1) >= 0)
      throw new IllegalArgumentException("'" + text + "' has more than one '/'");

    String addressPart = text.substring(0, slash);
    String prefixPart = text.substring(slash + 1);

    if (addressPart.indexOf('%') >= 0)
      throw new IllegalArgumentException("'" + text + "' has an IPv6 zone id, which is not allowed");
    // isInetAddress and forString accept literals only, and never resolve a host name
    if (!InetAddresses.isInetAddress(addressPart))
      throw new IllegalArgumentException(
          "'" + addressPart + "' is not an IP address literal (host names are not allowed)");
    InetAddress address = InetAddresses.forString(addressPart);
    boolean ipv4 = address instanceof Inet4Address;
    if (ipv4 && addressPart.indexOf(':') >= 0)
      throw new IllegalArgumentException(
          "'" + text + "' is an IPv4-mapped IPv6 range, which is not allowed; write the IPv4 range instead");

    if (prefixPart.isEmpty() || !prefixPart.chars().allMatch(c -> c >= '0' && c <= '9') || prefixPart.length() > 3)
      throw new IllegalArgumentException("'" + text + "' has an invalid prefix length '" + prefixPart + "'");
    int prefix = Integer.parseInt(prefixPart);
    int maxPrefix = ipv4 ? 32 : 128;
    if (prefix > maxPrefix)
      throw new IllegalArgumentException("'" + text + "' has a prefix length greater than " + maxPrefix + " for an "
          + (ipv4 ? "IPv4" : "IPv6") + " address");

    byte[] bytes = address.getAddress();
    if (!hostBitsAreZero(bytes, prefix))
      throw new IllegalArgumentException(
          "'" + text + "' has host bits set; did you mean " + format(mask(bytes, prefix), prefix) + "?");

    return new CidrRange(bytes, prefix);
  }

  /**
   * Check if range contain the address. An address of the other family never matches.
   *
   * @param address the address to test; null never matches
   * @return true if the address is in this range
   */
  public boolean contains(InetAddress address) {
    if (address == null)
      return false;
    byte[] bytes = address.getAddress();
    if (bytes.length != network.length)
      return false;
    return prefixEquals(bytes, network, prefixLength);
  }

  /**
   * Check if range overlaps with another.
   *
   * @param other another range
   * @return true if they overlap
   */
  public boolean overlaps(CidrRange other) {
    if (other.network.length != network.length)
      return false;
    int shorter = Math.min(prefixLength, other.prefixLength);
    return prefixEquals(network, other.network, shorter);
  }

  byte[] networkBytes() {
    return network.clone();
  }

  public boolean isIpv4() {
    return network.length == 4;
  }

  public int getPrefixLength() {
    return prefixLength;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o)
      return true;
    if (!(o instanceof CidrRange other))
      return false;
    return prefixLength == other.prefixLength && Arrays.equals(network, other.network);
  }

  @Override
  public int hashCode() {
    return 31 * Arrays.hashCode(network) + prefixLength;
  }

  /** The range in canonical CIDR notation, for example {@code 2001:db8:42::/48}. */
  @Override
  public String toString() {
    return format(network, prefixLength);
  }

  private static String format(byte[] bytes, int prefix) {
    try {
      return InetAddresses.toAddrString(InetAddress.getByAddress(bytes)) + "/" + prefix;
    } catch (java.net.UnknownHostException e) {
      throw new IllegalStateException(e); // only thrown for an illegal length, which should not happen at this point
    }
  }

  private static byte[] mask(byte[] bytes, int prefix) {
    byte[] result = new byte[bytes.length];
    int fullBytes = prefix / 8;
    System.arraycopy(bytes, 0, result, 0, fullBytes);
    int remainingBits = prefix % 8;
    if (remainingBits > 0)
      result[fullBytes] = (byte) (bytes[fullBytes] & (0xFF << (8 - remainingBits)));
    return result;
  }

  private static boolean hostBitsAreZero(byte[] bytes, int prefix) {
    int fullBytes = prefix / 8;
    int remainingBits = prefix % 8;
    if (remainingBits > 0 && (bytes[fullBytes] & (0xFF >>> remainingBits)) != 0)
      return false;
    for (int i = fullBytes + (remainingBits > 0 ? 1 : 0); i < bytes.length; i++) {
      if (bytes[i] != 0)
        return false;
    }
    return true;
  }

  /** Do two addresses of the same length agree in their first prefix bits? */
  private static boolean prefixEquals(byte[] a, byte[] b, int prefix) {
    int fullBytes = prefix / 8;
    for (int i = 0; i < fullBytes; i++) {
      if (a[i] != b[i])
        return false;
    }
    int remainingBits = prefix % 8;
    if (remainingBits == 0)
      return true;
    int mask = 0xFF << (8 - remainingBits);
    return ((a[fullBytes] ^ b[fullBytes]) & mask) == 0;
  }
}

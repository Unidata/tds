/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet.restrict;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.common.net.InetAddresses;
import java.net.InetAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class TestCidrRange {

  private static InetAddress ip(String literal) {
    return InetAddresses.forString(literal);
  }

  @Test
  public void ipv4Boundaries() {
    CidrRange range = CidrRange.parse("10.20.0.0/16");
    assertThat(range.contains(ip("10.20.0.0"))).isTrue();
    assertThat(range.contains(ip("10.20.255.255"))).isTrue();
    assertThat(range.contains(ip("10.19.255.255"))).isFalse();
    assertThat(range.contains(ip("10.21.0.0"))).isFalse();
  }

  @Test
  public void ipv4PrefixNotOnByteBoundary() {
    CidrRange range = CidrRange.parse("192.168.50.64/26");
    assertThat(range.contains(ip("192.168.50.63"))).isFalse();
    assertThat(range.contains(ip("192.168.50.64"))).isTrue();
    assertThat(range.contains(ip("192.168.50.127"))).isTrue();
    assertThat(range.contains(ip("192.168.50.128"))).isFalse();
  }

  @Test
  public void ipv6Boundaries() {
    CidrRange range = CidrRange.parse("2001:db8:42::/48");
    assertThat(range.contains(ip("2001:db8:42::"))).isTrue();
    assertThat(range.contains(ip("2001:db8:42:ffff:ffff:ffff:ffff:ffff"))).isTrue();
    assertThat(range.contains(ip("2001:db8:41:ffff:ffff:ffff:ffff:ffff"))).isFalse();
    assertThat(range.contains(ip("2001:db8:43::"))).isFalse();
  }

  @Test
  public void singleHosts() {
    CidrRange v4 = CidrRange.parse("192.0.2.7/32");
    assertThat(v4.contains(ip("192.0.2.7"))).isTrue();
    assertThat(v4.contains(ip("192.0.2.6"))).isFalse();
    assertThat(v4.contains(ip("192.0.2.8"))).isFalse();

    CidrRange v6 = CidrRange.parse("2001:db8::7/128");
    assertThat(v6.contains(ip("2001:db8::7"))).isTrue();
    assertThat(v6.contains(ip("2001:db8::6"))).isFalse();
    assertThat(v6.contains(ip("2001:db8::8"))).isFalse();
  }

  @Test
  public void ipv4MappedClientAddressMatchesIpv4Range() {
    CidrRange range = CidrRange.parse("10.20.0.0/16");
    assertThat(range.contains(ip("::ffff:10.20.1.2"))).isTrue();
    assertThat(range.contains(ip("::ffff:10.21.1.2"))).isFalse();
  }

  @Test
  public void familiesNeverCrossMatch() {
    assertThat(CidrRange.parse("0.0.0.0/0").contains(ip("::"))).isFalse();
    assertThat(CidrRange.parse("::/0").contains(ip("10.0.0.1"))).isFalse();
    // 6to4 and Teredo addresses embed an IPv4 address the client chooses; they must not match IPv4 ranges
    assertThat(CidrRange.parse("10.0.0.0/8").contains(ip("2002:a00:1::"))).isFalse();
    assertThat(CidrRange.parse("10.0.0.0/8").contains(ip("2001:0:4136:e378:8000:63bf:f5ff:fffe"))).isFalse();
  }

  @Test
  public void nullNeverMatches() {
    assertThat(CidrRange.parse("10.0.0.0/8").contains(null)).isFalse();
  }

  @Test
  public void overlaps() {
    CidrRange wide = CidrRange.parse("10.0.0.0/8");
    CidrRange narrow = CidrRange.parse("10.20.0.0/16");
    CidrRange other = CidrRange.parse("192.168.0.0/16");
    assertThat(wide.overlaps(narrow)).isTrue();
    assertThat(narrow.overlaps(wide)).isTrue();
    assertThat(wide.overlaps(other)).isFalse();
    assertThat(wide.overlaps(CidrRange.parse("::/0"))).isFalse();
  }

  @Test
  public void canonicalForm() {
    assertThat(CidrRange.parse("2001:0db8:0042:0000::/48").toString()).isEqualTo("2001:db8:42::/48");
    assertThat(CidrRange.parse("10.20.0.0/16").toString()).isEqualTo("10.20.0.0/16");
    assertThat(CidrRange.parse("2001:db8:42::/48")).isEqualTo(CidrRange.parse("2001:0db8:42:0::/48"));
    assertThat(CidrRange.parse("10.20.0.0/16").isIpv4()).isTrue();
    assertThat(CidrRange.parse("10.20.0.0/16").getPrefixLength()).isEqualTo(16);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "10.0.0.0", // no prefix
      "10.0.0.0/", "10.0.0.0/-1", "10.0.0.0/+8", "10.0.0.0/ 8", "10.0.0.0/8 ", " 10.0.0.0/8", "10.0.0.0/33",
      "10.0.0.0/0008", "10.0.0.0/8/8", "2001:db8::/129", "10.1.2.3/8", // host bits set
      "2001:db8::1/64", // host bits set
      "fe80::%eth0/64", // zone id
      "::ffff:10.0.0.0/104", // IPv4-mapped range
      "localhost/32", "example.invalid/24", // host names are never resolved
      "10.0.0/24", "010.0.0.0/8", "10.0.0.0/8x", "x10.0.0.0/8"})
  public void rejectsInvalid(String text) {
    assertThrows(IllegalArgumentException.class, () -> CidrRange.parse(text));
  }

  @Test
  public void rejectsNull() {
    assertThrows(IllegalArgumentException.class, () -> CidrRange.parse(null));
  }

  @Test
  public void hostBitsMessageSuggestsTheNetwork() {
    IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> CidrRange.parse("10.1.2.3/8"));
    assertThat(e.getMessage()).contains("10.0.0.0/8");
  }
}

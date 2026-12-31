/*
 * Copyright (c) 2026 University Corporation for Atmospheric Research/Unidata
 * See LICENSE for license information.
 */

package thredds.servlet.restrict;

import static com.google.common.truth.Truth.assertThat;

import com.google.common.net.InetAddresses;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

public class TestCidrMatcher {

  private static byte[] ip(String literal) {
    return InetAddresses.forString(literal).getAddress();
  }

  private static CidrMatcher matcher(String... ranges) {
    List<CidrRange> list = new ArrayList<>();
    for (String range : ranges)
      list.add(CidrRange.parse(range));
    return new CidrMatcher(list);
  }

  // What a scan of the list in order finds (the reference the matcher must agree with).
  private static CidrRange scan(List<CidrRange> ranges, byte[] address) throws UnknownHostException {
    InetAddress inet = InetAddress.getByAddress(address);
    for (CidrRange range : ranges) {
      if (range.contains(inet))
        return range;
    }
    return null;
  }

  @Test
  public void findsContainingRange() {
    CidrMatcher m = matcher("10.20.0.0/16", "192.168.50.64/26", "2001:db8:42::/48", "2001:db8::7/128");
    assertThat(m.find(ip("10.20.255.255"))).isEqualTo(CidrRange.parse("10.20.0.0/16"));
    assertThat(m.find(ip("10.21.0.0"))).isNull();
    assertThat(m.find(ip("192.168.50.64"))).isEqualTo(CidrRange.parse("192.168.50.64/26"));
    assertThat(m.find(ip("192.168.50.128"))).isNull();
    assertThat(m.find(ip("2001:db8:42:ffff::1"))).isEqualTo(CidrRange.parse("2001:db8:42::/48"));
    assertThat(m.find(ip("2001:db8::7"))).isEqualTo(CidrRange.parse("2001:db8::7/128"));
    assertThat(m.find(ip("2001:db8::8"))).isNull();
  }

  @Test
  public void firstListedRangeWins() {
    assertThat(matcher("10.20.0.0/16", "10.20.1.0/24").find(ip("10.20.1.5")))
        .isEqualTo(CidrRange.parse("10.20.0.0/16"));
    assertThat(matcher("10.20.1.0/24", "10.20.0.0/16").find(ip("10.20.1.5")))
        .isEqualTo(CidrRange.parse("10.20.1.0/24"));
    assertThat(matcher("10.20.1.0/24", "10.20.0.0/16").find(ip("10.20.2.5")))
        .isEqualTo(CidrRange.parse("10.20.0.0/16"));
  }

  @Test
  public void familiesDoNotMix() {
    CidrMatcher m = matcher("0.0.0.0/0", "::/0");
    assertThat(m.find(ip("10.0.0.1"))).isEqualTo(CidrRange.parse("0.0.0.0/0"));
    assertThat(m.find(ip("2001:db8::1"))).isEqualTo(CidrRange.parse("::/0"));
    assertThat(matcher("0.0.0.0/0").find(ip("::"))).isNull();
    assertThat(matcher("::/0").find(ip("10.0.0.1"))).isNull();
    assertThat(matcher("10.0.0.0/8").find(new byte[5])).isNull();
  }

  @Test
  public void mappedIpv4AddressMatchesIpv4Range() {
    // Guava parses an IPv4-mapped literal as an IPv4 address, as the request path does
    assertThat(matcher("10.20.0.0/16").find(ip("::ffff:10.20.1.2"))).isEqualTo(CidrRange.parse("10.20.0.0/16"));
  }

  @Test
  public void ipv6PrefixesAroundSixtyFourBits() {
    CidrMatcher m =
        matcher("2001:db8:1:2::/63", "2001:db8:1:4::/64", "2001:db8:1:5:8000::/65", "2001:db8:1:6:0:0:1:0/112");
    assertThat(m.find(ip("2001:db8:1:3:ffff::1"))).isEqualTo(CidrRange.parse("2001:db8:1:2::/63"));
    assertThat(m.find(ip("2001:db8:1:4:ffff::1"))).isEqualTo(CidrRange.parse("2001:db8:1:4::/64"));
    assertThat(m.find(ip("2001:db8:1:5:ffff::1"))).isEqualTo(CidrRange.parse("2001:db8:1:5:8000::/65"));
    assertThat(m.find(ip("2001:db8:1:5:7fff::1"))).isNull();
    assertThat(m.find(ip("2001:db8:1:6::1:ffff"))).isEqualTo(CidrRange.parse("2001:db8:1:6:0:0:1:0/112"));
    assertThat(m.find(ip("2001:db8:1:6::2:0"))).isNull();
  }

  @Test
  public void agreesWithScanOnRandomRanges() throws UnknownHostException {
    Random random = new Random(20261230);
    for (int round = 0; round < 50; round++) {
      Set<CidrRange> set = new LinkedHashSet<>();
      for (int i = 0; i < 200; i++)
        set.add(randomRange(random));
      List<CidrRange> ranges = new ArrayList<>(set);
      CidrMatcher m = new CidrMatcher(ranges);
      for (int i = 0; i < 500; i++) {
        // addresses near the listed networks, so that many fall inside one or more ranges
        CidrRange near = ranges.get(random.nextInt(ranges.size()));
        byte[] address = near.networkBytes();
        for (int b = random.nextInt(address.length + 1); b < address.length; b++)
          address[b] = (byte) random.nextInt(256);
        assertThat(m.find(address)).isEqualTo(scan(ranges, address));
      }
    }
  }

  private static CidrRange randomRange(Random random) throws UnknownHostException {
    boolean ipv4 = random.nextBoolean();
    byte[] bytes = new byte[ipv4 ? 4 : 16];
    // a small address space, so that ranges overlap
    bytes[0] = (byte) (ipv4 ? 10 : 0x20);
    for (int i = 1; i < bytes.length; i++)
      bytes[i] = (byte) (i < 3 ? random.nextInt(4) : random.nextInt(256));
    int max = ipv4 ? 32 : 128;
    int prefix = random.nextInt(max + 1);
    for (int bit = prefix; bit < max; bit++)
      bytes[bit / 8] &= (byte) ~(0x80 >>> (bit % 8));
    return CidrRange.parse(InetAddresses.toAddrString(InetAddress.getByAddress(bytes)) + "/" + prefix);
  }
}

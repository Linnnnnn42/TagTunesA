package io.github.linnnnnn42.tagtunesa.plugins

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Whether [address] is one on the internet, and not this phone or something in its own network
 * (a router, a NAS), which plugins have no business with.
 *
 * 198.18.0.0/15 counts as public, though it's reserved for benchmarks: proxy apps (Clash and its
 * kin) answer every name with an address from there, and would otherwise leave plugins no network.
 */
fun isPublicAddress(address: InetAddress): Boolean {
    if (address.isLoopbackAddress || address.isAnyLocalAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress
    ) {
        return false
    }
    val bytes = address.address.map { it.toInt() and 0xff }
    return when (address) {
        is Inet4Address -> isPublicIpv4(bytes)
        is Inet6Address -> isPublicIpv6(bytes)
        else -> false
    }
}

private fun isPublicIpv4(b: List<Int>): Boolean = when {
    b[0] == 0 || b[0] == 10 || b[0] == 127 || b[0] >= 224 -> false
    // Between a carrier and its customers, and in VPNs such as Tailscale
    b[0] == 100 && b[1] in 64..127 -> false
    b[0] == 169 && b[1] == 254 -> false
    b[0] == 172 && b[1] in 16..31 -> false
    b[0] == 192 && b[1] == 168 -> false
    b[0] == 192 && b[1] == 0 && b[2] == 0 -> false
    else -> true
}

private fun isPublicIpv6(b: List<Int>): Boolean = when {
    // An IPv4 address in IPv6 clothes: mapped (::ffff:a.b.c.d) or compatible (::a.b.c.d), ...
    b.take(10).all { it == 0 } -> isPublicIpv4(b.takeLast(4))
    // ... as mobile networks without IPv4 give it (NAT64, 64:ff9b::/96), or 6to4 (2002::/16)
    b[0] == 0 && b[1] == 0x64 && b[2] == 0xff && b[3] == 0x9b ->
        b.subList(4, 12).all { it == 0 } && isPublicIpv4(b.takeLast(4))

    b[0] == 0x20 && b[1] == 0x02 -> isPublicIpv4(b.subList(2, 6))
    // Unique local addresses (fc00::/7)
    b[0] and 0xfe == 0xfc -> false
    else -> true
}

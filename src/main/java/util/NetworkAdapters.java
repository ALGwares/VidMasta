package util;

import debug.Debug;
import java.io.File;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// The network adapters that BiglyBT's connections can be bound to, such as a VPN's. They're known by their display names, because Java's names for adapters
// on Windows (such as net5) can move to another adapter when adapters are added or removed.
public class NetworkAdapters {

  // Windows also lists every filter driver on every adapter, named after both and numbered (such as "Realtek PCIe GbE Family Controller-QoS Packet
  // Scheduler-0000")
  private static final Pattern FILTER_NUMBER = Pattern.compile("-\\d{4}+\\z");
  // A tunnel's name elsewhere than on Windows (such as utun4, tun0 or wg0): its kind, then its number
  private static final Pattern TUNNEL_NAME = Pattern.compile("(\\p{Alpha}++)\\d++");

  // The network adapters, mapped to the addresses of those that are connected. Adapters that aren't connected are there too, so that a VPN's adapter can be
  // chosen before the VPN first connects: those with a hardware address (such as a VPN's TAP adapter), and, on Windows, the VPN and dial-up connections in
  // the phonebooks, which Windows only makes adapters (named after the connection) while they're connected.
  public static Map<String, List<String>> list() {
    Map<String, List<String>> adapters = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
    List<NetworkInterface> networkInterfaces;
    try {
      networkInterfaces = networkInterfaces();
    } catch (Throwable e) { // Also an error, which Java 8 throws on Windows when listing the adapters fails (such as while they change)
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      networkInterfaces = Collections.emptyList();
    }
    List<String> names = new ArrayList<String>(networkInterfaces.size());
    for (NetworkInterface networkInterface : networkInterfaces) {
      String name = networkInterface.getDisplayName();
      if (name != null) {
        names.add(name.toLowerCase(Locale.ENGLISH));
      }
    }
    for (NetworkInterface adapter : networkInterfaces) {
      try {
        String name = adapter.getDisplayName();
        if (name == null || adapter.isLoopback() || isFilter(name, names)) {
          continue;
        }
        boolean isUp = adapter.isUp(), hasAddress = adapter.getInetAddresses().hasMoreElements();
        List<String> addresses = connectedAddresses(adapter, isUp);
        byte[] hardwareAddress = adapter.getHardwareAddress();
        // An adapter that's up without any address (such as one of Windows' WAN miniports) isn't one that connects
        if ((!addresses.isEmpty() || (hardwareAddress != null && hardwareAddress.length == 6 && (hasAddress || !isUp))) && (!adapters.containsKey(name)
                || adapters.get(name).isEmpty())) {
          adapters.put(name, addresses);
        }
      } catch (Throwable e) { // Also an error, which Java 8's isUp() and isPointToPoint() throw on Windows when Windows fails to list the adapters
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
    }
    if (Constant.WINDOWS) {
      for (String connection : phonebookConnections()) {
        if (!adapters.containsKey(connection)) {
          adapters.put(connection, Collections.<String>emptyList());
        }
      }
    }
    return adapters;
  }

  // The addresses of the network adapter with that display name, separated by semicolons (as BiglyBT's bind setting has them), or null if it isn't
  // connected. Elsewhere than on Windows, a display name is the system's name for the adapter, and a VPN's tunnel can get another number each time it
  // connects (utun4 on a Mac can be utun5 next time). So if that name isn't connected, the one connected tunnel of the same kind (the same name but for
  // its number, and no hardware address, unlike Ethernet and Wi-Fi) takes its place. If there are several, which one is the VPN's isn't known.
  public static String addresses(String displayName) {
    List<NetworkInterface> networkInterfaces;
    try {
      networkInterfaces = networkInterfaces();
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      return null;
    }
    String addresses;
    for (NetworkInterface adapter : networkInterfaces) {
      if (displayName.equals(adapter.getDisplayName()) && (addresses = connectedAddresses(adapter)) != null) {
        return addresses;
      }
    }
    Matcher tunnelName = TUNNEL_NAME.matcher(displayName);
    if (Constant.WINDOWS || !tunnelName.matches()) {
      return null;
    }
    String kind = tunnelName.group(1), tunnelAddresses = null;
    for (NetworkInterface adapter : networkInterfaces) {
      String name = adapter.getDisplayName();
      Matcher otherTunnelName;
      if (name != null && (otherTunnelName = TUNNEL_NAME.matcher(name)).matches() && otherTunnelName.group(1).equals(kind) && !hasHardwareAddress(adapter)
              && (addresses = connectedAddresses(adapter)) != null) {
        if (tunnelAddresses != null) {
          return null;
        }
        tunnelAddresses = addresses;
      }
    }
    return tunnelAddresses;
  }

  // The adapter's usable addresses, separated by semicolons, or null if it isn't connected
  private static String connectedAddresses(NetworkInterface adapter) {
    try {
      List<String> addresses = connectedAddresses(adapter, adapter.isUp());
      return addresses.isEmpty() ? null : String.join(";", addresses);
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      return null;
    }
  }

  // The adapter's usable addresses, or none if it isn't connected. isUp is adapter.isUp(), which isn't enough on Windows: on Windows 7, Java 21 and later
  // say that a connected VPN or dial-up connection (such as an IKEv2 VPN's) isn't up, because they take the adapter's status from GetIfEntry2, where it
  // isn't (Java 8 takes it from GetAdaptersAddresses, where it is). Such an adapter is point-to-point without a hardware address, and Windows only makes it
  // (named after the connection) while the connection is connected, so it's connected if it has an address. An adapter with a hardware address can keep
  // its address while it's disconnected (such as an Ethernet adapter without its cable).
  private static List<String> connectedAddresses(NetworkInterface adapter, boolean isUp) throws SocketException {
    List<String> addresses = new ArrayList<String>(4);
    for (InetAddress address : Collections.list(adapter.getInetAddresses())) {
      if (isUsable(address)) {
        addresses.add(host(address));
      }
    }
    if (!isUp && !(Constant.WINDOWS && !addresses.isEmpty() && adapter.isPointToPoint() && !hasHardwareAddress(adapter))) {
      addresses.clear();
    }
    return addresses;
  }

  private static boolean hasHardwareAddress(NetworkInterface adapter) {
    try {
      byte[] hardwareAddress = adapter.getHardwareAddress();
      return hardwareAddress != null && hardwareAddress.length != 0;
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      return true; // Not known to be a tunnel
    }
  }

  private static List<NetworkInterface> networkInterfaces() throws Exception {
    Enumeration<NetworkInterface> networkInterfaces = NetworkInterface.getNetworkInterfaces();
    return networkInterfaces == null ? Collections.<NetworkInterface>emptyList() : Collections.list(networkInterfaces);
  }

  private static boolean isFilter(String name, List<String> names) {
    if (!FILTER_NUMBER.matcher(name).find()) {
      return false;
    }
    String lowerCaseName = name.toLowerCase(Locale.ENGLISH);
    for (String adapterName : names) {
      if (lowerCaseName.length() > adapterName.length() && lowerCaseName.startsWith(adapterName) && lowerCaseName.charAt(adapterName.length()) == '-') {
        return true;
      }
    }
    return false;
  }

  private static boolean isUsable(InetAddress address) {
    return !address.isLoopbackAddress() && !address.isLinkLocalAddress() && !address.isAnyLocalAddress();
  }

  private static String host(InetAddress address) {
    String host = address.getHostAddress();
    int scopeIndex = host.indexOf('%');
    return scopeIndex == -1 ? host : host.substring(0, scopeIndex);
  }

  // The names of the VPN and dial-up connections in the phonebooks of all users and of the current user. Their entries are in UTF-8 ("Encoding=1").
  private static List<String> phonebookConnections() {
    List<String> connections = new ArrayList<String>(4);
    for (String dir : new String[]{System.getenv("ProgramData"), System.getenv("APPDATA")}) {
      if (dir == null) {
        continue;
      }
      File phonebook = Paths.get(dir, "Microsoft", "Network", "Connections", "Pbk", "rasphone.pbk").toFile();
      if (!phonebook.isFile()) {
        continue;
      }
      try {
        for (String line : new String(Files.readAllBytes(phonebook.toPath()), StandardCharsets.UTF_8).split("\r?+\n")) {
          String entry = line.trim();
          if (entry.length() > 2 && entry.charAt(0) == '[' && entry.charAt(entry.length() - 1) == ']') {
            connections.add(entry.substring(1, entry.length() - 1).trim());
          }
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
    }
    return connections;
  }

  private NetworkAdapters() {
  }
}

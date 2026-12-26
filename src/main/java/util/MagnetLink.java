package util;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.apache.commons.codec.binary.Base32;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.lang3.StringUtils;
import str.Str;

// Magnet links that users add themselves, such as from a web page or the clipboard, and the IDs of the downloads that magnet links are for
public class MagnetLink {

  private static final String PREFIX = "magnet:?", INFO_HASH_PREFIX = "urn:btih:", INFO_HASH_LINK_PREFIX = PREFIX + "xt=" + INFO_HASH_PREFIX;

  // The magnet link with its BitTorrent info hash first and in upper case hexadecimal, as VidMasta's other magnet links have it, or null if it has none
  public static String normalize(String text) {
    String link = text.trim();
    if (!link.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
      return null;
    }
    String infoHash = null;
    List<String> otherParams = new ArrayList<String>(8);
    for (String param : link.substring(PREFIX.length()).split("&")) {
      if (param.isEmpty()) {
        continue;
      }
      int index = param.indexOf('=');
      if (infoHash == null && index != -1 && param.substring(0, index).equalsIgnoreCase("xt") && param.regionMatches(true, index + 1, INFO_HASH_PREFIX, 0,
              INFO_HASH_PREFIX.length()) && (infoHash = infoHash(param.substring(index + 1 + INFO_HASH_PREFIX.length()))) != null) {
        continue;
      }
      otherParams.add(param);
    }
    if (infoHash == null) {
      return null;
    }
    StringBuilder result = new StringBuilder(INFO_HASH_LINK_PREFIX + infoHash);
    for (String param : otherParams) {
      result.append('&').append(param);
    }
    return result.toString();
  }

  // A download's ID, which bans are saved by: the hash of a magnet link with only its info hash, in upper case hexadecimal. Older versions gave a search
  // result the same ID when its site writes info hashes that way. Every link to the download has this ID, whatever other parameters the link has (such as a
  // pasted link's name and trackers) and however its info hash is written (in lower case, or in base32).
  public static long downloadID(byte[] infoHash) {
    return Str.hashCode(INFO_HASH_LINK_PREFIX + Hex.encodeHexString(infoHash, false));
  }

  // The IDs of a magnet link's download: its ID (see downloadID()), then the hash of the whole link, if that's another one: older versions gave the download
  // that ID, so bans that they saved by it still apply. Only the latter if the link has no BitTorrent info hash.
  public static List<Long> downloadIDs(String magnetLink) {
    long oldID = Str.hashCode(magnetLink);
    String link = normalize(magnetLink);
    if (link != null) {
      long id = Str.hashCode(StringUtils.substringBefore(link, "&")); // A normalized link's first parameter is its info hash
      if (id != oldID) {
        return Arrays.asList(id, oldID);
      }
    }
    return Collections.singletonList(oldID);
  }

  // An info hash in hexadecimal (40 digits) or base32 (32 characters) as upper case hexadecimal, or null
  private static String infoHash(String infoHash) {
    if (infoHash.matches("(?i)[0-9a-f]{40}")) {
      return infoHash.toUpperCase(Locale.ENGLISH);
    }
    if (infoHash.matches("(?i)[a-z2-7]{32}")) {
      return Hex.encodeHexString((new Base32()).decode(infoHash.toUpperCase(Locale.ENGLISH))).toUpperCase(Locale.ENGLISH);
    }
    return null;
  }

  // A normalized magnet link's display name (its dn parameter, without slashes, which separate a playlist item's name from its file path, or control
  // characters: a line break, such as an encoded %0A, would break the saved playlist), or else its info hash
  public static String name(String magnetLink) {
    String[] params = magnetLink.substring(PREFIX.length()).split("&");
    for (String param : params) {
      if (param.regionMatches(true, 0, "dn=", 0, 3)) {
        try {
          String name = Regex.replaceAll(URLDecoder.decode(param.substring(3), Constant.UTF8).replace('/', ' ').replace('\\', ' '), "\\p{Cntrl}", " ").trim();
          if (!name.isEmpty()) {
            return name;
          }
        } catch (Exception e) {
          if (debug.Debug.DEBUG) {
            debug.Debug.print(e);
          }
        }
      }
    }
    return params[0].substring(params[0].lastIndexOf(':') + 1);
  }

  private MagnetLink() {
  }
}

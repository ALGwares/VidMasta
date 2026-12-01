package torrent;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import util.Constant;
import util.Regex;

// The IPv4 ranges of an IP filter file, merged. Its lines ("description:start-end", most of them a single IP) repeat and overlap a lot, so merging the ranges
// that overlap or are next to each other blocks exactly the same IPs with far fewer ranges: in November 2026, 2.48 million lines became 0.98 million ranges.
class IpRanges {

  private static final Pattern IP = Pattern.compile("\\d{1,3}+\\.\\d{1,3}+\\.\\d{1,3}+\\.\\d{1,3}+");
  // What range() returns for a line that isn't a range: its start (128.0.0.0) is after its end (0.0.0.0), which no range has. (-1 is the range of just
  // 255.255.255.255.)
  static final long NOT_A_RANGE = Long.MIN_VALUE;
  // Each range is its start << 32 | its end, as unsigned IPv4 addresses. Only the first numRanges are ranges.
  final long[] ranges;
  final int numRanges;
  // The file's lines other than blank lines and # comments, and how many of them are IP ranges
  final int numLines, numValidLines;

  IpRanges(File ipFilter) throws IOException {
    long[] tempRanges = new long[(int) Math.min(ipFilter.length() / 40 + 1024, Integer.MAX_VALUE - 8L)];
    int tempNumLines = 0, tempNumValidLines = 0;
    try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(ipFilter), Constant.UTF8), 65536)) {
      String line;
      while ((line = br.readLine()) != null) {
        if ((line = line.trim()).isEmpty() || line.charAt(0) == '#') {
          continue;
        }
        tempNumLines++;
        long range = range(line);
        if (range != NOT_A_RANGE) {
          if (tempNumValidLines == tempRanges.length) {
            tempRanges = Arrays.copyOf(tempRanges, tempNumValidLines + (tempNumValidLines >> 1) + 1024);
          }
          tempRanges[tempNumValidLines++] = range;
        }
      }
    }
    numLines = tempNumLines;
    numValidLines = tempNumValidLines;
    numRanges = merge(tempRanges, tempNumValidLines);
    ranges = tempRanges;
  }

  // Sorts the first n ranges and merges the ones that overlap or are next to each other into the start of the array. Returns the number of merged ranges.
  static int merge(long[] ranges, int n) {
    for (int i = 0; i < n; i++) {
      ranges[i] ^= Long.MIN_VALUE; // Sorts the signed numbers as unsigned ones
    }
    Arrays.sort(ranges, 0, n);
    int numMergedRanges = 0;
    long start = -1, end = -1;
    for (int i = 0; i < n; i++) {
      long range = ranges[i] ^ Long.MIN_VALUE, rangeStart = range >>> 32, rangeEnd = range & 0xFFFFFFFFL;
      if (start != -1 && rangeStart <= end + 1) {
        end = Math.max(end, rangeEnd);
      } else {
        if (start != -1) {
          ranges[numMergedRanges++] = start << 32 | end;
        }
        start = rangeStart;
        end = rangeEnd;
      }
    }
    if (start != -1) {
      ranges[numMergedRanges++] = start << 32 | end;
    }
    return numMergedRanges;
  }

  static int start(long range) {
    return (int) (range >>> 32);
  }

  static int end(long range) {
    return (int) range;
  }

  // A line's range as start << 32 | end, or NOT_A_RANGE. Lines are "description:start-end" or "description:ip". Others are read as before: the first IP, and
  // the next IP after a '-' (such as in "start - end , level , description").
  static long range(String line) {
    int colon = line.lastIndexOf(':'), dash = line.indexOf('-', colon + 1);
    long start = ip(line, colon + 1, dash == -1 ? line.length() : dash), end = (dash == -1 ? start : ip(line, dash + 1, line.length()));
    if (start == -1 || end == -1) {
      Matcher ipMatcher = IP.matcher(line);
      if (!Regex.find(ipMatcher)) {
        return NOT_A_RANGE;
      }
      start = ip(ipMatcher.group(), 0, ipMatcher.group().length());
      end = start;
      int index = line.indexOf('-', ipMatcher.end());
      if (index != -1 && Regex.find(ipMatcher = IP.matcher(line).region(index + 1, line.length()))) {
        end = ip(ipMatcher.group(), 0, ipMatcher.group().length());
      }
      if (start == -1 || end == -1) {
        return NOT_A_RANGE;
      }
    }
    return start <= end ? start << 32 | end : end << 32 | start;
  }

  // An IPv4 address between from and to (spaces around it are ignored) as an unsigned number, or -1
  private static long ip(String str, int from, int to) {
    while (from < to && Character.isWhitespace(str.charAt(from))) {
      from++;
    }
    while (to > from && Character.isWhitespace(str.charAt(to - 1))) {
      to--;
    }
    long ip = 0;
    int numOctets = 0, octet = -1;
    for (int i = from; i < to; i++) {
      char c = str.charAt(i);
      if (c >= '0' && c <= '9') {
        if ((octet = (octet == -1 ? 0 : octet * 10) + (c - '0')) > 255) {
          return -1;
        }
      } else if (c == '.' && octet != -1 && numOctets < 3) {
        ip = ip << 8 | octet;
        numOctets++;
        octet = -1;
      } else {
        return -1;
      }
    }
    return octet == -1 || numOctets != 3 ? -1 : ip << 8 | octet;
  }
}

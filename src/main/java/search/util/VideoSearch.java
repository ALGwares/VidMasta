package search.util;

import debug.Debug;
import java.io.File;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.ListIterator;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import listener.DomainType;
import listener.GuiListener;
import listener.Video;
import str.Str;
import util.Connection;
import util.ConnectionException;
import util.Constant;
import util.IO;
import util.Regex;

public class VideoSearch {

  private static final Random rand = new Random();
  // The URLs to which a search query is added
  private static final List<String> searchEngines = Arrays.stream(Regex.split(992, Constant.SEPARATOR1)).filter(searchEngine -> !searchEngine.isEmpty())
          .collect(Collectors.toList());

  public static boolean isImdbVideoType(String sourceCode, boolean isTVShow) {
    return isImdbVideoType(sourceCode, isTVShow ? 586 : 587);
  }

  public static boolean isImdbVideoType(String sourceCode, int typeRegexIndex) {
    return Regex.isMatch(Regex.match(sourceCode, 584), typeRegexIndex);
  }

  public static String getTitleLink(String title, String year) throws Exception {
    return getTitleLink(title, year, Constant.MS_2DAYS);
  }

  public static String getTitleLink(String title, String year, long cacheExpirationMs) throws Exception {
    String encodedQuery = URLEncoder.encode(Regex.clean(title) + (year.isEmpty() ? "" : ' ' + year) + Str.get(76), Constant.UTF8), result = "";
    for (String searchEngine : searchEngines) {
      File sourceCodeFile = cacheFile(searchEngine, encodedQuery);
      if (sourceCodeFile.exists() && !(result = titleLink(IO.read(sourceCodeFile))).isEmpty()) {
        result = Str.get(96) + result;
        break;
      }
    }

    if (result.isEmpty()) {
      return getTitleLinkHelper(encodedQuery, true, cacheExpirationMs);
    }
    Connection.refreshInBackground(() -> getTitleLinkHelper(encodedQuery, false, cacheExpirationMs));
    return result;
  }

  private static String getTitleLinkHelper(String encodedQuery, boolean showStatus, long cacheExpirationMs) throws Exception {
    List<String> engines = new ArrayList<String>(searchEngines);
    boolean noResultFound = false;

    for (int i = engines.size(); i > 0; i--) {
      String searchEngine = engines.get(rand.nextInt(i));
      String sameFreshTitleLink = sameFreshTitleLink(searchEngine, encodedQuery, cacheExpirationMs);
      if (!sameFreshTitleLink.isEmpty()) {
        return Str.get(96) + sameFreshTitleLink;
      }
      try {
        String result = titleLink(Connection.getSourceCode(searchEngine + encodedQuery, DomainType.SEARCH_ENGINE, showStatus, cacheExpirationMs));
        if (!result.isEmpty()) {
          return Str.get(96) + result;
        }
        noResultFound = true;
      } catch (ConnectionException e) {
        if (i == 1) {
          if (noResultFound) {
            return null;
          }
          throw e;
        }
        if (Debug.DEBUG) {
          Debug.println("Retrying search query (" + encodedQuery + ") with another search engine, as this one failed: " + (e.url == null ? searchEngine
                  + encodedQuery : e.url));
        }
      }
      engines.remove(searchEngine);
    }

    return null;
  }

  // The search engine's title link for the query, if its cached copy of the results is too old (so getting it would refresh it) and another search engine's
  // copy that isn't too old has the same title link: the search engine agreed with that one when it was last asked, so it isn't asked again yet. Otherwise
  // "", and the copy is refreshed as usual: a copy without a title link (none found, or no copy) always is, whatever the others have, as is one whose title
  // link differs from those of the copies that aren't too old.
  private static String sameFreshTitleLink(String searchEngine, String encodedQuery, long cacheExpirationMs) {
    try {
      File sourceCodeFile = cacheFile(searchEngine, encodedQuery);
      String oldTitleLink;
      if (cacheExpirationMs <= 0 || !IO.isFileTooOld(sourceCodeFile, cacheExpirationMs) || (oldTitleLink = cachedTitleLink(sourceCodeFile)).isEmpty()) {
        return "";
      }
      for (String otherSearchEngine : searchEngines) {
        File otherSourceCodeFile;
        if (!otherSearchEngine.equals(searchEngine) && (otherSourceCodeFile = cacheFile(otherSearchEngine, encodedQuery)).exists() && !IO.isFileTooOld(
                otherSourceCodeFile, cacheExpirationMs) && oldTitleLink.equals(cachedTitleLink(otherSourceCodeFile))) {
          if (Debug.DEBUG) {
            Debug.println("not refreshing " + searchEngine + encodedQuery + " (" + oldTitleLink + "): " + otherSearchEngine + encodedQuery + " has the"
                    + " same title link and isn't too old");
          }
          return oldTitleLink;
        }
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    return "";
  }

  // Where Connection keeps its copy of a search engine's results for a query (see Connection.getSourceCode())
  private static File cacheFile(String searchEngine, String encodedQuery) {
    return new File(Constant.CACHE_DIR + Str.hashPath(searchEngine + encodedQuery) + Constant.HTML);
  }

  // The title link (see titleLink()) in a search engine's cached copy of a query's results, or "" if it has none, as in a copy that Connection doesn't use
  // from the cache (Str 898: an empty page or a website's check)
  private static String cachedTitleLink(File sourceCodeFile) throws Exception {
    if (!sourceCodeFile.exists()) {
      return "";
    }
    String sourceCode = IO.read(sourceCodeFile);
    return (Regex.isMatch(sourceCode, 898) ? "" : titleLink(sourceCode));
  }

  // A search engine's title link in a page of its results (Str 619, URL-decoded), without Str 96's start, or "" if it has none
  private static String titleLink(String sourceCode) throws Exception {
    String titleLink = Regex.firstMatch(sourceCode, 619);
    return (titleLink.isEmpty() ? "" : URLDecoder.decode(titleLink, Constant.UTF8));
  }

  public static TitleParts getImdbTitleParts(String sourceCode) {
    TitleParts titleParts = new TitleParts();
    titleParts.title = Regex.match(sourceCode, 98);
    Pattern yearPattern = Regex.pattern(100);
    int titleEndIndex = -1;

    for (int i = titleParts.title.length() - 1; i > -1 && titleEndIndex == -1; i--) {
      Matcher yearMatcher = yearPattern.matcher(titleParts.title.substring(i));
      if (Regex.find(yearMatcher)) {
        titleParts.year = yearMatcher.group();
        titleEndIndex = yearMatcher.start() + i;
      }
    }

    if (titleEndIndex == -1) {
      titleParts.title = Regex.replaceAll(titleParts.title, 101);
      titleEndIndex = titleParts.title.length();
    }
    titleParts.title = titleParts.title.substring(0, titleEndIndex).trim();
    titleParts.year = Regex.firstMatch(titleParts.year, 135);

    return titleParts;
  }

  public static TitleParts getTitleParts(String title, boolean isTVShow) {
    TitleParts titleParts = new TitleParts();
    String titleName = Regex.replaceAll(title, 103);
    Collection<Integer> indexes = new ArrayList<Integer>(4);

    Matcher typeMatcher = Regex.matcher(105, titleName);
    if (Regex.find(typeMatcher)) {
      if (Debug.DEBUG) {
        Debug.print('\'' + typeMatcher.group() + "' ");
      }
      indexes.add(typeMatcher.start());
    }

    Matcher yearMatcher = Regex.matcher(106, titleName);
    if (Regex.find(yearMatcher)) {
      indexes.add(yearMatcher.start());
      titleParts.year = yearMatcher.group().trim();
    }

    if (isTVShow) {
      Matcher tvBoxSetAndEpisodeMatcher = Regex.matcher(107, titleName);
      if (Regex.find(tvBoxSetAndEpisodeMatcher)) {
        String tvBoxSetAndEpisode = tvBoxSetAndEpisodeMatcher.group();
        if (Debug.DEBUG) {
          Debug.print("TV BoxSet/S&E/E: '" + tvBoxSetAndEpisode + "' ");
        }
        if (Regex.isMatch(tvBoxSetAndEpisode, 108)) {
          String[] seasonAndEpisode = Regex.split(Regex.replaceFirst(tvBoxSetAndEpisode.trim(), 109), 111);
          int seasonNum = Integer.parseInt(seasonAndEpisode[0]);
          if (seasonNum >= 1 && seasonNum <= 100) {
            titleParts.season = String.format(Constant.TV_EPISODE_FORMAT, seasonNum);
          }
          for (int i = 1; i < seasonAndEpisode.length; i++) {
            int episodeNum = Integer.parseInt(seasonAndEpisode[i]);
            if (episodeNum >= 0 && episodeNum <= 300) {
              titleParts.episodes.add(String.format(Constant.TV_EPISODE_FORMAT, episodeNum));
            }
          }
        }
        indexes.add(tvBoxSetAndEpisodeMatcher.start());
      }
    } else {
      Matcher movieBoxSetMatcher = Regex.matcher(239, titleName);
      if (Regex.find(movieBoxSetMatcher)) {
        if (Debug.DEBUG) {
          Debug.print("Movie BoxSet: '" + movieBoxSetMatcher.group() + "' ");
        }
        indexes.add(movieBoxSetMatcher.start());
      }
    }

    if (indexes.isEmpty() || (titleParts.title = titleName.substring(0, Collections.min(indexes)).trim()).isEmpty()) {
      titleParts.title = titleName.trim();
    }
    if (Debug.DEBUG) {
      Debug.println('\'' + titleParts.title + "' '" + titleParts.year + "' '" + titleParts.season + "' '" + titleParts.episodes + "' '" + titleName + '\'');
    }
    return titleParts;
  }

  public static boolean isRightFormat(String titleName, String format) {
    if (format.equals(Constant.ANY)) {
      return true;
    }

    String title = Regex.replaceAll(titleName, 77);
    if (format.equals(Constant.HQ)) {
      return hasType(title, 569);
    }
    if (format.equals(Constant.DVD)) {
      return hasType(title, 79);
    }
    if (format.equals(Constant.HD720)) {
      return hasType(title, 600) && !hasType(title, 82);
    }
    // A 1080 HD title can mention 2K or 4K (such as a 4K remaster), so it isn't 1440 HD or 2160 HD
    if (format.equals(Constant.HD1440)) {
      return hasType(title, 985) && !hasType(title, 83) && !hasType(title, 986);
    }
    if (format.equals(Constant.HD2160)) {
      return hasType(title, 986) && !hasType(title, 83);
    }
    return hasType(title, 83);
  }

  private static boolean hasType(String title, int typeRegexIndex) {
    return !Regex.firstMatch(title, typeRegexIndex).isEmpty();
  }

  public static String rating(String rating) {
    return rating.isEmpty() ? Constant.NO_RATING : rating;
  }

  public static String getSummary(String sourceCode, boolean isTVShow, String year) {
    List<String> genresArr = Regex.matches(Regex.match(sourceCode, 137), 139);

    StringBuilder genresStr = new StringBuilder(128);
    int numGenres = genresArr.size();
    for (int i = 0; i < numGenres; i++) {
      genresStr.append(genresArr.get(i));
      if (i < numGenres - 1) {
        genresStr.append(", ");
      }
    }

    String br1 = "<br>", br2 = br1 + br1;
    StringBuilder summary = new StringBuilder(2048);
    if (numGenres != 0) {
      summary.append("<b id=\"").append(Constant.GENRE_HTML_ID).append("\">").append(Str.str("genre")).append(" </b>").append(genresStr).append(br2);
    }

    String summary1 = Regex.match(sourceCode, 129);
    summary1 = Regex.replaceAll(summary1, 203).trim();
    summary1 = Regex.replaceAll(Regex.replaceAll(summary1, 241), 243);
    String summary2 = Regex.match(sourceCode, 131);
    summary2 = Regex.replaceAll(summary2, 205).trim();
    summary2 = Regex.replaceAll(Regex.replaceAll(summary2, 245), 247);
    boolean linkSummary2 = (summary2.isEmpty() && !Str.get(798).isEmpty());
    if (linkSummary2) {
      summary2 = "&#8203;";
    }
    StringBuilder storyline = null;
    boolean isEmpty1 = summary1.isEmpty(), isEmpty2 = summary2.isEmpty();

    if ((!isEmpty1 && !isEmpty2) && Regex.htmlToPlainText(summary1).equalsIgnoreCase(Regex.htmlToPlainText(summary2))) {
      summary.append(summary1);
    } else if (isEmpty1 && !isEmpty2) {
      if (linkSummary2) {
        summary.append("<span id=\"").append(Constant.STORYLINE_LINK1_HTML_ID).append("\">").append(summary2).append("</span>").append("<img id=\"").append(
                Constant.STORYLINE_LOADING_HTML_ID).append("\" src=\"file:///").append(Regex.replaceAll(Constant.PROGRAM_DIR + "loading.gif", 237)).append(
                "\">");
      } else {
        summary.append(summary2);
      }
    } else if (!isEmpty1 && isEmpty2) {
      summary.append(summary1);
    } else if (!isEmpty1) {
      summary.append(summary1);
      storyline = (linkSummary2 ? (new StringBuilder("<span id=\"")).append(Constant.STORYLINE_LINK2_HTML_ID).append("\">").append(summary2).append(
              "</span>").append("<img id=\"").append(Constant.STORYLINE_LOADING_HTML_ID).append("\" src=\"file:///").append(Regex.replaceAll(
              Constant.PROGRAM_DIR + "loading.gif", 237)).append("\">") : (new StringBuilder(System.getProperty("htmlFont3"))).append("<b id=\"").append(
              Constant.STORYLINE_HTML_ID).append("\">").append(Str.str("storyline")).append("</b></font>").append(br1).append(summary2));
    } else {
      summary.append(Str.get(159));
    }

    List<StringBuilder> nameLists = new ArrayList<StringBuilder>(4);
    getNames(Regex.match(sourceCode, 560), "creator", nameLists);
    getNames(Regex.match(sourceCode, 192), "director", nameLists);
    getNames(Regex.match(sourceCode, 194), "writer", nameLists);
    getNames(Regex.match(sourceCode, 196), "star", nameLists);
    int lastIndex = nameLists.size() - 1;
    for (int i = 0; i <= lastIndex; i++) {
      if (i == 0) {
        summary.append(br2);
      }
      summary.append(nameLists.get(i));
      if (i != lastIndex) {
        summary.append(br1);
      }
    }

    summary.append(br2);
    if (isTVShow && (!Regex.matches(sourceCode, 520).isEmpty() || !Regex.match(sourceCode, 550).isEmpty())) {
      summary.append("<b id=\"").append(Constant.TV_NEXT_EPISODE_HTML_ID).append("\">").append(Str.str("nextEpisode")).append(" </b>").append(
              "<img id=\"").append(Constant.EPISODE_LOADING_HTML_ID).append("\" src=\"file:///").append(Regex.replaceAll(Constant.PROGRAM_DIR
              + "loadingSmall.gif", 237)).append("\">").append(br1).append("<b id=\"").append(Constant.TV_PREV_EPISODE_HTML_ID).append("\">").append(Str.str(
              "prevEpisode")).append(" </b>");
    } else {
      String releaseDate = Regex.replaceAll(Regex.match(sourceCode, 539), 541);
      if (Regex.isMatch(releaseDate, 543)) {
        releaseDate = dateToString(new SimpleDateFormat(Str.get(544), Locale.ENGLISH), releaseDate, Boolean.parseBoolean(Str.get(556)));
      } else if (Regex.isMatch(releaseDate, 548)) {
        releaseDate = dateToString(new SimpleDateFormat(Str.get(549), Locale.ENGLISH), releaseDate, Boolean.parseBoolean(Str.get(557)));
      } else {
        String releaseYear = getImdbTitleParts(sourceCode).year;
        releaseDate = dateToString(new SimpleDateFormat("yyyy", Locale.ENGLISH), releaseYear.isEmpty() ? year : releaseYear, null);
      }
      summary.append("<b>").append(Str.str("releaseDate")).append(" </b>").append(releaseDate);
    }

    summary.insert(0, System.getProperty("htmlFont1")).insert(0, "<td align=\"left\" valign=\"top\" width=\"100%\">").append("</font>").append(br2).append(
            "</td></tr>");
    if (storyline != null) {
      summary.append("<tr><td align=\"left\" valign=\"top\" colspan=\"2\">").append(System.getProperty("htmlFont1")).append(storyline).append(
              "</font></td></tr>");
    }
    return summary.insert(0, "<html><head><title></title></head><body><table><tr><!--poster-->").append("</table></body></html>").toString();
  }

  private static void getNames(String names, String type, Collection<StringBuilder> nameLists) {
    List<String> namesArr = Regex.matches(names, 198).stream().distinct().collect(Collectors.toCollection(ArrayList::new));
    ListIterator<String> namesIt = namesArr.listIterator();
    while (namesIt.hasNext()) {
      if (Regex.isMatch(namesIt.next(), 200)) {
        namesIt.remove();
      }
    }

    int numNames = namesArr.size();
    if (numNames == 0) {
      return;
    }

    StringBuilder nameList = new StringBuilder(32);
    nameList.append("<b>").append(Str.str(type + (numNames > 1 ? "s" : ""))).append("</b> ");

    for (int i = 0; i < numNames; i++) {
      nameList.append(namesArr.get(i));
      if (i == numNames - 2) {
        if (numNames == 2) {
          nameList.append(" and ");
        } else {
          nameList.append(", and ");
        }
      } else if (i != numNames - 1) {
        nameList.append(", ");
      }
    }

    nameLists.add(nameList);
  }

  public static String dateToString(DateFormat dateFormat, String date, Boolean showDay) {
    try {
      return (showDay == null ? new SimpleDateFormat("yyyy") : (showDay ? DateFormat.getDateInstance(DateFormat.FULL) : new SimpleDateFormat(
              "MMMM yyyy"))).format(dateFormat.parse(date));
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    return date;
  }

  public static String getTitlePrefix(String title) {
    int index = -1;

    Matcher numMatcher = Regex.matcher(214, title);
    while (Regex.find(numMatcher)) {
      index = numMatcher.end();
    }

    if (index == -1) {
      return null;
    }
    if (index != title.length()) {
      index--;
    }

    String prefix = title.substring(0, index);
    if (prefix.equals(title)) {
      return null;
    }

    if (Debug.DEBUG) {
      Debug.println("Title Prefix: '" + prefix + '\'');
    }
    return prefix;
  }

  public static String getOldTitle(String sourceCode) {
    return Regex.match(sourceCode, 172);
  }

  public static void saveImage(Video video) {
    String tooOldOrNonexistentImagePath = tooOldOrNonexistentImagePath(video);
    if (tooOldOrNonexistentImagePath != null) {
      try {
        Connection.saveData(video.imageLink, tooOldOrNonexistentImagePath, DomainType.VIDEO_INFO);
        video.imagePath = tooOldOrNonexistentImagePath;
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
    }
  }

  public static Object[] toTableRow(GuiListener guiListener, Video video, boolean isBold) {
    String title = video.title;
    if (!video.oldTitle.isEmpty()) {
      title += aka(video.oldTitle);
    }
    if (video.isTVShow && !video.season.isEmpty() && !video.episode.isEmpty()) {
      title += popularEpisode(video.season, video.episode);
    }

    String year, rating = (video.rating.equals(Constant.NO_RATING) ? video.rating : Str.getNumFormat(Constant.RATING_FORMAT).format(Double.parseDouble(
            video.rating))), startHtml = "<html>", endHtml = "</html>";
    if (isBold) {
      startHtml += "<b>";
      endHtml = "</b>" + endHtml;
      year = startHtml + video.year + endHtml;
      rating = startHtml + rating + endHtml;
    } else {
      year = video.year;
    }

    String image = imagePath(video);
    String imagePath = Constant.CACHE_DIR + image;
    image = ((new File(imagePath)).exists() ? imagePath : Constant.NO_IMAGE + image);

    return guiListener.makeRow(video.id, image, startHtml + Constant.TITLE_INDENT + title + endHtml, video.title, video.oldTitle, year, rating, video.summary,
            video.imageLink, video.isTVShow, video.isTVShowAndMovie, video.season, video.episode);
  }

  public static String url(Video video) {
    return String.format(Str.get(781), video.id);
  }

  public static String tooOldOrNonexistentImagePath(Video video) {
    String imagePath = Constant.CACHE_DIR + imagePath(video);
    File image = new File(imagePath);
    return image.exists() ? (IO.isFileTooOld(image, Long.parseLong(Str.get(501))) ? imagePath : null) : imagePath;
  }

  public static String imagePath(Video video) {
    return Str.hashPath(video.id);
  }

  public static boolean isUploadYearTooOld(String sourceCode, int maxYearsOld, int baseYear) {
    String uploadTime = Regex.match(sourceCode, 776);
    if (uploadTime.isEmpty()) {
      return false;
    }

    Calendar time = Calendar.getInstance();
    if (Regex.isMatch(uploadTime, "\\d{10}+|\\d{13}+")) {
      time.setTimeInMillis(Long.parseLong(uploadTime + (uploadTime.length() == 10 ? "000" : "")));
    } else {
      try {
        time.setTime((new SimpleDateFormat(Str.get(778), Locale.ENGLISH)).parse(uploadTime));
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
        return false;
      }
    }

    int uploadYear = time.get(Calendar.YEAR), currYear = Calendar.getInstance().get(Calendar.YEAR);
    if (Boolean.parseBoolean(Str.get(670))) {
      uploadYear = currYear - uploadYear;
    }
    return (uploadYear + maxYearsOld) < (baseYear == -1 ? currYear : baseYear);
  }

  public static String popularEpisode(String season, String episode) {
    String popularEpisode = " (" + Str.str("popularEpisode") + ' ';
    String rightParenthesis = ")";
    String seasonStr;
    String episodeStr;
    if (season.isEmpty()) {
      popularEpisode = Pattern.quote(popularEpisode);
      rightParenthesis = Pattern.quote(rightParenthesis);
      seasonStr = "\\d{2}+";
      episodeStr = seasonStr;
    } else {
      seasonStr = season;
      episodeStr = episode;
    }
    return popularEpisode + 'S' + seasonStr + 'E' + episodeStr + rightParenthesis;
  }

  public static String aka(String str) {
    return " (" + Str.str("aka") + ' ' + str + ')';
  }

  public static String summaryTagRegex(String id) {
    return "\\<b\\s++id\\s*+\\=\\s*+\"" + id + "\"\\>[^\\<]++\\</b\\>";
  }

  public static String normalize(String titleID) {
    return Regex.isMatch(titleID, Str.get(770)) ? String.format(Str.get(771), Integer.parseInt(titleID)) : titleID;
  }

  private VideoSearch() {
  }
}

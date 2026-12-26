package listener;

import java.awt.Component;
import java.io.File;
import java.util.List;
import javax.swing.text.Element;

public interface GuiListener {

  void loading(boolean isLoading);

  void error(Exception e);

  void enable(Boolean enablePrimary, Boolean enableSecondary, Boolean startPrimary, ContentType contentType);

  void enable(ContentType contentType);

  void altVideoDownloadStarted();

  void msg(String msg, int msgType);

  void timedMsg(String msg);

  void timedMsg(String msg, long millis);

  boolean canProceedWithUnsafeDownload(String name, int numFakeComments, int numComments, String link, String comments);

  String summary(String summary, String imagePath);

  Element getSummaryElement(String id);

  void insertAfterSummaryElement(Element element, String text);

  void removeSummaryElement(Element element);

  void browserNotification(DomainType domainType);

  void saveTorrent(File torrentFile) throws Exception;

  void saveSubtitle(String saveFileName, File subtitleFile) throws Exception;

  boolean tvChoices(String season, String episode, boolean enableEpisode);

  String getTitle(int row, String titleID);

  void setTitle(String title, int row, String titleID);

  void setSummary(String summary, int row, String titleID);

  String getSeason(int row, String titleID);

  void setSeason(String season, int row, String titleID);

  void setEpisode(String episode, int row, String titleID);

  void setImageLink(String imageLink, int row, String titleID);

  void setImagePath(String imagePath, int row, String titleID);

  String getSeason();

  String getEpisode();

  void searchStarted();

  void newSearch(boolean isTVShow);

  void searchStopped();

  void moreResults(boolean areMoreResults);

  void newResult(Object[] result);

  void searchProgressUpdate(int numResults, double progress);

  boolean isBanned(String id, String title, String year);

  boolean unbanDownload(List<Long> downloadIDs, String downloadName);

  boolean newPlaylistItems(List<Object[]> items, int insertRow, int primaryItemIndex);

  int newPlaylistItem(Object[] item, int insertRow);

  int removePlaylistItem(PlaylistItem playlistItem);

  void setPlaylistItemProgress(FormattedNum progress, PlaylistItem playlistItem, boolean updateValOnly);

  void showPlaylist();

  boolean selectPlaylistItem(PlaylistItem playlistItem);

  String getPlaylistSaveDir();

  void playlistError(String msg);

  void refreshPlaylistControls();

  void setPlaylistPlayHint(Long numBlockedIps);

  String getNumBlockedIpsMsg();

  boolean isConfirmed(String msg);

  boolean isAuthorizationConfirmed(String msg);

  String getAuthorizationUsername();

  char[] getAuthorizationPassword();

  void proxyListDownloadStarted();

  void proxyListDownloadStopped();

  void newProxies(Iterable<String> proxies);

  int getTimeout();

  int getDownloadLinkTimeout();

  void setStatusBar(String msg);

  void clearStatusBar();

  String getSelectedProxy();

  boolean canProxyDownloadLinkInfo();

  boolean canProxyVideoInfo();

  boolean canProxySearchEngines();

  boolean canProxyTrailers();

  boolean canProxyUpdates();

  boolean canProxySubtitles();

  boolean canAutoOpenPlaylistItem();

  int getTrailerPlayer();

  String getFormat();

  String getMinDownloadSize();

  String getMaxDownloadSize();

  boolean canDownloadWithPlaylist();

  String[] getWhitelistedFileExts();

  String[] getBlacklistedFileExts();

  boolean canShowSafetyWarning();

  boolean canDownloadWithDefaultApp();

  boolean canEmailWithDefaultApp();

  boolean canPlayWithDefaultApp();

  boolean canIgnoreDownloadSize();

  Object[] makeRow(String titleID, String imagePath, String title, String currTitle, String oldTitle, String year, String rating, String summary,
          String imageLink, boolean isTVShow, boolean isTVShowAndMovie, String season, String episode);

  Object[] makePlaylistRow(String name, FormattedNum size, FormattedNum progress, PlaylistItem playlistItem);

  void updateStarted();

  void updateStopped();

  void updateMsg(String msg);

  boolean canUpdate();

  void subtitleSearchStarted();

  void subtitleSearchStopped();

  void summarySearchStarted(Video video);

  boolean canRandomizePort();

  int setRandomPort();

  void setPort(int port);

  int getPort();

  // The display name of the network adapter that downloads use, such as a VPN's, or null for any
  default String getNetworkAdapter() {
    return null;
  }

  // Whether downloads stop while that network adapter isn't connected
  default boolean isNetworkAdapterRequired() {
    return false;
  }

  // Called when that network adapter connects (with its display name) or disconnects (with null)
  default void setConnectedNetworkAdapter(String networkAdapter) {
  }

  // Called when the VPN kill switch starts blocking downloads because that network adapter isn't connected (with its display name), and when it stops
  // (with null)
  default void setBlockingNetworkAdapter(String networkAdapter) {
  }

  // In KB/s, or 0 for no limit
  default int getMaxDownloadSpeed() {
    return 0;
  }

  // In KB/s, or 0 for no limit
  default int getMaxUploadSpeed() {
    return 0;
  }

  // Shows a pane in the main window with the message, a cancel button that calls cancel, and webBrowser, a heavyweight component that a web browser's window
  // goes into once it's displayable, for a web page of the website site (its host name). Returns whether it shows it: not when there's no main window to show
  // it in (such as before the main window has shown). The cancel button is enabled until enableWebBrowserCancel() says otherwise. The web browser's window can
  // be taller than webBrowser: paneListener hears how tall, and how far up it's scrolled, which the pane remembers for each website, and when the user scrolls
  // or resizes the pane.
  default boolean showWebBrowser(String msg, String site, Component webBrowser, Runnable cancel, WebBrowserPaneListener paneListener) {
    return false;
  }

  // What the pane that showWebBrowser() showed a web browser's component in tells the web browser. Called on the event dispatch thread, while the pane has the
  // component.
  @FunctionalInterface
  interface WebBrowserPaneListener {

    // Where the web browser's window goes in the component: it's height pixels tall, which can be more than the component, and scrolled up by y pixels, from 0
    // to height minus the component's height
    void scroll(int height, int y);

    // The user scrolled the pane with its scrollbar, or the pane was resized (such as with its divider), so the user is at the web page
    default void adjusted() {
    }
  }

  // Enables or disables the cancel button of the pane that showWebBrowser() showed webBrowser in, if webBrowser is still there: it's disabled while there's
  // nothing to cancel
  default void enableWebBrowserCancel(Component webBrowser, boolean enable) {
  }

  // Takes webBrowser out of the pane that showWebBrowser() showed it in, if it's still there. The pane goes, unless the user pinned it: then it stays, blank.
  default void hideWebBrowser(Component webBrowser) {
  }

  String wideSpace();

  String invisibleSeparator();
}

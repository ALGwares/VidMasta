package main;

import de.javasoft.plaf.synthetica.SyntheticaLookAndFeel;
import debug.Debug;
import debug.Watchdog;
import gui.GUI;
import gui.SplashScreen;
import gui.UI;
import i18n.I18n;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import javax.swing.JOptionPane;
import javax.swing.UIManager;
import javax.swing.filechooser.FileSystemView;
import listener.ContentType;
import listener.FormattedNum;
import listener.GuiListener;
import listener.PlaylistItem;
import listener.Video;
import listener.VideoStrExportListener;
import listener.WorkerListener;
import proxy.ProxyListDownloader;
import search.PopularSearcher;
import search.RegularSearcher;
import search.download.Prefetcher;
import search.download.SubtitleFinder;
import search.download.VideoFinder;
import str.Str;
import torrent.Magnet;
import torrent.StreamingTorrentUtil;
import util.AbstractWorker;
import util.AbstractWorker.StateValue;
import util.Connection;
import util.Constant;
import util.IO;
import util.MediaPlayer;
import util.ModClass;
import util.ThreadUtil;
import util.ThrowableUtil;
import util.WindowsUtil;
import util.Worker;

public class Main implements WorkerListener {

  private static final long SHUTDOWN_TIMEOUT_SECS = 30;
  private static final String INSTANCE_FILE = Constant.APP_DIR + "instance" + Constant.TXT;
  private static File appLockFile;
  private static FileChannel appLockFileChannel;
  private static FileLock appLockFileLock;
  private static volatile ServerSocket instanceServer;
  private static Thread releaseSingleInstanceShutdownHook;
  private static volatile Frame mainFrame;
  private final GuiListener gui;
  private Updater updater;
  private RegularSearcher regularSearcher;
  private PopularSearcher popularSearcher;
  private VideoFinder summaryFinder, trailerFinder, torrentFinder;
  private ProxyListDownloader proxyDownloader;
  private SubtitleFinder subtitleFinder;
  private Worker streamingTorrentReloader;
  private Prefetcher prefetcher;

  static {
    suppressStdOutput();
    if (Debug.DEBUG) {
      Debug.startLog(new File(Constant.APP_DIR + Constant.DEBUG_LOG), new File(Constant.APP_DIR + Constant.OLD_DEBUG_LOG));
      Debug.println(Constant.APP_TITLE + ' ' + Constant.APP_VERSION + " started (Java " + System.getProperty("java.version") + ", " + System.getProperty(
              "sun.arch.data.model", "?") + "-bit, " + System.getProperty("os.name") + ' ' + System.getProperty("os.version") + ')');
    }
    System.setProperty("https.protocols", "TLSv1.2");
    System.setProperty("jdk.tls.allowUnsafeServerCertChange", String.valueOf(true));
    System.setProperty("sun.security.ssl.allowUnsafeRenegotiation", String.valueOf(true));
    System.setProperty("htmlFont1", "<font face=\"Verdana, Geneva, sans-serif\">");
    System.setProperty("htmlFont2", "<font face=\"Tahoma\">");
    System.setProperty("htmlFont3", "<font size=\"5\">");
    System.setProperty("msgComponentPreferredHeight", "70");
    I18n.setLocale(new Locale("en", "US"));
    Str.init(new StrUpdater());
    setLookAndFeel();
    singleInstance();
    Runtime.getRuntime().addShutdownHook(releaseSingleInstanceShutdownHook = new Thread() {
      @Override
      public void run() {
        releaseSingleInstance();
      }
    });
  }

  private Main() throws Exception {
    gui = UI.run(new Callable<GuiListener>() {
      @Override
      public GuiListener call() throws Exception {
        return new GUI(Main.this);
      }
    });
  }

  public static void init() {
    try {
      initialize();
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      // An exit chosen while VidMasta starts (such as File > Exit once the window shows) stops what the rest of the start needs, such as the workers
      if (ThreadUtil.isExiting()) {
        return;
      }
      JOptionPane.showMessageDialog(null, ThrowableUtil.toString(e), Constant.APP_TITLE, Constant.ERROR_MSG);
      IO.write(Constant.APP_DIR + Constant.ERROR_LOG, e);
      System.exit(-1);
    }
  }

  private static void initialize() throws Exception {
    final SplashScreen splashScreen = new SplashScreen();
    splashScreen.setVisible(true);
    final Rectangle initialSplashScreenBounds = splashScreen.getBounds();
    if (Constant.WINDOWS) {
      // Where Java draws without Direct3D (with GDI, where it can't use Direct3D), a screen's first GraphicsDevice.getConfigurations() asks Windows about
      // each of its pixel formats, which loads its OpenGL driver: up to a second, or many more while VidMasta starts (the event dispatch thread once waited
      // 9.8 s). Swing does that in the event dispatch thread for the first tooltip, so it's done here instead, while the window is made, as Java keeps the
      // answer. With Direct3D, it takes about a millisecond.
      Worker.submit(() -> {
        for (GraphicsDevice screen : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
          screen.getConfigurations();
        }
      });
      // A file chooser asks Windows' shell for the folder it starts in (the user's documents) and, for the look and feel's list of files, the desktop's icon,
      // as it's made, in the event dispatch thread when it's first used (see GUI). The first time a process asks for them, the shell loads what it needs for
      // them: the first file chooser took 1.2-2.2 s to show on Windows 7, and 5-17 s in Windows 10 and 11 test VMs whose shell files weren't in memory
      // (0.6-1.9 s with this). So they're asked for here instead, while the window is made, as the shell keeps what it loaded.
      Worker.submit(() -> {
        FileSystemView fileSystemView = FileSystemView.getFileSystemView();
        fileSystemView.getDefaultDirectory();
        fileSystemView.getSystemIcon(fileSystemView.getHomeDirectory());
      });
    }

    final Main main = new Main();
    final GUI gui = (GUI) main.gui;
    Watchdog.start(); // For the debug log, once the GUI is made, which takes a while
    // A summary's storyline and episodes come after the summary shows, so searching is only done once they've come too
    Connection.init(gui, () -> main.areWorkersDone() && VideoFinder.areSummaryWorkersDone());
    StreamingTorrentUtil.init(gui, main);
    Magnet.startNetworkAdapterMonitor(gui);

    for (int i = 0; i < Str.MAX_SUBDIRECTORIES; i++) {
      IO.fileOp(Constant.CACHE_DIR + i, IO.MK_DIR);
    }

    Runtime runtime = Runtime.getRuntime();
    runtime.removeShutdownHook(releaseSingleInstanceShutdownHook);
    runtime.addShutdownHook(new Thread() {
      @Override
      public void run() {
        // The JVM exits only once every shutdown hook is done, including BiglyBT's own. But stopping BiglyBT's downloads can take minutes or never end (such
        // as when it waits for disk writes that stalled), long after VidMasta's window is gone, and BiglyBT's own way out (System.exit()) doesn't work
        // during shutdown.
        ThreadUtil.haltIfShutdownHangs(SHUTDOWN_TIMEOUT_SECS);
        Watchdog.exiting(); // For the debug log, before the workers are stopped
        stopAnsweringInstances();
        gui.saveUserSettings();
        gui.savePlaylist();
        AbstractWorker.shutdown();
        removeTempFiles();
        gui.stopPosterCacher();
        Connection.stopStatusBar();
        StreamingTorrentUtil.stopPlayer();
        Magnet.stopAzureus();
        releaseSingleInstance(); // Only once BiglyBT has stopped, so that an instance started meanwhile waits instead of running a second BiglyBT
      }
    });

    removeTempFiles();
    IO.fileOp(Constant.TEMP_DIR, IO.MK_DIR);
    Connection.startStatusBar();
    Connection.startHttpClients();

    (new Timer()).schedule(new TimerTask() {
      @Override
      public void run() {
        main.updateStarted(true);
      }
    }, Calendar.getInstance().getTime(), 14400000);

    EventQueue.invokeLater(new Runnable() {
      @Override
      public void run() {
        try {
          if (!splashScreen.isVisible()) {
            System.exit(0);
          }
          if ((splashScreen.getExtendedState() & Frame.ICONIFIED) == Frame.ICONIFIED) {
            gui.setExtendedState(gui.getExtendedState() | Frame.ICONIFIED);
          }
          Rectangle splashScreenBounds = splashScreen.getBounds();
          if (!splashScreenBounds.equals(initialSplashScreenBounds)) {
            gui.setBounds(splashScreenBounds);
          }
          gui.setVisible(true);
          gui.resizeContent();
          gui.setInitialFocus();
          splashScreen.setVisible(false);
          gui.startPosterCacher();
          gui.doPopularVideosSearch(false, true, true, null);
          splashScreen.dispose();
          mainFrame = gui;
        } catch (Exception e) {
          if (Debug.DEBUG) {
            Debug.print(e);
          }
          if (ThreadUtil.isExiting()) { // As in init()
            return;
          }
          JOptionPane.showMessageDialog(null, ThrowableUtil.toString(e), Constant.APP_TITLE, Constant.ERROR_MSG);
          IO.write(Constant.APP_DIR + Constant.ERROR_LOG, e);
          System.exit(-1);
        }
      }
    });

    Worker.submit(() -> IO.listAllFiles(Constant.CACHE_DIR).stream().filter(file -> file.getName().endsWith(Constant.HTML) && IO.isFileTooOld(file,
            2592000000L)).forEach(File::delete)); // Warm and clean cache
    Magnet.initIpFilter();
    MediaPlayer.install();
    cleanUpAppDir();
    if (Constant.WINDOWS) {
      Worker.submit(WindowsUtil::removePeerBlock);
    }
  }

  // Only one instance runs per user: the one that holds the lock on the app folder's lock file. It listens on a local-only port, which it writes to a file
  // in the app folder with a random token, so that a second instance can bring its window to the front before exiting. (An RMI registry on port 1099 used to do
  // that, but it was reachable from the network, and that port is shared by every user and Java program on the computer.) An instance that is quitting no
  // longer answers, and a second instance waits for it to quit instead.
  private static void singleInstance() {
    try {
      appLockFile = new File(Constant.APP_DIR + "lock");
      appLockFileChannel = new RandomAccessFile(appLockFile, "rw").getChannel();
      if ((appLockFileLock = appLockFileChannel.tryLock()) == null && !showRunningInstance()) {
        appLockFileLock = awaitQuittingInstance();
      }
      if (appLockFileLock == null) {
        IO.close(appLockFileChannel);
        if (Debug.DEBUG) {
          Debug.println("Only 1 instance of " + Constant.APP_TITLE + " can run.");
        }
        System.exit(-1);
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }

    Thread instanceListener = new Thread(Main::listenForInstances, "single instance listener");
    instanceListener.setDaemon(true);
    instanceListener.start();
  }

  private static void listenForInstances() {
    try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
      instanceServer = server;
      String token = new BigInteger(128, new SecureRandom()).toString(Character.MAX_RADIX);
      IO.write(INSTANCE_FILE, server.getLocalPort() + " " + token);
      while (!server.isClosed()) {
        try (Socket socket = server.accept()) {
          socket.setSoTimeout(5000);
          if (token.equals(readLine(socket.getInputStream(), token.length() + 2))) {
            Frame frame = mainFrame;
            if (frame != null) {
              EventQueue.invokeLater(() -> UI.show(frame)); // Swing isn't thread-safe
            }
          }
        } catch (Exception e) {
          if (Debug.DEBUG && !server.isClosed()) {
            Debug.print(e);
          }
        }
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  // At most maxLength characters of the first line, so that a program that connects can't make this read go on and on
  private static String readLine(InputStream is, int maxLength) throws Exception {
    StringBuilder line = new StringBuilder(maxLength);
    for (int b; line.length() < maxLength && (b = is.read()) != -1 && b != '\n';) {
      line.append((char) b);
    }
    return line.toString().trim();
  }

  // Asks the running instance to show its window, and returns whether it got the request. It writes its port right after it starts, so this waits a few
  // seconds for that.
  private static boolean showRunningInstance() {
    for (int i = 0; i < 20; i++) {
      try {
        String[] portAndToken = IO.read(INSTANCE_FILE).trim().split(" ", 2);
        try (Socket socket = new Socket()) {
          socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), Integer.parseInt(portAndToken[0])), 2000);
          OutputStream os = socket.getOutputStream();
          os.write((portAndToken[1] + Constant.STD_NEWLINE).getBytes(Constant.UTF8));
          os.flush();
          return true;
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.println(e);
        }
        try {
          Thread.sleep(250);
        } catch (InterruptedException e2) {
          return false;
        }
      }
    }
    return false;
  }

  // Waits for an instance that holds the lock but doesn't answer, because it's quitting, to release the lock. It stops answering as it starts to quit, and
  // releases the lock only once BiglyBT has stopped (or its shutdown is halted), so that this instance doesn't run a second BiglyBT on the same folder
  // meanwhile. Returns the lock, or null if it's still held.
  private static FileLock awaitQuittingInstance() throws Exception {
    for (long endTime = System.currentTimeMillis() + (SHUTDOWN_TIMEOUT_SECS + 10) * 1000; System.currentTimeMillis() < endTime;) {
      try {
        Thread.sleep(250);
      } catch (InterruptedException e) {
        return null;
      }
      FileLock lock = appLockFileChannel.tryLock();
      if (lock != null) {
        return lock;
      }
    }
    return null;
  }

  static void removeTempFiles() {
    long maxAge = Long.parseLong(Str.get(608));
    for (File torrent : IO.listFiles(Constant.TORRENTS_DIR)) {
      if (IO.isFileTooOld(torrent, maxAge)) {
        IO.fileOp(torrent, IO.RM_FILE);
      }
    }
    IO.fileOp(Constant.TEMP_DIR, IO.RM_DIR);
  }

  // Stops answering other instances, so that one started from now on waits for this one to quit (awaitQuittingInstance)
  static void stopAnsweringInstances() {
    if (appLockFileLock != null) {
      IO.close(instanceServer);
      IO.fileOp(INSTANCE_FILE, IO.RM_FILE);
    }
  }

  // The lock file stays: deleting it after the lock is released could delete the lock file of an instance that just started
  static void releaseSingleInstance() {
    if (appLockFileLock != null) {
      stopAnsweringInstances();
      IO.release(appLockFileLock);
      IO.close(appLockFileChannel);
    }
  }

  private static boolean isWorkDone(Worker worker) {
    return worker == null || worker.getState() == StateValue.DONE;
  }

  private static void stop(Future<?> worker) {
    if (worker != null) {
      worker.cancel(true);
    }
  }

  @Override
  public boolean isSummarySearchDone() {
    return isWorkDone(summaryFinder);
  }

  @Override
  public boolean isTrailerSearchDone() {
    return isWorkDone(trailerFinder);
  }

  @Override
  public boolean isTorrentSearchDone() {
    return isWorkDone(torrentFinder);
  }

  private boolean areSearchersDone() {
    return isWorkDone(regularSearcher) && isWorkDone(popularSearcher);
  }

  @Override
  public boolean areWorkersDone() {
    return isSummarySearchDone() && isTrailerSearchDone() && isTorrentSearchDone() && areSearchersDone();
  }

  @Override
  public void regularSearchStarted(int numResultsPerSearch, Boolean isTVShow, Calendar startDate, Calendar endDate, String title, String[] genres,
          String[] languages, String[] countries, String minRating) {
    if (areSearchersDone()) {
      regularSearcher = new RegularSearcher(gui, numResultsPerSearch, isTVShow, startDate, endDate, title, genres, languages, countries, minRating);
      stopPrefetcher();
      regularSearcher.execute();
    }
  }

  @Override
  public void searchStopped(boolean isRegularSearcher) {
    stop(isRegularSearcher ? regularSearcher : popularSearcher);
  }

  @Override
  public void summarySearchStopped() {
    stop(summaryFinder);
  }

  @Override
  public void trailerSearchStopped() {
    stop(trailerFinder);
  }

  @Override
  public void torrentSearchStopped() {
    stop(torrentFinder);
  }

  @Override
  public void loadMoreSearchResults(boolean isRegularSearcher) {
    if (areSearchersDone()) {
      if (isRegularSearcher) {
        (regularSearcher = new RegularSearcher(regularSearcher)).execute();
      } else {
        (popularSearcher = new PopularSearcher(popularSearcher)).execute();
      }
    }
  }

  @Override
  public void popularSearchStarted(int numResultsPerSearch, boolean isTVShow, String[] languages, String[] countries, boolean isFeed, boolean startAsap) {
    if (areSearchersDone()) {
      popularSearcher = new PopularSearcher(gui, numResultsPerSearch, isTVShow, languages, countries, isFeed, startAsap);
      stopPrefetcher();
      popularSearcher.execute();
    }
  }

  @Override
  public void summarySearchStarted(int row, Video video, boolean read, VideoStrExportListener strExportListener) {
    if (isSummarySearchDone()) {
      startPrefetcher(summaryFinder = new VideoFinder(gui, ContentType.SUMMARY, row, video, strExportListener, false, read ? new Runnable() {
        @Override
        public void run() {
        }
      } : null));
      summaryFinder.execute();
    }
  }

  @Override
  public void trailerSearchStarted(final int row, final Video video, final VideoStrExportListener strExportListener) {
    if (isTrailerSearchDone()) {
      startPrefetcher(trailerFinder = new VideoFinder(gui, ContentType.TRAILER, row, video, strExportListener, false, new Runnable() {
        @Override
        public void run() {
          UI.run(false, new Runnable() {
            @Override
            public void run() {
              trailerFinder.cancel(true);
              (trailerFinder = new VideoFinder(gui, ContentType.TRAILER, row, video, strExportListener)).execute();
            }
          });
        }
      }));
      trailerFinder.execute();
    }
  }

  @Override
  public void torrentSearchStarted(ContentType contentType, int row, Video video, VideoStrExportListener strExportListener) {
    if (isTorrentSearchDone()) {
      Magnet.startAzureus(gui);
      startPrefetcher(torrentFinder = new VideoFinder(gui, contentType, row, video, strExportListener));
      torrentFinder.execute();
    }
  }

  @Override
  public Future<?> torrentSearchStarted(Video video) {
    Magnet.startAzureus(gui);
    AbstractWorker<?> videoFinder = new VideoFinder(gui, ContentType.DOWNLOAD1, -1, video, null);
    videoFinder.execute();
    return videoFinder;
  }

  @Override
  public void proxyListDownloadStarted() {
    if (isWorkDone(proxyDownloader)) {
      (proxyDownloader = new ProxyListDownloader(gui)).execute();
    }
  }

  @Override
  public void subtitleSearchStarted(String format, String languageID, Video video, boolean firstMatch, VideoStrExportListener strExportListener) {
    if (isWorkDone(subtitleFinder)) {
      (subtitleFinder = new SubtitleFinder(gui, true, format, languageID, video, firstMatch, strExportListener)).execute();
    }
  }

  @Override
  public Future<?> subtitleSearchStarted(String format, String languageID, Video video) {
    SubtitleFinder altSubtitleFinder = new SubtitleFinder(gui, false, format, languageID, video, true, null);
    altSubtitleFinder.execute();
    return altSubtitleFinder;
  }

  @Override
  public void subtitleSearchStopped() {
    stop(subtitleFinder);
  }

  @Override
  public void updateStarted(boolean silent) {
    if (isWorkDone(updater)) {
      (updater = new Updater(gui, silent)).execute();
    }
  }

  @Override
  public void portChanged(int port) {
    Magnet.changePorts(port);
  }

  @Override
  public void initPlaylist() throws Exception {
    Magnet.startAzureus(gui);
    Magnet.waitForAzureusToStart();
    StreamingTorrentUtil.startPlayer();
  }

  @Override
  public void stream(String magnetLink, String name) {
    StreamingTorrentUtil.stream(magnetLink, name, false);
  }

  @Override
  public void playMagnetLink(String magnetLink, String name) {
    playWhenAzureusStarts(() -> StreamingTorrentUtil.stream(magnetLink, name, true));
  }

  @Override
  public void playTorrentFile(File torrentFile) {
    playWhenAzureusStarts(StreamingTorrentUtil.torrentFileStreamer(torrentFile)); // Reads the file now, before the drop or paste is done
  }

  // The playlist needs BiglyBT to have started, which takes a while the first time
  private void playWhenAzureusStarts(Runnable play) {
    Magnet.startAzureus(gui);
    Worker.submit(() -> {
      try {
        Magnet.waitForAzureusToStart();
        play.run();
      } catch (Exception e) {
        gui.error(e);
      }
    });
  }

  @Override
  public void networkSettingsChanged() {
    if (gui != null) {
      Magnet.changeNetworkSettings(gui);
    }
  }

  @Override
  public void reloadGroup(PlaylistItem playlistItem) {
    if (isWorkDone(streamingTorrentReloader)) {
      (streamingTorrentReloader = StreamingTorrentUtil.torrentReloader(playlistItem)).execute();
    }
  }

  @Override
  public FormattedNum playlistItemSize(long size) {
    return StreamingTorrentUtil.size(size);
  }

  @Override
  public FormattedNum playlistItemProgress(double progress) {
    return StreamingTorrentUtil.progress(progress, "");
  }

  @Override
  public PlaylistItem playlistItem(String groupID, String uri, File groupFile, int groupIndex, String name, boolean isFirstVersion) {
    return StreamingTorrentUtil.playlistItem(groupID, uri, groupFile, groupIndex, name, isFirstVersion);
  }

  @Override
  public synchronized void changeLocale(Locale locale) {
    I18n.setLocale(locale);
    Magnet.localeChanged();
  }

  private void startPrefetcher(VideoFinder videoFinder) {
    if (prefetcher == null) {
      (prefetcher = new Prefetcher(videoFinder)).execute();
    } else if (!prefetcher.isForRow(videoFinder.row) || (!prefetcher.isForContentType(videoFinder.contentType) && prefetcher.getState() != StateValue.DONE)) {
      prefetcher.cancel(true);
      (prefetcher = new Prefetcher(videoFinder)).execute();
    }
  }

  private void stopPrefetcher() {
    if (prefetcher != null) {
      prefetcher.cancel(true);
      prefetcher = null;
    }
  }

  private static void cleanUpAppDir() {
    try {
      File cleanVersion = new File(Constant.APP_DIR, "clean" + Constant.APP_VERSION);
      if (cleanVersion.exists()) {
        return;
      }
      IO.fileOp(cleanVersion, IO.MK_FILE);

      Pattern filenameRegex = Pattern.compile("(?!((" + Pattern.quote(cleanVersion.getName()) + ")|(" + Pattern.quote(Constant.UPDATE_FILE) + ")|("
              + Pattern.quote(Constant.USER_SETTINGS) + ")|(" + Pattern.quote(Magnet.VUZE_VERSION)
              + ")|(" + Pattern.quote(Str.get(697)) + ")|(" + Pattern.quote(Str.get(899)) + ")|(" + Pattern.quote(Str.get(911)) + ")|(" + Pattern.quote(Str.get(
              Constant.WINDOWS ? 836 : (Constant.MAC ? 840 : 844))) + ")|(" + Pattern.quote(AppUpdater.APP_UPDATER)
              + ")))((clean[\\d\\.]++)|(update\\d*+\\.txt)|(userSettings\\d*+\\.txt)|(vuze\\d*+)|(biglybt\\d*+)|(ipfilter[\\d\\.]*+)"
              + "|(ipfilter\\.((dat)|(txt)))|(peerblockConf[\\d\\.]++)|(vlc\\-[\\d\\.]++)|(ffmpeg\\-[\\d\\.\\-]++)|(firefox\\-[\\d\\.\\-]++)"
              + "|(update(r|(Fail))[\\d\\.]++)|(peerblock)|(jre\\-8u9[12]\\-windows\\-i586\\.exe)|(vidmasta\\-setup\\-21\\.[67]\\.exe)"
              + "|(java\\d*+Version_?+\\d*+\\.txt)|(BitTorrentClient\\d*+\\.cer)|(torrents)|(curl\\-impersonate\\-[\\d\\.]++))");
      Arrays.stream(IO.listFiles(Constant.APP_DIR)).filter(file -> filenameRegex.matcher(file.getName()).matches()).forEach(file -> IO.fileOp(file,
              file.isDirectory() ? IO.RM_DIR : IO.RM_FILE));
      if (Arrays.stream(IO.listFiles(Constant.CACHE_DIR)).anyMatch(File::isFile)) { // Backward compatibility
        IO.listAllFiles(Constant.CACHE_DIR).stream().filter(File::isFile).forEach(File::delete);
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  private static void suppressStdOutput() {
    if (Debug.DEBUG) {
      return;
    }
    try {
      System.setErr(new PrintStream(new OutputStream() {
        @Override
        public void write(int b) {
        }
      }));
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    try {
      System.setOut(new PrintStream(new OutputStream() {
        @Override
        public void write(int b) {
        }
      }));
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  private static void setLookAndFeel() {
    try {
      String classNamePrefix = "de.javasoft.plaf.synthetica.Synthetica", rootPaneUIClass = classNamePrefix + "RootPaneUI", anonymousInnerClass1 = "$1";
      ModClass.mod(Arrays.stream((new File((new File("target")).exists() ? Constant.PROGRAM_DIR + "target" : Constant.PROGRAM_DIR, "lib")).listFiles()).filter(
              lib -> lib.getName().startsWith("synthetica-")).findFirst().get().getPath(), new ModClass(rootPaneUIClass, new byte[]{0, 2, 4, -84, 0},
                      new byte[]{0, 2, 3, -84, 0}), new ModClass(rootPaneUIClass + anonymousInnerClass1, new byte[]{71, 16, 16, 96, -75}, new byte[]{71, 16, 0,
        96, -75}), new ModClass(classNamePrefix + "LookAndFeel" + anonymousInnerClass1, new byte[]{0, 29, -103, 0, 6}, new byte[]{0, 29, -102, 0, 6}));
      UIManager.put("Synthetica.menuItem.toolTipEnabled", true);
      SyntheticaLookAndFeel.setLookAndFeel("de.javasoft.plaf.synthetica.SyntheticaBlackMoonLookAndFeel");
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
      try {
        System.setProperty("htmlFont1", "<font face=\"Verdana, Geneva, sans-serif\" size=\"3\">");
        System.setProperty("htmlFont2", "<font face=\"Tahoma\" size=\"3\">");
        System.setProperty("htmlFont3", "<font size=\"4\">");
        System.setProperty("msgComponentPreferredHeight", "77");
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
      } catch (Throwable t2) {
        if (Debug.DEBUG) {
          Debug.print(t2);
        }
        System.setProperty("msgComponentPreferredHeight", "85");
      }
    }
  }
}

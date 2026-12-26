package util;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.net.InetAddresses;
import debug.Debug;
import java.awt.Desktop;
import java.awt.Desktop.Action;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MalformedURLException;
import java.net.PasswordAuthentication;
import java.net.Proxy;
import java.net.Proxy.Type;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalQueries;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.management.ObjectName;
import listener.DomainType;
import listener.GuiListener;
import listener.StrUpdateListener.UpdateListener;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.concurrent.ConcurrentException;
import org.apache.commons.lang3.concurrent.LazyInitializer;
import org.apache.commons.lang3.function.TriFunction;
import org.awaitility.Awaitility;
import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.Keys;
import org.openqa.selenium.NoSuchSessionException;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.PageLoadStrategy;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.UnexpectedAlertBehaviour;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WindowType;
import org.openqa.selenium.devtools.DevTools;
import org.openqa.selenium.devtools.Event;
import org.openqa.selenium.devtools.v113.network.Network;
import org.openqa.selenium.devtools.v113.network.model.CookieSameSite;
import org.openqa.selenium.devtools.v113.network.model.TimeSinceEpoch;
import org.openqa.selenium.firefox.FirefoxCommandContext;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxDriver.SystemProperty;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.firefox.FirefoxProfile;
import org.openqa.selenium.firefox.GeckoDriverService;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.json.Json;
import org.openqa.selenium.remote.UnreachableBrowserException;
import org.openqa.selenium.remote.http.ClientConfig;
import org.openqa.selenium.remote.http.netty.NettyClient;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.rauschig.jarchivelib.ArchiverFactory;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;
import org.sqlite.SQLiteJDBCLoader;
import str.Str;
import util.function.ThrowingBiFunction;
import util.function.ThrowingConsumer;
import util.function.ThrowingFunction;
import util.function.ThrowingRunnable;
import util.function.ThrowingSupplier;
import util.function.ThrowingUtil;

public class Connection {

  private static GuiListener guiListener;
  private static Callable<Boolean> isSearchingDone;
  // Tasks that runWhenNotSearching() is running, which are paused if a search starts before they finish
  private static final Set<PausableTask> pausableTasks = ConcurrentHashMap.newKeySet();
  private static final ThreadLocal<PausableTask> currentPausableTask = new ThreadLocal<>();
  private static final AtomicBoolean isWatchingForSearches = new AtomicBoolean();
  private static final AtomicInteger numCacheRefreshes = new AtomicInteger(); // Unfinished background refreshes of cached pages
  // Set once the JVM is shutting down, after which no web browser or curl process is started, since it could outlive the JVM
  private static final AtomicBoolean isShuttingDown = new AtomicBoolean();
  private static final StatusBar statusBar = new StatusBar();
  public static final int MAX_NUM_REDIRECTS = 3;
  private static final Lock downloadLinkInfoProxyLock = new ReentrantLock();
  private static final AtomicBoolean downloadLinkInfoFail = new AtomicBoolean();
  private static final Cache<String, Boolean> shortTimeoutUrls = CacheBuilder.newBuilder().expireAfterWrite(10, TimeUnit.MINUTES).build();
  private static int numDownloadLinkInfoDeproxiers;
  private static UpdateListener deproxyDownloadLinkInfo;
  private static boolean reproxyDownloadLinkInfoUrlSet;
  private static volatile String downloadLinkInfoFailUrl;
  public static final File WEB_BROWSER_PROFILE = new File(Constant.APP_DIR, "webBrowserProfile");
  public static final File WEB_BROWSER_COOKIE_DB = new File(WEB_BROWSER_PROFILE, "cookies.sqlite");
  private static final Object sqliteLoadLock = new Object(); // See loadSqlite()
  private static volatile boolean isSqliteLoaded;
  // Whether loading SQLite's native library failed last time, when, and why (null if it only said that it didn't load), guarded by sqliteLoadLock
  private static boolean isSqliteLoadFailed;
  private static long sqliteLoadFailTime;
  private static Throwable sqliteLoadError;
  private static final long SQLITE_LOAD_RETRY_NANOS = TimeUnit.MINUTES.toNanos(1);
  // The load of SQLite's native library that hasn't ended yet (null for none), and when it started, guarded by sqliteLoadLock (see loadSqlite())
  private static FutureTask<Boolean> sqliteLoader;
  private static long sqliteLoadStartTime;
  private static final long SQLITE_LOAD_WAIT_NANOS = TimeUnit.SECONDS.toNanos(30);
  public static final File COOKIES = new File(Constant.APP_DIR, "cookies.txt");
  private static final AtomicReference<Consumer<String>> webBrowserRequestListener = new AtomicReference<>();
  private static final AtomicReference<Consumer<String>> webBrowserResponseListener = new AtomicReference<>();
  private static volatile Proxy webBrowserProxy = Proxy.NO_PROXY;
  // Page loads share the web browser through its read lock by loading in separate windows, while its write lock gives exclusive use of the web browser, such
  // as to drive it for a custom request, change its proxy or restart it
  private static final ReentrantReadWriteLock webBrowserLock = new ReentrantReadWriteLock(true);
  private static final ReentrantLock webBrowserChangeLock = new ReentrantLock(), standaloneWebBrowserLock = new ReentrantLock();
  // Held while the web browser's processes are stopped (as creating the web browser does) and while a standalone web browser starts, so that a standalone web
  // browser started by a run that took standaloneWebBrowserLock after the stopping checked it isn't stopped too
  private static final Lock webBrowserKillLock = new ReentrantLock();
  private static final AtomicReference<FirefoxDriver> restartedWebBrowser = new AtomicReference<>();
  private static final int MAX_NUM_WEB_BROWSER_WINDOWS = maxNumWebBrowserWindows();
  private static final AtomicReference<WebBrowserWindows> webBrowserWindows = new AtomicReference<>();
  private static final ThrowingRunnable webBrowserSleep = () -> Thread.sleep(Integer.parseInt(Str.get(931)));
  private static final AtomicBoolean webBrowserInitShowStatus = new AtomicBoolean(), curlInitShowStatus = new AtomicBoolean();
  private static final AtomicBoolean webBrowserInitialized = new AtomicBoolean();
  private static final AtomicReference<HttpClientInitializer<FirefoxDriver>> webBrowserDriver = new AtomicReference<>();
  private static final AtomicReference<FirefoxDriver> lastWebBrowserDriver = new AtomicReference<>();
  private static final AtomicBoolean webBrowserQuit = new AtomicBoolean(), webBrowserShutdownHookAdded = new AtomicBoolean();
  private static final int WEB_BROWSER_QUIT_TIMEOUT_SECS = 10;
  // How long a WebDriver command can go unanswered before the web browser counts as hung (instead of Selenium's 3 minutes). Commands normally answer within a
  // second, as page loads don't wait in them (see WebBrowserWindow.load()), while starting the web browser can take longer on a busy computer.
  private static final Duration WEB_BROWSER_COMMAND_TIMEOUT = Duration.ofSeconds(90);
  // A web browser that's running out of memory, which the next request restarts (see checkWebBrowserMemory())
  private static final AtomicReference<FirefoxDriver> lowMemoryWebBrowser = new AtomicReference<>();
  // How long that restart waits for the requests using the web browser to end before it kills the web browser (see lockWebBrowserForChange())
  private static final long WEB_BROWSER_RESTART_WAIT_SECS = 30;
  private static final AtomicLong nextWebBrowserMemoryCheckTime = new AtomicLong(System.nanoTime()); // In System.nanoTime()'s terms
  private static volatile boolean isWebBrowserMemoryCheckOff; // Such as when JNA's native library can't be loaded
  // The last web browser that was killed for not responding (see killHungWebBrowser())
  private static final AtomicReference<FirefoxDriver> killedWebBrowser = new AtomicReference<>();
  // On Windows, the last web browser created and when its main process started (see killHungWebBrowser())
  private static final AtomicReference<Map.Entry<FirefoxDriver, Long>> lastWebBrowserStartTime = new AtomicReference<>();
  private static volatile long webBrowserRetryNanoTime; // A monotonic time, unlike the wall clock, which can be corrected backwards
  private static volatile int numWebBrowserFailures;
  // Cookies of websites with checks (host + ' ' + name -> cookie string): those that the checks set, and the websites' others that the standalone web browser
  // had with them
  private static final ConcurrentMap<String, String> webBrowserCookies = new ConcurrentHashMap<>(4);
  // webBrowserCookies entries that a standalone web browser run is trying out before it ends early (see getSourceCodeHelper), with the entries that they
  // replaced ("" for none), which the run puts back unless they get the page. Requests send what they try, but don't count it as a change of cookies.
  private static final ConcurrentMap<String, String> testedCookies = new ConcurrentHashMap<>(4);
  // For each website (see websiteHost()), when its last background run of the standalone web browser started, in System.nanoTime()'s terms (see
  // startBackgroundRun())
  private static final ConcurrentMap<String, Long> backgroundRunTimes = new ConcurrentHashMap<>(4);
  private static final long BACKGROUND_RUN_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(5);
  // The response code that getSourceCodeHelper's retry with the standalone web browser takes for a background run
  private static final int BACKGROUND_RUN = Integer.MIN_VALUE;
  // Hosts whose saved cookies the WebDriver browser has, or is loading (see WebBrowserRequest.loadCookies())
  private static final Set<String> webBrowserHosts = new ConcurrentSkipListSet<>();
  // A lock for each host, so that its cookies load for one request at a time, and a request that finds them loaded can count on them (see loadCookies())
  private static final ConcurrentMap<String, ReentrantLock> webBrowserCookieLoadLocks = new ConcurrentHashMap<>(4);
  private static final Set<String> initErrors = new CopyOnWriteArraySet<>();
  // Requests wait for the first initialization of curl. After it fails, initialization is retried in the background, without requests waiting for it, since the
  // cause can be temporary: right after a cold boot, curl once hung at startup without any output, for hours.
  private static final HttpClientInitializer<List<String>> firstCurlInit = new HttpClientInitializer<List<String>>() {
    @Override
    protected List<String> initialize() {
      return initCurl();
    }
  };
  private static volatile List<String> retriedCurlCmd;
  private static final AtomicBoolean isRetryingCurlInit = new AtomicBoolean();
  private static volatile long curlInitRetryNanoTime; // A monotonic time, unlike the wall clock, which can be corrected backwards after a cold boot
  private static volatile int numCurlInitFailures;
  private static final Set<Process> curlProcesses = ConcurrentHashMap.newKeySet();
  private static final AtomicBoolean curlShutdownHookAdded = new AtomicBoolean();
  // Hosts whose connections rejected ECH (Encrypted Client Hello), such as through antivirus HTTPS scanning, so that later requests don't try it again
  private static final Set<String> echRejectingHosts = ConcurrentHashMap.newKeySet();

  // Returns the command (curl and its arguments) that a request's arguments are added to, or null if curl is unavailable
  private static List<String> curlCommand() throws ConcurrentException {
    return curlCommand(false);
  }

  // Like curlCommand(), for a request that shows its status: while it waits for curl's first initialization, the status bar shows that it's initializing
  private static List<String> curlCommand(boolean showStatus) throws ConcurrentException {
    List<String> curlCmd = firstCurlInit.get(showStatus);
    if (curlCmd == null && (curlCmd = retriedCurlCmd) == null && System.nanoTime() - curlInitRetryNanoTime >= 0 && isRetryingCurlInit.compareAndSet(false,
            true)) {
      Worker.submit(() -> {
        try {
          retriedCurlCmd = initCurl();
        } finally {
          isRetryingCurlInit.set(false);
        }
      });
    }
    return curlCmd;
  }

  // A lazy initialization of curl or the web browser. While a request that shows its status waits for it, whether the initialization runs in the request's
  // thread or in another one (such as at startup), the status bar shows that the request is initializing.
  private abstract static class HttpClientInitializer<T> extends LazyInitializer<T> {

    private volatile boolean isInitialized;

    @Override
    public T get() throws ConcurrentException {
      T httpClient = super.get();
      isInitialized = true;
      return httpClient;
    }

    T get(boolean showStatus) throws ConcurrentException {
      if (!showStatus || isInitialized) {
        return get();
      }
      Thread thread = Thread.currentThread();
      String prevMsg = statusBar.get(thread), msg = ' ' + Str.str("initializing") + "...";
      statusBar.set(thread, msg);
      try {
        return get();
      } finally {
        statusBar.replace(thread, msg, prevMsg); // Back to the request's own message, if it had one
      }
    }
  }

  // Returns curl's command, or null if curl is unavailable
  private static List<String> initCurl() {
    try {
      File curlDir = new File(Constant.APP_DIR, "curl"), curlIndicator = new File(Constant.APP_DIR, Str.get(911));
      if (!curlIndicator.exists()) {
        File curlCompressed = new File(Constant.APP_DIR, Str.get(925));
        saveData(Str.get(Constant.WINDOWS ? 908 : (Constant.MAC ? 909 : 910)), curlCompressed.getPath(), DomainType.UPDATE, curlInitShowStatus.get());
        try {
          IO.fileOp(curlDir, IO.RM_DIR);
          ArchiverFactory.createArchiver(curlCompressed).extract(curlCompressed, new File(curlDir, curlIndicator.getName()));
          IO.fileOp(curlIndicator, IO.MK_FILE);
        } finally {
          IO.fileOp(curlCompressed, IO.RM_FILE);
        }
      }
      List<String> curlCmd = curlCommand(IO.findFile(curlDir, Regex.pattern(912)));
      List<String> curlArgs = new ArrayList<>(curlCmd);
      Collections.addAll(curlArgs, Regex.split(929, Constant.SEPARATOR1));
      Process curlProcess = startCurl(curlArgs);
      try {
        StringBuffer curlOutput = new StringBuffer(512);
        Worker.submit(() -> {
          try (BufferedReader br = new BufferedReader(new InputStreamReader(curlProcess.getInputStream(), Constant.UTF8))) {
            String line;
            while ((line = br.readLine()) != null) {
              curlOutput.append(line).append(Constant.NEWLINE);
            }
          }
        });
        // Generous, because the first run after a cold boot can be slow, such as while antivirus scans curl
        if (!curlProcess.waitFor(30, TimeUnit.SECONDS)) {
          throw new RuntimeException("\n" + curlOutput + "\nCurl initialization timed out.");
        }
        int exitValue = curlProcess.exitValue();
        if (exitValue != 0) {
          throw new RuntimeException("\n" + curlOutput + "\nCurl initialization bad exit value: " + exitValue + ".");
        }
      } finally {
        stopCurl(curlProcess);
      }
      numCurlInitFailures = 0;
      if (Debug.DEBUG) {
        Debug.println("curl initialized: " + curlCmd);
      }
      return Collections.unmodifiableList(curlCmd);
    } catch (Exception e) {
      Throwable cause = ThrowableUtil.rootCause(e);
      if (cause instanceof InterruptedException || cause instanceof CancellationException || isShuttingDown.get()) {
        ThrowingUtil.sneakyThrow(e); // Not a failure, such as when the curl stopper killed curl
      }
      int numFailures = ++numCurlInitFailures;
      if (numFailures == 1) { // Not reported, since initialization is retried right away: a new process can work where one hung
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      } else {
        handleInitError(e, numFailures == 2);
      }
      curlInitRetryNanoTime = System.nanoTime() + (numFailures == 1 ? 0 : (TimeUnit.MINUTES.toNanos(1) << Math.min(numFailures - 2, 5))); // Then 1 to 32 minutes
      return null;
    }
  }

  // Starts curl, which is killed if the app exits while it runs
  private static Process startCurl(List<String> curlArgs) throws IOException {
    if (curlShutdownHookAdded.compareAndSet(false, true)) {
      addShutdownHook(new Thread(() -> {
        isShuttingDown.set(true);
        curlProcesses.forEach(Process::destroy);
      }, "curl stopper"));
    }
    checkNotShuttingDown();
    Process curlProcess = (new ProcessBuilder(curlArgs)).redirectErrorStream(true).start();
    curlProcesses.add(curlProcess);
    if (isShuttingDown.get()) { // The curl stopper could have run before this process was added
      stopCurl(curlProcess);
      checkNotShuttingDown();
    }
    return curlProcess;
  }

  // Fails once the JVM is shutting down, so that a request doesn't start a web browser or curl process that could outlive the JVM
  private static void checkNotShuttingDown() {
    if (isShuttingDown.get()) {
      throw new CancellationException("shutting down");
    }
  }

  // Fails like checkNotShuttingDown() if the JVM is already shutting down, which is when the JVM refuses new shutdown hooks (such as when the app is closed
  // while the web browser starts for the first time)
  private static void addShutdownHook(Thread hook) {
    try {
      Runtime.getRuntime().addShutdownHook(hook);
    } catch (IllegalStateException e) {
      isShuttingDown.set(true);
      checkNotShuttingDown();
    }
  }

  // Kills curl unless it has exited. On Windows, that's curl itself rather than its wrapper (see curlCommand(File)).
  private static void stopCurl(Process curlProcess) {
    curlProcess.destroy();
    curlProcesses.remove(curlProcess);
  }

  // On Windows, curl comes with a batch file wrapper that only adds the arguments for impersonating a web browser. Running curl itself with those arguments
  // instead means that destroying the process kills curl, whereas destroying the wrapper only kills its cmd.exe, leaving curl running (and holding the output
  // pipe open). Falls back to the wrapper unless its command line is in the expected form: "%~dp0curl.exe" arguments %*
  private static List<String> curlCommand(File wrapper) {
    if (Constant.WINDOWS && wrapper.getName().toLowerCase(Locale.ENGLISH).endsWith(".bat")) {
      try {
        String wrapperDir = "%~dp0";
        for (String line : Files.readAllLines(wrapper.toPath(), StandardCharsets.ISO_8859_1)) {
          if (!(line = line.trim()).endsWith("%*")) {
            continue;
          }
          List<String> curlCmd = new ArrayList<>(8);
          Matcher arg = Regex.matcher("(?:[^\\s\"]++|\"[^\"]*+\")++", line.substring(0, line.length() - 2));
          while (arg.find()) {
            curlCmd.add(arg.group().replace("\"", ""));
          }
          // Apart from the wrapper's directory, the wrapper's command must be literal, with nothing for cmd.exe to expand
          if (!curlCmd.isEmpty() && StringUtils.startsWithIgnoreCase(curlCmd.get(0), wrapperDir) && curlCmd.stream().noneMatch(currArg -> StringUtils.containsAny(
                  StringUtils.removeStartIgnoreCase(currArg, wrapperDir), '%', '!', '^'))) {
            File curlExe = new File(wrapper.getParentFile(), curlCmd.get(0).substring(wrapperDir.length()));
            if (curlExe.isFile()) {
              curlCmd.set(0, curlExe.getPath());
              return curlCmd;
            }
          }
          break;
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
      if (Debug.DEBUG) {
        Debug.println("running curl through its wrapper: " + wrapper);
      }
    }
    return Lists.newArrayList(wrapper.getPath());
  }

  // Returns the web browser, or null if it's unavailable. While a request that shows its status waits for the web browser to be created, the status bar shows
  // that it's initializing.
  private static FirefoxDriver createWebBrowser(boolean restart, boolean showStatus) throws Exception {
    checkNotShuttingDown(); // Such as a restart after the shutdown hook quit the web browser
    HttpClientInitializer<FirefoxDriver> prevWebBrowserDriver;
    if (restart) {
      webBrowserDriver.set(null);
    } else if ((prevWebBrowserDriver = webBrowserDriver.get()) != null && prevWebBrowserDriver.get(showStatus) == null
            && System.nanoTime() - webBrowserRetryNanoTime >= 0 && !standaloneWebBrowserLock.isLocked()) {
      // Try again in case the failure to create it was temporary, but not during a standalone web browser run: creating the web browser stops every process
      // started from its executable, which the standalone web browser shares
      webBrowserDriver.compareAndSet(prevWebBrowserDriver, null);
    }
    webBrowserDriver.compareAndSet(null, new HttpClientInitializer<FirefoxDriver>() {
      @Override
      protected FirefoxDriver initialize() {
        try {
          File webBrowserDir = new File(Constant.APP_DIR, "webBrowser");
          File firefoxBinary = new File(webBrowserDir, Str.get(Constant.WINDOWS ? 838 : (Constant.MAC ? 842 : 846)));
          File firefoxDriver = new File(webBrowserDir, Str.get(Constant.WINDOWS ? 837 : (Constant.MAC ? 841 : 845)));
          // Stops the web browser's processes, and others started from its executables (such as those that an earlier run of the app left running), but not a
          // standalone web browser that a run is using (such as one in VidMasta's window, where a person can be doing a website's check), unless the app is
          // shutting down
          Consumer<Boolean> killWebBrowser = wait -> {
            if (isShuttingDown.get()) {
              killProcesses(wait, false, firefoxBinary, firefoxDriver);
              return;
            }
            webBrowserKillLock.lock(); // Until the processes are stopped, so that no standalone web browser starts after the check (see webBrowserKillLock)
            try {
              killProcesses(wait, standaloneWebBrowserLock.isLocked(), firefoxBinary, firefoxDriver);
            } finally {
              webBrowserKillLock.unlock();
            }
          };
          killWebBrowser.accept(true);

          File firefoxIndicator = new File(Constant.APP_DIR, Str.get(Constant.WINDOWS ? 836 : (Constant.MAC ? 840 : 844)));
          if (!firefoxIndicator.exists()) {
            String zipFile = firefoxIndicator.getPath() + Constant.ZIP;
            try {
              saveData(Str.get(Constant.WINDOWS ? 839 : (Constant.MAC ? 843 : 847)), zipFile, DomainType.UPDATE, webBrowserInitShowStatus.get());
              try {
                IO.fileOp(webBrowserDir, IO.RM_DIR);
                IO.unzip(zipFile, IO.dir(webBrowserDir.getPath()));
                Files.walk(webBrowserDir.toPath()).map(Path::toFile).filter(File::isFile).forEach(file -> file.setExecutable(true));
                IO.fileOp(firefoxIndicator, IO.MK_FILE);
              } finally {
                IO.fileOp(zipFile, IO.RM_FILE);
              }
            } catch (Exception e) {
              throw new RuntimeException(e);
            }
          }
          disableWebBrowserUpdates(firefoxBinary);

          System.setProperty(GeckoDriverService.GECKO_DRIVER_EXE_PROPERTY, firefoxDriver.getPath());
          System.setProperty(SystemProperty.BROWSER_BINARY, firefoxBinary.getPath());
          FirefoxOptions options = new FirefoxOptions();
          options.setBinary(firefoxBinary.getPath());
          options.setAcceptInsecureCerts(true);
          options.setUnhandledPromptBehaviour(UnexpectedAlertBehaviour.ACCEPT);
          // FirefoxDriver.get() returns without waiting for the page to load so that pages can load concurrently in separate windows (see
          // WebBrowserWindow.load())
          options.setPageLoadStrategy(PageLoadStrategy.NONE);
          options.addArguments(Regex.split(848, Constant.SEPARATOR1));
          FirefoxProfile profile = new FirefoxProfile();
          Arrays.stream(Regex.split(849, Constant.SEPARATOR2)).map(pref -> Regex.split(pref, Constant.SEPARATOR1)).forEach(pref -> profile.setPreference(pref[0],
                  Regex.isMatch(pref[1], "(true)|(false)") ? Boolean.parseBoolean(pref[1]) : (Regex.isMatch(pref[1], "\\d++") ? Integer.parseInt(pref[1])
                  : pref[1])));
          Arrays.asList(869, 870).forEach(i -> profile.setPreference(Str.get(i), Constant.TEMP_DIR));
          options.setProfile(profile);
          if (webBrowserShutdownHookAdded.compareAndSet(false, true)) { // Once instead of for every web browser
            addShutdownHook(new Thread(() -> {
              isShuttingDown.set(true);
              webBrowserQuit.set(true);
              FirefoxDriver tempDriver = lastWebBrowserDriver.get();
              if (tempDriver != null) {
                quitWebBrowser(tempDriver);
              }
              killWebBrowser.accept(false);
            }));
          }

          System.setErr(new PrintStream(new OutputStream() {
            private final StringBuffer line = new StringBuffer(1024);

            @Override
            public void write(int b) {
              if (webBrowserQuit.get()) {
                return;
              }
              if (b == '\n') {
                String str = line.toString().toUpperCase(Locale.ENGLISH);
                if (StringUtils.containsAny(str, "FATAL:", "FATAL\t", "SEVERE:", "SEVERE\t", "ERROR:", "ERROR\t", "WARNING:", "WARNING\t", "WARN:", "WARN\t")
                        && !StringUtils.containsAny(str, "CONSOLE.ERROR:", "CONSOLE.WARN:", "JAVASCRIPT ERROR:", "JAVASCRIPT WARNING:",
                                "\"MESSAGE\":\"LOG.CLEAR\"", "UNKNOWNMETHODERROR: LOG.CLEAR:", "\tTLS CERTIFICATE ERRORS ",
                                "\tINVALID BROWSER PREFERENCES FOR CDP.")) {
                  Debug.println(StringUtils.stripEnd(line.toString(), "\r")); // A line can end with \r\n
                }
                line.setLength(0);
              } else {
                line.append((char) b);
              }
            }
          }));

          FirefoxDriver driver = null;
          DevTools tempDevTools = null;
          for (int attempt = 1; tempDevTools == null; attempt++) {
            try {
              checkNotShuttingDown(); // Such as when the app was closed since the previous attempt
              initWebBrowserHttpClient();
              driver = new FirefoxDriver(GeckoDriverService.createDefaultService(), options, ClientConfig.defaultConfig().readTimeout(
                      WEB_BROWSER_COMMAND_TIMEOUT));
              if (Constant.WINDOWS) { // While the web browser surely runs, as it just answered
                lastWebBrowserStartTime.set(Maps.immutableEntry(driver, webBrowserStartTime(driver)));
              }
              lastWebBrowserDriver.set(driver);
              if (isShuttingDown.get()) { // The shutdown hook could have missed this web browser
                killWebBrowser.accept(false);
                checkNotShuttingDown();
              }
              keepWebBrowserAfterContentProcessCrash(driver);
              // Firefox usually answers within a tenth of a second, but while the computer is busy (such as when the app starts), its first answers can miss
              // Selenium's 10-second timeout, so its DevTools session is part of the attempt
              DevTools sessionDevTools = driver.getDevTools();
              sessionDevTools.createSessionIfThereIsNotOne();
              sessionDevTools.send(Network.enable(Optional.empty(), Optional.empty(), Optional.empty()));
              tempDevTools = sessionDevTools;
            } catch (WebDriverException e) { // Such as when Firefox briefly can't read its own files and quits while starting
              checkNotShuttingDown(); // The shutdown hook could have stopped it (the hook also quits lastWebBrowserDriver)
              if (driver != null) { // Firefox started, but its DevTools session failed
                quitWebBrowser(driver);
                driver = null;
              }
              killWebBrowser.accept(true); // Waits so that it can't stop a standalone web browser run that starts after the last attempt
              if (attempt == 3) {
                throw e;
              }
              if (Debug.DEBUG) {
                Debug.println("retrying web browser creation: " + Regex.firstMatch(e.toString(), ".+"));
              }
              Thread.sleep(attempt * 2_000L);
            }
          }
          DevTools devTools = tempDevTools;
          TriFunction<String, String, AtomicReference<Consumer<String>>, Void> addUrlListener = (evtName, urlType, urlHandler) -> {
            devTools.addListener(new Event<>("Network." + evtName, input -> {
              String url = "";
              input.beginObject();
              while (input.hasNext()) {
                if (input.nextName().equals(urlType)) {
                  input.beginObject();
                  while (input.hasNext()) {
                    switch (input.nextName()) {
                      case "url":
                        url = input.nextString();
                        break;
                      default:
                        input.skipValue();
                        break;
                    }
                  }
                  input.endObject();
                } else {
                  input.skipValue();
                }
              }
              input.endObject();
              return url;
            }), url -> Optional.ofNullable(urlHandler.get()).ifPresent(handler -> handler.accept(url)));
            return null;
          };
          addUrlListener.apply("requestWillBeSent", "request", webBrowserRequestListener);
          addUrlListener.apply("responseReceived", "response", webBrowserResponseListener);
          webBrowserWindows.set(new WebBrowserWindows(driver)); // The DevTools session is in the first (main) window
          webBrowserProxy = Proxy.NO_PROXY; // A new web browser has no proxy set or cookies loaded
          webBrowserHosts.clear();
          if (!WebBrowserDiagnostics.created(driver, restart, WEB_BROWSER_COMMAND_TIMEOUT)) {
            killHungWebBrowser(driver); // It didn't answer the debug log's memory report, so the requests would only wait for it, and the next one restarts it
          }
          numWebBrowserFailures = 0;
          return driver;
        } catch (Exception e) {
          handleInitError(e, !webBrowserInitialized.get()); // Rethrows an interruption, which isn't a failure to count
          webBrowserRetryNanoTime = System.nanoTime() + (TimeUnit.MINUTES.toNanos(1) << Math.min(numWebBrowserFailures++, 5)); // 1 to 32 minutes
          return null;
        } finally {
          webBrowserInitialized.set(true);
        }
      }
    });
    return webBrowserDriver.get().get(showStatus);
  }

  // Selenium creates its HTTP client in NettyClient's static initializer, which opens Java NIO selectors. On Windows, each selector's wakeup pipe is a loopback
  // TCP connection whose handshake (in sun.nio.ch.PipeImpl) reads without a timeout, and that read once never returned, which left the web browser's creation
  // hung forever (2026-11-26, Java 8). Interrupting the read makes the JDK retry the handshake on a new connection, so the client is created once, in a thread
  // of its own that is interrupted while it takes too long. If it still doesn't finish, an attempt to create the web browser fails instead of hanging; a later
  // attempt waits for the same thread again.
  private static final Object webBrowserHttpClientInitLock = new Object();
  private static Thread webBrowserHttpClientInit; // Guarded by webBrowserHttpClientInitLock
  private static volatile Throwable webBrowserHttpClientInitError;

  private static void initWebBrowserHttpClient() throws InterruptedException {
    Thread init;
    synchronized (webBrowserHttpClientInitLock) {
      if ((init = webBrowserHttpClientInit) == null) {
        init = new Thread(() -> {
          try {
            Class.forName(NettyClient.class.getName(), true, NettyClient.class.getClassLoader());
          } catch (Throwable e) { // Such as an ExceptionInInitializerError, after which the class can't be used
            webBrowserHttpClientInitError = e;
          }
        }, "web browser HTTP client initializer");
        init.setDaemon(true);
        init.start();
        webBrowserHttpClientInit = init;
      }
    }
    for (int i = 0; i < 4 && init.isAlive(); i++) { // Up to 20 seconds, while initialization normally takes about a second
      init.join(5_000);
      if (init.isAlive()) {
        if (Debug.DEBUG) {
          Debug.println("interrupting the web browser's HTTP client initialization, which is taking long");
        }
        init.interrupt(); // Harmless if it isn't stuck: the JDK then sets up its pipes in other threads
      }
    }
    if (init.isAlive()) {
      throw new WebDriverException("web browser HTTP client initialization timed out");
    }
    Throwable error = webBrowserHttpClientInitError;
    if (error != null) {
      throw new WebDriverException("web browser HTTP client initialization failed", error);
    }
  }

  // geckodriver starts Firefox with MOZ_CRASHREPORTER_SHUTDOWN set (even when moz:firefoxOptions.env sets it to empty), which makes Firefox quit once any of
  // its content processes crashes or is killed (such as for running out of memory). Every window's request then failed at once, and the web browser was
  // restarted (5 times in 2.5 hours on 2026-12-20). With it unset in Firefox itself, a crash ends only that process's pages, which show an error page
  // (about:tabcrashed, see WebBrowserWindow.PAGE_STATE_SCRIPT), and their windows load pages again, the main window's DevTools session included. If it can't
  // be unset, Firefox just keeps quitting on such crashes, but its commands must still go back to the content context.
  private static void keepWebBrowserAfterContentProcessCrash(FirefoxDriver driver) {
    driver.setContext(FirefoxCommandContext.CHROME);
    try {
      if (!Boolean.FALSE.equals(driver.executeScript("var env = Components.classes['@mozilla.org/process/environment;1'].getService("
              + "Components.interfaces.nsIEnvironment); env.set('MOZ_CRASHREPORTER_SHUTDOWN', ''); return env.exists('MOZ_CRASHREPORTER_SHUTDOWN');"))
              && Debug.DEBUG) {
        Debug.println("web browser still quits when a content process crashes");
      }
    } catch (WebDriverException e) {
      if (Debug.DEBUG) {
        Debug.println("web browser still quits when a content process crashes: " + Regex.firstMatch(e.toString(), ".+"));
      }
    } finally {
      driver.setContext(FirefoxCommandContext.CONTENT);
    }
  }

  // Runs a script in the web browser's chrome context (its own code), then goes back to the content context, which every other command needs, even when the
  // thread is interrupted meanwhile (an interruption makes a command fail at once). The interruption stays pending.
  private static Object executeChromeScript(FirefoxDriver driver, String script, Object... args) {
    driver.setContext(FirefoxCommandContext.CHROME);
    try {
      return driver.executeScript(script, args);
    } finally {
      boolean isInterrupted = Thread.interrupted();
      try {
        driver.setContext(FirefoxCommandContext.CONTENT);
      } finally {
        if (isInterrupted) {
          Thread.currentThread().interrupt();
        }
      }
    }
  }

  // Quitting lets the web browser save its profile, but it can take a while or never end (such as when its driver doesn't stop), so after a few seconds, the
  // web browser is left to be killed instead of keeping the JVM from exiting
  private static void quitWebBrowser(FirefoxDriver driver) {
    AtomicBoolean isQuitTimedOut = new AtomicBoolean();
    Thread quitter = new Thread(() -> {
      try {
        driver.quit();
      } catch (Exception e) {
        if (Debug.DEBUG && !isQuitTimedOut.get()) { // Not because the web browser was killed
          Debug.print(e);
        }
      }
    }, "web browser quitter");
    quitter.setDaemon(true);
    quitter.start();
    try {
      quitter.join(TimeUnit.SECONDS.toMillis(WEB_BROWSER_QUIT_TIMEOUT_SECS));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    if (quitter.isAlive()) {
      isQuitTimedOut.set(true);
      if (Debug.DEBUG) {
        Debug.println("web browser didn't quit within " + WEB_BROWSER_QUIT_TIMEOUT_SECS + " seconds");
      }
    }
  }

  // A window for each processor (2 to 4), but no more than one for each GB of memory, such as on 32-bit Windows with little memory
  private static int maxNumWebBrowserWindows() {
    int numWindows = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
    try {
      Object memory = ManagementFactory.getPlatformMBeanServer().getAttribute(new ObjectName("java.lang:type=OperatingSystem"), "TotalPhysicalMemorySize");
      if (memory instanceof Number) {
        numWindows = (int) Math.max(1, Math.min(numWindows, Math.round(((Number) memory).longValue() / (double) (1L << 30))));
      }
    } catch (Exception e) { // Such as a Java without this attribute
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    return numWindows;
  }

  // Firefox updates itself (the update prefs have been ignored since Firefox 63), which could replace the bundled version with one that the web browser
  // automation doesn't support (such as on Windows 10/11, where the release channel moves past ESR 115), so an enterprise policy disables updates. On
  // Windows, removing the updater also stops an update that was already downloaded from being applied when Firefox next starts.
  private static void disableWebBrowserUpdates(File firefoxBinary) {
    try {
      File installDir = firefoxBinary.getParentFile();
      File policiesFile = new File(new File(Constant.MAC ? new File(installDir.getParentFile(), "Resources") : installDir, "distribution"), "policies.json");
      Json json = new Json();
      Map<String, Object> config = new LinkedHashMap<>();
      if (policiesFile.exists()) {
        config.putAll(json.<Map<String, Object>>toType(IO.read(policiesFile), Json.MAP_TYPE));
      }
      @SuppressWarnings("unchecked")
      Map<String, Object> policies = new LinkedHashMap<>((Map<String, Object>) config.getOrDefault("policies", Collections.emptyMap()));
      if (!Boolean.TRUE.equals(policies.get("DisableAppUpdate"))) {
        policies.put("DisableAppUpdate", true);
        config.put("policies", policies);
        IO.fileOp(policiesFile.getParentFile(), IO.MK_DIR);
        IO.write(policiesFile, json.toJson(config).replaceAll("(?<!\\\\)((?:\\\\\\\\)*)\\\\u002f", "$1/")); // Unescape Selenium's escaped slashes
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    if (Constant.WINDOWS) {
      File installDir = firefoxBinary.getParentFile(), updater = new File(installDir, "updater.exe"), stagedUpdate = new File(installDir, "updated");
      if (updater.exists() && !IO.fileOp(updater, IO.RM_FILE) && Debug.DEBUG) {
        Debug.println("unable to remove web browser updater");
      }
      if (stagedUpdate.exists()) {
        IO.fileOp(stagedUpdate, IO.RM_DIR);
      }
    }
  }

  private static void handleInitError(Exception e, boolean isStartup) {
    Throwable cause = ThrowableUtil.rootCause(e);
    // Not a failure if shutting down, which can make initialization fail in other ways, such as when the curl stopper kills the web browser's download
    if (cause instanceof InterruptedException || cause instanceof CancellationException || isShuttingDown.get()) {
      ThrowingUtil.sneakyThrow(e);
    }
    String msg = Str.str("connectionInitError") + ' ' + Regex.firstMatch(String.valueOf(cause), ".+");
    if (initErrors.add(msg)) {
      if (isStartup) {
        Writer stackTrace = new StringWriter();
        e.printStackTrace(new PrintWriter(stackTrace));
        guiListener.error(new Exception(msg + "\n\n" + stackTrace));
      } else {
        IO.write(Constant.APP_DIR + Constant.ERROR_LOG, e);
      }
    }
  }

  public static void startHttpClients() {
    if (Boolean.parseBoolean(Str.get(926))) {
      Worker.submit(() -> curlCommand());
    } else {
      curlInitShowStatus.set(true);
    }
    if (Boolean.parseBoolean(Str.get(927))) {
      Worker.submit(() -> createWebBrowser(false, false));
    } else {
      webBrowserInitShowStatus.set(true);
    }
  }

  // Runs the task once no search is running. If a search starts while the task runs, the task is paused: its requests are cancelled and new ones fail, so that
  // they don't slow down searching. Once searching is done, the task runs again, getting the pages that it already fetched from the cache, so that it resumes
  // about where it left off. Only requests made in the task's own thread are paused (along with their redirects and retries).
  public static void runWhenNotSearching(ThrowingRunnable task) throws Exception {
    if (currentPausableTask.get() != null) { // Paused along with the task that this is part of
      task.runWithException();
      return;
    }

    AbstractWorker<?> worker = AbstractWorker.current();
    // Awaitility ignores interruptions until its condition holds (and then reasserts them), so a cancellation ends the wait through the condition
    Callable<Boolean> canRun = (worker == null ? isSearchingDone : () -> worker.isCancelled() || isSearchingDone.call());
    for (String pausedAt = null;;) { // The URL of the request at which a search paused the last run
      // By default, Awaitility takes over every thread's uncaught exceptions while it waits: they would go unreported, and fail this wait instead
      Awaitility.await().dontCatchUncaughtExceptions().forever().until(canRun);
      boolean isInterrupted = Thread.interrupted();
      if (isInterrupted || (worker != null && worker.isCancelled())) { // Such as during a run that a pause disrupted, whose exception was ignored
        debugResumption("not resuming", "it was stopped", pausedAt);
        throw (isInterrupted ? new InterruptedException() : new CancellationException());
      }
      debugResumption("resuming", "searching is done", pausedAt);

      PausableTask pausableTask = new PausableTask();
      try {
        currentPausableTask.set(pausableTask);
        pausableTasks.add(pausableTask);
        startSearchWatcher();
        task.runWithException();
      } catch (Exception e) {
        String pausedHere = pausableTask.end();
        if (e instanceof InterruptedException) { // Not because of a pause, which doesn't interrupt the task
          debugResumption("not resuming", "it was stopped", pausedHere);
          throw e;
        }
        if (pausedHere == null) {
          throw e;
        }
      } finally {
        pausedAt = pausableTask.end();
        pausableTasks.remove(pausableTask);
        currentPausableTask.remove();
      }
      if (pausedAt == null) {
        return;
      }
    }
  }

  private static void debugResumption(String action, String reason, String pausedAt) {
    if (pausedAt != null && Debug.DEBUG) {
      Debug.println(action + ' ' + Thread.currentThread().getName() + " because " + reason + " (paused at its request for " + pausedAt + ')');
    }
  }

  private static void startSearchWatcher() {
    if (isWatchingForSearches.compareAndSet(false, true)) {
      try {
        Worker.submit(Connection::watchForSearches);
      } catch (RuntimeException | Error e) { // Such as when a thread can't be created, so that a later task can start the watcher
        isWatchingForSearches.set(false);
        throw e;
      }
    }
  }

  // Pauses the tasks that runWhenNotSearching() runs when a search starts. Runs until there are none.
  private static void watchForSearches() throws Exception {
    do {
      try {
        while (!pausableTasks.isEmpty()) {
          Thread.sleep(100);
          if (!isSearchingDone.call()) {
            pausableTasks.forEach(PausableTask::pause);
          }
        }
      } finally {
        isWatchingForSearches.set(false);
      }
    } while (!pausableTasks.isEmpty() && isWatchingForSearches.compareAndSet(false, true)); // A task added after the last check didn't start a watcher
  }

  // Runs the request for the URL, which a search cancels if a task that runWhenNotSearching() runs makes it
  private static <T> T executeRequest(String url, AbstractWorker<T> request) throws Exception {
    PausableTask task = currentPausableTask.get();
    if (task == null) {
      return request.executeAndGet();
    }
    task.requestStarting(url, request);
    try {
      return request.executeAndGet();
    } finally {
      task.requestEnded(request);
    }
  }

  // A run of a task that runWhenNotSearching() runs. A search pauses it by cancelling its requests and failing new ones until the run ends.
  private static final class PausableTask {

    private final String threadName = Thread.currentThread().getName();
    private final Map<AbstractWorker<?>, String> requestUrls = new HashMap<>(4); // Guarded by this
    private boolean isRunning = true, isPaused; // Guarded by this
    private String pausedAt; // The URL of the request that a pause stopped or kept from starting. Guarded by this.

    synchronized void requestStarting(String url, AbstractWorker<?> request) {
      if (isPaused) {
        disrupt("before its request for", url);
        throw new CancellationException("paused while searching");
      }
      requestUrls.put(request, url);
    }

    synchronized void requestEnded(AbstractWorker<?> request) {
      requestUrls.remove(request);
    }

    synchronized void pause() {
      if (!isRunning || isPaused) {
        return;
      }
      isPaused = true;
      requestUrls.forEach((request, url) -> {
        if (request.cancel(true)) {
          disrupt("stopping its request for", url);
        }
      });
    }

    private synchronized void disrupt(String how, String url) {
      if (pausedAt == null) {
        pausedAt = String.valueOf(url);
        if (Debug.DEBUG) {
          Debug.println("pausing " + threadName + " because a search started, " + how + ' ' + url);
        }
      }
    }

    // Ends the run. Returns the URL of the request at which a pause disrupted it, so that the task needs to run again, or null if none did.
    synchronized String end() {
      isRunning = false;
      return pausedAt;
    }
  }

  public static void init(GuiListener guiListener, Callable<Boolean> isSearchingDone) {
    Connection.guiListener = guiListener;
    Connection.isSearchingDone = isSearchingDone;
    WebBrowserDiagnostics.setStateSupplier(Connection::webBrowserState);
    Str.addListener(new UpdateListener() {
      @Override
      public void update(String[] strs) {
        try {
          updateDownloadLinkInfoProxy(strs);
        } catch (Exception e) {
          if (Debug.DEBUG) {
            Debug.print(e);
          }
        }
      }
    });
    setAuthenticator();
    try {
      Optional.of(COOKIES).filter(File::exists).map(ThrowingFunction.of(file -> FileUtils.readLines(file, StandardCharsets.UTF_8))).ifPresent(cookies
              -> cookies.forEach(cookie -> webBrowserCookies.put(StringUtils.substringBefore(cookie, '\t'), StringUtils.substringAfter(cookie, '\t'))));
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    IO.fileOp(WEB_BROWSER_PROFILE, IO.RM_DIR);
    IO.fileOp(WEB_BROWSER_PROFILE, IO.MK_DIR);
    try {
      IO.write(new File(WEB_BROWSER_PROFILE, "user.js"), Str.get(946));
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  public static void setAuthenticator() {
    try {
      Authenticator.setDefault(new Authenticator() {
        @Override
        protected PasswordAuthentication getPasswordAuthentication() {
          String host = getRequestingHost();
          if (host == null) {
            URL url = getRequestingURL();
            if (url == null) {
              InetAddress site = getRequestingSite();
              if (site != null) {
                host = site.getHostName();
              }
            } else {
              host = url.getHost();
            }
          }
          String msg = Str.str("loginRequested", host == null ? "" : host);
          String prompt = getRequestingPrompt().trim();
          if (!prompt.isEmpty()) {
            msg += ' ' + Str.str("websiteMsg") + ' ' + prompt;
          }
          if (guiListener.isAuthorizationConfirmed(msg)) {
            char[] password = guiListener.getAuthorizationPassword();
            PasswordAuthentication passwordAuthentication = new PasswordAuthentication(guiListener.getAuthorizationUsername(), password);
            Arrays.fill(password, '\0');
            return passwordAuthentication;
          }
          return null;
        }
      });
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  public static String getUpdateFile(String file) throws Exception {
    return getUpdateFile(file, true);
  }

  public static String getUpdateFile(String file, boolean showStatus) throws Exception {
    return getSourceCode(file, DomainType.UPDATE, showStatus, true, Constant.MS_1HR, IOException.class).trim();
  }

  public static String getSourceCode(String url, DomainType domainType, long cacheExpirationMs) throws Exception {
    return getSourceCode(url, domainType, true, false, cacheExpirationMs);
  }

  public static String getSourceCode(String url, DomainType domainType, boolean showStatus, long cacheExpirationMs) throws Exception {
    return getSourceCode(url, domainType, showStatus, false, cacheExpirationMs);
  }

  public static String getSourceCode(String url, DomainType domainType, boolean showStatus, boolean emptyOK, long cacheExpirationMs, Class<?>... throwables)
          throws Exception {
    return getSourceCode(url, url, domainType, showStatus, emptyOK, cacheExpirationMs, MAX_NUM_REDIRECTS, null, throwables);
  }

  public static String getSourceCode(String url, DomainType domainType, boolean showStatus, boolean emptyOK, long cacheExpirationMs,
          WebBrowserRequest webBrowserRequest) throws Exception {
    return getSourceCode(url, url, domainType, showStatus, emptyOK, cacheExpirationMs, MAX_NUM_REDIRECTS, webBrowserRequest);
  }

  private static String getSourceCode(String url, String originalUrl, DomainType domainType, boolean showStatus, boolean emptyOK, long cacheExpirationMs,
          int maxNumRedirects, WebBrowserRequest webBrowserRequest, Class<?>... throwables) throws Exception {
    try {
      return getCachedSourceCode(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, webBrowserRequest, throwables);
    } catch (ConnectionException e) {
      throw missingTitlePage(e, showStatus);
    }
  }

  // A title's link (see isTitleLink()) that has no page (HTTP 404), such as of a title that the website removed while a search engine still links to it, is no
  // connection problem. A warning in the status bar says so instead (if the request shows its status), and the exception gets no message, which the GUI
  // doesn't show. Other exceptions are returned as they are.
  private static ConnectionException missingTitlePage(ConnectionException e, boolean showStatus) {
    NotFoundException notFound;
    if (StringUtils.isEmpty(e.getMessage()) || (notFound = notFound(e)) == null || !isTitleLink(notFound.url)) {
      return e;
    }
    if (showStatus) {
      statusBarWarning(Str.str("pageNotFound", StringUtils.removeEnd(Regex.replaceFirst(notFound.url, 305), "/")));
    }
    return new ConnectionException("", e, notFound.url);
  }

  // Whether the URL is a title's link (Str 781), with or without its trailing slash, as search engines link to it
  private static boolean isTitleLink(String url) {
    String titleId = Regex.firstMatch(url, 628), titleLink;
    return Regex.isMatch(titleId, "\\p{Alnum}++") && ((titleLink = String.format(Str.get(781), titleId)).equals(url) || StringUtils.removeEnd(titleLink, "/")
            .equals(url));
  }

  private static String getCachedSourceCode(String url, String originalUrl, DomainType domainType, boolean showStatus, boolean emptyOK, long cacheExpirationMs,
          int maxNumRedirects, WebBrowserRequest webBrowserRequest, Class<?>... throwables) throws Exception {
    if (url == null || url.isEmpty()) {
      if (Debug.DEBUG) {
        Debug.println("Internal error: the URL is null or empty.");
      }
      return "";
    }

    if (cacheExpirationMs <= 0) {
      return getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, webBrowserRequest, throwables);
    }

    String sourceCode;
    File sourceCodeFile = new File(Constant.CACHE_DIR + Str.hashPath(url) + Constant.HTML);
    if (sourceCodeFile.exists()) {
      if (Debug.DEBUG) {
        Debug.println("fetching " + url);
      }
      try {
        sourceCode = IO.read(sourceCodeFile);
        if (!emptyOK && Regex.isMatch(sourceCode, 898)) {
          IO.fileOp(sourceCodeFile, IO.RM_FILE);
          throw new IOException("empty cached source code: '" + Regex.firstMatch(sourceCode, 942) + "'");
        }
        try {
          if (IO.isFileTooOld(sourceCodeFile, cacheExpirationMs)) {
            refreshInBackground(() -> addToCache(getSourceCodeHelper(url, originalUrl, domainType, false, emptyOK, cacheExpirationMs, maxNumRedirects,
                    webBrowserRequest, throwables), sourceCodeFile));
          }
        } catch (Exception e) {
          if (Debug.DEBUG) {
            Debug.print(e);
          }
        }
      } catch (InterruptedException | CancellationException e) {
        throw e;
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
        addToCache(sourceCode = getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, webBrowserRequest,
                throwables), sourceCodeFile);
      }
    } else {
      addToCache(sourceCode = getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, webBrowserRequest,
              throwables), sourceCodeFile);
    }

    return sourceCode;
  }

  // Refreshes a cached page in the background, once no search is running (see runWhenNotSearching()). isRefreshingCache() is true until it's done.
  public static void refreshInBackground(ThrowingRunnable refresh) {
    numCacheRefreshes.incrementAndGet();
    try {
      Worker.submit(() -> {
        try {
          runWhenNotSearching(refresh);
        } finally {
          numCacheRefreshes.decrementAndGet();
        }
      });
    } catch (RuntimeException | Error e) { // Not started, such as when shutting down
      numCacheRefreshes.decrementAndGet();
      throw e;
    }
  }

  // Whether cached pages are being refreshed in the background, which waits for searching to be done (see runWhenNotSearching())
  public static boolean isRefreshingCache() {
    return numCacheRefreshes.get() != 0;
  }

  // Starts a background run of the standalone web browser for the website (see websiteHost() and getSourceCodeHelper), unless one started for it in the
  // last 5 minutes, so that a website whose check turns down every check cookie that the standalone web browser gets can't keep it running. A run that
  // didn't start (run returns false, such as when another run had the standalone web browser) doesn't count.
  private static void startBackgroundRun(String websiteHost, ThrowingSupplier<Boolean> run) {
    long startTime = System.nanoTime();
    AtomicBoolean isDue = new AtomicBoolean();
    backgroundRunTimes.compute(websiteHost, (host, prevStartTime) -> {
      if (prevStartTime != null && startTime - prevStartTime < BACKGROUND_RUN_INTERVAL_NANOS) {
        return prevStartTime;
      }
      isDue.set(true);
      return startTime;
    });
    if (!isDue.get()) {
      return;
    }
    try {
      Worker.submit(() -> {
        boolean isStarted = false;
        try {
          isStarted = run.getWithException();
        } finally {
          if (!isStarted) {
            backgroundRunTimes.remove(websiteHost, startTime);
          }
        }
      });
    } catch (RuntimeException e) { // Such as when shutting down (see AbstractWorker.shutdown()): the request that started it has its page all the same
      backgroundRunTimes.remove(websiteHost, startTime);
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  private static String getSourceCodeHelper(String url, String originalUrl, DomainType domainType, boolean showStatus, boolean emptyOK, long cacheExpirationMs,
          int maxNumRedirects, WebBrowserRequest webBrowserRequest, Class<?>... throwables) throws Exception {
    return getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, webBrowserRequest, true, throwables);
  }

  private static String getSourceCodeHelper(String url, String originalUrl, DomainType domainType, boolean showStatus, boolean emptyOK, long cacheExpirationMs,
          int maxNumRedirects, WebBrowserRequest webBrowserRequest, boolean canRetry, Class<?>... throwables) throws Exception {
    boolean useCurl = Regex.isMatch(url, 933) && curlCommand(showStatus) != null;
    // A repeated request (canRetry is false) keeps its original client instead of switching to the web browser: it can run while its original request uses
    // the web browser (in retry()), which a nested web browser request could wait for forever
    if (webBrowserRequest == null && canRetry && Regex.isMatch(url, 871) && !useCurl && createWebBrowser(false, showStatus) != null) {
      if (!Regex.isMatch(url, 873)) {
        return getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, new WebBrowserRequest(), canRetry,
                throwables);
      }
      File temp = new File(Constant.TEMP_DIR, UUID.randomUUID().toString());
      saveData(url, temp.getPath(), domainType, showStatus, null, MAX_NUM_REDIRECTS, null, true);
      String str = IO.read(temp);
      IO.fileOp(temp, IO.RM_FILE);
      return str;
    }

    Thread requester = Thread.currentThread(); // It waits for the request, which runs in another thread (for the debug log, see WebBrowserDiagnostics)
    return executeRequest(url, new AbstractWorker<String>() {
      @Override
      protected String doInBackground() throws Exception {
        HttpURLConnection connection = null;
        BufferedReader br = null;
        StringBuilder source = new StringBuilder(8192);
        try {
          boolean useWebBrowser = false;
          if (webBrowserRequest != null) {
            webBrowserInitShowStatus.set(showStatus);
            useWebBrowser = createWebBrowser(false, showStatus) != null;
          }

          if (Debug.DEBUG) {
            Debug.println(url + (useWebBrowser ? " (web browser)" : (useCurl ? " (curl)" : "")));
          }

          Proxy proxy = getProxy(domainType);
          String statusMsg = checkProxyAndSetStatusBar(proxy, url, showStatus, this, !useCurl && !useWebBrowser);
          if (isCancelled()) {
            return "";
          }

          // The saved check cookies of the URL's website, whose changes show that a retry got past its check: not the website's other cookies, which can change
          // without that, nor other websites' (whose checks are their own), nor those that a run is trying out (see testedCookies). Read while no run is
          // starting or ending a try (which changes both maps), so that a cookie is never missed or counted twice meanwhile.
          String websiteHost = websiteHost(url);
          Supplier<String> cookiesStr = () -> {
            synchronized (testedCookies) {
              return Stream.concat(webBrowserCookies.entrySet().stream().filter(cookie -> !testedCookies.containsKey(cookie.getKey())),
                      testedCookies.entrySet().stream().filter(cookie -> !cookie.getValue().isEmpty())).filter(cookie -> isCheckCookie(cookie)
                      && isWebsiteCookie(cookie.getKey(), websiteHost)).map(Map.Entry::getValue).sorted().collect(Collectors.joining("\n"));
            }
          };
          String requestCheckCookies = (canRetry && !useWebBrowser ? cookiesStr.get() : ""); // What this client's request sends (see retry)
          AtomicReference<ThrowingBiFunction<Integer, CharSequence, String>> retry = new AtomicReference<>(), retry2 = new AtomicReference<>();
          ThrowingSupplier<String> getSource = () -> getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects,
                  webBrowserRequest, false, throwables);
          String client = (useWebBrowser ? "web browser" : (useCurl ? "curl" : "direct request"));
          retry.set((responseCode, response) -> {
            if (!canRetry || !Regex.isMatch(String.valueOf(responseCode), 934) || createWebBrowser(false, showStatus) == null) {
              return retry2.get().apply(responseCode, response);
            }

            String prevWebBrowserCookies = cookiesStr.get();
            AtomicBoolean isRetried = new AtomicBoolean(); // Whether this client requested the page again instead of the WebDriver browser
            String page;
            try {
              page = getSourceCodeHelper(url, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects, new WebBrowserRequest() {
                @Override
                public String retry() throws Exception {
                  if (isTestingCookies || !prevWebBrowserCookies.equals(cookiesStr.get())) {
                    isRetried.set(true);
                    return getSource.get();
                  }
                  if (Debug.DEBUG) {
                    Debug.println("retrying with web browser because " + client + " failed: HTTP " + responseCode + " " + url + " (web browser)");
                  }
                  return null;
                }
              }, canRetry, throwables);
            } catch (Exception e) {
              if (!prevWebBrowserCookies.equals(cookiesStr.get())) {
                if (Debug.DEBUG) {
                  Debug.print(new Exception("ignorable exception", e));
                }
                return getSource.get();
              }
              throw e;
            }
            // The WebDriver browser got the page past the website's check, and no new check cookie came since this client's request (such as from a
            // standalone web browser run), so the website's check would still turn down this client's requests: the WebDriver browser's check cookies are its
            // own, which requests without it can't use (see WebBrowserRequest.get()). Each of the website's next pages would then go through the WebDriver
            // browser's windows, which takes longer, and fewer at a time, so the standalone web browser gets a check cookie for this client in the background.
            if (!isRetried.get() && page != null && !page.isEmpty() && requestCheckCookies.equals(prevWebBrowserCookies) && prevWebBrowserCookies.equals(
                    cookiesStr.get())) { // Not when cancelled ("")
              startBackgroundRun(websiteHost, () -> retry2.get().apply(BACKGROUND_RUN, "") != null);
            }
            return page;
          });
          retry2.set((responseCode, response) -> {
            // A background run (see retry above) only gets a check cookie for this client, whose request already has its page: it doesn't wait for the
            // standalone web browser, has no visible run, gives way to a request that waits for the standalone web browser, and saves only check cookies
            // that got this client the page (see below). It returns "" once it has run, or null if it didn't.
            boolean isBackgroundRun = (responseCode == BACKGROUND_RUN);
            if (!canRetry || (!isBackgroundRun && !Regex.isMatch(String.valueOf(responseCode), 937) && Regex.firstMatch(response.toString(), 942)
                    .isEmpty())) {
              return null;
            }
            String prevWebBrowserCookies = cookiesStr.get();
            createWebBrowser(false, showStatus);
            if (!(new File(Constant.APP_DIR, Str.get(Constant.WINDOWS ? 836 : (Constant.MAC ? 840 : 844)))).exists()) {
              return null;
            }
            if (!prevWebBrowserCookies.equals(cookiesStr.get())) {
              return isBackgroundRun ? null : getSource.get();
            }
            if (isBackgroundRun) {
              if (!standaloneWebBrowserLock.tryLock()) {
                return null;
              }
            } else {
              WebBrowserDiagnostics.requestPhase("waiting for the standalone web browser"); // For a web browser request that its check stopped
              standaloneWebBrowserLock.lockInterruptibly();
            }
            try {
              if (!prevWebBrowserCookies.equals(cookiesStr.get())) {
                standaloneWebBrowserLock.unlock();
                return isBackgroundRun ? null : getSource.get();
              }
              WebBrowserDiagnostics.requestPhase("using the standalone web browser");
              if (Debug.DEBUG) {
                Debug.println(isBackgroundRun ? "getting a check cookie for " + client + " with standalone web browser in the background, as the web"
                        + " browser got past the website's check: " + url + " (standalone web browser)" : "retrying with standalone web browser because "
                        + client + " failed: " + (responseCode == -1 ? '\'' + Regex.firstMatch(response.toString(), 942) + '\'' : ("HTTP " + responseCode))
                        + ' ' + url + " (standalone web browser)");
              }

              String host = (new URL(url)).getHost(), baseHost = Regex.replaceFirst(host.toLowerCase(Locale.ENGLISH), "\\Awww\\.", "");

              File webBrowser = new File(Constant.APP_DIR, "webBrowser");
              AtomicReference<String> pageSource = new AtomicReference<>(); // The page that a run that ended early got (see below)
              // The check cookies (see checkCookieValues()) that a run tried before it ended early, and that the website turned down by showing its check again
              AtomicReference<Map<String, String>> rejectedCookies = new AtomicReference<>();
              ThrowingConsumer<Boolean> runStandaloneWebBrowser = headless -> {
                File firefoxBinary = new File(webBrowser, Str.get(Constant.WINDOWS ? 838 : (Constant.MAC ? 842 : 846)));
                List<String> args = Lists.newArrayList(firefoxBinary.getPath());
                Collections.addAll(args, Regex.split(headless ? 938 : 945, Constant.SEPARATOR1));
                Collections.addAll(args, Str.get(939), WEB_BROWSER_PROFILE.getPath());
                Collections.addAll(args, Str.get(940), url);
                ProcessBuilder firefoxStarter = (new ProcessBuilder(args)).redirectErrorStream(true);
                // Only remote control, which websites can detect, or the web browser's log can tell another program that a page has loaded, so the log's
                // PageLoad module is on: it has a line for each document's load event. So is its cookie module, which has an entry for each cookie that is set
                // or sent, so that the run can end once the website's check is done (see StandaloneWebBrowserLog). Without a log file, each web browser process
                // (including one started by Windows' launcher process) writes it to the standard error that it inherits.
                Map<String, String> environment = firefoxStarter.environment();
                environment.put("MOZ_LOG", "PageLoad:4,cookie:4");
                environment.remove("MOZ_LOG_FILE");
                environment.remove("NSPR_LOG_FILE");
                AtomicBoolean isClosed = new AtomicBoolean(), isDone = new AtomicBoolean();
                checkNotShuttingDown();
                // Each run starts without the website's cookies, including those that the run before it left (such as a headless run's check cookies that
                // the website turned down): cookies already there would count as the check's, which starts the check's shorter time at once (see below)
                if (WEB_BROWSER_COOKIE_DB.exists()) {
                  try {
                    retryCookieDb(() -> {
                      try (java.sql.Connection cookieDb = openCookieDb();
                              PreparedStatement statement = cookieDb.prepareStatement("DELETE FROM moz_cookies WHERE " + WEBSITE_COOKIE_CONDITION)) {
                        setWebsiteCookieCondition(statement, baseHost);
                        return statement.executeUpdate();
                      }
                    });
                  } catch (Throwable e) { // Such as SQLite's errors that didn't go away (see retryCookieDb()): the run goes on without the cookie database
                    if (Debug.DEBUG) {
                      Debug.print(e);
                    }
                  }
                }
                Process firefox = startStandaloneWebBrowser(firefoxStarter);
                // A monotonic time, unlike the wall clock, which can be corrected backwards. Taken once the web browser has started, as its start can wait for
                // web browser processes to be stopped (see startStandaloneWebBrowser()), which would otherwise take that long from the run's time.
                long startTime = System.nanoTime();
                StandaloneWebBrowserLog log = new StandaloneWebBrowserLog(baseHost, startTime);
                EmbeddedWebBrowser embeddedWebBrowser = null;
                try {
                  Thread outputReader = new Thread(() -> {
                    try (BufferedReader output = new BufferedReader(new InputStreamReader(firefox.getInputStream(), StandardCharsets.UTF_8))) {
                      for (String line; (line = output.readLine()) != null;) {
                        try {
                          log.read(line);
                        } catch (RuntimeException e) { // The output must still be read: the web browser would wait once its pipe filled up
                          if (Debug.DEBUG) {
                            Debug.print(e);
                          }
                        }
                      }
                    } catch (IOException e) {/* Such as when the web browser is stopped, which closes this stream on Mac and Linux */ } finally {
                      isClosed.set(true); // Every process that had this stream has exited
                    }
                  }, "standalone web browser output reader");
                  outputReader.setDaemon(true);
                  outputReader.start(); // Inside the try, so that the web browser is still stopped if the thread can't start
                  if (!headless) {
                    // On Windows, the web browser's window shows in a pane of VidMasta's window (see EmbeddedWebBrowser), unless it can't, so that a person
                    // can do the website's check there, under the pane's message (the pane remembers where it was scrolled to for each host). Otherwise, it
                    // shows on its own, after a message.
                    String msg = Str.str("checkStandaloneWebBrowser", host);
                    if (Constant.WINDOWS) {
                      embeddedWebBrowser = EmbeddedWebBrowser.show(firefoxBinary, guiListener, host.toLowerCase(Locale.ENGLISH), Str.str(
                              "checkEmbeddedWebBrowser", host), msg);
                    }
                    if (embeddedWebBrowser == null) {
                      guiListener.timedMsg(msg);
                    }
                  }
                  boolean pressesButton = Regex.isMatch(url, 987), closesPopups = Regex.isMatch(url, 989);
                  if (!headless && Constant.WINDOWS && (pressesButton || closesPopups)) {
                    // Some websites' checks offer another kind of check that suits a person better, through a button (Str 988), which this presses once the
                    // page shows it (enabled). Only once, so that a page that keeps showing the button can't keep reloading. Some websites' pages show a popup
                    // over the page (Str 990), which this closes (Str 991) whenever it shows. On Windows, they're pressed the way screen readers press
                    // buttons, so the user's mouse pointer and keyboard aren't used.
                    Thread buttonPresser = new Thread(() -> {
                      try {
                        boolean isButtonPressed = !pressesButton;
                        long nextPopupCheckTime = System.nanoTime();
                        while (!isDone.get() && (!isButtonPressed || closesPopups)) {
                          Thread.sleep(1_000);
                          if (!isButtonPressed && !isDone.get() && WindowsUtil.pressWebPageButton(firefoxBinary, Regex.pattern(987), Regex.pattern(988))) {
                            isButtonPressed = true;
                            if (Debug.DEBUG) {
                              Debug.println("standalone web browser's button pressed after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime)
                                      + "s");
                            }
                          }
                          if (closesPopups && !isDone.get() && System.nanoTime() - nextPopupCheckTime >= 0) {
                            long checkStartTime = System.nanoTime();
                            if (WindowsUtil.closeWebPagePopup(firefoxBinary, Regex.pattern(989), Regex.pattern(990), Regex.pattern(991))) {
                              if (Debug.DEBUG) {
                                Debug.println("standalone web browser's popup closed after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime)
                                        + "s");
                              }
                            }
                            // A check asks the web browser about each part of the page, which takes a while on a big page or a slow computer (or while the web
                            // browser starts its accessibility interface), so checks are spaced out to keep it busy with them at most about a quarter of the
                            // time, but never more than 4 s longer
                            long checkEndTime = System.nanoTime();
                            nextPopupCheckTime = checkEndTime + Math.min(3 * (checkEndTime - checkStartTime), TimeUnit.SECONDS.toNanos(4));
                          }
                        }
                      } catch (Throwable t) { // Such as an error loading the accessibility interface
                        if (Debug.DEBUG) {
                          Debug.print(t);
                        }
                      }
                    }, "standalone web browser button presser");
                    buttonPresser.setDaemon(true);
                    buttonPresser.start();
                  }
                  checkNotShuttingDown(); // The shutdown hook could have missed this process
                  // The web browser can take a while to start (longer with a new profile), so the time that the website's check has to set its cookies only
                  // starts once the page has loaded, or a cookie is set, or the web browser's page load timeout has passed. The run ends as soon as the log
                  // shows that the check is done, or that a script of the website's page set a check cookie after the page loaded, and the website then lets
                  // the page through (see StandaloneWebBrowserLog and below), or, without a window where a person could try again, that the page couldn't
                  // load, once the cookie database has the check's cookies. Otherwise, the check is done once its cookies (not others, which can be the page's
                  // own) stop changing, or the web browser has closed. Its output ending shows that only if its log came through: on Windows, the launcher
                  // process restarts a visible web browser started with admin rights without them, through Windows Explorer, so then the output ends with the
                  // launcher process, and the time just starts. Even if the cookies keep changing (such as when a check that fails keeps retrying, or a page
                  // renews its check cookie every few seconds), the run ends once it has lasted as long as one can without that: the page load timeout, the
                  // time for the check, and one wait for the cookies to stop changing. Without a window, where nobody can do the check, the page load timeout
                  // only counts until the page loads: the run then lasts no longer than one whose cookies stop changing could from there. A web browser in
                  // VidMasta's window also ends the run when the user cancels it, or when its window goes (once it's closed, or its process exits or is stopped
                  // because it stopped answering). Its time starts again when the user scrolls or resizes its pane, as the user is at its page: those two ends
                  // wait until the time for the check (Str 947) has passed since then (see isPaneAdjusted()).
                  long pageLoadEndTime = startTime + webBrowserPageLoadTimeout(url).toNanos();
                  int checkTimeout = Integer.parseInt(Str.get(headless ? 943 : 947)), cookieTimeout = Integer.parseInt(Str.get(944)), timeout = checkTimeout;
                  long endTime = pageLoadEndTime + TimeUnit.SECONDS.toNanos(checkTimeout + cookieTimeout), paneTimeout = TimeUnit.SECONDS.toNanos(checkTimeout);
                  long cancelDelay = TimeUnit.SECONDS.toNanos(cookieTimeout), checkDoneTime = 0; // See the cancel button below
                  long nextPageCookieTryTime = startTime, lastWebsiteCookieChangeTime = startTime; // See the page's request below
                  Map<String, String> prevCookies = Collections.emptyMap(), prevWebsiteCookies = Collections.emptyMap(); // Check cookies, all cookies
                  // The website's cookies (without expiration dates) of the page's last request below for a script's check cookie, which didn't get the page
                  Map<String, String> triedCookies = null;
                  String prevError = "";
                  int timer = 0, numCookieChanges = 0, numPageCookieTries = 0;
                  boolean canEndEarly = true, wasCheckDone = false, isPageLoadCounted = !headless, isEarlyEnd = false, gaveWay = false;
                  while (!(isClosed.get() && log.isLogged()) && !(embeddedWebBrowser != null && embeddedWebBrowser.isClosed()) && ((timer < timeout
                          && System.nanoTime() - endTime < 0) || isPaneAdjusted(embeddedWebBrowser, paneTimeout))) {
                    if (isBackgroundRun && standaloneWebBrowserLock.hasQueuedThreads()) { // See retry2
                      gaveWay = true;
                      break;
                    }
                    Thread.sleep(1_000);
                    Map<String, String> cookies = null;
                    if (WEB_BROWSER_COOKIE_DB.exists()) {
                      try {
                        Map<String, String> websiteCookies = standaloneWebBrowserCookies(baseHost);
                        // A cookie set again with only a later expiration date hasn't changed: pages can do that whenever they like
                        websiteCookies.replaceAll((name, cookie) -> Regex.replaceFirst(cookie, "; expires=[^;]++", ""));
                        if (!websiteCookies.equals(prevWebsiteCookies)) {
                          lastWebsiteCookieChangeTime = System.nanoTime();
                        }
                        prevWebsiteCookies = websiteCookies;
                        cookies = new TreeMap<>(Maps.filterEntries(websiteCookies, Connection::isCheckCookie));
                      } catch (Throwable e) { // Such as before the web browser has created its tables, so it's tried again (see openCookieDb())
                        if (Debug.DEBUG && !e.toString().equals(prevError)) {
                          Debug.print(e);
                        }
                        prevError = e.toString();
                      }
                    }
                    if (cookies != null && !cookies.equals(prevCookies)) {
                      if (!cookies.isEmpty()) {
                        timeout = cookieTimeout;
                        numCookieChanges++;
                      }
                      prevCookies = cookies;
                      timer = 0;
                    } else if (log.isPageLoaded() || !prevCookies.isEmpty() || isClosed.get() || System.nanoTime() - pageLoadEndTime >= 0) {
                      timer++;
                    }
                    if (!isPageLoadCounted && log.isPageLoaded()) { // See above
                      isPageLoadCounted = true;
                      long pageLoadedEndTime = System.nanoTime() + TimeUnit.SECONDS.toNanos(checkTimeout + cookieTimeout);
                      if (pageLoadedEndTime - endTime < 0) { // Compared by their difference, as System.nanoTime()'s values only mean something in theirs
                        endTime = pageLoadedEndTime;
                      }
                    }
                    // A check cookie that a script of the page set after the page loaded (see StandaloneWebBrowserLog.isCheckCookieAfterLoad()) is tried as
                    // cookies that show the check done are (see below), but at most twice: the second time with other cookies than the first time's, once
                    // they've stopped changing for as long as a script's check cookie waits, or Str 944 seconds after the first time, as the website can want
                    // the page's other cookies with its check's (see cookiesToSave()), and they can come a while after the check cookie. A page load that
                    // shows the check done is tried all the same (once, see below), even with the cookies of such a try, as the website could accept them now.
                    long now = System.nanoTime();
                    boolean isCheckDone = log.isCheckDone(), isPageCookie = (!isCheckDone && !prevCookies.isEmpty() && !prevWebsiteCookies.equals(triedCookies)
                            && numPageCookieTries < 2 && (now - nextPageCookieTryTime >= 0 || now - lastWebsiteCookieChangeTime >= StandaloneWebBrowserLog
                            .CHECK_COOKIE_WAIT) && log.isCheckCookieAfterLoad()), mayBeCheckDone = (isCheckDone || isPageCookie);
                    if (mayBeCheckDone && !wasCheckDone) {
                      checkDoneTime = System.nanoTime();
                    }
                    wasCheckDone = mayBeCheckDone;
                    if (embeddedWebBrowser != null) {
                      // Once the website has let its page through, nothing is left for a person to do in the web browser, so the cancel button is disabled
                      // while the run checks that page and ends, unless the website's check comes back (see StandaloneWebBrowserLog). It's enabled again if
                      // the run goes on instead (the page's request didn't get the page), or is still going after as long as it would have waited for the
                      // check's cookies to stop changing without its early end (Str 944), as when the page's request waits for a WebDriver browser whose
                      // windows are all in use: the user can then stop waiting for the website.
                      embeddedWebBrowser.enableCancel(!mayBeCheckDone || !canEndEarly || System.nanoTime() - checkDoneTime >= cancelDelay);
                    }
                    if (canEndEarly && (mayBeCheckDone || (headless && log.isPageError())) && log.isSaved(prevWebsiteCookies)) {
                      if (mayBeCheckDone) {
                        // The check could have turned down what it set, and shown its page again without changing a check cookie (which would have kept
                        // the run going). So, before the run ends, the page is requested with the check's cookies, while the web browser keeps running as it
                        // would have without the early end. Unless the request gets the page, the cookies are put back as they were, and the run goes on as if
                        // it couldn't end early (after a try with a check cookie that a script of the page set, it can still end early, see above): then what
                        // it ends with decides, as for any run (a headless run whose website kept no new check cookies, or only those that the request showed
                        // it turned down or new values of them, is followed by a visible run, see below). The request can wait for the WebDriver browser
                        // (webBrowserLock) while this holds standaloneWebBrowserLock, so code that holds webBrowserLock must never wait for
                        // standaloneWebBrowserLock.
                        Map<String, String> websiteCookies;
                        try {
                          websiteCookies = cookiesToSave(standaloneWebBrowserCookies(baseHost));
                        } catch (Throwable e) { // Such as while the web browser writes to its cookie database, so it's tried again (see openCookieDb())
                          if (Debug.DEBUG) {
                            Debug.print(e);
                          }
                          continue;
                        }
                        // Not for a script's check cookie with the cookies of its last try, nor without one, as the cookie database can have changed since
                        Map<String, String> checkCookies = checkCookieValues(websiteCookies), cookieValues = new HashMap<>(websiteCookies);
                        cookieValues.replaceAll((key, cookie) -> Regex.replaceFirst(cookie, "; expires=[^;]++", ""));
                        if (!isCheckDone && (checkCookies.isEmpty() || cookieValues.equals(triedCookies))) {
                          continue;
                        }
                        if (Debug.DEBUG) {
                          Debug.println("standalone web browser " + (isCheckDone ? "passed the website's check" : "got a check cookie from its page's script")
                                  + " after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime) + "s");
                        }
                        if (!websiteCookies.isEmpty()) {
                          synchronized (testedCookies) { // See cookiesStr
                            websiteCookies.keySet().forEach(key -> testedCookies.put(key, webBrowserCookies.getOrDefault(key, "")));
                            webBrowserCookies.putAll(websiteCookies);
                          }
                          unmarkWebsiteHosts(baseHost);
                          String page = null;
                          boolean isRejected = false, isStopped = false;
                          if (webBrowserRequest != null) {
                            webBrowserRequest.isTestingCookies = true;
                          }
                          // The request runs in a worker of its own, so that the run can still end while it waits (such as for a slow WebDriver browser):
                          // when the user cancels the web browser in VidMasta's window (once the cancel button is enabled again, see above), the web browser
                          // closes, or the run's time is up. Then the request stops, and the run ends as if it couldn't have ended early.
                          AbstractWorker<String> pageRequest = new AbstractWorker<String>() {
                            @Override
                            protected String doInBackground() throws Exception {
                              return getSource.getWithException();
                            }
                          };
                          long requestStartTime = System.nanoTime();
                          try {
                            pageRequest.execute();
                            while (true) {
                              try {
                                page = pageRequest.get(1, TimeUnit.SECONDS);
                                break;
                              } catch (java.util.concurrent.TimeoutException e) {
                                // As for the run's own end, and its cancel button (see the loop above)
                                if ((isClosed.get() && log.isLogged()) || (embeddedWebBrowser != null && embeddedWebBrowser.isClosed())
                                        || (System.nanoTime() - endTime >= 0 && !isPaneAdjusted(embeddedWebBrowser, paneTimeout))) {
                                  isStopped = true;
                                  break;
                                }
                                if (embeddedWebBrowser != null) {
                                  embeddedWebBrowser.enableCancel(!(isCheckDone ? log.isCheckDone() : log.isCheckCookieAfterLoad()) || System.nanoTime()
                                          - checkDoneTime >= cancelDelay);
                                }
                              }
                            }
                            isRejected = (page != null && !Regex.firstMatch(page, 942).isEmpty());
                          } catch (InterruptedException | CancellationException e) {
                            throw e;
                          } catch (Exception e) {
                            Throwable cause = (e instanceof ExecutionException ? e.getCause() : e);
                            if (cause instanceof Error) {
                              throw (Error) cause;
                            }
                            isRejected = isCheckShown(cause);
                            if (Debug.DEBUG && !isRejected) {
                              Debug.print(cause);
                            }
                          } finally {
                            pageRequest.cancel(true); // When it's still running (see above), or this run was cancelled
                            if (webBrowserRequest != null) {
                              webBrowserRequest.isTestingCookies = false;
                            }
                            boolean isPage = (page != null && !isRejected);
                            synchronized (testedCookies) { // See cookiesStr
                              websiteCookies.forEach((key, cookie) -> {
                                String prevCookie = testedCookies.get(key);
                                if (!isPage && prevCookie != null) {
                                  // Put back, unless it has changed meanwhile
                                  webBrowserCookies.computeIfPresent(key, (currKey, currCookie) -> cookieValue(currCookie).equals(cookieValue(cookie))
                                          ? (prevCookie.isEmpty() ? null : prevCookie) : currCookie);
                                }
                                testedCookies.remove(key); // Only once it's put back, so that cookiesStr never counts what was tried
                              });
                            }
                            if (!isPage) {
                              unmarkWebsiteHosts(baseHost);
                            }
                          }
                          if (page != null && !isRejected) {
                            pageSource.set(page);
                            // So none of these cookies counts as turned down, even if an earlier try had them (without cookies that came later)
                            rejectedCookies.set(null);
                            isEarlyEnd = true;
                            break;
                          }
                          if (isRejected) {
                            rejectedCookies.set(checkCookies);
                          }
                          if (Debug.DEBUG) {
                            Debug.println(isStopped ? "the page request was stopped after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()
                                    - requestStartTime) + "s, as the standalone web browser's run ends" : "the page " + (isRejected
                                    ? "still shows the website's check" : "request failed") + ", so the standalone web browser goes on");
                          }
                          if (isCheckDone) {
                            canEndEarly = false;
                          } else {
                            triedCookies = cookieValues;
                            numPageCookieTries++;
                            nextPageCookieTryTime = System.nanoTime() + cancelDelay;
                            log.restartCheckCookieWait();
                          }
                          continue;
                        }
                      } else if (Debug.DEBUG) {
                        Debug.println("standalone web browser couldn't load the page after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime)
                                + "s");
                      }
                      isEarlyEnd = true;
                      break;
                    }
                  }
                  if (Debug.DEBUG) {
                    if (gaveWay) {
                      Debug.println("standalone web browser's background run gave way to a request that waits for the standalone web browser");
                    } else if (embeddedWebBrowser != null && embeddedWebBrowser.isClosed()) {
                      Debug.println("standalone web browser in VidMasta's window canceled or closed");
                    } else if (isClosed.get()) {
                      Debug.println(log.isLogged() ? "standalone web browser closed" : "standalone web browser's log didn't come through");
                    } else if (System.nanoTime() - endTime >= 0) {
                      Debug.println("standalone web browser's time is up" + (numCookieChanges > 1 ? " (its check cookies changed " + numCookieChanges
                              + " times)" : ""));
                    } else if (!isEarlyEnd) { // The time for the check (see above) has passed
                      Debug.println("standalone web browser " + (prevCookies.isEmpty() ? "got no check cookie" : "saw its check cookies stop changing")
                              + " after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime) + "s");
                    }
                  }
                } finally {
                  isDone.set(true);
                  if (embeddedWebBrowser != null) {
                    embeddedWebBrowser.close(); // First, as the pane goes only once the web browser's window has gone (see close())
                  }
                  stopStandaloneWebBrowser(firefox, firefoxBinary);
                }

                if (isBackgroundRun && pageSource.get() == null) { // See retry2
                  if (Debug.DEBUG) {
                    Debug.println("standalone web browser's background run got no check cookie that " + client + " could get the page with");
                  }
                } else if (WEB_BROWSER_COOKIE_DB.exists()) {
                  try {
                    Map<String, String> cookies = cookiesToSave(retryCookieDb(() -> standaloneWebBrowserCookies(baseHost))), rejected = rejectedCookies.get();
                    Map<String, String> checkCookies = checkCookieValues(cookies);
                    // A headless run that kept only check cookies that the website turned down got nothing that the page's request could use, so they aren't
                    // saved, and a visible run follows, as for a run that kept none. The same for new values of them (no check cookie of another name or
                    // host), unless the web browser's last page load showed the check done with them (see StandaloneWebBrowserLog), as when a check turns
                    // down its first cookie and lets a later one through: a check's script can renew its cookie every few seconds while the website keeps
                    // turning it down, and the last value was then saved without a try, so no visible run followed, and the requests that waited for the run
                    // got the check again. A visible run's are saved, as a check that a person passed can accept a cookie that it turned down before.
                    if (headless && !checkCookies.isEmpty() && rejected != null && rejected.keySet().containsAll(checkCookies.keySet()) && (checkCookies
                            .equals(rejected) || !log.isCheckDone())) {
                      if (Debug.DEBUG) {
                        Debug.println("standalone web browser kept only check cookies that the website turned down" + (checkCookies.equals(rejected) ? ""
                                : ", or new values of them that it didn't let its page through with"));
                      }
                    } else if (!cookies.isEmpty()) {
                      webBrowserCookies.putAll(cookies);
                      unmarkWebsiteHosts(baseHost);
                    }
                  } catch (Throwable e) { // Such as SQLite's errors that didn't go away (see retryCookieDb())
                    if (Debug.DEBUG) {
                      Debug.print(e);
                    }
                  }
                }
                if (Thread.interrupted()) { // Stopping the standalone web browser only keeps a cancellation pending, so don't go on to a visible run
                  throw new InterruptedException();
                }
              };

              runStandaloneWebBrowser.accept(true);
              if (!isBackgroundRun && pageSource.get() == null && prevWebBrowserCookies.equals(cookiesStr.get()) && Optional.ofNullable(IO.findFile(
                      webBrowser, Regex.pattern(Str.get(948)))).map(ThrowingFunction.of(IO::read)).map(appInfo -> Regex.firstMatch(appInfo, 949)).filter(
                      majorVersion -> !majorVersion.isEmpty()).map(Integer::parseInt).filter(version -> version >= Integer.parseInt(Str.get(950)))
                      .isPresent()) {
                checkNotShuttingDown();
                runStandaloneWebBrowser.accept(false);
              }
              if (pageSource.get() == null && (isBackgroundRun || prevWebBrowserCookies.equals(cookiesStr.get()))) {
                standaloneWebBrowserLock.unlock();
                if (isBackgroundRun) {
                  return "";
                }
                throw new CheckShownException("retry with standalone web browser retry failed", null); // The website's check is still what it shows
              }

              saveCookies();

              standaloneWebBrowserLock.unlock();
              if (isBackgroundRun) {
                if (Debug.DEBUG) {
                  Debug.println("standalone web browser's background run got a check cookie that " + client + " got the page with");
                }
                return "";
              }
              return pageSource.get() == null ? getSource.get() : pageSource.get();
            } finally {
              try {
                standaloneWebBrowserLock.unlock();
              } catch (Exception e) {/* Ignore */ }
            }
          });
          if (!useWebBrowser) {
            if (useCurl) {
              String output = curl(url, null, null, maxNumRedirects, null, proxy, this::isCancelled, retry.get());
              if (output == null) {
                return "";
              }
              source.append(IO.read(output));
              IO.fileOp(output, IO.RM_FILE);
            } else {
              connection = (HttpURLConnection) (new URL(url)).openConnection(proxy);
              if (isCancelled()) {
                return "";
              }

              setConnectionProperties(connection, null);
              String requestCookies = cookieHeader(savedCookies(), connection.getURL());
              if (!requestCookies.isEmpty()) {
                connection.setRequestProperty("Cookie", requestCookies);
              }
              // Redirects are followed below, so that each request has the cookies for its own URL: also when this URL has none, but the website has some, which
              // can be for the URL that this one redirects to (such as for www. when this URL has no www.)
              if (!requestCookies.isEmpty() || webBrowserCookies.keySet().stream().anyMatch(key -> isWebsiteCookie(key, websiteHost))) {
                connection.setInstanceFollowRedirects(false);
              }

              try {
                post(connection);

                connection.connect();

                br = IO.bufferedReader(connection.getContentEncoding(), connection.getInputStream());
                if (isCancelled()) {
                  return "";
                }

                if (showStatus) {
                  setStatusBar(Str.str("transferring") + ' ' + statusMsg);
                }

                String line;
                while ((line = br.readLine()) != null) {
                  if (isCancelled()) {
                    return "";
                  }
                  source.append(line).append(Constant.NEWLINE);
                }
              } catch (IOException e) {
                int responseCode = connection.getResponseCode();
                String sourceCode = retry.get().apply(responseCode, source);
                if (sourceCode != null) {
                  return sourceCode;
                }
                if (isCheckStatus(responseCode)) {
                  throw new CheckShownException(e.getMessage(), e);
                }
                if (responseCode == HttpURLConnection.HTTP_NOT_FOUND) {
                  NotFoundException notFound = new NotFoundException(e.getMessage(), url);
                  notFound.initCause(e);
                  throw notFound;
                }
                throw e;
              }

              int responseCode = connection.getResponseCode();
              String newUrl = (maxNumRedirects > 0 && Regex.isMatch(String.valueOf(responseCode), "30[12378]") ? redirectUrl(connection.getURL(),
                      connection.getHeaderField("Location")) : null);
              if (newUrl != null) {
                if (Debug.DEBUG) {
                  Debug.println("following redirect from " + url + " to " + newUrl);
                }
                // A repeated request's redirect is one too (canRetry is false): it can run while a standalone web browser run holds standaloneWebBrowserLock
                // (to try the run's cookies), which a retry would wait for forever
                return canRetry ? getSourceCode(newUrl, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects - 1, webBrowserRequest,
                        throwables) : getSourceCodeHelper(newUrl, originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs, maxNumRedirects - 1,
                        webBrowserRequest, false, throwables);
              }

              String sourceCode = retry.get().apply(responseCode, source);
              if (sourceCode != null) {
                return sourceCode;
              }

              checkConnectionResponse(connection, url);
            }
          } else {
            AtomicReference<FirefoxDriver> webBrowserUsed = new AtomicReference<>();
            ThrowingConsumer<Boolean> getSourceCode = restartWebBrowser -> {
              AtomicBoolean retried = new AtomicBoolean();
              FirefoxDriver deadWebBrowser = (restartWebBrowser ? webBrowserUsed.get() : null);
              String sourceCode = useWebBrowser(url, proxy, webBrowserRequest, deadWebBrowser, webBrowserUsed, showStatus, window -> {
                if (!restartWebBrowser) {
                  String retrySourceCode = webBrowserRequest.retry(); // Now that it's this request's turn to use the web browser
                  if (retrySourceCode != null) {
                    retried.set(true);
                    return retrySourceCode;
                  }
                }
                if (showStatus) {
                  setStatusBar(Str.str("transferring") + ' ' + statusMsg);
                }
                return webBrowserRequest.exclusive ? webBrowserRequest.get(url, window.driver, webBrowserSleep, cacheExpirationMs)
                        : webBrowserRequest.get(url, window, cacheExpirationMs, true);
              });
              source.append(retried.get() ? sourceCode : Optional.ofNullable(retry2.get().apply(-1, sourceCode)).orElse(sourceCode));
            };
            WebBrowserDiagnostics.requestStarted(url, requester);
            try {
              try {
                getSourceCode.acceptWithException(false);
              } catch (WebDriverException e) {
                if (Thread.interrupted()) { // Such as when the request was cancelled, which Selenium reports as an unreachable web browser
                  InterruptedException interruption = new InterruptedException("web browser request stopped");
                  interruption.initCause(e);
                  throw interruption;
                }
                boolean isHung = isCommandTimeout(e);
                if (e instanceof TimeoutException && !isHung) {
                  throw e; // The page took too long to load, which restarting the web browser wouldn't fix
                }
                try {
                  if (e instanceof WebBrowserErrorPageException) {
                    throw e; // Restarting the web browser wouldn't help
                  }
                  if (Debug.DEBUG) {
                    Debug.println("restarting web browser because it " + (isHung ? "stopped responding" : "probably died") + ": " + Regex.firstMatch(
                            e.toString(), ".+"));
                  }
                  if (isHung) {
                    WebBrowserDiagnostics.hung(webBrowserUsed.get(), e);
                    killHungWebBrowser(webBrowserUsed.get());
                  } else {
                    WebBrowserDiagnostics.died(webBrowserUsed.get());
                  }
                  getSourceCode.acceptWithException(true);
                } catch (WebDriverException e2) {
                  if (isCommandTimeout(e2)) { // The restarted web browser stopped responding too (such as on the same page), so the same goes for it
                    WebBrowserDiagnostics.hung(webBrowserUsed.get(), e2);
                    killHungWebBrowser(webBrowserUsed.get());
                  }
                  if (e2 instanceof TimeoutException || !Regex.isMatch(url, 930) || curlCommand(showStatus) == null) {
                    throw e2;
                  }
                  if (Debug.DEBUG) {
                    Debug.println("retrying with curl because web browser failed: " + Regex.firstMatch(e2.toString(), ".+") + '\n' + url + " (curl)");
                  }
                  WebBrowserDiagnostics.requestPhase("retrying with curl");
                  String output = curl(url, webBrowserRequest.outputPath, webBrowserRequest.referer, maxNumRedirects, webBrowserRequest.cookie, proxy,
                          this::isCancelled, null);
                  if (output == null) {
                    return "";
                  }
                  source.append(IO.read(output));
                  if (webBrowserRequest.outputPath == null) {
                    webBrowserRequest.cache(url, source.toString());
                    IO.fileOp(output, IO.RM_FILE);
                  }
                }
              }
            } catch (InterruptedException | CancellationException e) {
              throw e;
            } catch (Exception e) {
              throw new IOException("web browser error for " + url, e);
            } finally {
              WebBrowserDiagnostics.requestEnded();
              checkWebBrowserMemory(webBrowserUsed.get());
            }
          }

          if (!emptyOK && Regex.isMatch(source.toString(), 898)) {
            String checkText = Regex.firstMatch(source.toString(), 942), msg = "empty source code: '" + checkText + "'";
            throw checkText.isEmpty() ? new IOException(msg) : new CheckShownException(msg, null);
          }
        } catch (IOException exception) {
          IOException e = exception;
          Throwable t = ThrowableUtil.rootCause(e);
          if (t instanceof WebDriverException) {
            e = new IOException(t.getClass().getName() + ": " + ((WebDriverException) t).getRawMessage());
            e.setStackTrace(t.getStackTrace());
          }
          String errorMsg = IO.consumeErrorStream(connection);
          // Requests to a website that failed get short timeouts for a while, unless it answered: with its check, or that it has no page at the URL. A 404
          // gave its website (and every other page there) 5-s timeouts for 10 minutes, so pages that took longer to connect to failed meanwhile.
          if (!isCheckShown(exception) && notFound(exception) == null) {
            addShortTimeoutUrls(url);
          }
          for (Class<?> throwable : throwables) {
            if (throwable.isInstance(e)) {
              throw new IOException2(e, errorMsg);
            }
          }
          if (Debug.DEBUG) {
            Debug.print(e);
          }
          if (domainType == DomainType.DOWNLOAD_LINK_INFO && showStatus) {
            String proxy, proxies; // Store because variables are concurrently set
            if (url.startsWith(Str.get(731))) {
              addShortTimeoutUrls();
              downloadLinkInfoFail.set(true);
            } else if (url.startsWith(proxy = Str.get(723))) {
              addShortTimeoutUrls();
              selectNextDownloadLinkInfoProxy();
              return getSourceCode(Str.get(731) + url.substring(proxy.length()), originalUrl, domainType, showStatus, emptyOK, cacheExpirationMs,
                      maxNumRedirects, webBrowserRequest, throwables);
            } else if (!(proxies = Str.get(726)).isEmpty()) {
              for (String currProxy : Regex.split(proxies, Constant.SEPARATOR1)) {
                if (originalUrl.startsWith(currProxy)) {
                  addShortTimeoutUrls();
                  return getSourceCode(Str.get(731) + originalUrl.substring(currProxy.length()), originalUrl, domainType, showStatus, emptyOK,
                          cacheExpirationMs, maxNumRedirects, webBrowserRequest, throwables);
                }
              }
            }
          }
          throw new ConnectionException(error(url), e, connection == null ? null : connection.getURL().toString());
        } finally {
          if (showStatus) {
            unsetStatusBar();
          }
          IO.close(br);
        }

        return domainType == DomainType.UPDATE ? source.toString() : Regex.replaceAll(source.toString(), 741);
      }
    });
  }

  // How long the web browser waits for the URL's page to load
  private static Duration webBrowserPageLoadTimeout(String url) throws IOException {
    return Duration.ofSeconds(shortTimeoutUrls.getIfPresent((new URL(url)).getHost()) == null ? (guiListener.getTimeout() + 45) : 45);
  }

  // Whether the user scrolled or resized the pane of the standalone web browser in VidMasta's window, if it's there, in the last nanos nanoseconds
  private static boolean isPaneAdjusted(EmbeddedWebBrowser embeddedWebBrowser, long nanos) {
    return embeddedWebBrowser != null && embeddedWebBrowser.isAdjusted(nanos);
  }

  // Runs a task with the web browser. Page loads share the web browser by loading in separate windows, while requests that drive the web browser themselves
  // get exclusive use of it in its main window (whose DevTools session the request and response listeners use). The web browser is restarted if it's
  // deadWebBrowser or running out of memory, unless that's already been done. showStatus is whether the request shows its status, such as while it waits for
  // the web browser to start.
  private static String useWebBrowser(String url, Proxy proxy, WebBrowserRequest request, FirefoxDriver deadWebBrowser,
          AtomicReference<FirefoxDriver> webBrowserUsed, boolean showStatus, ThrowingFunction<WebBrowserWindow, String> task) throws Exception {
    FirefoxDriver dead = deadWebBrowser;
    for (;;) {
      try {
        // A web browser that's running out of memory is restarted like a dead one once the requests using it are done (see lockWebBrowserForChange()), but it
        // quits first
        return useWebBrowserHelper(url, proxy, request, dead == null ? lowMemoryWebBrowser.get() : dead, webBrowserUsed, showStatus, task);
      } catch (WebBrowserRestartPendingException e) {
        // The request was waiting for one of the web browser's windows when the web browser was found to be running out of memory, so it waits for the
        // restart instead (see WebBrowserWindows.acquire()), and takes part in it as on a first try. A dead web browser that the request was to restart was
        // replaced already: one that still needs its restart gets it before the request waits for a window. Otherwise, the request kept trying with that dead
        // web browser, which needed no restart, so its window was refused again at once, over and over, until another request restarted the web browser.
        dead = null;
      }
    }
  }

  private static String useWebBrowserHelper(String url, Proxy proxy, WebBrowserRequest request, FirefoxDriver deadWebBrowser,
          AtomicReference<FirefoxDriver> webBrowserUsed, boolean showStatus, ThrowingFunction<WebBrowserWindow, String> task) throws Exception {
    WebBrowserDiagnostics.requestPhase("waiting for the web browser"); // Also when the request tries again, such as while another request restarts it
    Duration pageLoadTimeout = webBrowserPageLoadTimeout(url);
    Lock readLock = webBrowserLock.readLock(), writeLock = webBrowserLock.writeLock(), lock = null;
    try {
      FirefoxDriver driver = null;
      if (request.exclusive) {
        lockWebBrowserForChange(writeLock, deadWebBrowser);
        lock = writeLock;
        driver = changeWebBrowser(deadWebBrowser, proxy, pageLoadTimeout, webBrowserUsed, showStatus);
      } else {
        while (lock == null) {
          if (!isWebBrowserChangeNeeded(deadWebBrowser, proxy)) {
            readLock.lockInterruptibly();
            lock = readLock;
            // Get the web browser before checking its proxy, because creating the web browser resets its proxy. Then, while the lock is held, the web
            // browser can't be replaced.
            if ((driver = createWebBrowser(false, showStatus)) != null && !webBrowserProxy.equals(proxy)) {
              lock = null;
              readLock.unlock();
            }
            continue;
          }
          // A change needs exclusive use of the web browser. Making one change at a time lets requests that need the same change skip waiting for exclusive
          // use once it's been made.
          webBrowserChangeLock.lockInterruptibly();
          try {
            if (isWebBrowserChangeNeeded(deadWebBrowser, proxy)) {
              lockWebBrowserForChange(writeLock, deadWebBrowser);
              lock = writeLock;
              driver = changeWebBrowser(deadWebBrowser, proxy, pageLoadTimeout, webBrowserUsed, showStatus);
              readLock.lock(); // Downgrade to share the web browser
              writeLock.unlock();
              lock = readLock;
            }
          } finally {
            webBrowserChangeLock.unlock();
          }
        }
      }

      WebBrowserWindows windows = webBrowserWindows.get();
      if (driver == null || windows == null || windows.driver != driver) {
        throw new IOException("web browser unavailable");
      }
      webBrowserUsed.set(driver);

      // A request that used a window unloads its page (see WebBrowserWindows.unload()), unless the web browser stopped responding (see isCommandTimeout()),
      // which only its restart fixes
      boolean isHung = false;
      if (request.exclusive) {
        WebBrowserDiagnostics.requestPhase("using the web browser alone");
        windows.window(windows.mainWindow, pageLoadTimeout).run(mainDriver -> {
          mainDriver.getWindowHandle(); // Fails if the window was left without a page, which it then gets (see WebBrowserWindows.runCommands())
          mainDriver.getDevTools().createSessionIfThereIsNotOne();
          mainDriver.manage().timeouts().pageLoadTimeout(pageLoadTimeout);
          return null;
        });
        try {
          return task.applyWithException(new WebBrowserWindow(driver, pageLoadTimeout));
        } catch (Exception e) {
          isHung = isCommandTimeout(e);
          throw e;
        } finally {
          windows.forgetCurrentWindow(); // In case the request switched windows
          windows.forgetLastPage(windows.mainWindow);
          if (!isHung) {
            WebBrowserDiagnostics.requestPhase("unloading the page");
            windows.unload(windows.mainWindow);
          }
        }
      }

      WebBrowserDiagnostics.requestPhase("waiting for a window");
      String host = (new URL(url)).getHost(), window = windows.acquire(host, request.isTestingCookies);
      WebBrowserDiagnostics.requestPhase("loading the page");
      try {
        return task.applyWithException(windows.window(window, pageLoadTimeout));
      } catch (Exception e) {
        isHung = isCommandTimeout(e);
        throw e;
      } finally {
        boolean isUnloaded = false;
        if (!isHung) {
          WebBrowserDiagnostics.requestPhase("unloading the page");
          isUnloaded = windows.unload(window);
        }
        windows.release(window, host, isUnloaded);
      }
    } finally {
      if (lock != null) {
        lock.unlock();
      }
    }
  }

  private static boolean isWebBrowserChangeNeeded(FirefoxDriver deadWebBrowser, Proxy proxy) {
    return isWebBrowserRestartNeeded(deadWebBrowser) || !webBrowserProxy.equals(proxy);
  }

  // Unless another request already restarted it, or tried to
  private static boolean isWebBrowserRestartNeeded(FirefoxDriver deadWebBrowser) {
    return deadWebBrowser != null && deadWebBrowser == lastWebBrowserDriver.get() && deadWebBrowser != restartedWebBrowser.get();
  }

  // Waits for exclusive use of the web browser, as a change needs. Before a web browser that's running out of memory restarts, the requests using it get
  // WEB_BROWSER_RESTART_WAIT_SECS to end (those waiting for one of its windows step aside at once, see WebBrowserWindows.acquire()). Then it's killed, so that
  // their commands fail at once and they try again with the restarted web browser. Otherwise, a web browser whose pages slowed it down kept its restart
  // waiting for minutes, while its memory ran out and every request waited for it.
  private static void lockWebBrowserForChange(Lock writeLock, FirefoxDriver deadWebBrowser) throws InterruptedException {
    if (deadWebBrowser != null && deadWebBrowser == lowMemoryWebBrowser.get() && isWebBrowserRestartNeeded(deadWebBrowser)) {
      if (writeLock.tryLock(WEB_BROWSER_RESTART_WAIT_SECS, TimeUnit.SECONDS)) {
        return;
      }
      // Killed instead of quitting, unless another request just got to restart it (see changeWebBrowser(), where it quits) or it was killed meanwhile (see
      // killWebBrowser()): whichever clears its mark first decides
      if (lowMemoryWebBrowser.compareAndSet(deadWebBrowser, null)) {
        WebBrowserDiagnostics.slowToRestart(deadWebBrowser, WEB_BROWSER_RESTART_WAIT_SECS);
        killWebBrowser(deadWebBrowser, "that's running out of memory");
      }
    }
    writeLock.lockInterruptibly();
  }

  // Thrown to a request waiting for a window of a web browser that's to restart (see WebBrowserWindows.acquire())
  private static final class WebBrowserRestartPendingException extends Exception {

    private static final long serialVersionUID = 1L;

    WebBrowserRestartPendingException() {
      super("web browser to restart", null, false, false);
    }
  }

  // Restarts the web browser and sets its proxy as needed, while having exclusive use of it. Returns the web browser, or null if it's unavailable.
  private static FirefoxDriver changeWebBrowser(FirefoxDriver deadWebBrowser, Proxy proxy, Duration pageLoadTimeout,
          AtomicReference<FirefoxDriver> webBrowserUsed, boolean showStatus) throws Exception {
    if (isWebBrowserRestartNeeded(deadWebBrowser)) {
      WebBrowserDiagnostics.requestPhase("restarting the web browser");
      restartedWebBrowser.set(deadWebBrowser);
      boolean isLowOnMemory = lowMemoryWebBrowser.compareAndSet(deadWebBrowser, null); // Restarted now (see checkWebBrowserMemory())
      WebBrowserDiagnostics.restarting(deadWebBrowser, isLowOnMemory);
      if (isLowOnMemory) {
        quitWebBrowser(deadWebBrowser); // It still answers, so it can quit, which deletes its profile
      }
      createWebBrowser(true, showStatus);
    }
    FirefoxDriver driver = createWebBrowser(false, showStatus); // Before checking the proxy, because creating the web browser resets its proxy
    if (driver == null || webBrowserProxy.equals(proxy)) {
      return driver;
    }
    WebBrowserDiagnostics.requestPhase("setting the web browser's proxy");
    webBrowserUsed.set(driver); // So that the web browser gets restarted if it dies while setting its proxy

    String setProxyScript;
    if (proxy.equals(Proxy.NO_PROXY)) {
      setProxyScript = Str.get(852);
    } else {
      InetSocketAddress socketAddress = (InetSocketAddress) proxy.address();
      setProxyScript = String.format(Str.get(853), socketAddress.getAddress().getHostAddress(), socketAddress.getPort());
    }
    WebBrowserWindows windows = webBrowserWindows.get();
    WebBrowserWindow mainWindow = windows.window(windows.mainWindow, pageLoadTimeout);
    mainWindow.load(Str.get(851), false);
    webBrowserSleep.run();
    mainWindow.run(mainDriver -> mainDriver.executeScript(setProxyScript));
    webBrowserProxy = proxy;
    webBrowserSleep.run();
    return driver;
  }

  // Whether a page that the web browser loaded is on the website with that base host (its host without www.) or a subdomain of it, rather than a page whose
  // URL just mentions it (as a redirect's can). For an error page (about:neterror?e=...&u=<URL>&...), the page that failed to load.
  private static boolean isOnWebsite(String url, String baseHost) {
    try {
      String host = (new URL(url.startsWith("about:") ? URLDecoder.decode(Regex.firstMatch(url, "(?<=[?&]u=)[^&]++"), "UTF-8") : url)).getHost()
              .toLowerCase(Locale.ENGLISH);
      return host.equals(baseHost) || host.endsWith('.' + baseHost);
    } catch (Exception e) { // Such as for a URL without a host
      return false;
    }
  }

  // Follows the standalone web browser's log (its PageLoad and cookie modules' lines) during a run on the website with that base host (its host without www.),
  // to tell when the website's check is done: a page of the website has loaded after its request sent a check cookie (one that Str 941 matches, in the page's
  // cookie jar) that the check set, so the website let the page through, and no captcha is left to solve. The check set a cookie that a script set, or that
  // the response to a request for something other than a page set (such as a redirect's or a script's request). A cookie that a check page's own response set,
  // such as one for the check's session, doesn't count, as a check that goes on to ask for a captcha (on another page) sends it too. Nor does a page whose own
  // response set a check cookie, as one that starts the check again can, or a page after which a check cookie changes, as more of the check's cookies can come
  // then. Other cookie jars' cookies (such as those of a hidden browser that loads a page again for a thumbnail, which Str 946 turns off) don't count. A
  // website can also let the page through and have its scripts set its check's cookie afterwards (and renew it every few seconds), with no page load after
  // that, so a check cookie that a script set after a page of the website loaded can show the check done as well: the run then asks the website (see
  // isCheckCookieAfterLoad()).
  private static final class StandaloneWebBrowserLog {
    private static final int MAX_PAGE_URL_LENGTH = 128; // PageLoad lines cut URLs to this length
    static final long CHECK_COOKIE_WAIT = TimeUnit.SECONDS.toNanos(3); // See isCheckCookieAfterLoad()
    private final String baseHost;
    private final long startTime;
    private final Map<String, Map<String, String>> cookieEntries = new HashMap<>(); // Entries being read, by process and thread: line name -> value
    private final Map<String, String> checkCookies = new HashMap<>(); // host + ' ' + name (as standaloneWebBrowserCookies() names them) -> name=value
    private final Map<String, String> checkCookieSetters = new HashMap<>(); // host + ' ' + name -> URL whose response set the cookie ("" for a script)
    private final Set<String> sessionCheckCookies = new HashSet<>(); // The cookie database doesn't get these (host + ' ' + name)
    // The website's other cookies that responses set with an expiration date, which are saved with the check's (host + ' ' + name -> name=value), and when
    // they were set (System.nanoTime()). Not those that scripts set, which can keep changing.
    private final Map<String, String> otherCookies = new HashMap<>();
    private final Map<String, Long> otherCookieTimes = new HashMap<>();
    private final Map<String, List<String>> sentCheckCookieSetters = new LinkedHashMap<>(); // URL -> its latest request's check cookies' setters
    private final Set<String> checkCookieResponseUrls = new HashSet<>(); // URLs whose latest request's response set a check cookie
    private final Set<String> pageUrls = new HashSet<>(); // The website's pages' URLs (cut as PageLoad lines cut them)
    // isWebsitePageLoaded: a page of the website has loaded (not an error page, unlike isPageLoaded); isCheckCookieAfterLoad, isCheckCookieWaitRestarted: see
    // isCheckCookieAfterLoad()
    private boolean isLogged, isPageLoaded, isPageError, isCheckDone, isWebsitePageLoaded, isCheckCookieAfterLoad, isCheckCookieWaitRestarted;
    private long lastCookieChangeTime, checkCookieAfterLoadTime;

    StandaloneWebBrowserLog(String baseHost, long startTime) {
      this.baseHost = baseHost;
      this.startTime = startTime;
    }

    synchronized void read(String line) {
      Matcher lineMatcher = Regex.matcher("\\[([^\\[\\]]++)\\]: \\p{Upper}/(PageLoad|cookie) (.*+)", line);
      if (!lineMatcher.find()) {
        return; // Such as another module's line, or a cookie entry's line after the first of a response's cookies (each cookie has a line)
      }
      isLogged = true;
      String message = lineMatcher.group(3);
      if (lineMatcher.group(2).equals("PageLoad")) {
        readPageLine(message);
        return;
      }

      // A cookie entry is a line with its kind, a line for each of its fields (name: value), and an empty line. Each process and thread writes its own, so
      // another's lines can come between them.
      String writer = lineMatcher.group(1);
      Matcher entryMatcher = Regex.matcher("===== (.+) =====", message);
      if (entryMatcher.matches()) {
        Map<String, String> entry = new HashMap<>();
        entry.put("", entryMatcher.group(1));
        cookieEntries.put(writer, entry);
      } else if (message.isEmpty()) {
        Map<String, String> entry = cookieEntries.remove(writer);
        if (entry != null) {
          readCookieEntry(entry);
        }
      } else if (cookieEntries.containsKey(writer)) {
        Matcher fieldMatcher = Regex.matcher("(.+?): (.*+)", message);
        if (fieldMatcher.matches()) {
          cookieEntries.get(writer).putIfAbsent(fieldMatcher.group(1), fieldMatcher.group(2));
        } else {
          cookieEntries.get(writer).putIfAbsent(message, ""); // Such as "rejected because ..."
        }
      }
    }

    private void readCookieEntry(Map<String, String> entry) {
      String kind = entry.get(""), url = entry.getOrDefault("request URL", ""), cookieString = entry.getOrDefault("cookie string", "");
      if (kind.equals("COOKIE ACCEPTED")) {
        String name = entry.get("name"), value = entry.get("value"), host = entry.getOrDefault("host", entry.get("domain"));
        if (name == null || value == null || host == null || !"{empty}".equals(entry.get("origin attributes"))) {
          return; // One of another cookie jar (such as a container's)
        }
        String cookieHost = StringUtils.removeStart(host, ".").toLowerCase(Locale.ENGLISH); // A domain cookie's host starts with a dot
        if (!cookieHost.equals(baseHost) && !cookieHost.endsWith('.' + baseHost)) {
          return;
        }
        String key = host + ' ' + name, cookie = name + '=' + value;
        boolean isSessionCookie = entry.getOrDefault("expires", "").endsWith("(at end of session)");
        if (!Regex.isMatch(name, 941)) {
          if (isSessionCookie || name.isEmpty() || (cookieString.isEmpty() && !cookie.equals(otherCookies.get(key)))) {
            // A session cookie, or a script's cookie: not the page's process passing on a response's cookie (as below)
            otherCookies.remove(key);
            otherCookieTimes.remove(key);
          } else if (!cookieString.isEmpty() && !cookie.equals(otherCookies.put(key, cookie))) {
            otherCookieTimes.put(key, System.nanoTime());
          }
          return;
        }
        if (isSessionCookie) {
          sessionCheckCookies.add(key);
        } else {
          sessionCheckCookies.remove(key);
        }
        if (!cookie.equals(checkCookies.put(key, cookie))) { // Not the same cookie again, such as when the page's process passes on a response's cookie
          if (cookieString.isEmpty()) { // A script's cookie (a response's cookie's entry has the response's cookies)
            checkCookieSetters.put(key, "");
          } else {
            checkCookieSetters.put(key, url);
            checkCookieResponseUrls.add(url);
          }
          lastCookieChangeTime = System.nanoTime();
          isCheckDone = false;
          boolean wasCheckCookieAfterLoad = isCheckCookieAfterLoad;
          isCheckCookieAfterLoad = (cookieString.isEmpty() && !isSessionCookie && isWebsitePageLoaded);
          if (isCheckCookieAfterLoad && (!wasCheckCookieAfterLoad || isCheckCookieWaitRestarted)) {
            checkCookieAfterLoadTime = lastCookieChangeTime;
            isCheckCookieWaitRestarted = false;
          }
        }
      } else if (isOnWebsite(url, baseHost)) {
        if (kind.equals("COOKIE NOT ACCEPTED")) {
          if (entry.containsKey("rejected because previously stored cookie was deleted")) {
            lastCookieChangeTime = System.nanoTime(); // Possibly a check cookie's deletion (a script's deletion doesn't say which cookie it was)
          }
        } else if (kind.equals("COOKIE SENT") || kind.equals("COOKIE NOT SENT")) {
          List<String> setters = new ArrayList<>(2);
          if (kind.equals("COOKIE SENT")) {
            for (String sentCookie : Regex.split(cookieString, "; ")) {
              checkCookies.forEach((key, cookie) -> {
                if (cookie.equals(sentCookie)) {
                  setters.add(checkCookieSetters.get(key));
                }
              });
            }
          }
          sentCheckCookieSetters.remove(url); // So that the latest request comes last
          sentCheckCookieSetters.put(url, setters);
          checkCookieResponseUrls.remove(url);
        }
      }
    }

    // A page's load event line, or another line about a page, such as its first paint's. A page that fails to load has no load event line, but its error page's
    // URL includes the page's URL.
    private void readPageLine(String message) {
      Matcher pageMatcher = Regex.matcher("\\ADocument (\\S++) loaded after \\d|\\bfor URL (\\S+), ", message);
      if (!pageMatcher.find()) {
        return;
      }
      boolean isLoaded = (pageMatcher.group(1) != null);
      String pageUrl = (isLoaded ? pageMatcher.group(1) : pageMatcher.group(2));
      if (!isOnWebsite(pageUrl, baseHost)) {
        return;
      }
      if (pageUrl.startsWith("about:")) {
        isPageError = true;
      } else {
        pageUrls.add(pageUrl);
        if (!isLoaded) {
          return;
        }
        isWebsitePageLoaded = true;
        isCheckCookieWaitRestarted = true; // See isCheckCookieAfterLoad()
        String requestUrl = latestUrl(sentCheckCookieSetters.keySet(), pageUrl);
        List<String> setters = (requestUrl == null ? null : sentCheckCookieSetters.remove(requestUrl));
        if (setters != null && setters.stream().anyMatch(setter -> setter.isEmpty() || !pageUrls.contains(StringUtils.left(setter, MAX_PAGE_URL_LENGTH)))
                && latestUrl(checkCookieResponseUrls, pageUrl) == null) {
          isCheckDone = true;
        }
      }
      if (!isPageLoaded) {
        isPageLoaded = true;
        if (Debug.DEBUG) {
          Debug.println("standalone web browser loaded " + pageUrl + " after " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime) + "s");
        }
      }
    }

    // The last of the URLs that is a page's URL from a PageLoad line (which can be cut), or null
    private static String latestUrl(Iterable<String> urls, String pageUrl) {
      String latest = null;
      for (String url : urls) {
        if (pageUrl.length() < MAX_PAGE_URL_LENGTH ? url.equals(pageUrl) : url.startsWith(pageUrl)) {
          latest = url;
        }
      }
      return latest;
    }

    synchronized boolean isLogged() {
      return isLogged;
    }

    // Whether the website's page (or its error page) has loaded
    synchronized boolean isPageLoaded() {
      return isPageLoaded;
    }

    // Whether the website's page couldn't load, so the web browser shows an error page instead
    synchronized boolean isPageError() {
      return isPageError;
    }

    synchronized boolean isCheckDone() {
      return isCheckDone;
    }

    // Whether the latest check cookie change was a script's, after a page of the website had loaded, for a cookie with an expiration date (which the cookie
    // database gets): the website could have let the page through and had its script set the check's cookie then, with no page load after it. Only once the
    // first of such changes in a row is 3 s old, as the page's other cookies, which the website can want with its check's (see cookiesToSave()), can come
    // a moment after its check cookie (IMDb's session cookie came 0.7 s after its check's). A page load, or restartCheckCookieWait(), has the next such change
    // wait as the first does.
    synchronized boolean isCheckCookieAfterLoad() {
      return isCheckCookieAfterLoad && System.nanoTime() - checkCookieAfterLoadTime >= CHECK_COOKIE_WAIT;
    }

    // After the run tried the website's cookies for a check cookie that a script set, and didn't get the page with them (see isCheckCookieAfterLoad())
    synchronized void restartCheckCookieWait() {
      isCheckCookieWaitRestarted = true;
    }

    // Whether the cookie database has the check cookies that were set, and the website's other cookies that responses set (it gets them a second or two late,
    // and never gets session cookies), as savedCookies (from standaloneWebBrowserCookies(), without expiration dates) shows, or has had a while to get them:
    // 3 s for each other cookie (which a later response could have deleted without the log saying which cookie it deleted), and 5 s after the last check
    // cookie change (in case a deletion that the log doesn't detail left one out)
    synchronized boolean isSaved(Map<String, String> savedCookies) {
      long now = System.nanoTime();
      Predicate<Map.Entry<String, String>> isCookieSaved = cookie -> savedCookies.getOrDefault(cookie.getKey(), "").startsWith(cookie.getValue() + ';');
      return (checkCookies.entrySet().stream().allMatch(cookie -> sessionCheckCookies.contains(cookie.getKey()) || isCookieSaved.test(cookie))
              && otherCookies.entrySet().stream().allMatch(cookie -> isCookieSaved.test(cookie) || now - otherCookieTimes.get(cookie.getKey())
              >= TimeUnit.SECONDS.toNanos(3))) || now - lastCookieChangeTime >= TimeUnit.SECONDS.toNanos(5);
    }
  }

  // An SQL condition for the standalone web browser's cookies of a website and its subdomains (set its parameters with setWebsiteCookieCondition()): their
  // host is the website's base host (its host without www.), or ends with a dot and the base host (a domain cookie's host starts with a dot). Not the base
  // host anywhere in the host, which other websites' hosts can have (example.com is in notexample.com and in example.com.other.net).
  private static final String WEBSITE_COOKIE_CONDITION = "LOWER(host) = ? OR LOWER(host) LIKE ? ESCAPE '\\'";

  private static void setWebsiteCookieCondition(PreparedStatement statement, String baseHost) throws SQLException {
    statement.setString(1, baseHost);
    statement.setString(2, "%." + baseHost.replaceAll("[\\\\%_]", "\\\\$0")); // The pattern's wildcard characters in the host match only themselves
  }

  // Opens the standalone web browser's cookie database, once SQLite's native library is loaded (see loadSqlite())
  private static java.sql.Connection openCookieDb() throws Exception {
    if (!isSqliteLoaded) {
      loadSqlite();
    }
    return DriverManager.getConnection("jdbc:sqlite:" + WEB_BROWSER_COOKIE_DB.getPath());
  }

  // Runs a task on the standalone web browser's cookie database while no web browser has it open, and runs it again up to 4 times, a second apart, after
  // SQLite's errors that can go away (I/O errors, and a database that's busy, locked or can't be opened): right after a web browser process that had the
  // database open is stopped, Windows can take a moment to let go of its files (a read once failed with SQLITE_IOERR_TRUNCATE right after a process that
  // outlived its launcher process was stopped, and worked 2 s later). Not once the thread is interrupted (such as when its search is stopped): its caller then
  // stops.
  private static <T> T retryCookieDb(ThrowingSupplier<T> task) throws Exception {
    for (int numTries = 1;; numTries++) {
      try {
        return task.getWithException();
      } catch (SQLiteException e) {
        int code = (e.getResultCode().code & 0xFF); // An extended result code's primary one (such as SQLITE_IOERR's for SQLITE_IOERR_TRUNCATE)
        if (numTries == 5 || Thread.currentThread().isInterrupted() || Stream.of(SQLiteErrorCode.SQLITE_IOERR, SQLiteErrorCode.SQLITE_BUSY,
                SQLiteErrorCode.SQLITE_LOCKED, SQLiteErrorCode.SQLITE_CANTOPEN).noneMatch(errorCode -> errorCode.code == code)) {
          throw e;
        }
        if (Debug.DEBUG) {
          Debug.println("the standalone web browser's cookie database is tried again in 1s after " + e.getResultCode());
        }
        try {
          Thread.sleep(1_000);
        } catch (InterruptedException e2) {
          Thread.currentThread().interrupt(); // So that the caller stops
          throw e;
        }
      }
    }
  }

  // sqlite-jdbc copies its native library to the temporary folder the first time that it's used, and if that fails, it never tries again: every later
  // connection fails (UnsatisfiedLinkError) until VidMasta restarts. The copy fails in a thread that's interrupted, such as one whose search the user stops,
  // as its file channel closes then. So the library is loaded in a thread of its own, which nothing interrupts, before the first connection (which then finds
  // it loaded). Callers wait for that load without holding the lock, until it ends, until they're interrupted (which stays pending, so that they stop), or
  // until SQLITE_LOAD_WAIT_NANOS have passed since it started (later callers then fail at once, until it ends): a load that never ended would have kept the
  // standalone web browser's run that waited for it waiting for good, and every later run too, as the run holds their lock (standaloneWebBrowserLock). A load
  // that fails (such as when security software keeps libraries in the temporary folder from loading) is tried again a minute later at the earliest, not for
  // every connection (which the standalone web browser's runs make every second), as each try leaves another copy of the library there until VidMasta exits.
  // Connections meanwhile fail at once.
  private static void loadSqlite() throws SQLException {
    FutureTask<Boolean> loader;
    long waitEndTime;
    synchronized (sqliteLoadLock) {
      if (isSqliteLoaded) {
        return;
      }
      if (sqliteLoader == null) {
        if (isSqliteLoadFailed && System.nanoTime() - sqliteLoadFailTime < SQLITE_LOAD_RETRY_NANOS) {
          throw new SQLException("SQLite's native library didn't load", sqliteLoadError);
        }
        sqliteLoader = new FutureTask<Boolean>(SQLiteJDBCLoader::initialize) {
          @Override
          protected void done() { // In the loader's thread, once the load has ended, whether or not a caller still waits for it
            synchronized (sqliteLoadLock) {
              boolean isLoaded = false;
              Throwable error = null;
              try {
                isLoaded = get();
              } catch (ExecutionException e) {
                error = e.getCause();
              } catch (InterruptedException | CancellationException e) { // Neither can happen, as the load has ended
                error = e;
              }
              isSqliteLoaded = isLoaded;
              isSqliteLoadFailed = !isLoaded;
              if (!isLoaded) {
                sqliteLoadFailTime = System.nanoTime();
                sqliteLoadError = error;
              }
              sqliteLoader = null;
            }
          }
        };
        sqliteLoadStartTime = System.nanoTime();
        Thread loaderThread = new Thread(sqliteLoader, "SQLite loader");
        loaderThread.setDaemon(true);
        loaderThread.start();
      }
      loader = sqliteLoader;
      waitEndTime = sqliteLoadStartTime + SQLITE_LOAD_WAIT_NANOS;
    }
    try {
      if (!loader.get(Math.max(0L, waitEndTime - System.nanoTime()), TimeUnit.NANOSECONDS)) {
        throw new SQLException("SQLite's native library didn't load");
      }
    } catch (ExecutionException e) {
      throw new SQLException("SQLite's native library didn't load", e.getCause());
    } catch (java.util.concurrent.TimeoutException e) {
      throw new SQLException("SQLite's native library is still loading", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // So that the caller stops
      throw new SQLException("stopped waiting for SQLite's native library to load", e);
    }
  }

  // Reads the standalone web browser's cookies for the website with that base host (its host without www.) and its subdomains, as webBrowserCookies entries:
  // the check's cookies (see isCheckCookie()) and the website's others. The web browser saves cookies that have an expiration date, as checks' cookies do,
  // while it runs.
  private static Map<String, String> standaloneWebBrowserCookies(String baseHost) throws Exception {
    Map<String, String> cookies = new TreeMap<>();
    try (java.sql.Connection cookieDb = openCookieDb();
            PreparedStatement statement = cookieDb.prepareStatement("SELECT name, value, expiry, path, host FROM moz_cookies WHERE "
                    + WEBSITE_COOKIE_CONDITION)) {
      setWebsiteCookieCondition(statement, baseHost);
      try (ResultSet results = statement.executeQuery()) {
        while (results.next()) {
          String name = results.getString("name"), host = results.getString("host");
          if (!name.isEmpty()) { // A cookie without a name (set from just a value) can't be sent as name=value
            cookies.put(host + ' ' + name, name + "=" + results.getString("value") + "; expires=" + cookieExpires(results.getLong("expiry")) + "; path="
                    + results.getString("path") + "; domain=" + host);
          }
        }
      }
    }
    return cookies;
  }

  // For the website's new saved cookies (see standaloneWebBrowserCookies()): unmarks each of its hosts (see webBrowserHosts), its base host and subdomains,
  // so that the next request for one loads them into the WebDriver browser. Only the run's host was unmarked, so requests for another (such as a run for
  // example.com, and requests for www.example.com) kept sending the old cookies.
  private static void unmarkWebsiteHosts(String baseHost) {
    webBrowserHosts.removeIf(host -> host.equalsIgnoreCase(baseHost) || StringUtils.endsWithIgnoreCase(host, '.' + baseHost));
  }

  // A saved cookie's expires attribute (see webBrowserCookies) for its expiration date in seconds: the date in RFC 1123's format, whose years have 4 digits. A
  // website can make a cookie last as many seconds as it likes, so a later date is the format's last one (9999's).
  private static String cookieExpires(long epochSecond) {
    return Instant.ofEpochSecond(Math.max(0L, Math.min(epochSecond, 253_402_300_799L))).atZone(ZoneId.of("GMT")).format(DateTimeFormatter.RFC_1123_DATE_TIME);
  }

  // Whether a webBrowserCookies entry is a cookie that a website's check set: its name (after the key's host) is one that Str 941 matches, or it's one that Str
  // 935 matches (as the check cookies that the WebDriver browser saved were found)
  private static boolean isCheckCookie(Map.Entry<String, String> cookie) {
    return Regex.isMatch(StringUtils.substringAfter(cookie.getKey(), " "), 941) || Regex.isMatch(cookie.getValue(), 935);
  }

  // A webBrowserCookies entry's cookie as name=value, without its attributes, whose format depends on the web browser that saved it
  private static String cookieValue(String cookie) {
    return StringUtils.substringBefore(cookie, ";");
  }

  // The check cookies among webBrowserCookies entries, without their expiration dates: a cookie set again with only a later date is the same cookie
  private static Map<String, String> checkCookieValues(Map<String, String> cookies) {
    Map<String, String> checkCookies = new TreeMap<>();
    cookies.entrySet().stream().filter(Connection::isCheckCookie).forEach(cookie -> checkCookies.put(cookie.getKey(), Regex.replaceFirst(cookie.getValue(),
            "; expires=[^;]++", "")));
    return checkCookies;
  }

  // The base host of the URL's website (its host without www.), as the standalone web browser's runs name websites, or "" if it has none
  private static String websiteHost(String url) {
    try {
      return Regex.replaceFirst((new URL(url)).getHost().toLowerCase(Locale.ENGLISH), "\\Awww\\.", "");
    } catch (MalformedURLException e) {
      return "";
    }
  }

  // Whether a webBrowserCookies key's cookie is one of the website with that base host (see websiteHost()): its host is the base host or a subdomain of it
  // (such as www.), as a run on the website saves, or a domain that the base host is in (whose domain cookies go to the website too)
  private static boolean isWebsiteCookie(String key, String baseHost) {
    String host = StringUtils.removeStart(StringUtils.substringBefore(key, " "), ".").toLowerCase(Locale.ENGLISH);
    return !host.isEmpty() && !baseHost.isEmpty() && (host.equals(baseHost) || host.endsWith('.' + baseHost) || baseHost.endsWith('.' + host));
  }

  // The cookies to save from a web browser's cookies for a website: none unless the website's check set some, as only those get requests past the check, and
  // then all of them. The website's other cookies go with the check's so that requests send what a web browser would: a website can turn down a request whose
  // only cookie is its check's, as one that isn't a web browser's.
  private static Map<String, String> cookiesToSave(Map<String, String> cookies) {
    return cookies.entrySet().stream().anyMatch(Connection::isCheckCookie) ? cookies : Collections.emptyMap();
  }

  // Removes the saved cookies that a request for the URL sends, other than checks' cookies (see isCheckCookie()): those that the standalone web browser had
  // with a check's (see cookiesToSave()), such as the website's session, which the website can come to turn down (such as with a page that asks for a
  // verification) while it lets requests without them through. Not those that a run is trying out (see testedCookies), which the run puts back unless they get
  // the page (then a later call removes them). The check's cookies stay, so requests still get past the check, and its changes still show that a retry got past
  // it (see cookiesStr). Returns whether any were removed.
  public static boolean removeNonCheckCookies(String url) {
    URL urlObj;
    try {
      urlObj = new URL(url);
    } catch (MalformedURLException e) {
      return false;
    }
    List<String> removedKeys = new ArrayList<>(4);
    synchronized (testedCookies) { // See cookiesStr
      for (Map.Entry<String, String> cookie : webBrowserCookies.entrySet()) {
        SavedCookie savedCookie = new SavedCookie(cookie.getKey(), cookie.getValue());
        if (!testedCookies.containsKey(cookie.getKey()) && !isCheckCookie(cookie) && savedCookie.isValid() && savedCookie.isFor(urlObj)
                && webBrowserCookies.remove(cookie.getKey(), cookie.getValue())) { // Unless it changed meanwhile
          removedKeys.add(cookie.getKey());
        }
      }
    }
    if (removedKeys.isEmpty()) {
      return false;
    }
    if (Debug.DEBUG) {
      Debug.println("removed the saved cookies other than checks' that went with " + url + ": " + removedKeys);
    }
    try {
      saveCookies();
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    return true;
  }

  // Starts the standalone web browser, once no web browser processes are being stopped (see webBrowserKillLock)
  private static Process startStandaloneWebBrowser(ProcessBuilder firefoxStarter) throws IOException, InterruptedException {
    webBrowserKillLock.lockInterruptibly();
    try {
      return firefoxStarter.start();
    } finally {
      webBrowserKillLock.unlock();
    }
  }

  // Stops the standalone web browser. On Windows, its process can be a launcher that starts the actual web browser in another process and exits, so this also
  // stops (and waits for) any web browser process using the standalone web browser's profile, which a following run couldn't otherwise use.
  private static void stopStandaloneWebBrowser(Process firefox, File firefoxBinary) {
    firefox.destroy();
    if (Constant.WINDOWS) {
      int numStopped = stopProcesses("Get-WmiObject Win32_Process -Filter " + powerShellString("Name='" + firefoxBinary.getName() + '\'') + " | Where-Object"
              + " {$_.CommandLine -like " + powerShellPattern(WEB_BROWSER_PROFILE.getPath()) + "} | ForEach-Object"
              + " {$_.ProcessId}", true);
      if (numStopped > 0 && Debug.DEBUG) {
        Debug.println("stopped " + numStopped + " standalone web browser process(es) that outlived its launcher process");
      }
    }
  }

  // The web browser's locks and windows, for the debug log (see WebBrowserDiagnostics)
  private static String webBrowserState() {
    WebBrowserWindows windows = webBrowserWindows.get();
    return "web browser lock: " + webBrowserLock.getReadLockCount() + " sharing" + (webBrowserLock.isWriteLocked() ? ", 1 using it alone" : "") + ", "
            + webBrowserLock.getQueueLength() + " waiting; change lock: " + (webBrowserChangeLock.isLocked() ? "held" : "free") + ", "
            + webBrowserChangeLock.getQueueLength() + " waiting" + (standaloneWebBrowserLock.isLocked() ? "; a standalone web browser runs" : "")
            + "; " + (windows == null ? "no windows" : windows.state());
  }

  // Whether a WebDriver command went unanswered (see WEB_BROWSER_COMMAND_TIMEOUT), which means that the web browser stopped responding (such as when it ran out
  // of memory), unlike a page that takes too long to load (see WebBrowserWindow.load()). Selenium reports it as a TimeoutException or, when its HTTP client's
  // own timer goes off first, as an UnreachableBrowserException.
  private static boolean isCommandTimeout(Throwable e) {
    return ThrowableUtil.rootCause(e) instanceof java.util.concurrent.TimeoutException;
  }

  // Kills a web browser that stopped responding, so that the commands that other requests are waiting on fail right away, instead of each going unanswered
  // until it times out in turn: its main process and that process's child processes (such as its content processes), but nothing else, such as a web browser
  // that replaced it. Restarting the web browser stops whatever is left of it.
  private static void killHungWebBrowser(FirefoxDriver driver) {
    killWebBrowser(driver, "that stopped responding");
  }

  // Kills the web browser as killHungWebBrowser() does, for the reason that the debug log gives
  private static void killWebBrowser(FirefoxDriver driver, String reason) {
    int processId = webBrowserProcessId(driver);
    Map.Entry<FirefoxDriver, Long> startTime = lastWebBrowserStartTime.get();
    // Once, and not after it was replaced (its restart stopped its processes, so its process ID can be another process's, even the new web browser's), which
    // on Windows counts from when the new web browser's start time is recorded
    if (processId <= 0 || driver != lastWebBrowserDriver.get() || (Constant.WINDOWS && (startTime == null || startTime.getKey() != driver))
            || killedWebBrowser.getAndSet(driver) == driver) {
      return;
    }
    lowMemoryWebBrowser.compareAndSet(driver, null); // So that its restart doesn't wait for it to quit (see changeWebBrowser())
    WebBrowserDiagnostics.killed(driver);
    String id = String.valueOf(processId);
    if (Debug.DEBUG) {
      Debug.println("killing the web browser (process " + id + ") " + reason);
    }
    if (Constant.WINDOWS) {
      File firefoxBinary = new File(new File(Constant.APP_DIR, "webBrowser"), Str.get(838));
      if (startTime.getValue() >= 0) {
        try { // Its processes and no others, even if one ended and its ID went to another process (see WindowsUtil.killProcessTree())
          int numStopped = WindowsUtil.killProcessTree(processId, startTime.getValue(), firefoxBinary.getName());
          if (Debug.DEBUG) {
            Debug.println(numStopped < 0 ? "nothing to kill: the web browser's main process had ended" : "stopped " + numStopped
                    + " of the web browser's processes");
          }
        } catch (RuntimeException e) {
          if (Debug.DEBUG) {
            Debug.print(e);
          }
        }
        return;
      }
      // When JNA's native library can't be loaded: only processes from the web browser's executable, in case the process ID was reused, and none if the
      // process is a standalone web browser (whose command line has its profile). Get-Process is the fallback if WMI fails, which finds only the main process
      // (its child processes then exit).
      String exe = powerShellString(firefoxBinary.getPath());
      stopProcesses("try {$w = @(Get-WmiObject Win32_Process -Filter " + powerShellString("ProcessId=" + id + " OR ParentProcessId=" + id)
              + " -ErrorAction Stop | Where-Object {$_.ExecutablePath -eq " + exe + "}); if (-not ($w | Where-Object {$_.ProcessId -eq " + id
              + " -and $_.CommandLine -like " + powerShellPattern(WEB_BROWSER_PROFILE.getPath()) + "})) {$w | ForEach-Object {$_.ProcessId}}}"
              + " catch {Get-Process -Id " + id + " -ErrorAction SilentlyContinue | Where-Object {$_.Path -eq " + exe + "} | ForEach-Object {$_.Id}}", true);
      return;
    }
    try { // Its child processes first, which would otherwise get another parent process, and then it, even if pkill is missing
      (new ProcessBuilder("sh", "-c", "pkill -9 -P \"$1\"; kill -9 \"$1\"", "sh", id)).start().waitFor();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // The started command still kills the processes
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  // The ID of the web browser's main process, or -1 if unknown
  private static int webBrowserProcessId(FirefoxDriver driver) {
    Object processId = (driver == null ? null : driver.getCapabilities().getCapability("moz:processID"));
    return processId instanceof Number ? ((Number) processId).intValue() : -1;
  }

  // When the web browser's main process started on Windows (see WindowsUtil.processStartTime()), or -1 if unknown (such as when JNA's native library can't be
  // loaded)
  private static long webBrowserStartTime(FirefoxDriver driver) {
    int processId = webBrowserProcessId(driver);
    try {
      return processId <= 0 ? -1 : WindowsUtil.processStartTime(processId);
    } catch (LinkageError | RuntimeException e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      return -1;
    }
  }

  // A 32-bit web browser (the one on Windows) can run out of address space after loading many pages, and then stops responding until it crashes, while the
  // requests waiting for it wait for minutes. So now and then, after a request used the web browser, the free address space of its main process is checked (in
  // a thread of its own, which the request doesn't wait for), and once less than a quarter is left (normally about two thirds is), the next request restarts
  // the web browser (see useWebBrowser()).
  private static void checkWebBrowserMemory(FirefoxDriver driver) {
    long now = System.nanoTime(), checkTime = nextWebBrowserMemoryCheckTime.get();
    if (!Constant.WINDOWS || isWebBrowserMemoryCheckOff || !isWebBrowserMemoryCheckable(driver) || now - checkTime < 0
            || !nextWebBrowserMemoryCheckTime.compareAndSet(checkTime, now + TimeUnit.SECONDS.toNanos(15))) {
      return;
    }
    Thread checker = new Thread(() -> {
      try {
        int processId = webBrowserProcessId(driver);
        long[] addressSpace = (processId <= 0 ? null : WindowsUtil.addressSpace(processId));
        WebBrowserDiagnostics.memoryChecked(driver, addressSpace);
        if (addressSpace != null && addressSpace[0] < addressSpace[1] / 4 && isWebBrowserMemoryCheckable(driver)) {
          if (Debug.DEBUG) {
            Debug.println("web browser to restart because it's running out of memory: " + (addressSpace[0] >> 20) + " of its " + (addressSpace[1] >> 20)
                    + " MB of address space are free (largest free block " + (addressSpace[2] >> 20) + " MB)");
          }
          lowMemoryWebBrowser.set(driver);
          if (killedWebBrowser.get() == driver) { // Killed since the check above, so its restart mustn't wait for it to quit (see killHungWebBrowser())
            lowMemoryWebBrowser.compareAndSet(driver, null);
          }
          WebBrowserWindows windows = webBrowserWindows.get();
          if (windows != null && windows.driver == driver) {
            windows.restartPending(); // The requests waiting for its windows step aside for the restart
          }
        }
      } catch (LinkageError e) { // JNA's native library can't be loaded
        isWebBrowserMemoryCheckOff = true;
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
    }, "web browser memory check");
    checker.setDaemon(true);
    checker.start();
  }

  // Whether the web browser is the current one and isn't already to be restarted, being restarted or killed
  private static boolean isWebBrowserMemoryCheckable(FirefoxDriver driver) {
    return driver != null && driver == lastWebBrowserDriver.get() && driver != lowMemoryWebBrowser.get() && driver != restartedWebBrowser.get()
            && driver != killedWebBrowser.get();
  }

  // Stops every process started from one of the executables, and if wait is true, waits for them to exit (on Linux and macOS, until they're sent the signal
  // that stops them). If spareStandaloneWebBrowser is true, a standalone web browser, which is started from the same executable, keeps running (unless WMI
  // fails on Windows, or pgrep or ps on Linux and macOS): the processes using its profile and their child processes (such as its content processes, whose
  // command lines don't have the profile).
  private static void killProcesses(boolean wait, boolean spareStandaloneWebBrowser, File... exes) {
    if (!Constant.WINDOWS) {
      killUnixProcesses(wait, spareStandaloneWebBrowser, exes);
      return;
    }

    // Executable paths are matched through WMI because in 32-bit PowerShell (which 32-bit Java starts), Get-Process can't see the paths of 64-bit processes, so it
    // can't tell VidMasta's processes from others with the same name, such as the user's own 64-bit Firefox. Get-Process is the fallback if WMI fails. A process
    // that was created suspended and never resumed (such as a Firefox child process whose parent stopped while starting it) has no executable path yet, only a
    // command line, and would otherwise never end.
    UnaryOperator<String> isExe = pathProperty -> Arrays.stream(exes).map(exe -> "$_." + pathProperty + " -eq " + powerShellString(exe.getPath())).collect(
            Collectors.joining(" -or "));
    String processes = "Get-WmiObject Win32_Process -Filter " + powerShellString(Arrays.stream(exes).map(exe -> "Name='" + exe.getName() + '\'').collect(
            Collectors.joining(" OR "))) + " -ErrorAction Stop | Where-Object {" + isExe.apply("ExecutablePath") + " -or (-not $_.ExecutablePath -and ("
            + Arrays.stream(exes).map(exe -> "$_.CommandLine -like " + powerShellPattern(exe.getPath())).collect(Collectors.joining(" -or ")) + "))}";
    if (spareStandaloneWebBrowser) {
      processes = "$w = @(" + processes + "); $s = @($w | Where-Object {$_.CommandLine -like " + powerShellPattern(WEB_BROWSER_PROFILE.getPath())
              + "} | ForEach-Object {$_.ProcessId}); $w | Where-Object {$s -notcontains $_.ProcessId -and $s -notcontains $_.ParentProcessId}";
    }
    int numStopped = stopProcesses("try {" + processes + " | ForEach-Object {$_.ProcessId}}"
            + " catch {Get-Process -Name " + Arrays.stream(exes).map(exe -> powerShellString(StringUtils.substringBeforeLast(exe.getName(), "."))).collect(
                    Collectors.joining(",")) + " -ErrorAction SilentlyContinue | Where-Object {" + isExe.apply("Path") + "} | ForEach-Object {$_.Id}}", wait);
    if (numStopped > 0 && Debug.DEBUG) {
      Debug.println("stopped " + numStopped + " web browser process(es)" + (spareStandaloneWebBrowser ? ", but not the standalone web browser's" : ""));
    }
  }

  // killProcesses() on Linux and macOS, where a process's command line (which pkill -f and pgrep -f match) starts with its executable's path
  private static void killUnixProcesses(boolean wait, boolean spareStandaloneWebBrowser, File... exes) {
    String exePattern = Arrays.stream(exes).map(exe -> unixRegex(exe.getPath())).collect(Collectors.joining("|"));
    List<String> killer = Arrays.asList("pkill", "-9", "-f", exePattern);
    if (spareStandaloneWebBrowser) {
      try {
        Set<String> processIds = new LinkedHashSet<>(unixProcessIds("pgrep", "-f", exePattern));
        // The standalone web browser's processes: those whose command lines have its profile, and their descendants
        Set<String> spared = new HashSet<>(unixProcessIds("pgrep", "-f", unixRegex(WEB_BROWSER_PROFILE.getPath())));
        Map<String, List<String>> children = new HashMap<>(512);
        for (String idAndParentId : unixProcessIds("ps", "-A", "-o", "pid=", "-o", "ppid=")) {
          String[] ids = idAndParentId.split(" ");
          if (ids.length == 2) {
            children.computeIfAbsent(ids[1], parentId -> new ArrayList<>(8)).add(ids[0]);
          }
        }
        for (Deque<String> parents = new ArrayDeque<>(spared); !parents.isEmpty();) {
          for (String child : children.getOrDefault(parents.pop(), Collections.emptyList())) {
            if (spared.add(child)) {
              parents.push(child);
            }
          }
        }
        int numFound = processIds.size();
        processIds.removeAll(spared);
        if (processIds.isEmpty()) {
          return;
        }
        if (Debug.DEBUG) {
          Debug.println("stopping " + processIds.size() + " web browser process(es), but not the standalone web browser's " + (numFound - processIds.size()));
        }
        killer = new ArrayList<>(processIds.size() + 2);
        killer.add("kill");
        killer.add("-9");
        killer.addAll(processIds);
      } catch (IOException e) { // Then pkill stops the standalone web browser too
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
    }
    try {
      Process process = (new ProcessBuilder(killer)).start();
      if (wait) {
        process.waitFor();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // The started command still stops the processes
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  // The process IDs that pgrep finds, or the "ID parentID" lines of ps -o pid= -o ppid=. Waits for the command even if the thread is interrupted (which it then
  // stays), so that the processes can still be stopped. Throws an IOException if the command fails (pgrep exits with 1 when it finds nothing).
  private static List<String> unixProcessIds(String... command) throws IOException {
    Process process = (new ProcessBuilder(command)).redirectErrorStream(true).start();
    process.getOutputStream().close();
    List<String> lines = IOUtils.readLines(process.getInputStream(), StandardCharsets.UTF_8);
    boolean isInterrupted = false;
    int exitCode;
    while (true) {
      try {
        exitCode = process.waitFor();
        break;
      } catch (InterruptedException e) {
        isInterrupted = true;
      }
    }
    if (isInterrupted) {
      Thread.currentThread().interrupt();
    }
    if (exitCode != 0 && (exitCode != 1 || !command[0].equals("pgrep"))) {
      throw new IOException(String.join(" ", command) + " failed with exit code " + exitCode + ": " + String.join("\n", lines));
    }
    // Not through Regex, which needs the update file loaded
    Pattern whitespace = Pattern.compile("\\s++"), processIds = Pattern.compile("\\d++( \\d++)?+");
    return lines.stream().map(line -> whitespace.matcher(line.trim()).replaceAll(" ")).filter(line -> processIds.matcher(line).matches()).collect(
            Collectors.toList());
  }

  // A POSIX extended regular expression (which pgrep and pkill use) that matches the string
  private static String unixRegex(String str) {
    return str.replaceAll("[\\\\.\\[\\](){}*+?|^$]", "\\\\$0");
  }

  // Runs Windows PowerShell to stop the processes whose IDs the given statement outputs, and if wait is true, waits up to 10 seconds for them to exit. Returns how
  // many it stopped, or -1 if unknown. The statement should only use cmdlets and operators (no .NET calls), so that it works in PowerShell 2.0 (Windows 7) to 5.1
  // (Windows 10/11), including in Constrained Language Mode.
  private static int stopProcesses(String processIds, boolean wait) {
    try {
      Process stopper = (new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", "$p = @(" + processIds + "); if ($p.Count) {Stop-Process -Id"
              + " $p -Force -ErrorAction SilentlyContinue; Wait-Process -Id $p -Timeout 10 -ErrorAction SilentlyContinue}; $p.Count")).redirectErrorStream(true)
              .start();
      stopper.getOutputStream().close(); // Or PowerShell can wait for input
      if (!wait) {
        return -1;
      }
      if (!stopper.waitFor(30, TimeUnit.SECONDS)) {
        stopper.destroy();
        if (Debug.DEBUG) {
          Debug.println("timed out stopping processes");
        }
        return -1;
      }
      String numStopped = Regex.firstMatch(new String(IOUtils.toByteArray(stopper.getInputStream())), "\\d++(?=\\s*+\\z)");
      return numStopped.isEmpty() ? -1 : Integer.parseInt(numStopped);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // The started PowerShell still stops the processes
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
    return -1;
  }

  // A single-quoted PowerShell string, which PowerShell also lets typographic single quotes end
  private static String powerShellString(String str) {
    return '\'' + str.replaceAll("['\\u2018\\u2019\\u201A\\u201B]", "$0$0") + '\'';
  }

  // A PowerShell pattern for the -like operator that matches strings containing the given one, whose own wildcard characters are escaped
  private static String powerShellPattern(String str) {
    return powerShellString('*' + str.replaceAll("[`\\[\\]*?]", "`$0") + '*');
  }

  // A cookie's attribute (such as its domain) in a webBrowserCookies value, or "" if it has none
  private static String cookieAttr(String cookie, String attrName) {
    return Regex.match(cookie, ";\\s*+(?i)" + attrName + "\\s*+\\=\\s*+", ";|\\z");
  }

  // A saved cookie: a webBrowserCookies entry, whose key is the cookie's domain and name, and whose value is name=value; expires=...; path=...; domain=...
  // (and, in a cookie that the WebDriver browser saved, which it no longer does, "; secure", or ";secure;" in Selenium's format, for one that only goes to
  // secure websites)
  private static final class SavedCookie {

    final String name, value, domain, path; // The domain is without the leading dot of a cookie that also goes to the domain's subdomains
    final boolean isForSubdomains, isSecure;

    SavedCookie(String key, String cookie) {
      name = Regex.firstMatch(cookie, "\\A[^\\=]++").trim();
      value = Regex.match(cookie, "\\A[^\\=]++\\=", ";|\\z");
      String domainAttr = cookieAttr(cookie, "domain");
      if (domainAttr.isEmpty()) {
        domainAttr = StringUtils.substringBefore(key, " ");
      }
      isForSubdomains = domainAttr.startsWith(".");
      domain = StringUtils.removeStart(domainAttr, ".").toLowerCase(Locale.ENGLISH);
      String pathAttr = cookieAttr(cookie, "path");
      path = (pathAttr.startsWith("/") ? pathAttr : "/");
      // Cookies whose names have these prefixes only go to secure websites, and curl doesn't read them otherwise
      isSecure = Regex.isMatch(cookie, "(?is).*?;\\s*+secure\\s*+(;.*+)?+") || Regex.isMatch(name, "(?i)__((Secure)|(Host))\\-.*+");
    }

    // Whether the cookie can be sent: it has a name and a domain, and no field has a character that would end it
    boolean isValid() {
      return !name.isEmpty() && !domain.isEmpty() && Stream.of(name, value, domain, path).noneMatch(field -> StringUtils.containsAny(field, '\t', '\r',
              '\n', ';'));
    }

    // Whether a web browser would send the cookie with a request for the URL (RFC 6265's domain, path and secure matching)
    boolean isFor(URL url) {
      String host = url.getHost().toLowerCase(Locale.ENGLISH), urlPath = (url.getPath().isEmpty() ? "/" : url.getPath());
      return (host.equals(domain) || (isForSubdomains && host.endsWith('.' + domain))) && (urlPath.equals(path) || (urlPath.startsWith(path)
              && (path.endsWith("/") || urlPath.charAt(path.length()) == '/'))) && (!isSecure || url.getProtocol().equalsIgnoreCase("https"));
    }

    // The cookie as a line of a cookie file in the Netscape format, which curl reads. It has no expiration date (a session cookie, which curl keeps), so that
    // curl sends it whatever its date, as it did when it was given cookies as text: the website decides whether it's still good.
    String netscapeLine() {
      return (isForSubdomains ? "." : "") + domain + '\t' + (isForSubdomains ? "TRUE" : "FALSE") + '\t' + path + '\t' + (isSecure ? "TRUE" : "FALSE")
              + "\t0\t" + name + '\t' + value;
    }
  }

  // The saved cookies (webBrowserCookies) that can be sent, in the order of their values
  private static List<SavedCookie> savedCookies() {
    return webBrowserCookies.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(entry -> new SavedCookie(entry.getKey(), entry.getValue())).filter(
            SavedCookie::isValid).collect(Collectors.toList());
  }

  // The cookies that a web browser would send with a request for the URL, as a Cookie header's value ("" if none)
  private static String cookieHeader(List<SavedCookie> cookies, URL url) {
    return cookies.stream().filter(cookie -> cookie.isFor(url)).map(cookie -> cookie.name + '=' + cookie.value).collect(Collectors.joining("; "));
  }

  // curl's exit code when ECH (Encrypted Client Hello) is rejected
  private static final int CURLE_ECH_REQUIRED = 101;

  private static String curl(String url, String outputPath, String referer, int maxNumRedirects, String cookie, Proxy proxy, Supplier<Boolean> isCancelled,
          ThrowingBiFunction<Integer, CharSequence, String> retry) throws Exception {
    List<String> curlArgs = new ArrayList<>(curlCommand());
    Collections.addAll(curlArgs, Regex.split(913, Constant.SEPARATOR1));
    if (outputPath != null) {
      Collections.addAll(curlArgs, Regex.split(914, Constant.SEPARATOR1));
    }
    URL urlObj = new URL(url);
    int timeout = connectTimeoutSecs(urlObj);
    Function<String, String> quote = (Constant.WINDOWS ? str -> StringUtils.wrap(str, '"') : str -> str);
    Collections.addAll(curlArgs, Str.get(915), String.valueOf(timeout));
    Collections.addAll(curlArgs, Str.get(916), String.valueOf(maxNumRedirects));
    Optional.ofNullable(referer).ifPresent(ref -> Collections.addAll(curlArgs, Str.get(917), quote.apply(ref)));
    Optional.ofNullable(proxy.address()).map(InetSocketAddress.class::cast).ifPresent(address -> Collections.addAll(curlArgs, Str.get(918),
            quote.apply(address.getAddress().getHostAddress() + ':' + address.getPort())));
    Optional.ofNullable(postData(urlObj)).ifPresent(postData -> Collections.addAll(curlArgs, Str.get(919), quote.apply(postData)));
    Optional.ofNullable(cookie).ifPresent(cookieData -> Collections.addAll(curlArgs, Str.get(928), quote.apply(cookieData)));
    // The saved cookies go in a cookie file, from which curl sends each one only where a web browser would, also after redirects (cookies given as text go as
    // they are, to the first host only). The file's path can't contain '=', which would make curl take it for cookies; then, or if the file can't be
    // written, the cookies for the URL go as text.
    List<SavedCookie> savedCookies = savedCookies();
    File cookieFile = null;
    if (!savedCookies.isEmpty()) {
      File file = new File(Constant.TEMP_DIR, UUID.randomUUID().toString() + ".txt");
      if (file.getPath().indexOf('=') == -1) {
        try {
          IO.write(file, savedCookies.stream().map(SavedCookie::netscapeLine).collect(Collectors.joining("\n", "", "\n")));
          cookieFile = file;
        } catch (Exception e) {
          if (Debug.DEBUG) {
            Debug.print(e);
          }
          IO.fileOp(file, IO.RM_FILE);
        }
      }
      String cookies = (cookieFile == null ? cookieHeader(savedCookies, urlObj) : cookieFile.getPath());
      if (!cookies.isEmpty()) {
        Collections.addAll(curlArgs, Str.get(928), quote.apply(cookies));
      }
    }
    boolean greaseEch = echRejectingHosts.contains(urlObj.getHost());
    if (greaseEch) {
      Collections.addAll(curlArgs, "--ech", "grease");
    }
    String output = (outputPath == null ? Constant.TEMP_DIR + UUID.randomUUID().toString() : outputPath);
    Collections.addAll(curlArgs, Str.get(920), quote.apply(output));
    curlArgs.add(quote.apply(url));
    Process curlProcess;
    try {
      curlProcess = startCurl(curlArgs);
    } catch (Exception | Error e) {
      if (cookieFile != null) {
        IO.fileOp(cookieFile, IO.RM_FILE);
      }
      throw e;
    }
    try {
      if (isCancelled.get()) {
        return null;
      }

      // The output is read on another thread, so that this one can stop curl as soon as the request is cancelled, or if curl hangs without writing anything
      // (as it once did at startup right after a cold boot), instead of waiting for curl to write or exit
      StringBuffer curlOutput = new StringBuffer(8192);
      AtomicBoolean isErrorOutput = new AtomicBoolean();
      Worker outputReader = Worker.submit(() -> {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(curlProcess.getInputStream(), Constant.UTF8))) {
          String line;
          while ((line = br.readLine()) != null) {
            curlOutput.append(line).append(Constant.NEWLINE);
            if (!Regex.firstMatch(line, 921).isEmpty()) {
              isErrorOutput.set(true);
              curlProcess.destroy();
            }
          }
        }
      });
      long hangNanoTime = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeout + 30);
      while (!curlProcess.waitFor(250, TimeUnit.MILLISECONDS)) {
        if (isCancelled.get()) {
          return null;
        }
        if (curlOutput.length() == 0 && System.nanoTime() - hangNanoTime >= 0) {
          if (Debug.DEBUG) {
            Debug.println("Curl request hung.");
          }
          throw new IOException(error(url));
        }
      }
      try {
        outputReader.get(30, TimeUnit.SECONDS); // The rest of the output, which ends when curl exits
      } catch (java.util.concurrent.TimeoutException e) {
        throw new IOException(error(url), e);
      }
      if (isErrorOutput.get()) {
        if (Debug.DEBUG) {
          Debug.println("\n" + curlOutput);
        }
        throw new IOException(error(url));
      }
      int exitValue = curlProcess.exitValue();
      if (exitValue == CURLE_ECH_REQUIRED && !greaseEch) {
        // Unlike a web browser, curl doesn't retry without ECH when ECH is rejected, such as by antivirus HTTPS scanning, which intercepts TLS without
        // supporting ECH and so rejects it without the retry configs a server would send. Retry with ECH GREASE, as a browser without an ECH config sends.
        if (Debug.DEBUG) {
          Debug.println("retrying without ECH because it was rejected: " + url + " (curl)");
        }
        echRejectingHosts.add(urlObj.getHost());
        return curl(url, outputPath, referer, maxNumRedirects, cookie, proxy, isCancelled, retry);
      }
      if (exitValue != 0) {
        if (Debug.DEBUG) {
          Debug.println("Curl request bad exit value: " + exitValue + ".");
        }
        throw new IOException(error(url));
      }

      int responseCode = Integer.parseInt(Regex.firstMatch(curlOutput.toString(), 922));
      String source;
      if (retry != null && (source = retry.apply(responseCode, curlOutput)) != null) {
        IO.write(output, source);
        return output;
      }

      checkConnectionResponse(responseCode, url, () -> "");
      return output;
    } catch (Exception e) {
      IO.fileOp(output, IO.RM_FILE);
      throw e;
    } finally {
      stopCurl(curlProcess);
      if (cookieFile != null) {
        IO.fileOp(cookieFile, IO.RM_FILE);
      }
    }
  }

  public static String error(String url) {
    return Str.str("connectionProblem", getShortUrl(url, false)) + ' ' + Str.str("pleaseRetry");
  }

  public static String serverError(String url) {
    return Str.str("serverProblem", getShortUrl(url, false)) + ' ' + Str.str("pleaseRetry");
  }

  public static void runDownloadLinkInfoDeproxier(ThrowingRunnable deproxier) throws Exception {
    downloadLinkInfoProxyLock.lockInterruptibly();
    try {
      try {
        ++numDownloadLinkInfoDeproxiers;
      } finally {
        downloadLinkInfoProxyLock.unlock();
      }
      deproxier.run();
    } finally {
      downloadLinkInfoProxyLock.lock(); // Even when interrupted (such as by a cancellation after the deproxier's last wait), so that it's always counted out
      try {
        if (--numDownloadLinkInfoDeproxiers == 0 && Str.containsListener(deproxyDownloadLinkInfo)) {
          Str.removeListener(deproxyDownloadLinkInfo);
          deproxyDownloadLinkInfo = null;
          if (!reproxyDownloadLinkInfoUrlSet) {
            selectNextDownloadLinkInfoProxy();
          }
          reproxyDownloadLinkInfoUrlSet = false;
        }
      } finally {
        downloadLinkInfoProxyLock.unlock();
      }
    }
  }

  public static boolean deproxyDownloadLinkInfo() throws Exception {
    downloadLinkInfoProxyLock.lockInterruptibly();
    try {
      // Not if already deproxied, or if not proxied to begin with (the URLs are the site's own), since searching again would then be the same search
      if (Str.containsListener(deproxyDownloadLinkInfo) || Str.get(727).equals(Str.get(731))) {
        return false;
      }

      Str.addListener(deproxyDownloadLinkInfo = new UpdateListener() {
        @Override
        public void update(String[] strs) {
          int downloadLinkInfoUrlLen = strs[727].length();
          for (String indexToUpdate : Regex.split(strs[732], ",")) {
            int indexToUpdateNum = Integer.parseInt(indexToUpdate);
            strs[indexToUpdateNum] = strs[731] + strs[indexToUpdateNum].substring(downloadLinkInfoUrlLen);
          }
        }
      });

      if (Debug.DEBUG) {
        Debug.print(new ConnectionException("Download link info deproxied."));
      }

      return true;
    } finally {
      downloadLinkInfoProxyLock.unlock();
    }
  }

  public static boolean isDownloadLinkInfoDeproxied() throws Exception {
    downloadLinkInfoProxyLock.lockInterruptibly();
    try {
      return Str.containsListener(deproxyDownloadLinkInfo);
    } finally {
      downloadLinkInfoProxyLock.unlock();
    }
  }

  private static void selectNextDownloadLinkInfoProxy() {
    String proxies = Str.get(726);
    if (proxies.isEmpty()) {
      return;
    }

    if (downloadLinkInfoProxyLock.tryLock()) {
      try {
        File proxyIndexFile = new File(Constant.APP_DIR + Constant.DOWNLOAD_LINK_INFO_PROXY_INDEX);
        int proxyIndex = (proxyIndexFile.exists() ? Integer.parseInt(IO.read(proxyIndexFile)) : 0);
        IO.write(proxyIndexFile, String.valueOf(++proxyIndex >= Regex.split(proxies, Constant.SEPARATOR1).length ? 0 : proxyIndex));
        Str.update();
        reproxyDownloadLinkInfoUrlSet = true;
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      } finally {
        downloadLinkInfoProxyLock.unlock();
      }
    }
  }

  private static void updateDownloadLinkInfoProxy(String[] strs) throws Exception {
    File proxyIndexFile;
    if (strs[726].isEmpty() || !(proxyIndexFile = new File(Constant.APP_DIR + Constant.DOWNLOAD_LINK_INFO_PROXY_INDEX)).exists()) {
      return;
    }

    int proxyIndex = Integer.parseInt(IO.read(proxyIndexFile));
    String[] proxies = Regex.split(strs[726], Constant.SEPARATOR1);
    String nextProxy = proxies[proxyIndex >= proxies.length ? 0 : proxyIndex];
    downloadLinkInfoFailUrl = strs[727];
    int downloadLinkInfoFailUrlLen = downloadLinkInfoFailUrl.length();

    for (String indexToUpdate : Regex.split(strs[732], ",")) {
      int indexToUpdateNum = Integer.parseInt(indexToUpdate);
      strs[indexToUpdateNum] = nextProxy + strs[indexToUpdateNum].substring(downloadLinkInfoFailUrlLen);
    }
  }

  public static String downloadLinkInfoFailUrl() {
    return downloadLinkInfoFailUrl == null ? Str.get(725) : downloadLinkInfoFailUrl;
  }

  public static boolean downloadLinkInfoFail() {
    return downloadLinkInfoFail.get();
  }

  public static void unfailDownloadLinkInfo() {
    downloadLinkInfoFail.set(false);
  }

  private static void addShortTimeoutUrls() throws Exception {
    addShortTimeoutUrls(Stream.concat(Arrays.asList(Str.get(731), Str.get(723)).stream(), Arrays.stream(Str.get(726).isEmpty() ? Constant.EMPTY_STRS
            : Regex.split(Str.get(726), Constant.SEPARATOR1)
    )).toArray(String[]::new));
  }

  private static void addShortTimeoutUrls(String... urls) throws Exception {
    for (String url : urls) {
      shortTimeoutUrls.put((new URL(url)).getHost(), true);
    }
  }

  public static void setConnectionProperties(HttpURLConnection connection, String referer) {
    connection.setRequestProperty("Accept-Charset", "utf-8, iso-8859-1;q=0.9, us-ascii;q=0.8, *;q=0.7");
    connection.setRequestProperty("Accept-Language", "en-US, en-GB;q=0.9, en;q=0.8, *;q=0.7");
    connection.setRequestProperty("Accept-Encoding", "gzip, deflate");
    connection.setRequestProperty("User-Agent", Str.get(301));
    if (referer != null) {
      connection.setRequestProperty("Referer", referer);
    }
    int timeout = connectTimeoutSecs(connection.getURL()) * 1_000;
    connection.setConnectTimeout(timeout);
    connection.setReadTimeout(timeout);
  }

  public static int connectTimeoutSecs(URL url) {
    return shortTimeoutUrls.getIfPresent(url.getHost()) == null ? guiListener.getTimeout() : 5;
  }

  // Where a redirect goes, from its Location header and the URL that answered with it (the connection's: Java follows some redirects itself, so it can be
  // another than the one requested), or null if it can't be followed: then the redirect's response is the page (which fails). It can't without a location
  // (or with an empty one, which curl ignores too), or to anything but an http: or https: URL with a host: a file: URL, for one, would have curl read a local
  // file. A relative URL is resolved as RFC 3986 says, as web browsers and curl resolve it. Java's URL class follows the older RFC 2396, which drops the
  // base's last path segment for a URL that is only a query (such as ?page=2), so that one is done here.
  private static String redirectUrl(URL url, String location) {
    if (StringUtils.isBlank(location)) {
      return null;
    }
    String newUrl = location.trim();
    URL redirect;
    try {
      // A relative URL can leave out the path's start, or the host and its port
      redirect = (newUrl.startsWith("?") ? new URL(url.getProtocol() + "://" + url.getAuthority() + (url.getPath().isEmpty() ? "/" : url.getPath())
              + newUrl) : new URL(url, newUrl));
    } catch (MalformedURLException e) { // Such as for a magnet: link
      return null;
    }
    return Regex.isMatch(redirect.getProtocol(), "https?+") && !redirect.getHost().isEmpty() ? redirect.toString() : null;
  }

  public static void checkConnectionResponse(HttpURLConnection connection, String url) throws Exception {
    checkConnectionResponse(connection.getResponseCode(), url, () -> connection.getResponseMessage() + " " + connection.getHeaderFields());
  }

  private static void checkConnectionResponse(int responseCode, String url, Callable<String> errorLogMsg) throws Exception {
    if (!Regex.isMatch(String.valueOf(responseCode), 737)) {
      if (Debug.DEBUG) {
        Debug.println(url + " response: " + responseCode + " " + errorLogMsg.call());
      }
      if (responseCode == HttpURLConnection.HTTP_NOT_FOUND) {
        throw new NotFoundException(error(url), url);
      }
      throw isCheckStatus(responseCode) ? new CheckShownException(error(url), null) : new IOException(error(url));
    }
  }

  // Whether the HTTP status code is one that websites' checks answer with instead of the page (Strs 934 and 937)
  private static boolean isCheckStatus(int responseCode) {
    String code = String.valueOf(responseCode);
    return Regex.isMatch(code, 934) || Regex.isMatch(code, 937);
  }

  // A website's check instead of the requested page: an HTTP status code that checks answer with (isCheckStatus()), or a page with a check's text (Str 942)
  private static final class CheckShownException extends IOException {

    private static final long serialVersionUID = 1L;

    CheckShownException(String message, Throwable cause) {
      super(message, cause);
    }
  }

  // Whether the exception is, or was caused by, a CheckShownException
  private static boolean isCheckShown(Throwable t) {
    Throwable cause = t;
    for (int i = 0; cause != null && i < 100; cause = cause.getCause(), i++) { // Limited in case of a cycle of causes
      if (cause instanceof CheckShownException) {
        return true;
      }
    }
    return false;
  }

  // An HTTP 404 (Not Found) response: the website has no page at the URL
  private static final class NotFoundException extends FileNotFoundException {

    private static final long serialVersionUID = 1L;
    final String url;

    NotFoundException(String message, String url) {
      super(message);
      this.url = url;
    }
  }

  // The NotFoundException that the exception is, or was caused by, or null if there's none
  private static NotFoundException notFound(Throwable t) {
    Throwable cause = t;
    for (int i = 0; cause != null && i < 100; cause = cause.getCause(), i++) { // Limited in case of a cycle of causes
      if (cause instanceof NotFoundException) {
        return (NotFoundException) cause;
      }
    }
    return null;
  }

  private static void addToCache(String sourceCode, File sourceCodeFile) throws Exception {
    try {
      IO.write(sourceCodeFile, sourceCode);
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      try {
        IO.write(sourceCodeFile, sourceCode);
      } catch (Exception e2) {
        if (Debug.DEBUG) {
          Debug.print(e2);
        }
      }
    }
  }

  public static void removeDownloadLinkInfoFromCache(String url) {
    removeFromCache(url);
    if (!url.startsWith(Str.get(731))) {
      String proxy = Str.get(723), proxies; // Store because variables are concurrently set
      if (url.startsWith(proxy)) {
        removeFromCache(Str.get(731) + url.substring(proxy.length()));
      } else if (!(proxies = Str.get(726)).isEmpty()) {
        for (String currProxy : Regex.split(proxies, Constant.SEPARATOR1)) {
          if (url.startsWith(currProxy)) {
            removeFromCache(Str.get(731) + url.substring(currProxy.length()));
            return;
          }
        }
      }
    }
  }

  public static void removeFromCache(String url) {
    IO.fileOp(Constant.CACHE_DIR + Str.hashPath(url) + Constant.HTML, IO.RM_FILE);
    IO.fileOp(Constant.TEMP_DIR + Str.hashCode(url) + Constant.HTML, IO.RM_FILE); // The web browser's copy, which it reuses for as long as the request allows
  }

  // For a page whose content expires (such as a link that stops working after a while): removes its cached copy if that's older than maxAgeMs, so that
  // getSourceCode() gets the page again before it returns. getSourceCode() otherwise returns a cached copy of any age, and only refreshes it in the background.
  public static void removeFromCacheIfTooOld(String url, long maxAgeMs) {
    if (IO.isFileTooOld(new File(Constant.CACHE_DIR + Str.hashPath(url) + Constant.HTML), maxAgeMs)) {
      removeFromCache(url);
    }
  }

  public static String saveData(String url, String outputPath, DomainType domainType) throws Exception {
    return saveData(url, outputPath, domainType, true);
  }

  public static String saveData(String url, String outputPath, DomainType domainType, boolean showStatus) throws Exception {
    return saveData(url, outputPath, domainType, showStatus, null);
  }

  public static String saveData(String url, String outputPath, DomainType domainType, boolean showStatus, String referer) throws Exception {
    return saveData(url, outputPath, domainType, showStatus, referer, MAX_NUM_REDIRECTS, null, false);
  }

  public static String saveData(String url, String outputPath, DomainType domainType, boolean showStatus, String referer, int maxNumRedirects, String cookie,
          boolean useWebBrowser) throws Exception {
    boolean useCurl = Regex.isMatch(url, 924) && curlCommand(showStatus) != null;
    if ((useWebBrowser || (Regex.isMatch(url, 872) && !useCurl)) && createWebBrowser(false, showStatus) != null) {
      return getSourceCode(url, domainType, showStatus, true, -1, new WebBrowserRequest(outputPath, referer, cookie) {
        @Override
        public String get(String url, FirefoxDriver driver, ThrowingRunnable sleep, long cacheExpirationMs) throws Exception {
          long startTime = System.currentTimeMillis();
          load(driver, "about:about");
          Duration timeout = driver.manage().timeouts().getPageLoadTimeout();
          (new WebDriverWait(driver, timeout)).until(ExpectedConditions.presenceOfElementLocated(By.xpath(Str.get(874))));

          File download = null;
          Runnable clearDownloads = null;
          try {
            waitUntilResponseReceived(String.format(Str.get(875), Regex.replaceAllRepeatedly(url, 876)), () -> driver.executeScript(String.format(Str.get(878),
                    url, UUID.randomUUID().toString())), driver);
            sleep.run();

            load(driver, "about:downloads");
            sleep.run();
            clearDownloads = () -> {
              try {
                (new Actions(driver)).contextClick(driver.findElement(By.xpath(Str.get(879)))).sendKeys(Keys.chord(Str.get(880))).perform();
              } catch (WebDriverException e) {
                if (Debug.DEBUG) {
                  Debug.println(e);
                }
              }
            };

            String prevStatus = "";
            for (long i = 0, sleepMs = 500, j = timeout.toMillis() / sleepMs; i < j; i++) {
              String newestDownload = Iterables.getFirst(Regex.allMatches(Optional.ofNullable(driver.getPageSource()).orElse(""), 881), Str.get(887));
              String filename = Regex.replaceAllRepeatedly(Regex.firstMatch(Regex.firstMatch(newestDownload, 882), 883), 951);
              String status = Regex.firstMatch(Regex.firstMatch(newestDownload, 884), 885);
              if (Regex.isMatch(status, Str.get(886))) {
                File output = new File(outputPath);
                if (output.isDirectory()) {
                  output = new File(outputPath, filename);
                }
                String outputFilePath = output.getCanonicalPath();
                if (!(download = new File(Constant.TEMP_DIR, filename)).getCanonicalPath().equals(outputFilePath)) {
                  IO.write(download, output);
                  IO.fileOp(download, IO.RM_FILE);
                }
                clearDownloads.run();
                long endTime = System.currentTimeMillis();
                if (Debug.DEBUG) {
                  Debug.println(url + " (web browser save took " + ((endTime - startTime) / 1_000) + "s)");
                }
                return outputFilePath;
              }
              if (!status.equals(prevStatus)) {
                i = 0;
              }
              prevStatus = status;
              Thread.sleep(sleepMs);
            }
            throw new IOException("download problem");
          } catch (Exception e) {
            if (download != null) {
              IO.fileOp(download, IO.RM_FILE);
            }
            // Not in a web browser that stopped responding or died, where it would only keep the request (and the requests waiting for it) waiting
            if (clearDownloads != null && !isCommandTimeout(e) && !(e instanceof WebDriverException && WebBrowserWindow.isWebBrowserDead(
                    (WebDriverException) e))) {
              clearDownloads.run();
            }
            throw e;
          }
        }
      });
    }

    if (Debug.DEBUG) {
      Debug.println(url + " (" + (useCurl ? "curl " : "") + "save)");
    }
    executeRequest(url, new Worker() {
      @Override
      protected void doWork() throws Exception {
        HttpURLConnection connection = null;
        InputStream is = null;
        OutputStream os = null;
        boolean outputStarted = false;
        try {
          Proxy proxy = getProxy(domainType);
          String statusMsg = checkProxyAndSetStatusBar(proxy, url, showStatus, this, !useCurl);
          if (isCancelled()) {
            return;
          }
          if (useCurl) {
            curl(url, outputPath, referer, maxNumRedirects, cookie, proxy, this::isCancelled, null);
          } else {
            connection = (HttpURLConnection) (new URL(url)).openConnection(proxy);
            if (isCancelled()) {
              return;
            }

            setConnectionProperties(connection, referer);
            if (cookie != null) {
              connection.setRequestProperty("Cookie", cookie);
            }

            post(connection);

            connection.connect();

            String newUrl = (maxNumRedirects > 0 && Regex.isMatch(String.valueOf(connection.getResponseCode()), "30[12378]") ? redirectUrl(
                    connection.getURL(), connection.getHeaderField("Location")) : null);
            if (newUrl != null) {
              if (Debug.DEBUG) {
                Debug.println("following redirect from " + url + " to " + newUrl);
              }
              List<String> cookies = Stream.concat(Arrays.asList(cookie).stream(), ObjectUtils.defaultIfNull(connection.getHeaderFields().get("Set-Cookie"),
                      Collections.<String>emptyList()).stream()).filter(currCookie -> currCookie != null).collect(Collectors.toList());
              saveData(newUrl, outputPath, domainType, showStatus, referer, maxNumRedirects - 1, cookies.isEmpty() ? null : cookies.stream().collect(
                      Collectors.joining(";")), useWebBrowser);
              return;
            }

            is = IO.inputStream(connection.getContentEncoding(), connection.getInputStream());
            if (isCancelled()) {
              return;
            }

            os = new BufferedOutputStream(new FileOutputStream(outputPath)) {
              @Override
              public synchronized void write(byte[] bytes, int startOffset, int numBytes) throws IOException {
                if (isCancelled()) {
                  throw new CancellationException();
                }
                super.write(bytes, startOffset, numBytes);
              }
            };

            if (showStatus) {
              setStatusBar(Str.str("transferring") + ' ' + statusMsg);
            }

            outputStarted = true;
            IO.write(is, os);

            checkConnectionResponse(connection, url);
          }
        } catch (Exception e) {
          IO.consumeErrorStream(connection);
          if (outputStarted) {
            IO.close(os);
            IO.fileOp(outputPath, IO.RM_FILE);
          }
          throw e;
        } finally {
          if (showStatus) {
            unsetStatusBar();
          }
          IO.close(is, os);
        }
      }
    });
    return outputPath;
  }

  public static String getShortUrl(String url, boolean showDots) {
    String host = Regex.firstMatch(url, 302), dots = Str.get(303);
    if (host.isEmpty()) {
      host = url;
      dots = Str.get(304);
    }
    return Regex.replaceFirst(Regex.replaceFirst(host, 305), 307) + (showDots ? dots : Str.get(309));
  }

  public static Proxy getProxy(DomainType domainType) {
    String selectedProxy = guiListener.getSelectedProxy();
    if (selectedProxy.equals(Constant.NO_PROXY)
            || !((guiListener.canProxyDownloadLinkInfo() && domainType == DomainType.DOWNLOAD_LINK_INFO)
            || (guiListener.canProxyVideoInfo() && domainType == DomainType.VIDEO_INFO)
            || (guiListener.canProxySearchEngines() && domainType == DomainType.SEARCH_ENGINE)
            || (guiListener.canProxyTrailers() && domainType == DomainType.TRAILER)
            || (guiListener.canProxyUpdates() && domainType == DomainType.UPDATE)
            || (guiListener.canProxySubtitles() && domainType == DomainType.SUBTITLE))) {
      return Proxy.NO_PROXY;
    }

    String[] ipPort = Regex.split(getProxy(selectedProxy), 256);
    return new Proxy(Type.HTTP, new InetSocketAddress(ipPort[0], Integer.parseInt(ipPort[1])));
  }

  private static String checkProxyAndSetStatusBar(Proxy proxy, String url, boolean showStatus, AbstractWorker<?> callingWorker, boolean test) throws Exception {
    String statusMsg;
    if (showStatus) {
      Thread runner = Thread.currentThread();
      callingWorker.doneAction = () -> statusBar.unset(runner);
      statusMsg = getShortUrl(url, true);
    } else {
      statusMsg = null;
    }

    if (!proxy.equals(Proxy.NO_PROXY)) {
      if (showStatus) {
        InetSocketAddress socketAddress = (InetSocketAddress) proxy.address();
        statusMsg += ' ' + Str.str("proxing", socketAddress.getAddress().getHostAddress() + ':' + socketAddress.getPort());
      }
      if (test) {
        InputStream is = null;
        HttpURLConnection connection = null;
        try {
          if (showStatus) {
            setStatusBar(Str.str("connecting") + ' ' + statusMsg);
          }

          connection = (HttpURLConnection) (new URL(url)).openConnection(proxy);
          if (callingWorker.isCancelled()) {
            return "";
          }

          setConnectionProperties(connection, null);
          is = connection.getInputStream();
          if (callingWorker.isCancelled()) {
            return "";
          }

          if (showStatus) {
            setStatusBar(Str.str("transferring") + ' ' + statusMsg);
          }

          is.read();
          if (callingWorker.isCancelled()) {
            return "";
          }

          checkConnectionResponse(connection, url);
        } catch (Exception e) {
          IO.consumeErrorStream(connection);
          if (Debug.DEBUG) {
            Debug.print(e);
          }
          throw new ProxyException(Str.str("proxyProblem", getShortUrl(url, false)) + ' ' + Str.str("proxySolution"));
        } finally {
          if (showStatus) {
            unsetStatusBar();
          }
          IO.close(is);
        }
      }
    }

    if (showStatus) {
      setStatusBar(Str.str("connecting") + ' ' + statusMsg);
    }

    return statusMsg;
  }

  public static String getProxy(String proxy) {
    if (!Regex.isMatch(proxy, 250)) {
      return null;
    }

    String[] ipPort = Regex.split(Regex.firstMatch(proxy, 253), 254), ipParts = Regex.split(ipPort[0], 255);
    StringBuilder ip = new StringBuilder(16);

    for (int i = 0; i < 4; i++) {
      int ipPartNum = Integer.parseInt(ipParts[i].trim());
      if (ipPartNum < 0 || ipPartNum > 255) {
        return null;
      }
      ip.append(ipPartNum).append(i < 3 ? '.' : ':');
    }

    String port = ipPort[1].trim();
    int portNum = Integer.parseInt(port);
    if (portNum < 0 || portNum > 65535) {
      return null;
    }

    return Regex.replaceAll(ip + port, 251);
  }

  private static String postData(URL url) {
    String params;
    return !Regex.isMatch(url.toString(), 892) || StringUtils.isEmpty(params = url.getQuery()) ? null : params;
  }

  private static void post(HttpURLConnection connection) throws IOException {
    String params = postData(connection.getURL());
    if (params == null) {
      return;
    }

    connection.setRequestMethod("POST");
    connection.setDoOutput(true);
    byte[] content = params.getBytes(Constant.UTF8);
    connection.setFixedLengthStreamingMode(content.length);
    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
    connection.connect();

    try (OutputStream os = connection.getOutputStream()) {
      os.write(content);
    }
  }

  // Writes the saved cookies to the cookie file, with those that a run is trying out (see testedCookies) as they were before the try: the run keeps the tried
  // ones only if they get the page, and then saves them itself, so a save during the try (see removeNonCheckCookies()) mustn't write ones that the website
  // turns down.
  private static synchronized void saveCookies() throws Exception {
    Map<String, String> cookies;
    synchronized (testedCookies) { // See cookiesStr
      cookies = new HashMap<>(webBrowserCookies);
      testedCookies.forEach((key, prevCookie) -> {
        if (prevCookie.isEmpty()) {
          cookies.remove(key);
        } else {
          cookies.put(key, prevCookie);
        }
      });
    }
    IO.write(COOKIES, cookies.entrySet().stream().map(currCookie -> currCookie.getKey() + '\t' + currCookie.getValue()).sorted().collect(Collectors.joining(
            Constant.NEWLINE)));
  }

  public static void startStatusBar() {
    statusBar.setPriority(Thread.MIN_PRIORITY);
    statusBar.start();
  }

  public static void stopStatusBar() {
    statusBar.interrupt();
  }

  public static void setStatusBar(String str) {
    statusBar.set(Thread.currentThread(), ' ' + str);
  }

  public static void unsetStatusBar() {
    statusBar.unset(Thread.currentThread());
  }

  public static void clearStatusBar() {
    statusBar.clear();
  }

  // Shows a warning in the status bar, ahead of the requests' messages, for as long as it takes to read (at least 5 seconds). Warnings show one at a time, in
  // the order they come, and one that's already waiting or showing isn't added again.
  public static void statusBarWarning(String str) {
    statusBar.warn(' ' + str);
  }

  private static class StatusBar extends Thread {

    private final Queue<Msg> msgs = new ConcurrentLinkedQueue<Msg>();
    private final Queue<Warning> warnings = new ConcurrentLinkedQueue<Warning>();

    StatusBar() {
    }

    void warn(String str) {
      synchronized (warnings) {
        if (warnings.stream().noneMatch(warning -> warning.msg.equals(str))) {
          warnings.add(new Warning(str));
        }
      }
    }

    // The warning that shows now, if any: the oldest, from when it first shows for as long as it takes to read. Only the status bar's thread calls it.
    private String warning() {
      Warning warning;
      while ((warning = warnings.peek()) != null) {
        long nanoTime = System.nanoTime();
        if (!warning.isShown) {
          warning.isShown = true;
          warning.endNanoTime = nanoTime + TimeUnit.MILLISECONDS.toNanos(Math.max(5000L, Str.readingMillis(warning.msg)));
        }
        if (nanoTime - warning.endNanoTime < 0) {
          return warning.msg;
        }
        warnings.remove(warning);
      }
      return null;
    }

    void set(Thread thread, String str) {
      Msg msg = new Msg(thread, str);
      msgs.remove(msg);
      msgs.add(msg);
    }

    void unset(Thread thread) {
      msgs.remove(new Msg(thread, null));
    }

    // The thread's message, or null if it has none
    String get(Thread thread) {
      for (Msg msg : msgs) {
        if (msg.thread.equals(thread)) {
          return msg.msg;
        }
      }
      return null;
    }

    // Replaces the thread's message, str, with newStr, or removes it if newStr is null. Nothing changes if the thread's message is no longer str, such as when
    // the cancellation of the thread's request removed it.
    void replace(Thread thread, String str, String newStr) {
      if (str.equals(get(thread))) {
        if (newStr == null) {
          unset(thread);
        } else {
          set(thread, newStr);
        }
      }
    }

    void clear() {
      msgs.clear();
      warnings.clear();
    }

    @Override
    public void run() {
      try {
        while (true) {
          try {
            String warning = warning();
            Msg msg;
            if (warning != null) {
              guiListener.setStatusBar(warning);
            } else if ((msg = msgs.peek()) == null) {
              guiListener.clearStatusBar();
            } else {
              if (!msg.thread.isAlive()) {
                msgs.remove(msg);
                if (Debug.DEBUG) {
                  Debug.println("status bar message thread died");
                }
                continue;
              }
              guiListener.setStatusBar(msg.msg);
            }
          } catch (Exception e) {
            if (Debug.DEBUG) {
              Debug.print(e);
            }
          }
          Thread.sleep(250);
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.println("status bar stopped: " + e);
        }
      }
    }

    private static class Msg {

      Thread thread;
      String msg;

      Msg(Thread thread, String msg) {
        this.thread = thread;
        this.msg = msg;
      }

      @Override
      public boolean equals(Object obj) {
        return this == obj || (obj instanceof Msg && thread.equals(((Msg) obj).thread));
      }

      @Override
      public int hashCode() {
        return 7 * 31 + (thread == null ? 0 : thread.hashCode());
      }
    }

    private static class Warning {

      final String msg;
      boolean isShown; // Whether it showed, from when it shows until endNanoTime. Only the status bar's thread uses these two.
      long endNanoTime;

      Warning(String msg) {
        this.msg = msg;
      }
    }
  }

  public static void email(String subject, String body) throws IOException {
    email("mailto:?subject=" + encodeMailtoArg(subject) + "&body=" + encodeMailtoArg(body));
  }

  public static void email(String url) throws IOException {
    browse(url, "emailClient");
  }

  private static String encodeMailtoArg(String arg) throws IOException {
    return URLEncoder.encode(arg, Constant.UTF8).replace("+", "%20");
  }

  public static void browse(String url) throws IOException {
    browse(url, "webBrowser");
  }

  public static void browse(String url, String applicationType) throws IOException {
    Desktop desktop;
    if (Desktop.isDesktopSupported() && (desktop = Desktop.getDesktop()).isSupported(Action.BROWSE)) {
      try {
        desktop.browse(URI.create(url));
      } catch (IOException e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
        throw new IOException(Str.str(applicationType + "Needed"));
      }
    } else {
      throw new IOException(Str.str("updateJava") + ' ' + Str.str(applicationType + "Alternative") + Constant.NEWLINE2 + url + Constant.NEWLINE);
    }
  }

  public static void updateError(Exception e) {
    if (e instanceof UpdateException) {
      return;
    }

    (new Worker() {
      @Override
      public void doWork() {
        try {
          String msg = Str.str("updateError") + ' ' + ThrowableUtil.toString(e);
          setStatusBar(msg);
          try {
            Thread.sleep(Str.readingMillis(msg));
          } catch (InterruptedException e2) {
            if (Debug.DEBUG) {
              Debug.print(e2);
            }
          }
        } finally {
          unsetStatusBar();
        }
      }
    }).execute();
  }

  // A web browser request. Plain page requests share the web browser with each other, while overriding get() gives a request exclusive use of the web browser
  // in its main window. FirefoxDriver.get() doesn't wait for pages to load (the web browser's page load strategy is none), so use load() to navigate instead.
  public static class WebBrowserRequest {

    public volatile String urlAfterEvt, cookiesAfterEvt;
    // Whether a standalone web browser run that this request started is requesting the page with the cookies that it's trying out (see testedCookies),
    // which the request then uses as if they had changed, unlike other requests. That request gets the web browser's next window (see
    // WebBrowserWindows.acquire()).
    volatile boolean isTestingCookies;
    final String outputPath, referer, cookie;
    final boolean exclusive;

    public WebBrowserRequest() {
      this(null, null, null);
    }

    WebBrowserRequest(String outputPath, String referer, String cookie) {
      this.outputPath = outputPath;
      this.referer = referer;
      this.cookie = cookie;
      try {
        exclusive = (getClass().getMethod("get", String.class, FirefoxDriver.class, ThrowingRunnable.class, long.class).getDeclaringClass()
                != WebBrowserRequest.class);
      } catch (NoSuchMethodException e) {
        throw new IllegalStateException(e);
      }
    }

    public String retry() throws Exception {
      return null;
    }

    public String get(String url, FirefoxDriver driver, ThrowingRunnable sleep, long cacheExpirationMs) throws Exception {
      return get(url, new WebBrowserWindow(driver, driver.manage().timeouts().getPageLoadTimeout()), cacheExpirationMs, true);
    }

    // Navigates to the URL and waits for the page to load
    protected void load(FirefoxDriver driver, String url) throws Exception {
      (new WebBrowserWindow(driver, driver.manage().timeouts().getPageLoadTimeout())).load(url, false);
    }

    private String get(String url, WebBrowserWindow window, long cacheExpirationMs, boolean loadCookies) throws Exception {
      File sourceCodeFile = new File(Constant.TEMP_DIR + Str.hashCode(url) + Constant.HTML);
      if (cacheExpirationMs <= 0 || !sourceCodeFile.exists() || IO.isFileTooOld(sourceCodeFile, cacheExpirationMs)) {
        long startTime = System.currentTimeMillis();
        String host = (new URL(url)).getHost();
        loadCookies(window, url);
        boolean isHostCookiesLoaded = webBrowserHosts.contains(host);
        window.load(url, true);
        String src = Optional.ofNullable(window.run(FirefoxDriver::getPageSource)).orElse("");
        long endTime = System.currentTimeMillis();
        if (Debug.DEBUG) {
          Debug.println(url + " (web browser" + (loadCookies ? "" : " retry with updated cookies") + " took " + ((endTime - startTime) / 1_000) + "s)");
        }

        // Also retry if another window loaded the host's cookies while this one loaded the page (such as when a standalone web browser run saved new ones)
        if (loadCookies && !Regex.firstMatch(src, 942).isEmpty() && ((!isHostCookiesLoaded && webBrowserHosts.contains(host)) || loadCookies(window,
                window.run(FirefoxDriver::getCurrentUrl)))) {
          return get(url, window, cacheExpirationMs, false);
        }

        cache(url, src);
        // None of the page's cookies are saved (see webBrowserCookies). A check cookie that a website's check gives this web browser is one that requests without
        // it can't use: curl's requests that sent one got the website's captcha (HTTP 405), whether its page still showed the check or this web browser had
        // got past it. The requests that were waiting for this web browser also took a saved one for another request's pass of the check (see cookiesStr), so
        // they tried it with curl instead of waiting for a standalone web browser run, and failed. This web browser keeps its cookies for its own requests,
        // and the saved ones are the standalone web browser's (see getSourceCodeHelper).
        return src;
      }
      if (Debug.DEBUG) {
        Debug.println("fetching " + url + " (web browser cache)");
      }
      return IO.read(sourceCodeFile);
    }

    // Loads the saved cookies for the URL's host (see webBrowserCookies) into the web browser, unless they're loaded already (see webBrowserHosts), so that a
    // window's request for the URL sends them. WebDriver only sets cookies for the host of the window's page, and windows show a blank page between requests
    // (see WebBrowserWindows.unload()), so the DevTools session sets them, in the web browser's main process, before the window navigates. Otherwise the
    // request would send the web browser's old cookies, which a website's check can turn down: its check page would load, and run its scripts in the web
    // browser (a check can then give the web browser cookies of its own, which a request without a web browser can't use), before the request loaded the
    // saved cookies and the page again. WebDriver is the fallback, for a window that shows a page from the host. Cookies that couldn't be loaded are tried
    // again by the host's next request. The host is marked before its cookies are set, so that a run that saves new ones meanwhile can unmark it (and the
    // next request loads those), so requests for the host take turns: one that finds it marked has waited until its cookies are in the web browser. Returns
    // whether the cookies of the window's page changed, for a page from the host (otherwise false).
    private boolean loadCookies(WebBrowserWindow window, String url) throws Exception {
      if (!Regex.isMatch(url, "\\A(?i)https?+://.+")) {
        return false;
      }
      String host = (new URL(url)).getHost();
      ReentrantLock hostLock = webBrowserCookieLoadLocks.computeIfAbsent(host, key -> new ReentrantLock());
      hostLock.lockInterruptibly();
      try {
        if (!webBrowserHosts.add(host)) {
          return false;
        }

        boolean isLoaded = false;
        try {
          List<Cookie> cookies = savedCookies(host);
          if (cookies.isEmpty()) {
            isLoaded = true;
            return false;
          }
          String pageUrl = window.run(FirefoxDriver::getCurrentUrl);
          boolean isHostPage = (Regex.isMatch(pageUrl, "\\A(?i)https?+://.+") && host.equalsIgnoreCase((new URL(pageUrl)).getHost()));
          ThrowingFunction<FirefoxDriver, String> cookiesStr = driver -> driver.manage().getCookies().stream().map(currCookie -> ImmutableMap.of("name",
                  currCookie.getName(), "value", currCookie.getValue(), "domain", currCookie.getDomain(), "path", currCookie.getPath(), "expires", Optional
                  .ofNullable(currCookie.getExpiry()).map(Date::toString).orElse("")).toString()).sorted().collect(Collectors.joining("\n"));
          String oldCookies = (isHostPage ? window.run(cookiesStr) : "");
          if (!setCookies(window.driver, cookies)) {
            if (!isHostPage) {
              return false;
            }
            window.run(driver -> {
              webDriverCookies(cookies, host).forEach(driver.manage()::addCookie);
              return null;
            });
          }
          isLoaded = true;
          return isHostPage && !oldCookies.equals(window.run(cookiesStr));
        } catch (Exception e) {
          // A cancelled request, or a web browser that stopped responding (see isCommandTimeout()), can't go on
          if (e instanceof InterruptedException || Thread.currentThread().isInterrupted() || (isCommandTimeout(e) && e instanceof RuntimeException)) {
            throw e;
          }
          if (Debug.DEBUG) {
            Debug.print(e);
          }
          return false;
        } finally {
          if (!isLoaded) {
            webBrowserHosts.remove(host);
          }
        }
      } finally {
        hostLock.unlock();
      }
    }

    // The saved cookies for the host (see webBrowserCookies), as WebDriver cookies: the host's, its domain's (with or without www.) that go to its subdomains
    // too, and those for the same host with or without www. that go to that host only (one often redirects to the other, where the standalone web browser's
    // check could then have set them). Not an expired one, which would delete the web browser's cookie of that name (which the website could have set since),
    // nor one without a name, which WebDriver refuses.
    private static List<Cookie> savedCookies(String host) {
      long now = System.currentTimeMillis();
      String otherHost = (StringUtils.startsWithIgnoreCase(host, "www.") ? host.substring(4) : "www." + host);
      return webBrowserCookies.values().stream().filter(currCookie -> {
        String domain = cookieAttr(currCookie, "domain");
        return host.equalsIgnoreCase(domain) || otherHost.equalsIgnoreCase(domain) || host.equalsIgnoreCase(Regex.replaceFirst(domain,
                "\\A\\.(?i)(www\\.)?+", "www.")) || host.equalsIgnoreCase(Regex.replaceFirst(domain, "\\A\\.(?i)(www\\.)?+", ""));
      }).map(currCookie -> new Cookie(Regex.firstMatch(currCookie, "\\A[^\\=]++"), Regex.match(currCookie, "\\A[^\\=]++\\=", ";|\\z"), cookieAttr(currCookie,
              "domain"), cookieAttr(currCookie, "path"), cookieExpiry(currCookie))).filter(currCookie -> !currCookie.getName().isEmpty()
              && (currCookie.getExpiry() == null || currCookie.getExpiry().getTime() > now)).collect(Collectors.toList());
    }

    // The cookies (see savedCookies()) that WebDriver can set in a window that shows a page from the host, as setCookies() sets them: WebDriver sets a cookie
    // that has a domain for the domain and its subdomains (unless it's an IP address), and one without a domain for the page's host only. So a cookie for the
    // host only goes without its domain, and those that WebDriver refuses are left out: another host's that go to it only, and those of a domain that the host
    // isn't in.
    private static List<Cookie> webDriverCookies(List<Cookie> cookies, String host) {
      return cookies.stream().map(currCookie -> {
        String domain = currCookie.getDomain();
        if (domain.startsWith(".") && !InetAddresses.isInetAddress(domain.substring(1))) {
          return (host.equalsIgnoreCase(domain.substring(1)) || StringUtils.endsWithIgnoreCase(host, domain) ? currCookie : null);
        }
        return (host.equalsIgnoreCase(StringUtils.removeStart(domain, ".")) ? new Cookie(currCookie.getName(), currCookie.getValue(), null,
                currCookie.getPath(), currCookie.getExpiry()) : null);
      }).filter(Objects::nonNull).collect(Collectors.toList());
    }

    // A saved cookie's expiration date (its expires attribute), or null for none, or for one that can't be read. A saved cookie's date is in RFC 1123's
    // format (see cookieExpires()), except in the WebDriver browser's cookies that were saved in Selenium's format (Cookie.toString()), whose date has the time
    // zone's abbreviation and a 12-hour clock without AM or PM: then the later of its two times is taken, as the earlier one could have passed already. That
    // format is told by its sameSite attribute, which no other saved cookie has, because in a time zone whose abbreviation is GMT its date reads as RFC 1123's.
    private static Date cookieExpiry(String cookie) {
      String expires = cookieAttr(cookie, "expires");
      if (expires.isEmpty()) {
        return null;
      }
      if (!cookie.contains("; sameSite=")) {
        try {
          return Date.from(Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(expires)));
        } catch (DateTimeException e) {
          // Read in Selenium's format then
        }
      }
      try {
        TemporalAccessor date = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss z", Locale.ENGLISH).parse(expires);
        ZonedDateTime dateTime = LocalDateTime.from(date).atZone(Optional.ofNullable(date.query(TemporalQueries.zoneId())).orElse(ZoneId.of("GMT")));
        return Date.from((dateTime.getHour() < 12 ? dateTime.plusHours(12) : dateTime).toInstant());
      } catch (DateTimeException e) {
        if (Debug.DEBUG) {
          Debug.println("unexpected cookie expiration date: " + e);
        }
        return null;
      }
    }

    // Sets the cookies in the web browser through its DevTools session (see loadCookies()) as the standalone web browser had them: one whose domain has a
    // leading dot for the domain and its subdomains, and another for its host only (as for an IP address). Each used to be set for the domain and its
    // subdomains, so a host-only cookie became a second cookie of its name next to one that the web browser had for the host itself (such as a check's that
    // it got by itself), and the web browser sent both, the older first, which a website could take for the cookie, and turn down. Neither secure nor
    // HTTP-only, and without SameSite restrictions, as WebDriver sets them (see webDriverCookies()), so that the web browser has the same cookies either way.
    // Returns false if the session failed, such as when the web browser didn't answer within its time (10 s, much less than a WebDriver command's, so it
    // doesn't count as having stopped responding).
    private static boolean setCookies(FirefoxDriver driver, List<Cookie> cookies) throws InterruptedException {
      try {
        DevTools devTools = driver.getDevTools();
        for (Cookie currCookie : cookies) {
          String domain = currCookie.getDomain();
          if (InetAddresses.isInetAddress(StringUtils.removeStart(domain, "."))) {
            domain = StringUtils.removeStart(domain, ".");
          }
          if (Boolean.FALSE.equals(devTools.send(Network.setCookie(currCookie.getName(), currCookie.getValue(), Optional.empty(), Optional.of(domain),
                  Optional.of(currCookie.getPath()), Optional.of(false), Optional.of(false), Optional.of(CookieSameSite.NONE), Optional.ofNullable(currCookie
                  .getExpiry()).map(expiry -> new TimeSinceEpoch(TimeUnit.MILLISECONDS.toSeconds(expiry.getTime()))), Optional.empty(), Optional.empty(),
                  Optional.empty(), Optional.empty(), Optional.empty()))) && Debug.DEBUG) {
            Debug.println("web browser cookie not set: " + currCookie.getName() + " for " + domain);
          }
        }
        return true;
      } catch (RuntimeException e) { // Such as a DevToolsException, or Selenium's TimeoutException
        if (Thread.interrupted()) { // Selenium reports an interruption as an IllegalStateException, and interrupts the thread again
          InterruptedException interruption = new InterruptedException("web browser cookies not set");
          interruption.initCause(e);
          throw interruption;
        }
        if (Debug.DEBUG) {
          Debug.println("web browser cookies not set through DevTools: " + Regex.firstMatch(e.toString(), ".+"));
        }
        return false;
      }
    }

    void cache(String url, String source) throws Exception {
      if (!Regex.isMatch(source, 898)) {
        // Written to a temporary file that then replaces the cached page, because concurrent requests for the URL can read the cached page meanwhile
        File temp = new File(Constant.TEMP_DIR, UUID.randomUUID().toString());
        IO.write(temp, source);
        try {
          Files.move(temp.toPath(), (new File(Constant.TEMP_DIR + Str.hashCode(url) + Constant.HTML)).toPath(), StandardCopyOption.REPLACE_EXISTING,
                  StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { // Such as while another request reads the cached page on Windows
          IO.fileOp(temp, IO.RM_FILE);
          if (Debug.DEBUG) {
            Debug.print(e);
          }
        }
      }
    }

    public void waitUntilRequestSent(String requestUrlRegex, ThrowingRunnable requestEvtTrigger, FirefoxDriver driver) throws Exception {
      waitUntilUrlEvt(requestUrlRegex, requestEvtTrigger, webBrowserRequestListener, driver);
    }

    public void waitUntilResponseReceived(String responseUrlRegex, ThrowingRunnable responseEvtTrigger, FirefoxDriver driver) throws Exception {
      waitUntilUrlEvt(responseUrlRegex, responseEvtTrigger, webBrowserResponseListener, driver);
    }

    private void waitUntilUrlEvt(String urlRegex, Runnable urlEvtTrigger, AtomicReference<Consumer<String>> urlListener, FirefoxDriver driver)
            throws Exception {
      final LinkedBlockingDeque<String> urlQueue = new LinkedBlockingDeque<>();
      try {
        urlListener.set(newUrl -> {
          if (Regex.isMatch(newUrl, urlRegex)) {
            urlQueue.add(newUrl);
          }
        });
        urlEvtTrigger.run();
        urlAfterEvt = Objects.requireNonNull(urlQueue.pollFirst(driver.manage().timeouts().getPageLoadTimeout().getSeconds(), TimeUnit.SECONDS),
                "timed out waiting for URL matching " + urlRegex);
        cookiesAfterEvt = StringUtils.defaultIfEmpty(driver.manage().getCookies().stream().map(Cookie::toString).collect(Collectors.joining(";")), null);
      } finally {
        urlListener.set(null);
      }
    }
  }

  // A window of the web browser: the session's current window, unless shared through WebBrowserWindows
  private static class WebBrowserWindow {

    // Checking on a loading page quickly at first catches quick loads, and then less often leaves the session free for other windows. Late checks don't delay
    // pages whose changes are waited for because the wait counts from when the page finished loading.
    private static final long MIN_POLL_MS = 50, MAX_POLL_MS = 400;
    private static final long LOST_PAGE_LOAD_MS = 3_000;
    private static final int MAX_PAGE_RELOADS = 2;
    private static final long NANO_TIME_ORIGIN = System.nanoTime(); // See monotonicMs()
    private static final String SAME_PAGE = "samePage";
    // Marks the page as old, unless navigating to the URL only changes the page's fragment (such as for a hash-routed page), which keeps the page. Then it
    // returns SAME_PAGE and counts the navigation as a change of the page.
    private static final String MARK_OLD_PAGE_SCRIPT = "var d = document, u = null;"
            + "try {"
            + "  u = new URL(arguments[0], location.href).href;"
            + "} catch (e) {"
            + "}"
            + "if (u !== null && u.indexOf('#') !== -1 && u.split('#')[0] === location.href.split('#')[0]) {"
            + "  if (d.__vidMastaPage) {"
            + "    d.__vidMastaPage.lastChange = Date.now();"
            + "  }"
            + "  return '" + SAME_PAGE + "';"
            + "}"
            + "if (!d.__vidMastaOldPage) {"
            + "  Object.defineProperty(d, '__vidMastaOldPage', {value: true});"
            + "}"
            + "return d.__vidMastaOldPage === true;";
    // Returns null until the new page replaces the old one (unless arguments[1] says the page is kept), false while a blank page that came after the old one
    // stands in for the new page (see load()), the URI of an error page, -1 while loading, and then the milliseconds since the page last changed or finished
    // loading. Changes are watched for from the first check, so that the time since the last change includes time spent loading.
    // The web browser blocks images (Str 849), so each of a page's images fails to load, and a page whose image error handler sets another image (such as a
    // placeholder, which fails too) loops forever, thousands of times a second. A few such pages kept the web browser's processes so busy that every command
    // took tens of seconds and no page loaded for minutes. So from the first check on, the page's handlers no longer hear of an image's errors after its
    // second, nor of any image's after the page's thousandth (in case images are replaced instead).
    private static final String PAGE_STATE_SCRIPT = "var d = document, s = d.__vidMastaPage;"
            + "if (location.href === 'about:blank' && arguments[0] !== 'about:blank') {"
            + "  return d.__vidMastaOldPage ? null : false;"
            + "}"
            + "if (d.__vidMastaOldPage && !arguments[1]) {"
            + "  return null;"
            + "}"
            + "if (/^about:((neterror)|(certerror)|(blocked)|(tabcrashed))/.test(d.documentURI)) {"
            + "  return d.documentURI;"
            + "}"
            + "window.alert = function() { return true; };"
            + "window.confirm = function() { return true; };"
            + "window.prompt = function() { return true; };"
            + "if (!s) {"
            + "  Object.defineProperty(d, '__vidMastaPage', {value: s = {lastChange: Date.now()}});"
            + "  new MutationObserver(function() { s.lastChange = Date.now(); }).observe(d, {attributes: true, characterData: true, childList: true,"
            + " subtree: true});"
            + "  var imageErrors = new WeakMap(), numImageErrors = 0;"
            + "  window.addEventListener('error', function(e) {"
            + "    var t = e.target;"
            + "    if (t && t.localName === 'img') {"
            + "      var n = (imageErrors.get(t) || 0) + 1;"
            + "      imageErrors.set(t, n);"
            + "      if (n > 2 || ++numImageErrors > 1000) {"
            + "        e.stopImmediatePropagation();"
            + "      }"
            + "    }"
            + "  }, true);"
            + "}"
            + "if (d.readyState !== 'complete') {"
            + "  return -1;"
            + "}"
            + "if (!s.loaded) {"
            + "  s.loaded = (window.performance && performance.timing && performance.timing.loadEventEnd) || Date.now();"
            + "}"
            + "return Math.max(0, Date.now() - Math.max(s.lastChange, s.loaded));";
    // In the web browser's chrome context: whether it's loading a page in the current window, and the remote type of the window's process (null if none).
    // Firefox 88 (the web browser on Linux and macOS) keeps isLoadingDocument false while a page loads in a content process, so load() took a page that
    // was slow to start arriving, behind an unmarked blank page, for a lost one, and requested it again. There, the tab's busy mark says it: Firefox sets
    // it from the start of a website's page load until its end.
    private static final String LOAD_STATE_SCRIPT = "var g = window.gBrowser, b = g.selectedBrowser, isLoading = b.webProgress.isLoadingDocument;"
            + "if (!isLoading && parseInt(Services.appinfo.version, 10) < 113) {"
            + "  var t = g.getTabForBrowser(b);"
            + "  isLoading = !!t && t.hasAttribute('busy');"
            + "}"
            + "return [isLoading, b.remoteType || null];";
    final FirefoxDriver driver;
    final Duration pageLoadTimeout;

    WebBrowserWindow(FirefoxDriver driver, Duration pageLoadTimeout) {
      this.driver = driver;
      this.pageLoadTimeout = pageLoadTimeout;
    }

    // Runs WebDriver commands in this window
    <T> T run(ThrowingFunction<FirefoxDriver, T> commands) throws Exception {
      return commands.applyWithException(driver);
    }

    // Navigates to the URL and waits for the page to load. Then, optionally, gives asynchronous JavaScript with variable/unpredictable page changes time to
    // finish by waiting until the page hasn't changed for a while.
    // Firefox 113 sometimes loses a navigation that moves the window to another process (see WebBrowserWindows.unload()): the window is left with a new
    // blank page, and the page load goes on without a process, or not at all (such as when the unload's blank page comes after the old page was marked).
    // Mostly, a process that Firefox started for the window never started (about once in 450 starts), and 10 s later Firefox showed its crash page, whose URL
    // is about:blank. Either way, the request timed out. Navigating again from there works, so a page load that leaves a new blank page for
    // LOST_PAGE_LOAD_MS is started again (at most MAX_PAGE_RELOADS times), unless the web browser is still loading a page in the window in one of its
    // processes (a page that's slow to start arriving, which another request would only delay, and count against the website's limits).
    void load(String url, boolean waitForChangesToStop) throws Exception {
      boolean isSamePage = SAME_PAGE.equals(markOldPage(url));
      navigate(url);
      WebBrowserDiagnostics.pageLoaded(driver, url); // Unlike a page from the cache (see WebBrowserRequest.get())

      // Times from a monotonic clock, unlike the wall clock, which can be corrected backwards and then kept a page load waiting until it caught up (26 days
      // in a VM)
      long startTime = monotonicMs(), timeoutMs = pageLoadTimeout.toMillis(), quietMs = Long.parseLong(Str.get(932)), maxEndTime = Long.MIN_VALUE;
      long sleepMs = MIN_POLL_MS, loadingSleepMs = MIN_POLL_MS, sourceCheckTime = Long.MIN_VALUE, lostTime = Long.MIN_VALUE;
      String prevSource = null;
      for (int numErrors = 0, numReloads = 0;;) {
        Thread.sleep(sleepMs);
        Object pageState;
        try {
          pageState = run(currDriver -> currDriver.executeScript(PAGE_STATE_SCRIPT, url, isSamePage));
          numErrors = 0;
        } catch (WebDriverException e) { // Such as while the page is being replaced
          if (++numErrors == 10 || e instanceof TimeoutException || isWebBrowserDead(e)) {
            throw e;
          }
          pageState = null;
        }
        if (pageState instanceof String) {
          throw new WebBrowserErrorPageException("Reached error page: " + pageState);
        }

        long now = monotonicMs(), msSinceChange = (pageState instanceof Number ? ((Number) pageState).longValue() : -1);
        if (!Boolean.FALSE.equals(pageState)) {
          lostTime = Long.MIN_VALUE;
        } else if (lostTime == Long.MIN_VALUE) { // A blank page can stand in for a moment while the window moves to another process
          lostTime = now;
        } else if (now - lostTime >= LOST_PAGE_LOAD_MS && numReloads < MAX_PAGE_RELOADS) {
          String lostLoad = lostLoad();
          if (lostLoad == null) {
            lostTime = now;
          } else {
            numReloads++;
            if (Debug.DEBUG) {
              Debug.println("web browser page load lost after " + (now - startTime) + " ms (" + lostLoad + "), loading it again: " + url);
            }
            markOldPage(url); // So that the blank page passes for the old page until the new one replaces it
            navigate(url);
            lostTime = Long.MIN_VALUE;
            loadingSleepMs = MIN_POLL_MS;
          }
        }
        if (msSinceChange < 0) {
          if (maxEndTime == Long.MIN_VALUE && now - startTime >= timeoutMs) {
            throw new TimeoutException("Timed out waiting for page to load: " + url);
          }
          sleepMs = loadingSleepMs = Math.min(loadingSleepMs * 2, MAX_POLL_MS);
        } else if (!waitForChangesToStop || msSinceChange >= quietMs) {
          return;
        } else {
          if (maxEndTime == Long.MIN_VALUE) {
            maxEndTime = now + quietMs + (timeoutMs * 2);
            sourceCheckTime = now + (quietMs * 2);
          }
          if (now >= sourceCheckTime) { // Changes can leave the page as it was (such as setting an attribute to its value), so also compare the page itself
            String source;
            try {
              source = run(FirefoxDriver::getPageSource);
            } catch (WebDriverException e) {
              if (e instanceof TimeoutException || isWebBrowserDead(e)) {
                throw e;
              }
              source = null;
            }
            if (source != null && source.equals(prevSource)) {
              return;
            }
            prevSource = source;
            sourceCheckTime = now + quietMs;
          }
          sleepMs = quietMs - msSinceChange;
        }
        if (maxEndTime != Long.MIN_VALUE) {
          if (now >= maxEndTime) {
            if (Debug.DEBUG) {
              Debug.println("web browser page kept changing: " + url);
            }
            return;
          }
          sleepMs = Math.min(sleepMs, maxEndTime - now);
        }
      }
    }

    // Marks the old page to tell it apart from the new one, and returns the mark (see MARK_OLD_PAGE_SCRIPT)
    private Object markOldPage(String url) throws Exception {
      for (int attempt = 1;; attempt++) {
        try {
          Object mark = run(currDriver -> currDriver.executeScript(MARK_OLD_PAGE_SCRIPT, url));
          if (Boolean.TRUE.equals(mark) || SAME_PAGE.equals(mark)) {
            return mark;
          }
          if (attempt == 10) {
            throw new WebDriverException("unable to mark page before loading " + url);
          }
        } catch (WebDriverException e) { // Such as while the old page is being replaced. A timeout (an unresponsive web browser) isn't retried.
          if (attempt == 10 || e instanceof TimeoutException || isWebBrowserDead(e)) {
            throw e;
          }
        }
        Thread.sleep(MIN_POLL_MS * 2);
      }
    }

    // Starts loading the URL (see PageLoadStrategy.NONE)
    private void navigate(String url) throws Exception {
      try {
        run(currDriver -> {
          currDriver.get(url);
          return null;
        });
      } catch (WebDriverException e) {
        if (e instanceof TimeoutException || isWebBrowserDead(e)) {
          throw e;
        }
        try {
          run(FirefoxDriver::getWindowHandle);
        } catch (WebDriverException e2) { // The web browser broke, which restarting it can fix
          // Such as when it stopped responding, which the request goes by (see isCommandTimeout())
          if (e2 instanceof TimeoutException || isWebBrowserDead(e2)) {
            e2.addSuppressed(e);
            throw e2;
          }
          e.addSuppressed(e2);
          throw e;
        }
        throw new WebBrowserErrorPageException("unable to load " + url + ": " + e.getRawMessage(), e); // Such as for a restricted port
      }
    }

    // How a page load that a new blank page stands in for got lost (see load()), or null if the web browser is still loading a page in the window, in one of
    // its processes (see LOAD_STATE_SCRIPT)
    private String lostLoad() throws Exception {
      try {
        List<?> state = (List<?>) run(currDriver -> executeChromeScript(currDriver, LOAD_STATE_SCRIPT));
        if (!Boolean.TRUE.equals(state.get(0))) {
          return "nothing loading";
        }
        return state.get(1) == null ? "loading without a process" : null;
      } catch (WebDriverException e) {
        if (e instanceof TimeoutException || isWebBrowserDead(e)) {
          throw e;
        }
        return "load state unknown: " + Regex.firstMatch(e.toString(), ".+");
      }
    }

    private static boolean isWebBrowserDead(WebDriverException e) {
      return e instanceof NoSuchSessionException || e instanceof UnreachableBrowserException;
    }

    // Milliseconds from a monotonic clock, counted from when this class loaded, so that they're small and only grow, and load() can compare them as they are:
    // System.nanoTime()'s own values can be anything, even negative, and only their differences mean something
    private static long monotonicMs() {
      return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - NANO_TIME_ORIGIN);
    }
  }

  // The web browser's windows, which let page loads share the web browser by loading in separate windows. Since WebDriver commands go to the session's
  // current window, commands for a shared window run while holding a command lock, after switching to that window.
  private static final class WebBrowserWindows {

    // Firefox 113 shows no crash page in a window whose content process ended while the window was idle (on its blank page, see unload()), because reading
    // the window's remote type then throws. The window is left without a page, so WebDriver commands for it fail with a NoSuchWindowException ("Browsing
    // context has been discarded"), which made requests restart the web browser. This shows the crash page in every such window, with that value hidden
    // meanwhile, and returns how many windows got it, with their pages (and any errors). The windows then load pages again.
    private static final String SHOW_CRASH_PAGES_SCRIPT = "var shown = [], errors = [];"
            + "try {"
            + "  for (var w of Services.wm.getEnumerator('navigator:browser')) {"
            + "    for (var tab of w.gBrowser.tabs) {"
            + "      var b = tab.linkedBrowser;"
            + "      if (!b.isCrashed) {"
            + "        continue;"
            + "      }"
            + "      var url = b.currentURI.spec;"
            + "      Object.defineProperty(b, 'remoteType', {configurable: true, get: function() { return undefined; }});"
            + "      try {"
            + "        w.TabCrashHandler.sendToTabCrashedPage(b);"
            + "        shown.push(url);"
            + "      } catch (e) {"
            + "        errors.push(url + ': ' + e);"
            + "      } finally {"
            + "        delete b.remoteType;"
            + "      }"
            + "    }"
            + "  }"
            + "} catch (e) {"
            + "  errors.push(String(e));"
            + "}"
            + "return [shown.length, shown.concat(errors).join(', ')];";
    // Firefox 88 (the web browser on Linux and macOS) names a window (its tab) after its page's browsing context, which a process switch replaces (such as for
    // the crash page, and back from it), and then knows the window by the new name only if it was the current window. So requests couldn't switch to their
    // windows, and restarted the web browser. Firefox 88 also switches to a browser window by that window's own browsing context ID, which stays, and then to
    // its tab. This returns that ID when the current window is named after its page's browsing context (arguments[0] is its name), or else null (Firefox 113
    // names a window once and for all).
    private static final String BROWSER_WINDOW_ID_SCRIPT = "var b = window.gBrowser && window.gBrowser.selectedBrowser;"
            + "return b && String(b.browsingContext.id) === arguments[0] ? String(window.docShell.browsingContext.id) : null;";
    // Replaces a website's page with a blank page from the website (see unload()), and returns whether it does: not for a page that isn't from a website (such
    // as a blank, error or crash page)
    private static final String UNLOAD_PAGE_SCRIPT = "if (!/^https?:/i.test(document.documentURI)) {"
            + "  return false;"
            + "}"
            + "location.replace('about:blank');"
            + "return true;";
    final FirefoxDriver driver;
    final String mainWindow;
    private final ReentrantLock commandLock = new ReentrantLock();
    private String currWindow; // Guarded by commandLock
    // The browser window IDs that windows are switched to by (see BROWSER_WINDOW_ID_SCRIPT). Guarded by commandLock.
    private final Map<String, String> browserWindowIds = new HashMap<>(MAX_NUM_WEB_BROWSER_WINDOWS * 2);
    private final Deque<String> idleWindows = new ArrayDeque<>(MAX_NUM_WEB_BROWSER_WINDOWS); // Guarded by this
    // The host of each window's last page, which the window still shows if it's one of pageWindows, or else its blank page replaced (see unload()). Guarded
    // by this.
    private final Map<String, String> windowHosts = new HashMap<>(MAX_NUM_WEB_BROWSER_WINDOWS * 2);
    private final Set<String> pageWindows = new HashSet<>(MAX_NUM_WEB_BROWSER_WINDOWS * 2); // Guarded by this
    private int numWindows = 1, maxNumWindows = MAX_NUM_WEB_BROWSER_WINDOWS; // Guarded by this
    private int numFirstWaiters; // The requests that wait for a window that they get first (see acquire()). Guarded by this.

    WebBrowserWindows(FirefoxDriver driver) {
      this.driver = driver;
      idleWindows.add(mainWindow = currWindow = driver.getWindowHandle());
      addBrowserWindowId(mainWindow);
      if (Debug.DEBUG && browserWindowIds.containsKey(mainWindow)) {
        Debug.println("web browser windows are switched to by their browser windows (their names change with their pages)");
      }
    }

    WebBrowserWindow window(String window, Duration pageLoadTimeout) {
      return new WebBrowserWindow(driver, pageLoadTimeout) {
        @Override
        <T> T run(ThrowingFunction<FirefoxDriver, T> commands) throws Exception {
          return runCommands(window, commands);
        }
      };
    }

    // Runs WebDriver commands in the window (or in the current window if it's null) while holding the command lock. Commands that fail because a window was
    // left without a page run again once that window shows the crash page (see SHOW_CRASH_PAGES_SCRIPT).
    private <T> T runCommands(String window, ThrowingFunction<FirefoxDriver, T> commands) throws Exception {
      commandLock.lockInterruptibly();
      try {
        for (boolean isRetry = false;; isRetry = true) {
          try {
            if (window != null && !window.equals(currWindow)) {
              currWindow = null; // Unknown if switching fails
              driver.switchTo().window(browserWindowIds.getOrDefault(window, window));
              currWindow = window;
            }
            return commands.applyWithException(driver);
          } catch (NoSuchWindowException e) {
            if (isRetry || !showCrashPages()) {
              throw e;
            }
            currWindow = null; // Switch to the window's crash page
          }
        }
      } finally {
        commandLock.unlock();
      }
    }

    // Must be called while holding the command lock, because the web browser's commands run in its chrome context meanwhile. Returns whether a window got the
    // crash page.
    private boolean showCrashPages() {
      List<?> result = (List<?>) executeChromeScript(driver, SHOW_CRASH_PAGES_SCRIPT);
      int numShown = ((Number) result.get(0)).intValue();
      String pages = String.valueOf(result.get(1));
      if (Debug.DEBUG && !pages.isEmpty()) {
        Debug.println("crash page shown in " + numShown + " web browser window(s) left without a page: " + pages);
      }
      return numShown != 0;
    }

    // Must be called with the window current, while holding the command lock or before the windows are used (see BROWSER_WINDOW_ID_SCRIPT). Without the ID,
    // the window is switched to by its name.
    private void addBrowserWindowId(String window) {
      try {
        Object id = executeChromeScript(driver, BROWSER_WINDOW_ID_SCRIPT, window);
        if (id != null) {
          browserWindowIds.put(window, String.valueOf(id));
        }
      } catch (WebDriverException e) {
        if (isCommandTimeout(e) || WebBrowserWindow.isWebBrowserDead(e)) {
          throw e;
        }
        if (Debug.DEBUG) {
          Debug.println("web browser window " + window + "'s browser window unknown: " + Regex.firstMatch(e.toString(), ".+"));
        }
      }
    }

    // Waits for a window that isn't in use, preferring one whose last page was from the host: first one that still shows that page (see unload()), where
    // WebDriver can load the host's cookies if the DevTools session can't (see WebBrowserRequest.loadCookies()), then one whose blank page replaced it, which
    // kept the window in the process of the host's website, so that the page loads there without moving the window to another process (see unload()). If no
    // window is idle, it opens a new window if there are fewer than the maximum number of windows. Once the web browser is to restart for running out of
    // memory, no more pages load in it: they'd keep the restart waiting (see lockWebBrowserForChange()).
    // A request that isFirst (a standalone web browser run's request with the check's cookies, which the run waits for, see Connection's request) gets the
    // next window: other requests wait while it does. Otherwise, with every window in use and dozens of page loads waiting, the run's time was up before its
    // request got a window, so the run ended without knowing whether the website had accepted the cookies.
    String acquire(String host, boolean isFirst) throws Exception {
      int windowNum;
      synchronized (this) {
        if (isFirst) {
          numFirstWaiters++;
        }
        try {
          for (;;) {
            if (lowMemoryWebBrowser.get() == driver && isWebBrowserRestartNeeded(driver)) {
              throw new WebBrowserRestartPendingException();
            }
            if ((isFirst || numFirstWaiters == 0) && (!idleWindows.isEmpty() || numWindows < maxNumWindows)) {
              break;
            }
            wait();
          }
        } finally {
          if (isFirst && --numFirstWaiters == 0) {
            notifyAll(); // The requests that waited for it
          }
        }
        if (!idleWindows.isEmpty()) {
          String window = null;
          for (String idleWindow : idleWindows) {
            if (host.equals(windowHosts.get(idleWindow))) {
              if (pageWindows.contains(idleWindow)) {
                window = idleWindow;
                break;
              }
              if (window == null) {
                window = idleWindow;
              }
            }
          }
          if (window == null) {
            return idleWindows.pop();
          }
          idleWindows.remove(window);
          return window;
        }
        windowNum = ++numWindows;
      }

      // The window opens in a thread of its own, which nothing interrupts, while the request waits for it until it's open or the request is interrupted (such
      // as when it's cancelled). Selenium reports an interrupted command as an unreachable web browser, but the web browser could open the window all the
      // same: a request that was interrupted while its window opened left the window open without knowing it, so the web browser kept a window that no request
      // used, and that the number of windows didn't count, until it restarted. A window that opens after its request stopped waiting for it becomes idle.
      // The request doesn't wait() on this class's monitor meanwhile: release() could then notify it instead of a request that waits for a window.
      WindowOpening opening = new WindowOpening();
      FutureTask<String> opener = new FutureTask<>(() -> openWindow(windowNum, opening));
      Thread openerThread = new Thread(opener, "web browser window opener");
      openerThread.setDaemon(true);
      openerThread.start();
      String window;
      try {
        window = opener.get();
      } catch (InterruptedException e) {
        synchronized (this) {
          opening.isAbandoned = true;
          if (opening.window != null) { // It opened meanwhile
            addAbandonedWindow(opening.window, windowNum);
          }
        }
        throw e;
      } catch (ExecutionException e) {
        Throwable cause = e.getCause();
        if (cause instanceof Exception) {
          throw (Exception) cause;
        }
        if (cause instanceof Error) {
          throw (Error) cause;
        }
        throw e;
      }
      return window == null ? acquire(host, isFirst) : window;
    }

    // A window that opens for a request (see acquire()). Guarded by WebBrowserWindows' monitor.
    private static final class WindowOpening {

      String window; // Once open, unless the request stopped waiting for it
      boolean isAbandoned; // Whether the request stopped waiting for it
    }

    // In a thread of its own (see acquire()). Returns null if the web browser didn't open the window but still works: it then makes do with the windows
    // already open. The command holds webBrowserLock's read lock, like the requests' commands, so that the web browser isn't replaced meanwhile. The request
    // holds that lock too while it waits for the window (see useWebBrowserHelper()), so it's only unavailable once the request stopped waiting, and then the
    // window isn't opened.
    private String openWindow(int windowNum, WindowOpening opening) throws Exception {
      String window = null;
      try {
        Lock readLock = webBrowserLock.readLock();
        if (!readLock.tryLock()) {
          throw new IOException("web browser unavailable");
        }
        try {
          window = runCommands(null, currDriver -> { // Opening a window fails if the current window has no page
            currWindow = null;
            currDriver.switchTo().newWindow(WindowType.WINDOW);
            currWindow = currDriver.getWindowHandle();
            addBrowserWindowId(currWindow);
            return currWindow;
          });
        } catch (WebDriverException e) {
          // Not because of the number of windows: the web browser stopped responding or died, or its current window has no page (see runCommands())
          if (e instanceof TimeoutException || e instanceof NoSuchWindowException || WebBrowserWindow.isWebBrowserDead(e)) {
            throw e;
          }
          if (Debug.DEBUG) {
            Debug.print(e);
          }
          synchronized (this) {
            maxNumWindows = numWindows - 1; // Make do with the windows already open
          }
          return null;
        } finally {
          readLock.unlock();
        }
        if (Debug.DEBUG) {
          Debug.println("web browser window " + windowNum + " opened");
        }
        return window;
      } finally {
        synchronized (this) {
          if (window == null) {
            numWindows--;
            notifyAll();
          } else if (opening.isAbandoned) {
            addAbandonedWindow(window, windowNum);
          } else {
            opening.window = window;
          }
        }
      }
    }

    // Must be called while holding this class's monitor (see acquire())
    private void addAbandonedWindow(String window, int windowNum) {
      idleWindows.push(window);
      notifyAll();
      if (Debug.DEBUG) {
        Debug.println("web browser window " + windowNum + " idle: its request stopped waiting for it");
      }
    }

    // Wakes the requests waiting for a window, which then step aside for the web browser's restart (see acquire())
    synchronized void restartPending() {
      notifyAll();
    }

    // For a window whose request loaded a page from the host, and then unloaded it or not (see unload())
    synchronized void release(String window, String host, boolean isUnloaded) {
      windowHosts.put(window, host);
      if (isUnloaded) {
        pageWindows.remove(window);
      } else {
        pageWindows.add(window);
      }
      idleWindows.push(window);
      if (numFirstWaiters == 0) {
        notify();
      } else {
        notifyAll(); // A request that notify() woke could be one that waits for another to get a window first (see acquire())
      }
    }

    // Such as after a request that drove the web browser itself in the window, whose last page is unknown (see acquire())
    synchronized void forgetLastPage(String window) {
      windowHosts.remove(window);
      pageWindows.remove(window);
    }

    // Unloads the window's page by loading a blank page, so that it can't keep the web browser busy while the window is idle: some pages keep running scripts
    // or animations, and a few such pages in the windows kept the user's processors so busy that every command took minutes, until the web browser stopped
    // responding. Also for a cancelled request. A website's page loads the blank page itself, so that the blank page is from the website: Firefox 113 (which
    // gives each website processes of its own) then keeps the window in the website's process. The web browser's own blank page (WebDriver's) is from no
    // website, so loading it moved the window to another process, and the window's next page moved it back. For most of those moves, Firefox started a new
    // process, and it ended the one left without a window: a few processes a second while pages loaded. About once in 500, a process didn't start within the
    // 10 s that Firefox allows, which it took for a crash, and meanwhile the window's command waited, and so did every other window's (see runCommands()).
    // Moves also lost page loads (see WebBrowserWindow.load()). Now the windows move only between websites, and less often too, as requests prefer windows
    // whose last page was from their host (see acquire()). Other pages, and pages that can't load the blank page, get the web browser's.
    // A web browser that stops responding meanwhile is killed, like one that a request finds unresponsive (see Connection's request), so that the requests
    // waiting for it don't wait out its timeout in turn. A cancellation that comes meanwhile, which Selenium reports as an unreachable web browser, doesn't
    // stop the unload either: it stays pending for the request. Returns whether the page was unloaded.
    boolean unload(String window) {
      boolean isInterrupted = Thread.interrupted(); // The command would fail at once
      try {
        for (int attempt = 1;; attempt++) {
          try {
            window(window, null).run(currDriver -> {
              Object isUnloading;
              try {
                isUnloading = currDriver.executeScript(UNLOAD_PAGE_SCRIPT);
              } catch (WebDriverException e) { // Such as while a page is being replaced, unless the window has no page (see runCommands()), or worse
                if (e instanceof NoSuchWindowException || isCommandTimeout(e) || WebBrowserWindow.isWebBrowserDead(e)) {
                  throw e;
                }
                isUnloading = null;
              }
              if (!Boolean.TRUE.equals(isUnloading)) {
                currDriver.get("about:blank");
              }
              return null;
            });
            return true;
          } catch (Exception e) {
            if (e instanceof InterruptedException || Thread.interrupted()) {
              isInterrupted = true;
              if (attempt < 3) {
                continue;
              }
            }
            if (Debug.DEBUG) {
              Debug.println("web browser window not unloaded: " + Regex.firstMatch(e.toString(), ".+"));
            }
            if (isCommandTimeout(e)) {
              WebBrowserDiagnostics.hung(driver, e);
              killHungWebBrowser(driver);
            }
            return false;
          }
        }
      } finally {
        if (isInterrupted) {
          Thread.currentThread().interrupt();
        }
      }
    }

    // For the debug log (see WebBrowserDiagnostics)
    synchronized String state() {
      return "windows: " + numWindows + " open (at most " + maxNumWindows + "), " + idleWindows.size() + " idle" + (numFirstWaiters == 0 ? "" : ", "
              + numFirstWaiters + " waiting to go first") + "; command lock: " + (commandLock.isLocked()
              ? "held" : "free") + ", " + commandLock.getQueueLength() + " waiting";
    }

    void forgetCurrentWindow() {
      commandLock.lock();
      try {
        currWindow = null;
      } finally {
        commandLock.unlock();
      }
    }
  }

  // A web browser error page instead of the requested page, which restarting the web browser wouldn't fix
  private static class WebBrowserErrorPageException extends WebDriverException {

    private static final long serialVersionUID = 1L;

    WebBrowserErrorPageException(String msg) {
      super(msg);
    }

    WebBrowserErrorPageException(String msg, Throwable cause) {
      super(msg, cause);
    }
  }

  private Connection() {
  }
}

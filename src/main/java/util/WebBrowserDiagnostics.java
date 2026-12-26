package util;

import com.google.common.util.concurrent.Uninterruptibles;
import debug.Debug;
import debug.Watchdog;
import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.openqa.selenium.Capabilities;
import org.openqa.selenium.firefox.FirefoxCommandContext;
import org.openqa.selenium.firefox.FirefoxDriver;

// The debug log's record of the WebDriver web browser (see Connection), to diagnose its memory leaks and hangs. Only in the debug build: otherwise every
// method returns right away.
// - Each web browser's process and profile, and before it's restarted, how long it ran and how many pages it loaded from which hosts.
// - Its memory, at most once a minute while it's used (on Windows, where it's a 32-bit Firefox that runs out of memory once its address space is used up,
//   see Connection.checkWebBrowserMemory()): its main process's free address space and private memory, and its other processes'.
// - Firefox's own memory reports (what about:memory shows) for its main process when it started and before it's restarted for running low on memory, with
//   what grew most in between.
// - When it stops responding: the command it didn't answer, how busy its processes were and how much memory they had, and what each request in progress
//   was doing (its thread's stack).
// - When it dies: whether its main process still runs or how it exited, and the reports of Firefox's crash reporter in its profile (for the web browser or
//   a tab), if geckodriver didn't delete the profile first, as it does when a command finds the web browser dead (and a file in it isn't in use). A tab's
//   crash report is logged with the memory, while the web browser runs.
// - Requests that take over a minute, with what they're waiting for.
final class WebBrowserDiagnostics {

  private static final long MB = 1L << 20, SLOW_REQUEST_NANOS = TimeUnit.MINUTES.toNanos(1), MEMORY_LOG_NANOS = TimeUnit.MINUTES.toNanos(1);
  // How long a web browser that's low on memory gets for its memory reports before its restart, which no request can use the web browser during (in a test,
  // the reports took 6 seconds then, against under a second in a new web browser)
  private static final Duration RESTART_MEMORY_REPORT_WAIT = Duration.ofSeconds(20);
  // Firefox's memory reports for its main process (process name ""), summed up to 5 levels deep (such as "explicit/js-non-window/", without the segment
  // counts of the address space's reports), with some of the memory reporter manager's totals ("attr:...") and, as about:memory has it, the heap that no
  // report covers ("heap-unclassified"). Firefox 113 has no getReportsForThisProcess for scripts, so getReports gets every process's reports.
  private static final String MEMORY_REPORT_SCRIPT = "var done = arguments[arguments.length - 1];"
          + "try {"
          + "  var mgr = Cc['@mozilla.org/memory-reporter-manager;1'].getService(Ci.nsIMemoryReporterManager), totals = {}, heapClassified = 0;"
          + "  var add = function(key, amount) { totals[key] = (totals[key] || 0) + amount; };"
          + "  var handle = function(process, path, kind, units, amount) {"
          + "    if (process !== '' || units !== Ci.nsIMemoryReporter.UNITS_BYTES) { return; }"
          + "    if (kind === Ci.nsIMemoryReporter.KIND_HEAP && path.indexOf('explicit/') === 0) { heapClassified += amount; }"
          + "    path = path.replace(/\\(segments=\\d+\\)/g, '');" // Such as address-space/free(segments=421), to compare with the first report
          + "    var parts = path.split('/');"
          + "    if (parts.length === 1) { add(path, amount); return; }"
          + "    for (var d = 1; d <= Math.min(5, parts.length); d++) { add(parts.slice(0, d).join('/') + (d < parts.length ? '/' : ''), amount); }"
          + "  };"
          + "  var finish = function() {"
          + "    try {"
          + "      ['vsize', 'vsizeMaxContiguous', 'resident', 'heapAllocated', 'JSMainRuntimeGCHeap', 'ghostWindows', 'JSMainRuntimeRealmsUser',"
          + "       'JSMainRuntimeRealmsSystem'].forEach(function(attr) { try { totals['attr:' + attr] = mgr[attr]; } catch (e) {} });"
          + "      if (totals['attr:heapAllocated'] > 0) { totals['heap-unclassified'] = totals['attr:heapAllocated'] - heapClassified; }"
          + "      done(totals);"
          + "    } catch (e) { done('ERROR ' + e); }"
          + "  };"
          + "  mgr.getReports(handle, null, finish, null, false);"
          + "} catch (e) { done('ERROR ' + e); }";
  // A WebDriver command in an exception's message, as Selenium adds it: "Command: [<session ID>, <command> {<parameters>}]"
  private static final Pattern COMMAND = Pattern.compile("(?m)^Command: \\[[^,\\n]*+, ([^\\n]++)");
  // Fields of a crash report (the .extra file next to a minidump) that tell why Firefox crashed
  private static final Pattern CRASH_REPORT_FIELD = Pattern.compile("\"(ProcessType|MozCrashReason|OOMAllocationSize|AvailableVirtualMemory|"
          + "TotalVirtualMemory|AvailablePageFile|AvailablePhysicalMemory|SystemMemoryUsePercentage|GraphicsCriticalError|ipc_channel_error|UptimeTS)\":(?:\""
          + "((?:[^\"\\\\]|\\\\.)*+)\"|(-?\\d++))");
  private static final AtomicReference<Browser> browser = new AtomicReference<>();
  private static final Map<Thread, Request> requests = new ConcurrentHashMap<>();
  private static final AtomicBoolean isWatchdogStarted = new AtomicBoolean();
  private static volatile Supplier<String> stateSupplier = () -> "";

  // A web browser that Connection created
  private static final class Browser {

    final FirefoxDriver driver;
    final int processId;
    final File minidumps; // Where Firefox's crash reporter puts its reports (in the web browser's profile), or null if unknown
    final long startNanos = System.nanoTime();
    final AtomicInteger numPages = new AtomicInteger();
    final Map<String, AtomicInteger> hostPages = new ConcurrentHashMap<>();
    final Set<String> loggedCrashReports = ConcurrentHashMap.newKeySet();
    final AtomicBoolean isKilled = new AtomicBoolean(), isDeathLogged = new AtomicBoolean();
    volatile Map<String, Long> firstMemoryReport;
    private long lastMemoryLogNanos, lastLoggedFreeAddressSpace; // Guarded by this

    Browser(FirefoxDriver driver) {
      this.driver = driver;
      Capabilities capabilities = driver.getCapabilities();
      Object id = capabilities.getCapability("moz:processID"), profile = capabilities.getCapability("moz:profile");
      processId = (id instanceof Number ? ((Number) id).intValue() : -1);
      minidumps = (profile == null ? null : new File(profile.toString(), "minidumps"));
    }

    // Such as "4.2 min and 37 pages (www.bing.com 15, search.yahoo.com 12, en.wikipedia.org 10)"
    String usage() {
      Map<String, Integer> counts = new HashMap<>(); // As they are now, since sorting needs them to stay the same
      hostPages.forEach((host, count) -> counts.put(host, count.get()));
      String hosts = counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(8).map(entry -> entry.getKey() + ' '
              + entry.getValue()).collect(Collectors.joining(", "));
      return String.format("%.1f min and %d pages", (System.nanoTime() - startNanos) / 6e10, numPages.get()) + (hosts.isEmpty() ? "" : " (" + hosts + ')');
    }
  }

  // A web browser request in progress
  private static final class Request {

    final String url;
    final String threadName; // When the request started: Selenium renames the thread while it runs a command
    final String requestedBy; // The thread that waits for the request and where in the program, or null if it's the request's own thread
    final Request outer; // A request that the thread started before this one and is still in progress
    final long startNanos = System.nanoTime();
    volatile String phase = "waiting for the web browser";
    volatile long phaseNanos = startNanos;
    long lastLogNanos; // Guarded by the watchdog's thread

    Request(String url, String threadName, String requestedBy, Request outer) {
      this.url = url;
      this.threadName = threadName;
      this.requestedBy = requestedBy;
      this.outer = outer;
    }
  }

  // How Connection describes the web browser's locks and windows
  static void setStateSupplier(Supplier<String> supplier) {
    if (!Debug.DEBUG) {
      return;
    }
    stateSupplier = supplier;
  }

  // After Connection created a web browser, while it has exclusive use of it. Returns false if the web browser didn't answer for its memory report within
  // maxReportWait (Connection's own limit for a command), which leaves it unfit for use: it can still be in the chrome context (see MemoryReport).
  static boolean created(FirefoxDriver driver, boolean restart, Duration maxReportWait) {
    if (!Debug.DEBUG) {
      return true;
    }
    try {
      Browser newBrowser = new Browser(driver);
      browser.set(newBrowser);
      Debug.println("web browser " + (restart ? "re" : "") + "created (process " + newBrowser.processId + ", profile " + (newBrowser.minidumps == null
              ? "unknown" : newBrowser.minidumps.getParent()) + ')');
      if (Constant.WINDOWS) { // The report to compare with when it runs low on memory, which is checked for on Windows only (see restarting())
        MemoryReport report = new MemoryReport(driver);
        // No request can use the web browser before the report ends, so the wait goes on if this thread is interrupted
        newBrowser.firstMemoryReport = report.totals("when it started", maxReportWait, true);
        return report.isBackInContent.get();
      }
    } catch (RuntimeException e) { // The web browser's creation must go on
      Debug.print(e);
    }
    return true;
  }

  // When the web browser starts loading a page (not when a request gets a page from the cache)
  static void pageLoaded(FirefoxDriver driver, String url) {
    if (!Debug.DEBUG) {
      return;
    }
    Browser currBrowser = browser(driver);
    if (currBrowser != null) {
      currBrowser.numPages.incrementAndGet();
      String host;
      try {
        host = (new URL(url)).getHost();
      } catch (Exception e) {
        host = url;
      }
      currBrowser.hostPages.computeIfAbsent(host, key -> new AtomicInteger()).incrementAndGet();
    }
  }

  // After Connection checked the web browser's memory (mainAddressSpace is its main process's, from WindowsUtil.addressSpace()): logs its processes'
  // memory at most once a minute, or sooner if the main process's free address space changed by 128 MB, and new crash reports
  static void memoryChecked(FirefoxDriver driver, long[] mainAddressSpace) {
    if (!Debug.DEBUG) {
      return;
    }
    Browser currBrowser = browser(driver);
    if (currBrowser == null || mainAddressSpace == null) {
      return;
    }
    long now = System.nanoTime();
    synchronized (currBrowser) {
      if (currBrowser.lastMemoryLogNanos != 0 && now - currBrowser.lastMemoryLogNanos < MEMORY_LOG_NANOS && Math.abs(currBrowser.lastLoggedFreeAddressSpace
              - mainAddressSpace[0]) < 128 * MB) {
        return;
      }
      currBrowser.lastMemoryLogNanos = now;
      currBrowser.lastLoggedFreeAddressSpace = mainAddressSpace[0];
    }
    StringBuilder str = new StringBuilder("web browser memory after ").append(currBrowser.usage()).append(": main process ").append(addressSpace(
            mainAddressSpace));
    try {
      List<WindowsUtil.ProcessInfo> processes = WindowsUtil.processTree(currBrowser.processId);
      if (processes.isEmpty()) {
        str.append("; its main process isn't running");
      } else {
        long privateMemory = 0, leastFreeAddressSpace = Long.MAX_VALUE, numThreads = 0;
        for (WindowsUtil.ProcessInfo process : processes.subList(1, processes.size())) {
          long[] space = WindowsUtil.addressSpace(process.id);
          if (space != null) {
            privateMemory += space[3];
            leastFreeAddressSpace = Math.min(leastFreeAddressSpace, space[0]);
          }
          numThreads += process.numThreads;
        }
        str.append(", ").append(processes.get(0).numThreads).append(" threads; ").append(processes.size() - 1).append(" other processes: ").append(
                privateMemory / MB).append(" MB private").append(leastFreeAddressSpace == Long.MAX_VALUE ? "" : ", least free address space "
                + (leastFreeAddressSpace / MB) + " MB").append(", ").append(numThreads).append(" threads");
      }
    } catch (LinkageError | RuntimeException e) {
      str.append("; ").append(e);
    }
    Debug.println(str);
    logCrashReports(currBrowser);
  }

  // Before Connection restarts the web browser, while it has exclusive use of it: how long it ran and what it loaded, its crash reports, and if it's
  // restarted for running low on memory (so it still answers), what grew in it since it started
  static void restarting(FirefoxDriver driver, boolean isLowOnMemory) {
    if (!Debug.DEBUG) {
      return;
    }
    Browser currBrowser = browser(driver);
    if (currBrowser == null) {
      return;
    }
    try {
      Debug.println("web browser (process " + currBrowser.processId + ") to restart after " + currBrowser.usage());
      logCrashReports(currBrowser);
      if (isLowOnMemory && !currBrowser.isKilled.get()) {
        Map<String, Long> report = (new MemoryReport(driver)).totals("before its restart", RESTART_MEMORY_REPORT_WAIT, false);
        if (report != null) {
          Map<String, Long> first = currBrowser.firstMemoryReport;
          StringBuilder str = new StringBuilder(first == null ? "web browser's largest memory reports (MB):" : "web browser's memory reports that grew most"
                  + " since it started (MB growth and size):");
          report.entrySet().stream().filter(entry -> !entry.getKey().startsWith("attr:")).sorted((entry1, entry2) -> Long.compare(growth(entry2, first),
                  growth(entry1, first))).limit(40).forEach(entry -> str.append(first == null ? String.format("%n  %9.1f  %s", entry.getValue()
                  / (double) MB, entry.getKey()) : String.format("%n  %+9.1f %9.1f  %s", growth(entry, first) / (double) MB, entry.getValue() / (double) MB,
                  entry.getKey())));
          Debug.println(str);
        }
      }
    } catch (RuntimeException e) { // The restart must go on
      Debug.print(e);
    }
  }

  // Before Connection kills a web browser that stopped responding: the command it didn't answer, how its processes are doing (processor use over a second),
  // the requests in progress, and the web browser's locks and windows
  static void hung(FirefoxDriver driver, Throwable e) {
    if (!Debug.DEBUG) {
      return;
    }
    try {
      Browser currBrowser = browser(driver);
      StringBuilder str = new StringBuilder("web browser");
      if (currBrowser != null) {
        str.append(" (process ").append(currBrowser.processId).append(')');
      }
      str.append(" stopped responding to ").append(command(e));
      if (currBrowser != null) {
        str.append(" after ").append(currBrowser.usage());
        if (Constant.WINDOWS && currBrowser.processId > 0) {
          try {
            str.append(processes(currBrowser.processId));
          } catch (LinkageError | RuntimeException e2) {
            str.append("\n  ").append(e2);
          }
        }
      }
      str.append("\n  requests in progress:").append(requests(0, false)).append("\n  ").append(stateSupplier.get());
      Debug.println(str);
    } catch (RuntimeException e2) { // Killing the web browser must go on
      Debug.print(e2);
    }
  }

  // Before Connection kills a web browser that's running out of memory because the requests using it didn't end within waitSecs of its planned restart: how
  // its processes are doing, the requests in progress, and the web browser's locks and windows
  static void slowToRestart(FirefoxDriver driver, long waitSecs) {
    if (!Debug.DEBUG) {
      return;
    }
    try {
      Browser currBrowser = browser(driver);
      StringBuilder str = new StringBuilder("web browser");
      if (currBrowser != null) {
        str.append(" (process ").append(currBrowser.processId).append(')');
      }
      str.append(" to be killed: the requests using it didn't end within ").append(waitSecs).append(" s of its restart for running out of memory");
      if (currBrowser != null) {
        str.append(", after ").append(currBrowser.usage());
        if (Constant.WINDOWS && currBrowser.processId > 0) {
          try {
            str.append(processes(currBrowser.processId));
          } catch (LinkageError | RuntimeException e) {
            str.append("\n  ").append(e);
          }
        }
      }
      str.append("\n  requests in progress:").append(requests(0, false)).append("\n  ").append(stateSupplier.get());
      Debug.println(str);
    } catch (RuntimeException e) { // Killing the web browser must go on
      Debug.print(e);
    }
  }

  // When a request finds the web browser dead, unless Connection killed it (once per web browser): whether its main process still runs, and its crash
  // reports
  static void died(FirefoxDriver driver) {
    if (!Debug.DEBUG) {
      return;
    }
    Browser currBrowser = browser(driver);
    if (currBrowser == null || currBrowser.isKilled.get() || !currBrowser.isDeathLogged.compareAndSet(false, true)) {
      return;
    }
    String state = "";
    if (Constant.WINDOWS && currBrowser.processId > 0) {
      try {
        Integer exitCode = WindowsUtil.exitCode(currBrowser.processId);
        state = (exitCode == null ? "; its main process is gone" : (exitCode == 259 /* STILL_ACTIVE */ ? "; its main process still runs"
                : String.format("; its main process exited with code %d (0x%08X)", exitCode, exitCode)));
      } catch (LinkageError | RuntimeException e) {
        state = "; " + e;
      }
    }
    if (currBrowser.minidumps != null && !currBrowser.minidumps.getParentFile().exists()) { // As geckodriver does when a command finds the web browser dead
      state += "; geckodriver already deleted its profile, and any crash report in it";
    }
    try {
      Debug.println("web browser (process " + currBrowser.processId + ") seems dead after " + currBrowser.usage() + state);
      logCrashReports(currBrowser);
    } catch (RuntimeException e) {
      Debug.print(e);
    }
  }

  // When Connection kills the web browser, which then needs no report of its death
  static void killed(FirefoxDriver driver) {
    if (!Debug.DEBUG) {
      return;
    }
    Browser currBrowser = browser(driver);
    if (currBrowser != null) {
      currBrowser.isKilled.set(true);
    }
  }

  // A web browser request starts in the current thread for the requester (the thread that waits for it, such as a search's): requests that take over a
  // minute get logged, and a hang's report includes it
  static void requestStarted(String url, Thread requester) {
    if (!Debug.DEBUG) {
      return;
    }
    Thread thread = Thread.currentThread();
    String requestedBy = null;
    if (requester != null && requester != thread) { // It waits for the request (see Connection.executeRequest()), in the part of the program that made it
      StackTraceElement caller = Watchdog.caller(requester.getStackTrace(), 0);
      requestedBy = '[' + requester.getName() + ']' + (caller == null ? "" : " at " + caller);
    }
    requests.put(thread, new Request(url, thread.getName(), requestedBy, requests.get(thread)));
    startWatchdog();
  }

  // What the current thread's web browser request is doing, such as "waiting for a window"
  static void requestPhase(String phase) {
    if (!Debug.DEBUG) {
      return;
    }
    Request request = requests.get(Thread.currentThread());
    if (request != null) {
      request.phase = phase;
      request.phaseNanos = System.nanoTime();
    }
  }

  static void requestEnded() {
    if (!Debug.DEBUG) {
      return;
    }
    Thread thread = Thread.currentThread();
    Request request = requests.get(thread);
    if (request != null) {
      if (request.outer == null) {
        requests.remove(thread);
      } else {
        requests.put(thread, request.outer);
      }
    }
  }

  private static Browser browser(FirefoxDriver driver) {
    Browser currBrowser = browser.get();
    return currBrowser != null && currBrowser.driver == driver ? currBrowser : null;
  }

  // Firefox's memory reports for the web browser's main process, which start in a thread of their own when this is created. They use a chrome-context script,
  // and the web browser's context is the session's, for every window, so the caller must have exclusive use of the web browser until the reports end, which
  // takes the web browser back to the content context, or until the web browser stops being used (such as a web browser to restart).
  private static final class MemoryReport {

    final AtomicBoolean isBackInContent = new AtomicBoolean();
    private final long startNanos = System.nanoTime();
    private final FutureTask<Object> task;

    MemoryReport(FirefoxDriver driver) {
      task = new FutureTask<>(() -> {
        try {
          driver.setContext(FirefoxCommandContext.CHROME);
          return driver.executeAsyncScript(MEMORY_REPORT_SCRIPT); // Firefox ends it after its script timeout (by default, 30 seconds)
        } finally {
          driver.setContext(FirefoxCommandContext.CONTENT); // Even if the switch to chrome seemed to fail, such as when its answer came too late
          isBackInContent.set(true);
        }
      });
      Thread thread = new Thread(task, "web browser memory report");
      thread.setDaemon(true);
      thread.start();
    }

    // The reports' totals, after logging them, or null if they failed or didn't end within maxWait. If uninterruptible, the wait goes on when this thread is
    // interrupted (and the thread is interrupted again afterwards).
    Map<String, Long> totals(String when, Duration maxWait, boolean uninterruptible) {
      Object result;
      try {
        result = (uninterruptible ? Uninterruptibles.getUninterruptibly(task, maxWait.toNanos(), TimeUnit.NANOSECONDS) : task.get(maxWait.toNanos(),
                TimeUnit.NANOSECONDS));
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return null;
      } catch (ExecutionException | TimeoutException e) {
        Debug.println("web browser memory report " + when + " failed: " + (e instanceof TimeoutException ? "no answer within " + maxWait.getSeconds() + " s"
                : StringUtils.substringBefore(String.valueOf(e.getCause()), "\n").trim())); // Its first line
        return null;
      }
      if (!(result instanceof Map)) {
        Debug.println("web browser memory report " + when + " failed: " + StringUtils.abbreviate(String.valueOf(result), 300));
        return null;
      }
      Map<String, Long> totals = new TreeMap<>();
      ((Map<?, ?>) result).forEach((key, value) -> {
        if (value instanceof Number) {
          totals.put(String.valueOf(key), ((Number) value).longValue());
        }
      });
      Debug.println(String.format("web browser memory report %s (%.1f s): vsize %s MB (largest free block %s MB), resident %s MB, heap allocated %s MB (%s"
              + " MB of it unclassified), JS GC heap %s MB, %s ghost windows, %s user and %s system realms", when, (System.nanoTime() - startNanos) / 1e9, mb(
              totals, "attr:vsize"), mb(totals, "attr:vsizeMaxContiguous"), mb(totals, "attr:resident"), mb(totals, "attr:heapAllocated"), mb(totals,
              "heap-unclassified"), mb(totals, "attr:JSMainRuntimeGCHeap"), totals.getOrDefault("attr:ghostWindows", -1L), totals.getOrDefault(
              "attr:JSMainRuntimeRealmsUser", -1L), totals.getOrDefault("attr:JSMainRuntimeRealmsSystem", -1L)));
      return totals;
    }
  }

  // The main process and its child processes: processor use over a second, memory and threads
  private static String processes(int mainProcessId) {
    List<WindowsUtil.ProcessInfo> processes = WindowsUtil.processTree(mainProcessId);
    if (processes.isEmpty()) {
      return "\n  its main process isn't running";
    }
    long[] processorTimes = processes.stream().mapToLong(process -> WindowsUtil.processorTime(process.id)).toArray();
    long start = System.nanoTime();
    try {
      Thread.sleep(1_000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    double elapsed = (System.nanoTime() - start) / 100.0; // In processor time's 100-nanosecond units
    StringBuilder str = new StringBuilder();
    for (int i = 0; i < processes.size(); i++) {
      int id = processes.get(i).id;
      long processorTime = WindowsUtil.processorTime(id);
      long[] space = WindowsUtil.addressSpace(id);
      str.append("\n  ").append(i == 0 ? "main process " : "process ").append(id).append(": ");
      if (processorTimes[i] >= 0 && processorTime >= 0 && elapsed >= 5e6) { // Over at least half a second (the wait above can be cut short)
        str.append(Math.round(100 * (processorTime - processorTimes[i]) / elapsed)).append("% of a processor, ");
      }
      if (space != null) {
        str.append(addressSpace(space)).append(", ");
      }
      str.append(processes.get(i).numThreads).append(" threads");
    }
    return str.toString();
  }

  // Such as "2852 of 4095 MB of address space free (largest free block 1293 MB), 457 MB private"
  private static String addressSpace(long[] space) {
    return (space[0] / MB) + " of " + (space[1] / MB) + " MB of address space free (largest free block " + (space[2] / MB) + " MB), " + (space[3] / MB)
            + " MB private";
  }

  // The requests in progress (those that started at least minNanos ago, and for the watchdog, that it didn't log in the last minute), with what their
  // threads are doing and who waits for them. The current thread's request is the one whose command the web browser didn't answer (see hung()).
  private static String requests(long minNanos, boolean isWatchdog) {
    long now = System.nanoTime();
    StringBuilder str = new StringBuilder();
    requests.forEach((thread, request) -> {
      if (now - request.startNanos < minNanos || (isWatchdog && request.lastLogNanos != 0 && now - request.lastLogNanos < SLOW_REQUEST_NANOS)) {
        return;
      }
      if (isWatchdog) {
        request.lastLogNanos = now;
      }
      str.append("\n  [").append(request.threadName).append("] ").append(TimeUnit.NANOSECONDS.toSeconds(now - request.startNanos)).append(" s in all, ")
              .append(request.phase).append(" for ").append(TimeUnit.NANOSECONDS.toSeconds(now - request.phaseNanos)).append(" s: ").append(request.url);
      if (thread == Thread.currentThread()) {
        str.append("\n      (the web browser didn't answer its command)");
      } else {
        appendStack(str, thread.getStackTrace());
      }
      if (request.requestedBy != null) {
        str.append("\n      requested by ").append(request.requestedBy);
      }
    });
    return str.length() == 0 ? (isWatchdog ? "" : " none") : str.toString();
  }

  // The stack's top (up to 6 of the program's own frames, at most 30 frames) and the first frame outside util below it (the feature that made the request,
  // such as search.download.EpisodeFinder)
  private static void appendStack(StringBuilder str, StackTraceElement[] stack) {
    int numOwnFrames = 0, i = 0;
    for (; i < stack.length && i < 30 && numOwnFrames < 6; i++) {
      str.append("\n      at ").append(stack[i]);
      if (Watchdog.isOwnCode(stack[i])) {
        numOwnFrames++;
      }
    }
    StackTraceElement caller = Watchdog.caller(stack, i);
    if (caller != null) {
      str.append("\n      ... called from ").append(caller);
    } else if (i < stack.length) {
      str.append("\n      ...");
    }
  }

  // Such as "executeScript {args=[...], script=var d = document, ...}", from the exception that Selenium added the command to
  private static String command(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause()) {
      Matcher command = COMMAND.matcher(String.valueOf(t.getMessage()));
      if (command.find()) {
        return StringUtils.abbreviate(StringUtils.removeEnd(StringUtils.stripEnd(command.group(1), null), "]"), 200);
      }
    }
    return "a command";
  }

  // Logs the crash reports that Firefox's crash reporter wrote in the web browser's profile (for it or a tab), once each
  private static void logCrashReports(Browser currBrowser) {
    File[] crashReports = (currBrowser.minidumps == null ? null : currBrowser.minidumps.listFiles((dir, name) -> name.endsWith(".extra")));
    if (crashReports == null) {
      return;
    }
    for (File crashReport : crashReports) {
      if (currBrowser.loggedCrashReports.add(crashReport.getName())) {
        Debug.println(crashReport(crashReport));
      }
    }
  }

  // The fields of a crash report (its .extra file) that tell why Firefox crashed
  static String crashReport(File crashReport) {
    StringBuilder str = new StringBuilder("web browser crash report ").append(StringUtils.removeEnd(crashReport.getPath(), ".extra")).append(".dmp:");
    try {
      Matcher field = CRASH_REPORT_FIELD.matcher(new String(Files.readAllBytes(crashReport.toPath()), StandardCharsets.UTF_8));
      while (field.find()) {
        String name = field.group(1), value = (field.group(2) == null ? field.group(3) : field.group(2));
        str.append("\n  ").append(name).append(": ").append(StringUtils.abbreviate(value, 500));
        if (name.matches("(Available|Total).++|OOMAllocationSize") && value.matches("\\d{1,18}+") && Long.parseLong(value) >= MB) {
          str.append(" (").append(Long.parseLong(value) / MB).append(" MB)");
        }
      }
    } catch (Exception e) {
      str.append("\n  ").append(e);
    }
    return str.toString();
  }

  // Logs the requests that have been in progress for over a minute (each once a minute), with what they're waiting for
  private static void startWatchdog() {
    if (!isWatchdogStarted.compareAndSet(false, true)) {
      return;
    }
    Thread watchdog = new Thread(() -> {
      while (true) {
        try {
          Thread.sleep(15_000);
          String slowRequests = requests(SLOW_REQUEST_NANOS, true);
          if (!slowRequests.isEmpty()) {
            Debug.println("web browser requests in progress for over a minute:" + slowRequests + "\n  " + stateSupplier.get());
          }
        } catch (InterruptedException e) {
          return;
        } catch (Throwable t) { // Even an error (such as running out of memory, when the log matters most), so that the watching goes on
          try {
            Debug.print(t);
          } catch (Throwable t2) {/* Ignore */ }
        }
      }
    }, "web browser request watchdog");
    watchdog.setDaemon(true);
    try {
      watchdog.start();
    } catch (OutOfMemoryError | RuntimeException e) { // Such as when no more threads can be started, which mustn't stop the request
      isWatchdogStarted.set(false);
      Debug.print(e);
    }
  }

  // How much a memory report grew since the first one (or its size, if there's no first one)
  private static long growth(Map.Entry<String, Long> entry, Map<String, Long> first) {
    return entry.getValue() - (first == null ? 0 : first.getOrDefault(entry.getKey(), 0L));
  }

  private static String mb(Map<String, Long> totals, String key) {
    Long bytes = totals.get(key);
    return bytes == null ? "?" : String.valueOf(bytes / MB);
  }

  private WebBrowserDiagnostics() {
  }
}

package debug;

import java.awt.EventQueue;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import javax.management.ObjectName;
import util.Constant;
import util.WindowsUtil;

// For the debug log, to diagnose hangs and leaks of the program itself (see util.WebBrowserDiagnostics for its web browser's). Only in the debug build.
// - When the event thread (which runs the GUI) doesn't answer for 5 seconds, which freezes the GUI: what it's doing (its stack, again every 30 seconds while
//   it stays frozen) and how long it was frozen.
// - Workers (pool threads running the program's own code, such as a search's) that haven't moved for 2 minutes (the same stack, without waiting, being
//   blocked or using a processor in between), or that have kept a processor busy in the same part of the program for 5 minutes: what they're doing, and
//   when they move on.
// - Deadlocks: the threads, the locks they wait for, and their stacks.
// - Every 5 minutes: the JVM's memory (with its old generation after its last collection, which keeps growing with a leak), its process's memory, its threads
//   by name (which shows a thread leak), its child processes by program on Windows (which shows a process leak) and garbage collection. While the old
//   generation stays over 70% full, the classes that take the most memory (at most every 30 minutes).
// - At exit, the workers still running (such as one that the user waited for in vain).
public final class Watchdog {

  private static final long FREEZE_NANOS = TimeUnit.SECONDS.toNanos(5), FREEZE_REPEAT_NANOS = TimeUnit.SECONDS.toNanos(30);
  private static final long THREAD_CHECK_NANOS = TimeUnit.SECONDS.toNanos(30), STUCK_NANOS = TimeUnit.MINUTES.toNanos(2), BUSY_NANOS
          = TimeUnit.MINUTES.toNanos(5);
  private static final long JVM_NANOS = TimeUnit.MINUTES.toNanos(5), CLASS_HISTOGRAM_NANOS = TimeUnit.MINUTES.toNanos(30);
  private static final int MAX_FRAMES = 40;
  private static final Set<String> OWN_PACKAGES = new HashSet<>(Arrays.asList("debug", "gui", "i18n", "listener", "main", "proxy", "search", "str",
          "torrent", "util"));
  private static final AtomicLong answeredPing = new AtomicLong(-1);
  private static volatile Thread eventThread;
  private static volatile boolean isExiting; // Then the event thread can wait for the exit (in System.exit()), which isn't a freeze
  private static boolean isStarted; // Guarded by Watchdog.class
  // Guarded by the watchdog's thread
  private static final Map<Long, Place> workerPlaces = new HashMap<>();
  private static Set<Long> loggedDeadlock = Collections.emptySet();
  private static long lastClassHistogramNanos;

  // Where a worker was at a check, to tell whether it moved since
  private static final class Place {

    final String threadName;
    final StackTraceElement[] stack, ownStack; // ownStack: from its first frame in the program's own code
    final long waitedCount, blockedCount, processorNanos; // processorNanos is -1 if unknown
    long sinceNanos, ownSinceNanos, ownSinceProcessorNanos; // When it got to this place and its own code's part, and its processor time then
    boolean isStuckLogged, isBusyLogged;

    Place(ThreadInfo info, long processorNanos, long now) {
      threadName = info.getThreadName();
      stack = info.getStackTrace();
      int i = 0;
      while (i < stack.length && !isOwnCode(stack[i])) {
        i++;
      }
      ownStack = Arrays.copyOfRange(stack, i, stack.length);
      waitedCount = info.getWaitedCount();
      blockedCount = info.getBlockedCount();
      this.processorNanos = processorNanos;
      sinceNanos = ownSinceNanos = now;
      ownSinceProcessorNanos = processorNanos;
    }

    // Whether the worker hasn't moved since the last place: the same stack, and it didn't wait, get blocked or use a processor in between
    boolean isSame(Place last) {
      return Arrays.equals(stack, last.stack) && waitedCount == last.waitedCount && blockedCount == last.blockedCount && processorNanos
              == last.processorNanos;
    }
  }

  public static synchronized void start() {
    if (!Debug.DEBUG || isStarted) {
      return;
    }
    isStarted = true;
    Thread watchdog = new Thread(Watchdog::watch, "debug watchdog");
    watchdog.setDaemon(true);
    watchdog.start();
  }

  // At exit, before the program stops its workers: the workers still running, such as one that the user waited for in vain
  public static void exiting() {
    if (!Debug.DEBUG) {
      return;
    }
    isExiting = true;
    try {
      StringBuilder str = new StringBuilder();
      for (ThreadInfo info : ManagementFactory.getThreadMXBean().dumpAllThreads(false, false)) {
        if (info != null && isWorker(info.getStackTrace())) {
          appendThread(str, info);
        }
      }
      Debug.println("exiting" + (str.length() == 0 ? " with no workers running" : ", workers still running:" + str));
    } catch (Throwable t) { // Even an error (such as running out of memory), which would end the shutdown hook before it saves the settings and playlist
      try {
        Debug.print(t);
      } catch (Throwable t2) {/* Ignore */ }
    }
  }

  // Whether the frame is in the program's own code
  public static boolean isOwnCode(StackTraceElement frame) {
    String className = frame.getClassName();
    int dot = className.indexOf('.');
    return dot != -1 && OWN_PACKAGES.contains(className.substring(0, dot));
  }

  // The first frame in the program's own code outside util and debug, from the start of the stack down (the part of the program that called the code above
  // it, such as search.download.EpisodeFinder), or null if there's none
  public static StackTraceElement caller(StackTraceElement[] stack, int start) {
    for (int i = start; i < stack.length; i++) {
      if (isOwnCode(stack[i]) && !stack[i].getClassName().startsWith("util.") && !stack[i].getClassName().startsWith("debug.")) {
        return stack[i];
      }
    }
    return null;
  }

  private static void watch() {
    ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    long ping = -1, lastFreezeLog = -1, lastThreadCheck = System.nanoTime(), lastJvmLog = lastThreadCheck - JVM_NANOS;
    lastClassHistogramNanos = lastThreadCheck - CLASS_HISTOGRAM_NANOS;
    while (true) {
      try {
        Thread.sleep(1_000);
        long now = System.nanoTime();
        if (isExiting) { // No more freeze checks
          lastFreezeLog = -1;
        } else if (ping == -1 || answeredPing.get() == ping) {
          if (lastFreezeLog != -1) {
            Debug.println(String.format("the event thread answered again after %.1f s", (now - ping) / 1e9));
            lastFreezeLog = -1;
          }
          long newPing = ping = now;
          EventQueue.invokeLater(() -> {
            eventThread = Thread.currentThread();
            answeredPing.set(newPing);
          });
        } else if (now - ping >= FREEZE_NANOS && (lastFreezeLog == -1 || now - lastFreezeLog >= FREEZE_REPEAT_NANOS)) {
          lastFreezeLog = now;
          StringBuilder str = new StringBuilder(String.format("the event thread hasn't answered for %.1f s (the GUI is frozen)", (now - ping) / 1e9));
          Thread thread = eventThread();
          if (thread != null) {
            str.append(", it's ").append(thread.getState()).append(':');
            appendStack(str, thread.getStackTrace());
          }
          Debug.println(str);
        }

        if (now - lastThreadCheck >= THREAD_CHECK_NANOS) {
          lastThreadCheck = now;
          checkThreads(threads, now);
        }

        if (now - lastJvmLog >= JVM_NANOS) {
          lastJvmLog = now;
          logJvm(threads, now);
        }
      } catch (InterruptedException e) {
        return;
      } catch (Throwable t) { // Even an error (such as running out of memory, when the log matters most), so that the watching goes on
        try {
          Debug.print(t);
        } catch (Throwable t2) {/* Ignore */ }
      }
    }
  }

  // The event thread that the last answered ping ran on, or if that one ended (AWT ends it while the program has no windows), the one that replaced it
  private static Thread eventThread() {
    Thread thread = eventThread;
    if (thread != null && thread.isAlive()) {
      return thread;
    }
    return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().startsWith("AWT-EventQueue-")).findFirst().orElse(thread);
  }

  // Logs new deadlocks, and workers that got stuck, kept a processor busy in the same part of the program, or moved on after either
  private static void checkThreads(ThreadMXBean threads, long now) {
    long[] deadlocked = (threads.isSynchronizerUsageSupported() ? threads.findDeadlockedThreads() : threads.findMonitorDeadlockedThreads());
    Set<Long> deadlock = (deadlocked == null ? Collections.emptySet() : LongStream.of(deadlocked).boxed().collect(Collectors.toSet()));
    if (!deadlock.isEmpty() && !deadlock.equals(loggedDeadlock)) {
      StringBuilder str = new StringBuilder("deadlock between ").append(deadlock.size()).append(" threads:");
      for (ThreadInfo info : threads.getThreadInfo(deadlocked, Integer.MAX_VALUE)) {
        if (info != null) {
          appendThread(str, info);
        }
      }
      Debug.println(str);
    }
    loggedDeadlock = deadlock;

    Map<Long, Place> places = new HashMap<>();
    Set<Long> processWaiters = new HashSet<>();
    boolean isProcessorTimeKnown = threads.isThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled();
    for (ThreadInfo info : threads.dumpAllThreads(false, false)) {
      if (info == null || !isWorker(info.getStackTrace())) {
        continue;
      }
      if (isWaitingForProcess(info.getStackTrace())) {
        processWaiters.add(info.getThreadId());
        continue;
      }
      long id = info.getThreadId();
      Place place = new Place(info, isProcessorTimeKnown ? threads.getThreadCpuTime(id) : -1, now), last = workerPlaces.get(id);
      if (last != null) {
        if (place.isSame(last)) {
          place.sinceNanos = last.sinceNanos;
          place.isStuckLogged = last.isStuckLogged;
        } else if (last.isStuckLogged) {
          Debug.println(String.format("worker [%s] moved on after %.1f min", last.threadName, (now - last.sinceNanos) / 6e10));
        }
        if (Arrays.equals(place.ownStack, last.ownStack)) {
          place.ownSinceNanos = last.ownSinceNanos;
          place.ownSinceProcessorNanos = last.ownSinceProcessorNanos;
          place.isBusyLogged = last.isBusyLogged;
        } else if (last.isBusyLogged) {
          Debug.println(String.format("worker [%s] left the part of the program where it was busy after %.1f min", last.threadName, (now
                  - last.ownSinceNanos) / 6e10));
        }
      }
      places.put(id, place);

      if (!place.isStuckLogged && now - place.sinceNanos >= STUCK_NANOS) {
        place.isStuckLogged = true;
        StringBuilder str = new StringBuilder(String.format("worker [%s] hasn't moved for %.1f min:", place.threadName, (now - place.sinceNanos) / 6e10));
        appendThread(str, info);
        Debug.println(str);
      }
      long busyNanos = now - place.ownSinceNanos, processorNanos = place.processorNanos - place.ownSinceProcessorNanos;
      if (!place.isBusyLogged && busyNanos >= BUSY_NANOS && place.ownSinceProcessorNanos >= 0 && processorNanos >= busyNanos / 2) {
        place.isBusyLogged = true;
        StringBuilder str = new StringBuilder(String.format("worker [%s] has kept %d%% of a processor busy for %.1f min in the same part of the program:",
                place.threadName, Math.round(100.0 * processorNanos / busyNanos), busyNanos / 6e10));
        appendThread(str, info);
        Debug.println(str);
      }
    }
    workerPlaces.forEach((id, last) -> {
      if ((last.isStuckLogged || last.isBusyLogged) && !places.containsKey(id)) {
        Debug.println(String.format("worker [%s] %s after %.1f min in the part of the program where it was %s", last.threadName, processWaiters.contains(id)
                ? "moved on to wait for another program" : "finished its task", (now - last.ownSinceNanos) / 6e10, last.isStuckLogged ? "stuck" : "busy"));
      }
    });
    workerPlaces.clear();
    workerPlaces.putAll(places);
  }

  // Logs the JVM's memory, threads, child processes and garbage collection, and while its old generation is over 70% full, the classes that take the most
  // memory
  private static void logJvm(ThreadMXBean threads, long now) {
    MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage(), nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage();
    StringBuilder str = new StringBuilder(String.format("JVM memory: heap %d MB used of %d MB (at most %d MB)", heap.getUsed() >> 20, heap.getCommitted()
            >> 20, heap.getMax() >> 20));
    boolean isOldGenerationFull = false;
    for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
      MemoryUsage afterCollection = pool.getCollectionUsage();
      if (pool.getType() != MemoryType.HEAP || afterCollection == null || !(pool.getName().contains("Old") || pool.getName().contains("Tenured"))) {
        continue;
      }
      long max = (afterCollection.getMax() > 0 ? afterCollection.getMax() : heap.getMax());
      str.append(String.format(", old generation %d MB after its last collection (at most %d MB)", afterCollection.getUsed() >> 20, max >> 20));
      isOldGenerationFull = (max > 0 && afterCollection.getUsed() > 0.7 * max);
      break;
    }
    str.append(", non-heap ").append(nonHeap.getUsed() >> 20).append(" MB; process ").append(processMemory());
    long numCollections = 0, collectionMs = 0;
    for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
      numCollections += Math.max(0, collector.getCollectionCount());
      collectionMs += Math.max(0, collector.getCollectionTime());
    }
    str.append(String.format("; %d garbage collections, %.1f s in all", numCollections, collectionMs / 1000.0));

    // Thread names with their numbers taken out, such as "pool-#-thread-#" (but not "Java2D Disposer")
    List<String> names = Arrays.stream(threads.getThreadInfo(threads.getAllThreadIds())).filter(info -> info != null).map(info -> info.getThreadName()
            .replaceAll("(?<![A-Za-z])\\d++(?![A-Za-z])", "#")).collect(Collectors.toList());
    str.append("\n  ").append(names.size()).append(" threads (").append(mostCommon(names, 8)).append(')');
    if (Constant.WINDOWS) {
      try {
        List<WindowsUtil.ProcessInfo> processes = WindowsUtil.processTree(processId());
        str.append("; child processes: ").append(processes.size() <= 1 ? "none" : mostCommon(processes.subList(1, processes.size()).stream().map(
                process -> process.name).collect(Collectors.toList()), 20));
      } catch (RuntimeException | LinkageError e) {
        str.append("; child processes unknown: ").append(e);
      }
    }
    Debug.println(str);

    if (isOldGenerationFull && now - lastClassHistogramNanos >= CLASS_HISTOGRAM_NANOS) {
      lastClassHistogramNanos = now;
      Debug.println("JVM memory is low, the classes that take the most (after a full garbage collection):\n" + classHistogram(25));
    }
  }

  // Such as "1200 of 2048 MB of address space free (largest free block 300 MB), 600 MB private" for a 32-bit JVM on Windows, otherwise its committed memory
  private static String processMemory() {
    if (Constant.WINDOWS) {
      try {
        long[] space = WindowsUtil.addressSpace(processId()); // Only for a 32-bit process
        if (space != null) {
          return (space[0] >> 20) + " of " + (space[1] >> 20) + " MB of address space free (largest free block " + (space[2] >> 20) + " MB), "
                  + (space[3] >> 20) + " MB private";
        }
      } catch (RuntimeException | LinkageError e) {
        return "memory unknown: " + e;
      }
    }
    try { // The JDK's own com.sun.management.OperatingSystemMXBean's attribute, read by name: with Java 8, Eclipse makes a reference to it an error
      Object committed = ManagementFactory.getPlatformMBeanServer().getAttribute(new ObjectName(ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME),
              "CommittedVirtualMemorySize");
      if (committed instanceof Number) {
        return (((Number) committed).longValue() >> 20) + " MB committed";
      }
    } catch (Exception e) { // Not a JDK with it
    }
    return "memory unknown";
  }

  // The JVM's process ID, or -1 if unknown
  private static int processId() {
    String name = ManagementFactory.getRuntimeMXBean().getName(); // Such as "1234@hostname"
    try {
      return Integer.parseInt(name.substring(0, Math.max(0, name.indexOf('@'))));
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  // The most common values with their counts, such as "pool-#-thread-# 25, AWT-EventQueue-# 1"
  private static String mostCommon(List<String> values, int maxNumValues) {
    Map<String, Long> counts = values.stream().collect(Collectors.groupingBy(Function.identity(), TreeMap::new, Collectors.counting()));
    String str = counts.entrySet().stream().sorted((entry1, entry2) -> Long.compare(entry2.getValue(), entry1.getValue())).limit(maxNumValues).map(entry
            -> entry.getKey() + ' ' + entry.getValue()).collect(Collectors.joining(", "));
    return counts.size() > maxNumValues ? str + ", ..." : str;
  }

  // The classes whose live objects take the most heap (it collects the garbage first), as the JDK's GC.class_histogram diagnostic command shows them
  static String classHistogram(int maxNumClasses) {
    if (!Debug.DEBUG) { // A full garbage collection pauses the program
      return "";
    }
    try {
      Object histogram = ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
              new Object[]{new String[0]}, new String[]{String[].class.getName()});
      String[] lines = String.valueOf(histogram).trim().split("\\R");
      StringBuilder str = new StringBuilder();
      for (int i = 0; i < lines.length && i < maxNumClasses + 2; i++) { // With the header and its underline
        str.append(i == 0 ? "  " : "\n  ").append(lines[i]);
      }
      if (lines.length > maxNumClasses + 2) {
        str.append("\n  ...\n  ").append(lines[lines.length - 1]); // The total
      }
      return str.toString();
    } catch (Exception e) {
      return "  " + e;
    }
  }

  // Whether the thread runs a thread pool's task (such as a search's) in the program's own code
  private static boolean isWorker(StackTraceElement[] stack) {
    boolean isOwnCode = false;
    for (StackTraceElement frame : stack) {
      if (isOwnCode(frame)) {
        isOwnCode = true;
      } else if (isOwnCode && ((frame.getClassName().equals("java.util.concurrent.ThreadPoolExecutor") && frame.getMethodName().equals("runWorker"))
              || frame.getClassName().equals("java.util.concurrent.ForkJoinWorkerThread"))) {
        return true;
      }
    }
    return false;
  }

  // Whether the thread waits for another program (another process) to write or exit, such as a media player that plays a video, which takes as long as it
  // takes
  private static boolean isWaitingForProcess(StackTraceElement[] stack) {
    int i = 0;
    while (i < stack.length && stack[i].getClassName().equals("java.lang.Object")) { // Object.wait(), in which Process.waitFor() waits on Linux and macOS
      i++;
    }
    if (i == stack.length) {
      return false;
    }
    String className = stack[i].getClassName();
    return className.equals("java.io.FileInputStream") || className.equals("java.lang.ProcessImpl") || className.equals("java.lang.UNIXProcess")
            || className.equals("java.lang.ProcessHandleImpl");
  }

  // Such as "[pool-2-thread-1] WAITING on java.util.concurrent.locks.ReentrantLock$NonfairSync@1f owned by [pool-2-thread-3]" and its stack
  private static void appendThread(StringBuilder str, ThreadInfo info) {
    str.append("\n  [").append(info.getThreadName()).append("] ").append(info.getThreadState());
    if (info.getLockName() != null) {
      str.append(" on ").append(info.getLockName());
    }
    if (info.getLockOwnerName() != null) {
      str.append(" owned by [").append(info.getLockOwnerName()).append(']');
    }
    if (info.isInNative()) {
      str.append(" (in native code)");
    }
    appendStack(str, info.getStackTrace());
  }

  private static void appendStack(StringBuilder str, StackTraceElement[] stack) {
    for (int i = 0; i < stack.length && i < MAX_FRAMES; i++) {
      str.append("\n      at ").append(stack[i]);
    }
    if (stack.length > MAX_FRAMES) {
      str.append("\n      ...");
    }
  }

  private Watchdog() {
  }
}

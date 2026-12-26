package debug;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class Debug {

  public static final boolean DEBUG = true;
  // At this size (about, in characters), the log file becomes the old log file, replacing the one before, and a new log file starts
  private static final long MAX_LOG_SIZE = 10_000_000L;
  private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
  private static final String NEWLINE = System.lineSeparator();
  private static File logFile, oldLogFile;
  private static Writer log;
  private static long logSize, maxLogSize = MAX_LOG_SIZE;
  private static boolean isLineStart = true;
  private static Thread lineThread; // The thread whose text started the log file's last line

  // From now on, the debug output also goes to the log file, after what earlier runs wrote, each line starting with its time and thread. Only the program
  // itself starts the log, so that other programs that use its classes don't write to it.
  public static synchronized void startLog(File file, File oldFile) {
    if (!DEBUG || log != null) {
      return;
    }
    logFile = file;
    oldLogFile = oldFile;
    openLog();
  }

  public static void print(Object obj) {
    if (DEBUG) {
      String str = String.valueOf(obj);
      System.out.print(str);
      log(str, false);
    }
  }

  public static void println(Object obj) {
    if (DEBUG) {
      String str = String.valueOf(obj);
      System.out.println(str);
      log(str + NEWLINE, false);
    }
  }

  public static void print(Throwable t) {
    if (DEBUG) {
      Writer writer = new StringWriter();
      t.printStackTrace(new PrintWriter(writer));
      System.out.println("\n" + writer);
      log(writer.toString(), true);
    }
  }

  // Adds the text to the log file, if it's started. A line starts with its time and the thread whose text starts it. An entry (such as a stack trace), and
  // another thread's text, start on a new line, while a thread's text without one (from print()) goes on with its next text, as on the console.
  private static synchronized void log(String text, boolean isEntry) {
    if (log == null || text.isEmpty()) {
      return;
    }
    Thread thread = Thread.currentThread();
    StringBuilder str = new StringBuilder(text.length() + 64);
    if (!isLineStart && (isEntry || thread != lineThread)) {
      str.append(NEWLINE);
      isLineStart = true;
    }
    if (isLineStart) {
      str.append(LocalDateTime.now().format(LOG_TIME)).append(" [").append(thread.getName()).append("] ");
      lineThread = thread;
    }
    str.append(text);
    try {
      log.write(str.toString());
      log.flush(); // So that the log has everything even if the program is stopped or freezes
    } catch (IOException e) {
      closeLog();
      System.out.println("\nthe debug log stopped: " + e);
      return;
    }
    logSize += str.length();
    isLineStart = text.endsWith("\n");
    if (isLineStart && logSize >= maxLogSize) {
      closeLog();
      openLog();
    }
  }

  // Opens the log file to add to it, after making it the old log file if it's too big
  private static void openLog() {
    try {
      long size = logFile.length();
      if (size >= maxLogSize) {
        try {
          Files.move(logFile.toPath(), oldLogFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
          size = 0;
          maxLogSize = MAX_LOG_SIZE;
        } catch (IOException e) { // Such as while another program has it open, so it's tried again later
          maxLogSize = size + MAX_LOG_SIZE / 10;
        }
      }
      log = new OutputStreamWriter(new FileOutputStream(logFile, true), StandardCharsets.UTF_8);
      logSize = size;
      isLineStart = true;
    } catch (IOException e) {
      log = null;
      System.out.println("\nthe debug log couldn't start: " + e);
    }
  }

  private static void closeLog() {
    try {
      log.close();
    } catch (IOException e) { // Ignore
    }
    log = null;
  }

  private Debug() {
  }
}

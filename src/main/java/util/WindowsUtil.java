package util;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.Structure.FieldOrder;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Kernel32Util;
import com.sun.jna.platform.win32.KnownFolders;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.Shell32;
import com.sun.jna.platform.win32.Shell32Util;
import com.sun.jna.platform.win32.ShellAPI.SHELLEXECUTEINFO;
import com.sun.jna.platform.win32.ShlObj;
import com.sun.jna.platform.win32.Tlhelp32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.Win32Exception;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import debug.Debug;
import java.awt.AWTException;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.prefs.Preferences;
import java.util.regex.Pattern;

public class WindowsUtil {

  private static final String NOTIFY_ICON_SETTINGS = "Control Panel\\NotifyIconSettings";
  private static final AtomicBoolean isTrayIconPromotionStarted = new AtomicBoolean();

  public static void addMicrosoftRegistryEntry(String path, String type, String name, String val) {
    try {
      (new ProcessBuilder("reg", "add", "HKCU\\Software\\Microsoft\\" + path, "/v", name, "/t", "REG_" + type, "/d", val, "/f")).start().waitFor();
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }
  }

  public static void runJavaAsAdmin(List<String> javaArgs) throws Exception {
    List<String> cmd = new ArrayList<String>(2 + javaArgs.size());
    Collections.addAll(cmd, Constant.JAVA, Constant.JAR_OPTION);
    cmd.addAll(javaArgs);
    if (!Constant.WINDOWS_VISTA_AND_HIGHER) {
      (new ProcessBuilder(cmd)).start();
      return;
    }

    String adminPermissionsTesterProgram = Constant.PROGRAM_DIR + "adminPermissionsTester" + Constant.EXE;
    addMicrosoftRegistryEntry("Windows NT\\CurrentVersion\\AppCompatFlags\\Layers", "SZ", adminPermissionsTesterProgram, "RUNASADMIN");
    try {
      if ((new ProcessBuilder(adminPermissionsTesterProgram)).start().waitFor() == 0) {
        (new ProcessBuilder(cmd)).start();
        return;
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    }

    SHELLEXECUTEINFO shellExecuteInfo = new SHELLEXECUTEINFO();
    shellExecuteInfo.lpVerb = "runas";
    shellExecuteInfo.lpFile = '"' + cmd.get(0) + "w\"";
    StringBuilder params = new StringBuilder(512);
    for (int i = 1, j = cmd.size(); i < j; i++) {
      params.append(" \"").append(cmd.get(i)).append('"');
    }
    shellExecuteInfo.lpParameters = params.toString().trim();
    if (!Shell32.INSTANCE.ShellExecuteEx(shellExecuteInfo)) {
      throw new Exception(Kernel32Util.getLastErrorMessage());
    }
  }

  public static boolean isProcessRunning(String process) {
    BufferedReader br = null;
    try {
      br = new BufferedReader(new InputStreamReader((new ProcessBuilder("tasklist")).start().getInputStream(), Constant.UTF8));
      String line, processName = process + Constant.EXE;
      while ((line = br.readLine()) != null) {
        if (line.startsWith(processName)) {
          return true;
        }
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
    } finally {
      IO.close(br);
    }
    return false;
  }

  // VidMasta no longer comes with PeerBlock: its downloader filters IPs itself, and PeerBlock's driver can crash Windows. This removes the copies of PeerBlock
  // that older versions extracted to the app folder, with their files and the setting that ran them as administrator, unless a PeerBlock is running (possibly
  // the user's own one).
  public static void removePeerBlock() {
    File[] peerBlocks = Arrays.stream(IO.listFiles(Constant.APP_DIR)).filter(file -> file.isDirectory() && file.getName().matches(
            "peerblock(_((xp)|(vista))(_64)?+)?+")).toArray(File[]::new);
    if (peerBlocks.length == 0 || isProcessRunning("peerblock")) {
      return;
    }
    for (File peerBlock : peerBlocks) {
      try {
        String layers = "Software\\Microsoft\\Windows NT\\CurrentVersion\\AppCompatFlags\\Layers", program = Constant.APP_DIR + peerBlock.getName()
                + Constant.FILE_SEPARATOR + "peerblock" + Constant.EXE;
        if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, layers, program)) {
          Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, layers, program);
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
      IO.fileOp(peerBlock, IO.RM_DIR);
    }
    Arrays.stream(IO.listFiles(Constant.APP_DIR)).filter(file -> file.isFile() && file.getName().matches("peerblock((Running)|(Exit)|(Conf[\\d\\.]++))"))
            .forEach(file -> IO.fileOp(file, IO.RM_FILE));
  }

  public static boolean closeWindow(String className, String windowName) {
    HWND hwnd = User32.INSTANCE.FindWindow(className, windowName);
    if (hwnd != null) {
      User32.INSTANCE.PostMessage(hwnd, WinUser.WM_QUIT, null, null);
      return true;
    }
    return false;
  }

  // The ID of a process that this JVM started: Process.pid() in Java 9 and later, or from the process's handle in Java 8
  public static int processId(Process process) throws Exception {
    try {
      return ((Long) Process.class.getMethod("pid").invoke(process)).intValue();
    } catch (NoSuchMethodException e) {
      Field handle = process.getClass().getDeclaredField("handle");
      handle.setAccessible(true);
      return Kernel32.INSTANCE.GetProcessId(new HANDLE(Pointer.createConstant(handle.getLong(process))));
    }
  }

  // Whether the process has a top-level window: a visible one if mustBeVisible, or one that can be hidden
  public static boolean hasWindow(int processId, boolean mustBeVisible) {
    AtomicBoolean hasWindow = new AtomicBoolean();
    User32.INSTANCE.EnumWindows((hwnd, data) -> {
      IntByReference windowProcessId = new IntByReference();
      User32.INSTANCE.GetWindowThreadProcessId(hwnd, windowProcessId);
      if (windowProcessId.getValue() == processId && (!mustBeVisible || User32.INSTANCE.IsWindowVisible(hwnd))) {
        hasWindow.set(true);
        return false; // Stops the enumeration
      }
      return true;
    }, null);
    return hasWindow.get();
  }

  // Values of Windows' accessibility interface (MSAA), which screen readers use. IAccessible's methods are numbered by their place in its vtable, after
  // IUnknown's 3 and IDispatch's 4.
  private static final int OBJID_CLIENT = -4, VT_I4 = 3, VT_DISPATCH = 9, QUERY_INTERFACE = 0, RELEASE = 2, GET_ACC_CHILD_COUNT = 8, GET_ACC_NAME = 10,
          GET_ACC_VALUE = 11, GET_ACC_ROLE = 13, GET_ACC_STATE = 14, ACC_DO_DEFAULT_ACTION = 25, ROLE_SYSTEM_MENUBAR = 0x2, ROLE_SYSTEM_MENUPOPUP = 0xB,
          ROLE_SYSTEM_DOCUMENT = 0xF, ROLE_SYSTEM_DIALOG = 0x12, ROLE_SYSTEM_TOOLBAR = 0x16, ROLE_SYSTEM_LINK = 0x1E, ROLE_SYSTEM_TEXT = 0x2A,
          ROLE_SYSTEM_PUSHBUTTON = 0x2B, STATE_SYSTEM_UNAVAILABLE = 0x1, STATE_SYSTEM_INVISIBLE = 0x8000, MAX_NUM_ACCESSIBLES = 10_000,
          MAX_ACCESSIBLE_DEPTH = 256;

  // The values that load JNA's native library when they're set, so they aren't WindowsUtil's own: loading WindowsUtil mustn't need that library, because its
  // methods that don't use it (such as addTrayIcon) must still work when it can't be loaded.
  private static class Msaa {

    static final GUID IID_IACCESSIBLE = new GUID("{618736E0-3C3D-11CF-810C-00AA00389B71}");
    static final int VARIANT_SIZE = Native.POINTER_SIZE == 8 ? 24 : 16;
  }

  private interface Oleacc extends StdCallLibrary {

    Oleacc INSTANCE = Native.load("oleacc", Oleacc.class);

    int AccessibleObjectFromWindow(HWND window, int objectId, GUID interfaceId, PointerByReference object);

    int AccessibleChildren(Pointer container, int start, int numChildren, Pointer children, IntByReference numObtained);
  }

  private interface OleAut32 extends StdCallLibrary {

    OleAut32 INSTANCE = Native.load("oleaut32", OleAut32.class);

    int VariantClear(Pointer variant);

    void SysFreeString(Pointer string);
  }

  // A VARIANT holding CHILDID_SELF (0), passed by value to IAccessible's methods to mean the object itself rather than one of its simple children. Its union
  // is two pointers wide (8 bytes in a 32-bit process, 16 in a 64-bit one), as a VARIANT's is.
  @FieldOrder({"vt", "reserved1", "reserved2", "reserved3", "value", "value2"})
  public static class ChildIdSelf extends Structure implements Structure.ByValue {

    public short vt = VT_I4, reserved1, reserved2, reserved3;
    public Pointer value, value2;
  }

  // Presses the first enabled button or link whose name buttonName matches, on a page whose URL pageUrl matches, in a visible window of the web browser
  // (Firefox) started from webBrowserExe, or in its window in VidMasta's window (see EmbeddedWebBrowser). It's pressed the way screen readers press buttons:
  // the web browser clicks it itself, so the user's mouse pointer and keyboard aren't used and the window doesn't have to be in front. Returns whether it
  // pressed one.
  public static boolean pressWebPageButton(File webBrowserExe, Pattern pageUrl, Pattern buttonName) {
    return pressWebPageButton(webBrowserExe, pageUrl, null, buttonName);
  }

  // Closes a popup on a page whose URL pageUrl matches, in a visible window of the web browser (Firefox) started from webBrowserExe: a dialog whose name, or
  // the name of something in it (such as its text or one of its buttons), popup matches. It presses the dialog's first enabled button or link whose name
  // closeButton matches, as pressWebPageButton presses buttons. Returns whether it pressed one.
  public static boolean closeWebPagePopup(File webBrowserExe, Pattern pageUrl, Pattern popup, Pattern closeButton) {
    return pressWebPageButton(webBrowserExe, pageUrl, popup, closeButton);
  }

  // Presses the button, but only in a dialog that popup matches, unless it's null (see closeWebPagePopup)
  private static boolean pressWebPageButton(File webBrowserExe, Pattern pageUrl, Pattern popup, Pattern buttonName) {
    List<HWND> windows = new ArrayList<>(1);
    char[] className = new char[64];
    User32.INSTANCE.EnumWindows((window, data) -> {
      if (User32.INSTANCE.IsWindowVisible(window) && User32.INSTANCE.GetClassName(window, className, className.length) > 0 && Native.toString(className)
              .equals("MozillaWindowClass") && isSameFile(webBrowserExe, processExe(window))) {
        windows.add(window);
      }
      return true;
    }, null);
    // A child window, which is visible once the web browser has shown it, whether VidMasta's window is (such as when it's in the system tray)
    HWND embeddedWindow = EmbeddedWebBrowser.window();
    if (embeddedWindow != null && (User32.INSTANCE.GetWindowLong(embeddedWindow, WinUser.GWL_STYLE) & WinUser.WS_VISIBLE) != 0 && isSameFile(webBrowserExe,
            processExe(embeddedWindow))) {
      windows.add(embeddedWindow);
    }
    if (windows.isEmpty()) {
      return false;
    }

    boolean isComInitialized = COMUtils.SUCCEEDED(Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED)); // Its calls then need no message loop
    try {
      ChildIdSelf self = new ChildIdSelf();
      for (HWND window : windows) {
        PointerByReference root = new PointerByReference();
        if (Oleacc.INSTANCE.AccessibleObjectFromWindow(window, OBJID_CLIENT, Msaa.IID_IACCESSIBLE, root) != 0 || root.getValue() == null) {
          continue;
        }
        try {
          if (pressWebPageButton(root.getValue(), false, pageUrl, popup, buttonName, self, 0, new int[]{MAX_NUM_ACCESSIBLES})) {
            return true;
          }
        } finally {
          callMethod(root.getValue(), RELEASE);
        }
      }
      return false;
    } finally {
      if (isComInitialized) {
        Ole32.INSTANCE.CoUninitialize();
      }
    }
  }

  // Searches the accessible and its descendants (at most numLeft[0] of them) for the button, but only inside documents whose URLs pageUrl matches (including
  // their frames), and, unless popup is null, only inside dialogs that popup matches. isOnPage says whether the accessible is inside such a document.
  private static boolean pressWebPageButton(Pointer accessible, boolean isOnPage, Pattern pageUrl, Pattern popup, Pattern buttonName, ChildIdSelf self,
          int depth, int[] numLeft) {
    if (--numLeft[0] < 0 || depth > MAX_ACCESSIBLE_DEPTH) {
      return false;
    }
    int role = accessibleNumber(accessible, GET_ACC_ROLE, self);
    if (!isOnPage) {
      if (role == ROLE_SYSTEM_TOOLBAR || role == ROLE_SYSTEM_MENUBAR || role == ROLE_SYSTEM_MENUPOPUP) {
        return false; // The web browser's own toolbars and menus (most of its window's accessibles), which hold no pages
      }
      if (role == ROLE_SYSTEM_DOCUMENT) {
        if (!pageUrl.matcher(accessibleString(accessible, GET_ACC_VALUE, self)).matches()) {
          return false; // Another page, such as one in another tab (a document's value is its URL)
        }
        isOnPage = true;
      }
    }
    if (isOnPage) {
      if (popup != null) {
        if (role == ROLE_SYSTEM_DIALOG && hasName(accessible, popup, self, depth, numLeft)) {
          popup = null; // Its buttons are the popup's
        }
      } else if (role == ROLE_SYSTEM_PUSHBUTTON || role == ROLE_SYSTEM_LINK) {
        String name = accessibleString(accessible, GET_ACC_NAME, self).trim();
        if (!name.isEmpty() && buttonName.matcher(name).matches() && (accessibleNumber(accessible, GET_ACC_STATE, self) & (STATE_SYSTEM_UNAVAILABLE
                | STATE_SYSTEM_INVISIBLE)) == 0) {
          return callMethod(accessible, ACC_DO_DEFAULT_ACTION, self) == 0;
        }
      }
      // What's in a button, a link or a text (a piece of text or a text field) is its text, so it holds no buttons or dialogs: skipping it saves asking the
      // web browser about each part of a big page. Static text isn't skipped, as labels have its role, and a label can hold a button.
      if (role == ROLE_SYSTEM_PUSHBUTTON || role == ROLE_SYSTEM_LINK || role == ROLE_SYSTEM_TEXT) {
        return false;
      }
    }

    List<Pointer> children = accessibleChildren(accessible);
    try {
      for (Pointer child : children) {
        if (pressWebPageButton(child, isOnPage, pageUrl, popup, buttonName, self, depth + 1, numLeft)) {
          return true;
        }
      }
      return false;
    } finally {
      children.forEach(child -> callMethod(child, RELEASE));
    }
  }

  // Whether name matches the name of the accessible or of one of its descendants (at most numLeft[0] of them)
  private static boolean hasName(Pointer accessible, Pattern name, ChildIdSelf self, int depth, int[] numLeft) {
    if (name.matcher(accessibleString(accessible, GET_ACC_NAME, self).trim()).matches()) {
      return true;
    }
    List<Pointer> children = accessibleChildren(accessible);
    try {
      for (Pointer child : children) {
        if (--numLeft[0] < 0 || depth >= MAX_ACCESSIBLE_DEPTH) {
          return false;
        }
        if (hasName(child, name, self, depth + 1, numLeft)) {
          return true;
        }
      }
      return false;
    } finally {
      children.forEach(child -> callMethod(child, RELEASE));
    }
  }

  // The free and the whole address space of a 32-bit process, its largest free block and its committed private memory (what it allocated itself), in bytes,
  // or null for a 64-bit process or if unknown. A 32-bit process runs out of memory once its 2 to 4 GB of address space is used up, however much memory the
  // computer has free.
  public static long[] addressSpace(int processId) {
    HANDLE process = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_QUERY_INFORMATION, false, processId);
    if (process == null) {
      return null;
    }
    try {
      IntByReference isWow64 = new IntByReference();
      if (!Kernel32.INSTANCE.IsWow64Process(process, isWow64)) {
        return null;
      }
      if (isWow64.getValue() == 0) { // A 64-bit process, unless Windows is 32-bit
        IntByReference isThisWow64 = new IntByReference();
        if (Native.POINTER_SIZE == 8 || !Kernel32.INSTANCE.IsWow64Process(Kernel32.INSTANCE.GetCurrentProcess(), isThisWow64)
                || isThisWow64.getValue() != 0) {
          return null;
        }
      }
      // The process's regions, up to the end of its address space (where Windows stops answering for a 32-bit process queried by a 32-bit one) or 4 GB
      long limit = 1L << 32, mask = (Native.POINTER_SIZE == 4 ? 0xFFFFFFFFL : -1L), address = 0, free = 0, total = 0, largestFree = 0, privateMemory = 0;
      WinNT.MEMORY_BASIC_INFORMATION info = new WinNT.MEMORY_BASIC_INFORMATION();
      BaseTSD.SIZE_T infoSize = new BaseTSD.SIZE_T(info.size());
      while (address < limit && Kernel32.INSTANCE.VirtualQueryEx(process, new Pointer(address), info, infoSize).longValue() != 0) {
        long base = Pointer.nativeValue(info.baseAddress) & mask, size = info.regionSize.longValue();
        if (size <= 0 || base + size <= address) {
          break;
        }
        long end = Math.min(base + size, limit);
        if (info.state.intValue() == WinNT.MEM_FREE) {
          free += end - base;
          largestFree = Math.max(largestFree, end - base);
        } else if (info.state.intValue() == WinNT.MEM_COMMIT && info.type.intValue() == WinNT.MEM_PRIVATE) {
          privateMemory += end - base;
        }
        total += end - base;
        address = base + size;
      }
      return total == 0 ? null : new long[]{free, total, largestFree, privateMemory};
    } finally {
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }

  // A process that processTree() found
  public static final class ProcessInfo {

    public final int id, numThreads;
    public final String name; // Its program's file name, such as "firefox.exe"

    ProcessInfo(int id, int numThreads, String name) {
      this.id = id;
      this.numThreads = numThreads;
      this.name = name;
    }
  }

  // The process and its child processes, the process first, or an empty list if it isn't running
  public static List<ProcessInfo> processTree(int processId) {
    List<ProcessInfo> processes = new ArrayList<>(16);
    HANDLE snapshot = Kernel32.INSTANCE.CreateToolhelp32Snapshot(Tlhelp32.TH32CS_SNAPPROCESS, new WinDef.DWORD(0));
    if (snapshot == null || WinBase.INVALID_HANDLE_VALUE.equals(snapshot)) {
      return processes;
    }
    try {
      Tlhelp32.PROCESSENTRY32 entry = new Tlhelp32.PROCESSENTRY32();
      boolean isFound = false;
      for (boolean hasEntry = Kernel32.INSTANCE.Process32First(snapshot, entry); hasEntry; hasEntry = Kernel32.INSTANCE.Process32Next(snapshot, entry)) {
        int id = entry.th32ProcessID.intValue();
        if (id == processId) {
          processes.add(0, new ProcessInfo(id, entry.cntThreads.intValue(), Native.toString(entry.szExeFile)));
          isFound = true;
        } else if (entry.th32ParentProcessID.intValue() == processId) {
          processes.add(new ProcessInfo(id, entry.cntThreads.intValue(), Native.toString(entry.szExeFile)));
        }
      }
      if (!isFound) {
        processes.clear();
      }
      return processes;
    } finally {
      Kernel32.INSTANCE.CloseHandle(snapshot);
    }
  }

  // The processor time (kernel and user) that the process has used, in 100-nanosecond units, or -1 if unknown
  public static long processorTime(int processId) {
    HANDLE process = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_QUERY_INFORMATION, false, processId);
    if (process == null) {
      return -1;
    }
    try {
      WinBase.FILETIME creation = new WinBase.FILETIME(), exit = new WinBase.FILETIME(), kernel = new WinBase.FILETIME(), user = new WinBase.FILETIME();
      if (!Kernel32.INSTANCE.GetProcessTimes(process, creation, exit, kernel, user)) {
        return -1;
      }
      return ((long) kernel.dwHighDateTime << 32 | (kernel.dwLowDateTime & 0xFFFFFFFFL)) + ((long) user.dwHighDateTime << 32 | (user.dwLowDateTime
              & 0xFFFFFFFFL));
    } finally {
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }

  // The process's exit code, 259 (STILL_ACTIVE) while it runs, or null if unknown (such as once no program has the process open any more)
  public static Integer exitCode(int processId) {
    HANDLE process = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_QUERY_INFORMATION, false, processId);
    if (process == null) {
      return null;
    }
    try {
      IntByReference exitCode = new IntByReference();
      return Kernel32.INSTANCE.GetExitCodeProcess(process, exitCode) ? exitCode.getValue() : null;
    } finally {
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }

  // When the process started, in 100-nanosecond units, or -1 if unknown (such as when it isn't running). With the process's ID, this tells the process from one
  // that gets the same ID after it ended (see killProcessTree()).
  public static long processStartTime(int processId) {
    HANDLE process = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_QUERY_LIMITED_INFORMATION, false, processId);
    if (process == null) {
      return -1;
    }
    try {
      return startTime(process);
    } finally {
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }

  // Stops the process, if it's the one that started at the given time (see processStartTime()), and its child processes that run the given program (such as
  // "firefox.exe"), and waits up to 10 seconds for them to exit. Returns how many it stopped, or -1 if the process ID is another process's now, or no process's
  // that runs or that a program has open. Nothing else is stopped, even if a process ended and its ID was reused: each process is open while it's checked and
  // stopped, and Windows doesn't give the ID of an open process to another process.
  public static int killProcessTree(int processId, long startTime, String childProgram) {
    int access = WinNT.PROCESS_TERMINATE | WinNT.PROCESS_QUERY_LIMITED_INFORMATION | WinNT.SYNCHRONIZE;
    HANDLE process = Kernel32.INSTANCE.OpenProcess(access, false, processId);
    if (process == null) {
      return -1;
    }
    Map<Integer, HANDLE> children = new LinkedHashMap<>(16);
    try {
      if (startTime < 0 || startTime(process) != startTime) {
        return -1;
      }
      // While the process is open, a process whose parent's ID is its ID and that started after it is its child (the ID's earlier owners started theirs before
      // it). A child process is opened and then looked for again, in case its ID was another process's by the time it was opened.
      childProcessIds(processId, childProgram).forEach(id -> {
        HANDLE child = Kernel32.INSTANCE.OpenProcess(access, false, id);
        if (child != null) {
          children.put(id, child);
        }
      });
      List<Integer> childIds = childProcessIds(processId, childProgram);
      List<HANDLE> processes = new ArrayList<>(children.size() + 1);
      processes.add(process);
      children.forEach((id, child) -> {
        if (childIds.contains(id) && startTime(child) > startTime) {
          processes.add(child);
        }
      });
      int numStopped = 0;
      for (HANDLE stoppedProcess : processes) {
        if (Kernel32.INSTANCE.TerminateProcess(stoppedProcess, 1)) {
          numStopped++;
        }
      }
      long waitEnd = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
      for (HANDLE stoppedProcess : processes) {
        Kernel32.INSTANCE.WaitForSingleObject(stoppedProcess, (int) Math.max(0, TimeUnit.NANOSECONDS.toMillis(waitEnd - System.nanoTime())));
      }
      return numStopped;
    } finally {
      children.values().forEach(Kernel32.INSTANCE::CloseHandle);
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }

  // The IDs of the processes that run the program (such as "firefox.exe") and whose parent process's ID is the given one
  private static List<Integer> childProcessIds(int parentId, String program) {
    List<Integer> ids = new ArrayList<>(16);
    HANDLE snapshot = Kernel32.INSTANCE.CreateToolhelp32Snapshot(Tlhelp32.TH32CS_SNAPPROCESS, new WinDef.DWORD(0));
    if (snapshot == null || WinBase.INVALID_HANDLE_VALUE.equals(snapshot)) {
      return ids;
    }
    try {
      Tlhelp32.PROCESSENTRY32 entry = new Tlhelp32.PROCESSENTRY32();
      for (boolean hasEntry = Kernel32.INSTANCE.Process32First(snapshot, entry); hasEntry; hasEntry = Kernel32.INSTANCE.Process32Next(snapshot, entry)) {
        if (entry.th32ParentProcessID.intValue() == parentId && program.equalsIgnoreCase(Native.toString(entry.szExeFile))) {
          ids.add(entry.th32ProcessID.intValue());
        }
      }
      return ids;
    } finally {
      Kernel32.INSTANCE.CloseHandle(snapshot);
    }
  }

  // When the open process started (see processStartTime())
  private static long startTime(HANDLE process) {
    WinBase.FILETIME creation = new WinBase.FILETIME(), exit = new WinBase.FILETIME(), kernel = new WinBase.FILETIME(), user = new WinBase.FILETIME();
    return Kernel32.INSTANCE.GetProcessTimes(process, creation, exit, kernel, user) ? (long) creation.dwHighDateTime << 32 | (creation.dwLowDateTime
            & 0xFFFFFFFFL) : -1;
  }

  // The path of the executable of the process with the window, or "" if unknown
  static String processExe(HWND window) {
    IntByReference processId = new IntByReference();
    User32.INSTANCE.GetWindowThreadProcessId(window, processId);
    HANDLE process = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_QUERY_LIMITED_INFORMATION, false, processId.getValue());
    if (process == null) {
      return "";
    }
    try {
      return Kernel32Util.QueryFullProcessImageName(process, 0);
    } catch (Win32Exception e) {
      return "";
    } finally {
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }

  // Whether the path names the file, even by another of its names: a process's executable path has junctions, symbolic links and subst drives resolved
  static boolean isSameFile(File file, String path) {
    if (path.isEmpty()) {
      return false;
    }
    if (file.getPath().equalsIgnoreCase(path)) {
      return true;
    }
    try {
      return Files.isSameFile(file.toPath(), Paths.get(path));
    } catch (Exception e) { // Such as a file that no longer exists
      return false;
    }
  }

  // The accessible's children that are objects (as all of Firefox's are), which the caller must release
  private static List<Pointer> accessibleChildren(Pointer accessible) {
    IntByReference numChildren = new IntByReference();
    if (callMethod(accessible, GET_ACC_CHILD_COUNT, numChildren) != 0 || numChildren.getValue() <= 0) {
      return Collections.emptyList();
    }
    int maxNumChildren = Math.min(numChildren.getValue(), MAX_NUM_ACCESSIBLES);
    Memory variants = new Memory((long) maxNumChildren * Msaa.VARIANT_SIZE);
    variants.clear();
    IntByReference numObtained = new IntByReference();
    List<Pointer> children = new ArrayList<>(maxNumChildren);
    if (Oleacc.INSTANCE.AccessibleChildren(accessible, 0, maxNumChildren, variants, numObtained) < 0) {
      return children;
    }
    for (int i = 0, n = Math.min(numObtained.getValue(), maxNumChildren); i < n; i++) {
      Pointer variant = variants.share((long) i * Msaa.VARIANT_SIZE);
      Pointer object = (variant.getShort(0) == VT_DISPATCH ? variant.getPointer(8) : null);
      PointerByReference child = new PointerByReference();
      if (object != null && callMethod(object, QUERY_INTERFACE, Msaa.IID_IACCESSIBLE, child) == 0 && child.getValue() != null) {
        children.add(child.getValue());
      }
      OleAut32.INSTANCE.VariantClear(variant); // Releases its object
    }
    return children;
  }

  // An accessible's string property (its name or value), or "" if it has none
  private static String accessibleString(Pointer accessible, int method, ChildIdSelf self) {
    PointerByReference string = new PointerByReference();
    int result = callMethod(accessible, method, self, string);
    if (string.getValue() == null) {
      return "";
    }
    try {
      return result == 0 ? string.getValue().getWideString(0) : "";
    } finally {
      OleAut32.INSTANCE.SysFreeString(string.getValue());
    }
  }

  // An accessible's number property (its role or state), or -1 if it has none (or a role that is a string, which the role constants aren't)
  private static int accessibleNumber(Pointer accessible, int method, ChildIdSelf self) {
    Memory variant = new Memory(Msaa.VARIANT_SIZE);
    variant.clear();
    try {
      return callMethod(accessible, method, self, variant) == 0 && variant.getShort(0) == VT_I4 ? variant.getInt(8) : -1;
    } finally {
      OleAut32.INSTANCE.VariantClear(variant);
    }
  }

  // Calls a COM object's method by its place in the object's vtable
  private static int callMethod(Pointer object, int method, Object... args) {
    Object[] objectAndArgs = new Object[args.length + 1];
    objectAndArgs[0] = object;
    System.arraycopy(args, 0, objectAndArgs, 1, args.length);
    return Function.getFunction(object.getPointer(0).getPointer((long) method * Native.POINTER_SIZE), Function.ALT_CONVENTION).invokeInt(objectAndArgs);
  }

  // The desktop folder, wherever it is: users can move it, and OneDrive's backup moves it into OneDrive's folder
  public static String desktopDir() {
    return Shell32Util.getFolderPath(ShlObj.CSIDL_DESKTOPDIRECTORY);
  }

  public static void addTrayIcon(TrayIcon trayIcon) throws AWTException {
    SystemTray.getSystemTray().add(trayIcon);
    if (isTrayIconPromotionStarted.compareAndSet(false, true)) {
      Worker.submit(WindowsUtil::promoteTrayIcon);
    }
  }

  private static void promoteTrayIcon() throws Exception {
    // Windows 11 has no setting to always show all notification area icons. It hides a new icon in the taskbar corner overflow menu (or entirely
    // if that menu is turned off) until the icon's IsPromoted setting is 1. Windows adds the settings for an executable's first icon and uses them
    // for the executable's later icons whatever their IDs. AWT's icons belong to java.exe or javaw.exe, so all Java programs run by the same Java
    // installation share them.
    if (!Advapi32Util.registryKeyExists(WinReg.HKEY_CURRENT_USER, NOTIFY_ICON_SETTINGS)) {
      return;
    }

    String exe = Kernel32Util.QueryFullProcessImageName(Kernel32.INSTANCE.GetCurrentProcess(), 0);
    Preferences preferences = Preferences.userNodeForPackage(WindowsUtil.class);
    // Windows adds the settings just after the icon (and keeps them after the icon is removed) and applies a change to them right away. Check that
    // IsPromoted stays 1 in case Windows overwrites it while adding them.
    for (int i = 0; i < 20; i++) {
      List<String> settingsKeys = trayIconSettings(exe);
      boolean isPromoted = !settingsKeys.isEmpty();
      for (String settings : settingsKeys) {
        try {
          String promotedKey = "promotedTrayIcon" + Integer.toHexString(settings.hashCode()); // Preferences keys have at most 80 characters
          if (preferences.getBoolean(promotedKey, false)) {
            continue; // Promoted before, so keep the user's choice since then
          }
          String key = NOTIFY_ICON_SETTINGS + '\\' + settings;
          if (Integer.valueOf(1).equals(Advapi32Util.registryGetValue(WinReg.HKEY_CURRENT_USER, key, "IsPromoted"))) {
            preferences.putBoolean(promotedKey, true);
          } else {
            Advapi32Util.registrySetIntValue(WinReg.HKEY_CURRENT_USER, key, "IsPromoted", 1);
            isPromoted = false;
          }
        } catch (Exception e) {
          isPromoted = false;
          if (Debug.DEBUG) {
            Debug.print(e);
          }
        }
      }
      if (isPromoted) {
        return;
      }
      Thread.sleep(500);
    }
    isTrayIconPromotionStarted.set(false); // Try again when the icon is next added
  }

  // Returns the names of the registry keys with Windows' settings for this process's tray icons
  private static List<String> trayIconSettings(String exe) {
    List<String> settingsKeys = new ArrayList<String>(1);
    for (String settings : Advapi32Util.registryGetKeys(WinReg.HKEY_CURRENT_USER, NOTIFY_ICON_SETTINGS)) {
      String key = NOTIFY_ICON_SETTINGS + '\\' + settings;
      try {
        Object path;
        // Skip the settings of icons with a GUID instead of an ID (AWT's icons have IDs)
        if (Advapi32Util.registryGetValue(WinReg.HKEY_CURRENT_USER, key, "UID") instanceof Integer && (path = Advapi32Util.registryGetValue(
                WinReg.HKEY_CURRENT_USER, key, "ExecutablePath")) instanceof String && exe.equalsIgnoreCase(path((String) path))) {
          settingsKeys.add(settings);
        }
      } catch (Exception e) {
        if (Debug.DEBUG) {
          Debug.print(e);
        }
      }
    }
    return settingsKeys;
  }

  private static String path(String notifyIconPath) {
    // Windows writes a path in a known folder with the folder's ID, as in {6D809377-6AF0-444B-8957-A3773F02200E}\Java\jdk-21\bin\javaw.exe
    int end;
    if (!notifyIconPath.startsWith("{") || (end = notifyIconPath.indexOf('}')) == -1) {
      return notifyIconPath;
    }
    GUID folderID = new GUID(notifyIconPath.substring(0, end + 1));
    String folder = null;
    // A 32-bit process on 64-bit Windows gets the 32-bit program folders instead of the 64-bit ones, or an error
    if (folderID.equals(KnownFolders.FOLDERID_ProgramFiles) || folderID.equals(KnownFolders.FOLDERID_ProgramFilesX64)) {
      folder = System.getenv("ProgramW6432");
    } else if (folderID.equals(KnownFolders.FOLDERID_ProgramFilesCommon) || folderID.equals(KnownFolders.FOLDERID_ProgramFilesCommonX64)) {
      folder = System.getenv("CommonProgramW6432");
    }
    return (folder == null ? Shell32Util.getKnownFolderPath(folderID) : folder) + notifyIconPath.substring(end + 1);
  }

  private WindowsUtil() {
  }
}

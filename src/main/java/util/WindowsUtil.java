package util;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.Kernel32Util;
import com.sun.jna.platform.win32.KnownFolders;
import com.sun.jna.platform.win32.Shell32;
import com.sun.jna.platform.win32.Shell32Util;
import com.sun.jna.platform.win32.ShellAPI.SHELLEXECUTEINFO;
import com.sun.jna.platform.win32.ShlObj;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import debug.Debug;
import java.awt.AWTException;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.prefs.Preferences;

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

  // Whether the process has a visible top-level window
  public static boolean hasVisibleWindow(int processId) {
    AtomicBoolean hasVisibleWindow = new AtomicBoolean();
    User32.INSTANCE.EnumWindows((hwnd, data) -> {
      IntByReference windowProcessId = new IntByReference();
      User32.INSTANCE.GetWindowThreadProcessId(hwnd, windowProcessId);
      if (windowProcessId.getValue() == processId && User32.INSTANCE.IsWindowVisible(hwnd)) {
        hasVisibleWindow.set(true);
        return false; // Stops the enumeration
      }
      return true;
    }, null);
    return hasVisibleWindow.get();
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

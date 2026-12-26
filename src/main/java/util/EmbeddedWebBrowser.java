package util;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.DWORDByReference;
import com.sun.jna.platform.win32.WinDef.HBRUSH;
import com.sun.jna.platform.win32.WinDef.HDC;
import com.sun.jna.platform.win32.WinDef.HMODULE;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LONG;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.RECT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinError;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.MSG;
import com.sun.jna.platform.win32.WinUser.WNDCLASSEX;
import com.sun.jna.platform.win32.WinUser.WindowProc;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import debug.Debug;
import java.awt.AWTEvent;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.GraphicsConfiguration;
import java.awt.SystemColor;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import listener.GuiListener;

// Shows the window of a web browser (Firefox) that VidMasta has just started inside VidMasta's main window, on Windows. GuiListener.showWebBrowser() shows a
// pane with a heavyweight component, and the web browser's main window becomes a child window of a window of this class's own that fills that component's
// window (see createPaneWindow()) while it's still hidden: Firefox creates its main window hidden and shows it seconds later, so it never shows on its own.
// (Firefox would show an early blank window first if its profile had a window size saved, as it does once its window has been resized, but Str 946 turns that
// off.) A web browser started with admin rights can run without them (its launcher process restarts it through Windows Explorer), which doesn't matter: a
// process's window can be a child of a window of a process with a higher integrity level.
//
// A child window of another thread shares that thread's input (Windows attaches their input queues), so while the web browser doesn't read its input (such as
// when it hangs), VidMasta's input waits behind it. So a watchdog pings the web browser's window once it has shown, and stops its process once it hasn't
// answered for HANG_TIMEOUT_NANOS. A child window also never gets the messages that activate a window, which is what gives a web browser's page the keyboard
// focus, so this activates it when it's clicked or shows in the foreground window, deactivates it when the keyboard focus leaves it, and gives the keyboard
// focus back to VidMasta's window when one of VidMasta's own components is clicked (Swing doesn't take it back when its focus owner is clicked again, as it
// thinks that it still has it). The window in between answers what a click on the web browser's window asks its parent (see handlePaneWindowMessage()),
// which the GUI's thread would answer by taking the keyboard focus, waiting for the web browser to give it up.
public final class EmbeddedWebBrowser {

  // Windows' values
  private static final int EVENT_SYSTEM_CAPTURESTART = 0x0008, EVENT_SYSTEM_MINIMIZESTART = 0x0016, EVENT_SYSTEM_MINIMIZEEND = 0x0017,
          EVENT_OBJECT_CREATE = 0x8000, EVENT_OBJECT_SHOW = 0x8002, EVENT_OBJECT_FOCUS = 0x8005, WS_EX_NOACTIVATE = 0x08000000,
          WINEVENT_OUTOFCONTEXT = 0x0, WINEVENT_SKIPOWNPROCESS = 0x2, OBJID_WINDOW = 0, CHILDID_SELF = 0, WM_NULL = 0x0000, WM_ACTIVATE = 0x0006,
          WM_SETFOCUS = 0x0007, WM_ERASEBKGND = 0x0014, WM_MOUSEACTIVATE = 0x0021, WM_GETMINMAXINFO = 0x0024, WM_KEYFIRST = 0x0100, WM_KEYLAST = 0x0109,
          WA_CLICKACTIVE = 2, WA_INACTIVE_MINIMIZED = 0x10000, MA_NOACTIVATE = 3, WM_APP = 0x8000,
          MINMAXINFO_SIZE = 40, MIN_TRACK_SIZE_OFFSET = 24, MAX_TRACK_SIZE_OFFSET = 32, // MINMAXINFO's size and its ptMinTrackSize and ptMaxTrackSize
          WS_EX_DLGMODALFRAME = 0x1, WS_EX_NOPARENTNOTIFY = 0x4, WS_EX_TOOLWINDOW = 0x80, WS_EX_WINDOWEDGE = 0x100, WS_EX_CLIENTEDGE = 0x200,
          WS_EX_STATICEDGE = 0x20000, WS_EX_APPWINDOW = 0x40000, DC_BRUSH = 18;
  private static final int WM_GIVE_FOCUS_BACK = WM_APP + 1; // Posted to the event thread (see giveFocusBack())
  private static final int WM_PARK = WM_APP + 2; // Posted to the event thread by the watchdog when park() wasn't done (see watch())
  private static final String MAIN_WINDOW_CLASS = "MozillaWindowClass", PANE_WINDOW_CLASS = "VidMastaWebBrowserPane";
  // A web browser's main thread answers within a second, even while it loads a page (which its other processes do). 8 seconds without an answer is longer
  // than Windows waits before it calls a window hung (5 seconds), and short enough that VidMasta's input isn't held up for long. The pings that go unanswered
  // in that time must be at least MIN_NUM_MISSED_PINGS (about 7 to 16 are: see watch()), so that a computer that slept or was too busy to run the watchdog
  // between two pings doesn't count as the web browser not answering.
  private static final long HANG_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(8), PANE_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);
  private static final long ADJUST_LOG_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(5); // See adjusted()
  private static final int MIN_NUM_MISSED_PINGS = 5;
  private static volatile HWND current; // The window that's in a pane now, if any (see window())
  private static WindowProc paneWindowProc; // The pane window class's procedure once it's registered (see registerPaneWindowClass()); guarded by the class
  private final File webBrowserExe;
  private final GuiListener guiListener;
  private final String msg; // Shown if the web browser's window has to show on its own after all (see fail())
  private final Canvas canvas = new Canvas();
  private final Set<Long> prevWindows = new HashSet<>(); // The web browser's windows that existed before (see isMainWindow()), filled before the threads start
  private final AtomicReference<HWND> caught = new AtomicReference<>(); // The web browser's main window, once it's found
  private final AtomicBoolean isClosed = new AtomicBoolean(), isFailed = new AtomicBoolean();
  private final CountDownLatch closeEnd = new CountDownLatch(1); // Counted down once close() has asked for the pane's removal
  // The web browser's main window once it's in the pane, the window that it goes in (null if that couldn't be made: see createPaneWindow()), and the windows
  // of the pane's component and its frame (set before the event thread sets its hooks)
  private volatile HWND window, paneWindow, canvasWindow, frameWindow;
  // The hidden window that the pane's window is kept in while VidMasta's window is minimized, and whether it's in it (see park()); set on the event thread
  private volatile HWND holderWindow;
  private volatile boolean isParked;
  private volatile int eventThreadId;
  private volatile int minWidth, minHeight; // The web browser's window's minimum size, as it last gave it (see updateMinSize())
  // The web browser's window's height and how far up it's scrolled, as the pane last had them (see scroll()), in the screen's pixels
  private volatile int scrollHeight, scrollY;
  private volatile long adjustTime; // When the user last scrolled the pane or it was resized (System.nanoTime()), if isAdjusted (see adjusted())
  private volatile boolean isAdjusted;
  private volatile boolean isCanceled, isWindowClosed, hasFocus;
  private boolean isActive; // Whether the web browser's window was last activated rather than deactivated (see activate()), on the event thread only
  // Whether the pane's cancel button is enabled, as this last had it set, and whether it's disabled for good (see enableCancel()), guarded by cancelLock
  private boolean isCancelEnabled = true, isEnding;
  private final Object cancelLock = new Object();
  private volatile Thread eventThread, watchdog;
  private final WinEventProc eventProc = this::event; // JNA's callbacks must stay referenced for as long as they're used
  private final AWTEventListener clickListener = this::clicked;
  private final ComponentListener resizeListener = new ComponentAdapter() {
    @Override
    public void componentResized(ComponentEvent evt) {
      refit(false);
    }
  };
  private final GuiListener.WebBrowserPaneListener paneListener = new GuiListener.WebBrowserPaneListener() {
    @Override
    public void scroll(int height, int y) {
      EmbeddedWebBrowser.this.scroll(height, y);
    }

    @Override
    public void adjusted() {
      EmbeddedWebBrowser.this.adjusted();
    }
  };

  private interface User32Extra extends StdCallLibrary {

    User32Extra INSTANCE = Native.load("user32", User32Extra.class);

    boolean IsChild(HWND parent, HWND window);

    boolean EnableWindow(HWND window, boolean enable);

    HWND GetFocus();

    boolean IsIconic(HWND window);

    int FillRect(HDC hdc, RECT rect, HBRUSH brush);

    HANDLE SetWinEventHook(int eventMin, int eventMax, HMODULE module, WinEventProc proc, int processId, int threadId, int flags);
  }

  // As JNA's own WinUser.WinEventProc, which isn't a StdCallCallback: for that, 32-bit Java's JNA makes a C function (cdecl), which leaves its arguments for
  // its caller to remove, while Windows calls it as a function that removes them itself (stdcall), so each call would leave the stack 28 bytes off
  private interface WinEventProc extends StdCallLibrary.StdCallCallback {

    void callback(HANDLE hook, DWORD event, HWND hwnd, LONG objectId, LONG childId, DWORD eventThread, DWORD eventTime);
  }

  private interface Gdi32Extra extends StdCallLibrary {

    Gdi32Extra INSTANCE = Native.load("gdi32", Gdi32Extra.class);

    HBRUSH GetStockObject(int object);

    int SetDCBrushColor(HDC hdc, int color);
  }

  private EmbeddedWebBrowser(File webBrowserExe, GuiListener guiListener, String msg) {
    this.webBrowserExe = webBrowserExe;
    this.guiListener = guiListener;
    this.msg = msg;
    canvas.setFocusable(false); // The web browser's window takes the keyboard focus instead (see activate())
  }

  // Shows a pane for the web browser started from webBrowserExe (just started, so before it has created its main window) in VidMasta's main window, with
  // paneMsg (about the web page under it, from the website site) and a cancel button (see enableCancel()), and returns what puts the web browser's window
  // there. Returns null if there's no such pane (such as before the main window has shown) or this can't work (such as when JNA's native library can't be
  // loaded): then the web browser's window shows on its own, as it also does if this gives up on the pane later, after msg (see fail()).
  public static EmbeddedWebBrowser show(File webBrowserExe, GuiListener guiListener, String site, String paneMsg, String msg) {
    EmbeddedWebBrowser webBrowser = new EmbeddedWebBrowser(webBrowserExe, guiListener, msg);
    try {
      webBrowser.topLevelWindows().stream().filter(EmbeddedWebBrowser::hasMainWindowClass).forEach(hwnd -> webBrowser.prevWindows.add(Pointer.nativeValue(
              hwnd.getPointer())));
      if (!guiListener.showWebBrowser(paneMsg, site, webBrowser.canvas, webBrowser::cancel, webBrowser.paneListener)) {
        return null;
      }
      webBrowser.canvas.addComponentListener(webBrowser.resizeListener);
      Toolkit.getDefaultToolkit().addAWTEventListener(webBrowser.clickListener, AWTEvent.MOUSE_EVENT_MASK);
      start(webBrowser.eventThread = new Thread(webBrowser::handleEvents, "embedded web browser events"));
      start(webBrowser.watchdog = new Thread(webBrowser::watch, "embedded web browser watchdog"));
      return webBrowser;
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
      webBrowser.close();
      return null;
    }
  }

  private static void start(Thread thread) {
    thread.setDaemon(true);
    thread.start();
  }

  // The window that's in a pane now (see show()), if any
  static HWND window() {
    return current;
  }

  // Whether the run can end: the user canceled it, or the web browser's window in the pane is gone (it was closed, or its process exited or was stopped)
  public boolean isClosed() {
    if (isCanceled || isWindowClosed) {
      return true;
    }
    HWND hwnd = window;
    try {
      return hwnd != null && !User32.INSTANCE.IsWindow(hwnd);
    } catch (Throwable t) {
      return false;
    }
  }

  // The pane's cancel button: the run ends, and the pane goes at once (stopping the web browser can take a moment, so not on the event dispatch thread)
  private void cancel() {
    if (Debug.DEBUG) {
      Debug.println("embedded web browser canceled");
    }
    isCanceled = true;
    disableCancel();
    start(new Thread(this::close, "embedded web browser closer"));
  }

  // Enables or disables the pane's cancel button. The run has it enabled while there's something for it to cancel (see Connection). It's disabled for good
  // once there's no run left to cancel: the run was canceled or is ending, or the web browser's window has gone or is being stopped.
  public void enableCancel(boolean enable) {
    synchronized (cancelLock) { // So that the GUI gets the changes in the order that they're made here
      boolean isEnabled = (enable && !isEnding);
      if (isEnabled != isCancelEnabled) {
        isCancelEnabled = isEnabled;
        guiListener.enableWebBrowserCancel(canvas, isEnabled);
      }
    }
  }

  private void disableCancel() {
    synchronized (cancelLock) {
      isEnding = true;
      enableCancel(false);
    }
  }

  // Ends this, and removes the pane. A window can't be destroyed without holding up the thread that destroys it until the window's thread has answered, and
  // destroying a window destroys its child windows too. So if the web browser's window is in the pane, its process is stopped first (a hung web browser
  // doesn't answer), and then the event thread ends, destroying its pane window (see handleEvents()): removing the pane destroys the pane's component's window,
  // so the GUI's thread would otherwise destroy them. The web browser's other processes are left to the caller. A call while another thread is closing this
  // (such as the run's own call after the cancel button's) waits for that to end, so that the pane's removal is asked for before whatever the caller does
  // next: a removal asked for later (after another run's pane has been asked for) would remove that pane instead.
  public void close() {
    if (!isClosed.compareAndSet(false, true)) {
      try {
        closeEnd.await(10, TimeUnit.SECONDS); // Closing takes at most about 7 seconds (see stopProcess() and the event thread's join below)
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      return;
    }
    try {
      disableCancel();
      canvas.removeComponentListener(resizeListener);
      Toolkit.getDefaultToolkit().removeAWTEventListener(clickListener);
      Thread watcher = watchdog;
      if (watcher != null) {
        watcher.interrupt();
      }
      // A window that the event thread or the watchdog has just found and is putting into the pane counts too (isClosed is set before this reads caught, and
      // they read isClosed after setting it)
      HWND hwnd = caught.get();
      if (hwnd != null && !isFailed.get() && User32.INSTANCE.IsWindow(hwnd)) {
        stopProcess(hwnd);
        enableFrame();
      }
      if (hwnd != null && hwnd.equals(current)) {
        current = null;
      }
      int threadId = eventThreadId;
      if (threadId != 0) {
        User32.INSTANCE.PostThreadMessage(threadId, WinUser.WM_QUIT, new WPARAM(0), new LPARAM(0));
      }
      Thread events = eventThread;
      if (events != null && events != Thread.currentThread()) {
        events.join(2_000); // It ends at once
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
    } finally {
      guiListener.hideWebBrowser(canvas);
      closeEnd.countDown();
    }
  }

  // Gives up on the pane: the web browser's window shows on its own instead, after the message, as it would without this. Not once this has been closed.
  private void fail(String reason) {
    if (isClosed.get() || !isFailed.compareAndSet(false, true)) {
      return;
    }
    if (Debug.DEBUG) {
      Debug.println("web browser not put in its pane: " + reason);
    }
    disableCancel();
    guiListener.hideWebBrowser(canvas);
    guiListener.timedMsg(msg);
  }

  // Runs the event thread, which makes the pane's window (see createPaneWindow()) once the pane has shown, and gets Windows' events about windows: its window's
  // messages come to it, and out-of-context WinEvent hooks call back on the thread that set them, while it gets its messages
  private void handleEvents() {
    List<HANDLE> hooks = new ArrayList<>(4);
    HWND pane = null;
    try {
      // The pane's component has a window once it's displayable, which it is once the GUI's event dispatch thread has added it
      long startTime = System.nanoTime();
      while (!canvas.isDisplayable()) {
        if (isClosed.get()) {
          return;
        }
        if (System.nanoTime() - startTime > PANE_TIMEOUT_NANOS) {
          fail("its pane didn't show");
          return;
        }
        Thread.sleep(10);
      }
      HWND parent = new HWND(Native.getComponentPointer(canvas));
      paneWindow = pane = createPaneWindow(parent);
      frameWindow = User32.INSTANCE.GetAncestor(parent, WinUser.GA_ROOT);
      // VidMasta's window being minimized or restored (see park()), before it's checked, so that neither is missed. Before the web browser's window can go
      // in the pane, as it would restore a minimized VidMasta.
      hooks.add(User32Extra.INSTANCE.SetWinEventHook(EVENT_SYSTEM_MINIMIZESTART, EVENT_SYSTEM_MINIMIZEEND, null, eventProc, Kernel32.INSTANCE
              .GetCurrentProcessId(), 0, WINEVENT_OUTOFCONTEXT));
      if (User32Extra.INSTANCE.IsIconic(frameWindow)) {
        park(true, parent);
      }
      canvasWindow = parent; // Last, as catchWindow() waits for it
      // The web browser's main window being created, a window capturing the mouse (as the web browser's does when it's clicked), a window showing, and the
      // keyboard focus moving (anywhere, so to VidMasta's windows too)
      hooks.add(User32Extra.INSTANCE.SetWinEventHook(EVENT_OBJECT_CREATE, EVENT_OBJECT_CREATE, null, eventProc, 0, 0, WINEVENT_OUTOFCONTEXT
              | WINEVENT_SKIPOWNPROCESS));
      hooks.add(User32Extra.INSTANCE.SetWinEventHook(EVENT_SYSTEM_CAPTURESTART, EVENT_SYSTEM_CAPTURESTART, null, eventProc, 0, 0, WINEVENT_OUTOFCONTEXT
              | WINEVENT_SKIPOWNPROCESS));
      hooks.add(User32Extra.INSTANCE.SetWinEventHook(EVENT_OBJECT_SHOW, EVENT_OBJECT_SHOW, null, eventProc, 0, 0, WINEVENT_OUTOFCONTEXT
              | WINEVENT_SKIPOWNPROCESS));
      hooks.add(User32Extra.INSTANCE.SetWinEventHook(EVENT_OBJECT_FOCUS, EVENT_OBJECT_FOCUS, null, eventProc, 0, 0, WINEVENT_OUTOFCONTEXT));
      // Only now that this thread has a message queue (made by its first call to Windows' window functions), so that a message posted to it isn't lost.
      // close() sets isClosed before it reads this, and this is set before isClosed is read, so one of them sees the other.
      eventThreadId = Kernel32.INSTANCE.GetCurrentThreadId();
      if (!isClosed.get()) {
        findWindow(); // In case it was created before the hook was set
      }
      MSG message = new MSG();
      while (!isClosed.get() && User32.INSTANCE.GetMessage(message, null, 0, 0) > 0) {
        if (message.hWnd == null && message.message == WM_GIVE_FOCUS_BACK) {
          giveFocusBack();
        } else if (message.hWnd == null && message.message == WM_PARK) {
          park(User32Extra.INSTANCE.IsIconic(frameWindow), canvasWindow);
        } else if (message.message >= WM_KEYFIRST && message.message <= WM_KEYLAST && message.hWnd != null && message.hWnd.equals(pane)) {
          passKey(message);
        } else {
          User32.INSTANCE.TranslateMessage(message);
          User32.INSTANCE.DispatchMessage(message);
        }
      }
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
      if (canvasWindow == null) {
        fail(t.toString());
      }
    } finally {
      hooks.stream().filter(Objects::nonNull).forEach(User32.INSTANCE::UnhookWinEvent);
      if (pane != null) {
        User32.INSTANCE.DestroyWindow(pane); // Normally once the web browser's window has gone (see close())
      }
      HWND holder = holderWindow;
      if (holder != null) {
        holderWindow = null;
        User32.INSTANCE.DestroyWindow(holder);
      }
    }
  }

  // Makes the window that the web browser's window goes in: a child window of the pane's component's window that fills it (see refit()), on the event thread,
  // which then gets its messages (see handlePaneWindowMessage()). Its background, which shows until the web browser shows its window, has the component's
  // color. Returns null if it can't be made: the web browser's window then goes in the component's window itself.
  private HWND createPaneWindow(HWND parent) {
    try {
      HMODULE module = Kernel32.INSTANCE.GetModuleHandle(null);
      if (!registerPaneWindowClass(module)) {
        return null;
      }
      HWND pane = User32.INSTANCE.CreateWindowEx(WS_EX_NOPARENTNOTIFY, PANE_WINDOW_CLASS, null, WinUser.WS_CHILD | WinUser.WS_CLIPSIBLINGS
              | WinUser.WS_CLIPCHILDREN, 0, 0, 0, 0, parent, null, module, null); // Hidden until it has its color
      if (pane == null) {
        if (Debug.DEBUG) {
          Debug.println("web browser's pane window not made: error " + Kernel32.INSTANCE.GetLastError());
        }
        return null;
      }
      Color color = canvas.getBackground();
      if (color == null) {
        color = SystemColor.control;
      }
      User32.INSTANCE.SetWindowLong(pane, 0, color.getRed() | color.getGreen() << 8 | color.getBlue() << 16); // A COLORREF, in the window's extra bytes
      RECT client = new RECT();
      User32.INSTANCE.GetClientRect(parent, client);
      User32.INSTANCE.SetWindowPos(pane, null, 0, 0, client.right, client.bottom, WinUser.SWP_NOZORDER | WinUser.SWP_NOACTIVATE | WinUser.SWP_SHOWWINDOW);
      return pane;
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
      return null;
    }
  }

  // Keeps the pane's window (and the web browser's window in it) in a hidden top-level window while VidMasta's window is minimized, and puts it back in the
  // pane's component's window once VidMasta's window is restored, on the event thread (2026-12-19 night, the user: "minimized and hoving over tooltip without
  // clicking brings the window to the forefront. fix this."). When the web browser focuses its window, as it does when it first shows it, it restores the
  // window's top-level window if that's minimized (Firefox's nsWindow::SetFocus), which brought a minimized VidMasta back by itself 0.01 s after the web
  // browser's window showed in the pane; the hidden window is never minimized. It's disabled too, so that the web browser focusing its window can't activate
  // it (Windows refuses the keyboard focus to a window in a disabled one), which could make it the foreground window: a hidden one, getting the user's keys.
  // It sits where the pane's component is (see refit()), so the windows in it are fitted as before. Without the pane's own window (see createPaneWindow()), the
  // web browser's window stays in the pane's component's window. If this fails, or VidMasta's window being minimized or restored is missed, the watchdog has
  // it done again (see watch()).
  private void park(boolean isParking, HWND canvasHwnd) {
    HWND pane = paneWindow;
    if (pane == null || canvasHwnd == null || isParking == isParked) {
      return;
    }
    HWND newParent = canvasHwnd;
    if (isParking) {
      RECT rect = new RECT();
      User32.INSTANCE.GetWindowRect(canvasHwnd, rect);
      if ((newParent = holderWindow) == null) {
        newParent = User32.INSTANCE.CreateWindowEx(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE, PANE_WINDOW_CLASS, null, WinUser.WS_POPUP | WinUser.WS_CLIPCHILDREN
                | WinUser.WS_DISABLED, rect.left, rect.top, rect.right - rect.left, rect.bottom - rect.top, null, null, Kernel32.INSTANCE.GetModuleHandle(null),
                null); // Hidden
        if (newParent == null) {
          if (Debug.DEBUG) {
            Debug.println("embedded web browser's hidden window not made: error " + Kernel32.INSTANCE.GetLastError());
          }
          return;
        }
        holderWindow = newParent;
      } else {
        moveHolder(newParent, canvasHwnd);
      }
    }
    if (User32.INSTANCE.SetParent(pane, newParent) == null) {
      if (Debug.DEBUG) {
        Debug.println("embedded web browser's pane window NOT moved " + (isParking ? "to its hidden window" : "back to the pane") + ": error "
                + Kernel32.INSTANCE.GetLastError());
      }
      return;
    }
    isParked = isParking;
    if (!isParking) {
      refit(false);
    }
    if (Debug.DEBUG) {
      Debug.println("embedded web browser's pane window " + (isParking ? "kept in a hidden window while VidMasta's window is minimized" : "back in the pane,"
              + " as VidMasta's window was restored"));
    }
  }

  // Keeps the hidden window that the pane's window is kept in (see park()) where the pane's component's window is
  private static void moveHolder(HWND holder, HWND canvasHwnd) {
    RECT rect = new RECT(), holderRect = new RECT();
    if (User32.INSTANCE.GetWindowRect(canvasHwnd, rect) && User32.INSTANCE.GetWindowRect(holder, holderRect) && (rect.left != holderRect.left || rect.top
            != holderRect.top || rect.right != holderRect.right || rect.bottom != holderRect.bottom)) {
      User32.INSTANCE.SetWindowPos(holder, null, rect.left, rect.top, rect.right - rect.left, rect.bottom - rect.top, WinUser.SWP_NOZORDER
              | WinUser.SWP_NOACTIVATE | WinUser.SWP_ASYNCWINDOWPOS);
    }
  }

  // Registers the pane window's class unless it has been. Its procedure stays referenced from then on, as a JNA callback must be for as long as it's used.
  private static synchronized boolean registerPaneWindowClass(HMODULE module) {
    if (paneWindowProc != null) {
      return true;
    }
    WindowProc proc = EmbeddedWebBrowser::handlePaneWindowMessage;
    WNDCLASSEX windowClass = new WNDCLASSEX();
    windowClass.lpfnWndProc = proc;
    windowClass.cbWndExtra = 4; // The window's background color
    windowClass.hInstance = module;
    windowClass.lpszClassName = PANE_WINDOW_CLASS;
    if (User32.INSTANCE.RegisterClassEx(windowClass) == null) {
      if (Debug.DEBUG) {
        Debug.println("web browser's pane window class not registered: error " + Kernel32.INSTANCE.GetLastError());
      }
      return false;
    }
    paneWindowProc = proc;
    return true;
  }

  // The pane window's messages, on the event thread. A click on the web browser's window, a child window (never the active window), makes Windows ask it
  // whether to activate its top-level window, and it passes that up to its parent (the default handling), as does the pane's component's window. There, the
  // GUI's thread would move the keyboard focus to VidMasta's window, waiting for the web browser's thread to give it up, and then the web browser takes it
  // back (see event()). So while VidMasta's window is the foreground window, which needs no activating, this answers that nothing is to be activated.
  // Otherwise the question goes on up, and the GUI's thread activates VidMasta's window (without waiting for the web browser: the keyboard focus left it when
  // VidMasta's window was deactivated). The keyboard focus goes on from here (see passFocus()). The background is filled with the window's color (see
  // createPaneWindow()).
  private static LRESULT handlePaneWindowMessage(HWND hwnd, int msg, WPARAM wParam, LPARAM lParam) {
    try {
      if (msg == WM_SETFOCUS) {
        passFocus(hwnd, "WM_SETFOCUS");
        return new LRESULT(0);
      } else if (msg == WM_MOUSEACTIVATE) {
        HWND frame = User32.INSTANCE.GetAncestor(hwnd, WinUser.GA_ROOT);
        boolean isForeground = (frame != null && frame.equals(User32.INSTANCE.GetForegroundWindow()));
        if (Debug.DEBUG) {
          Debug.println("embedded web browser clicked while VidMasta's window " + (isForeground ? "is the foreground window" : "isn't the foreground window:"
                  + " activating it"));
        }
        if (isForeground) {
          return new LRESULT(MA_NOACTIVATE);
        }
      } else if (msg == WM_ERASEBKGND) {
        RECT rect = new RECT();
        if (User32.INSTANCE.GetClientRect(hwnd, rect)) {
          HDC hdc = new HDC(new Pointer(wParam.longValue()));
          Gdi32Extra.INSTANCE.SetDCBrushColor(hdc, User32.INSTANCE.GetWindowLong(hwnd, 0));
          User32Extra.INSTANCE.FillRect(hdc, rect, Gdi32Extra.INSTANCE.GetStockObject(DC_BRUSH));
          return new LRESULT(1);
        }
      }
    } catch (Throwable t) { // A callback mustn't throw
      if (Debug.DEBUG) {
        Debug.print(t);
      }
    }
    return User32.INSTANCE.DefWindowProc(hwnd, msg, wParam, lParam);
  }

  // Passes the keyboard focus from the pane window, which takes no input, on to its parent, the pane's component's window, from where the GUI's thread gives
  // it to VidMasta's focused component. The pane window gets it when the web browser's window goes while it has it. Windows tells the pane window (see
  // handlePaneWindowMessage()) if the web browser's thread destroyed its window, but not if that thread ended (when its process was stopped): then the event
  // thread passes it on once it gets the event about it (see event()), or a key (see passKey()).
  private static void passFocus(HWND paneHwnd, String reason) {
    HWND parent;
    if (!paneHwnd.equals(User32Extra.INSTANCE.GetFocus()) || (parent = User32.INSTANCE.GetParent(paneHwnd)) == null) {
      return; // It has gone on already
    }
    boolean isPassed = (User32.INSTANCE.SetFocus(parent) != null);
    if (Debug.DEBUG) {
      Debug.println("keyboard focus " + (isPassed ? "passed on" : "NOT passed on") + " from the embedded web browser's pane window (" + reason + ')');
    }
  }

  // A key for the pane window, which has the keyboard focus, goes on with it (see passFocus()). Keys pressed while the web browser hung wait for it, and once
  // its process has been stopped, they come to the pane window before the event about the keyboard focus coming to it (see event()), which waits behind them.
  private void passKey(MSG message) {
    passFocus(message.hWnd, "key");
    HWND parent = canvasWindow;
    if (parent != null) {
      User32.INSTANCE.PostMessage(parent, message.message, message.wParam, message.lParam);
    }
    if (Debug.DEBUG) {
      Debug.println("key message 0x" + Integer.toHexString(message.message) + " (key 0x" + Long.toHexString(message.wParam.longValue()) + ") "
              + (parent != null ? "passed on" : "NOT passed on") + " from the embedded web browser's pane window");
    }
  }

  private void event(HANDLE hook, DWORD eventType, HWND hwnd, LONG objectId, LONG childId, DWORD eventThread, DWORD eventTime) {
    try {
      if (hwnd == null) {
        return;
      }
      int event = eventType.intValue();
      if (event == EVENT_OBJECT_FOCUS && hwnd.equals(paneWindow)) { // Even once this has been closed, until the pane window has gone
        passFocus(hwnd, "focus event");
      }
      if (isClosed.get()) {
        return;
      }
      if (event == EVENT_SYSTEM_MINIMIZESTART || event == EVENT_SYSTEM_MINIMIZEEND) {
        if (hwnd.equals(frameWindow)) {
          park(event == EVENT_SYSTEM_MINIMIZESTART, canvasWindow);
        }
        return;
      }
      if (event == EVENT_OBJECT_CREATE) {
        if (caught.get() == null && objectId.intValue() == OBJID_WINDOW && childId.intValue() == CHILDID_SELF) {
          catchWindow(hwnd);
        }
        return;
      }
      HWND embedded = window;
      if (embedded == null) {
        return;
      }
      if (event == EVENT_SYSTEM_CAPTURESTART) {
        if (!isActive && isInWindow(hwnd, embedded)) {
          activate(true, "clicked");
        }
      } else if (event == EVENT_OBJECT_SHOW) {
        if (!isActive && hwnd.equals(embedded) && objectId.intValue() == OBJID_WINDOW && frameWindow.equals(User32.INSTANCE.GetForegroundWindow())) {
          activate(true, "shown");
        }
      } else if (event == EVENT_OBJECT_FOCUS) {
        // The web browser's other windows count as in it: the focus events of its popups' items (such as a menu's or a drop-down list's) come from the
        // popups' windows, which aren't in its window, and deactivating the web browser would close the popup
        boolean isInWebBrowser = isInWindow(hwnd, embedded) || isSameProcess(hwnd, embedded);
        if (isInWebBrowser != hasFocus) {
          hasFocus = isInWebBrowser;
          if (isInWebBrowser != isActive) {
            activate(isInWebBrowser, isInWebBrowser ? "focused" : "unfocused");
          }
        }
      }
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
    }
  }

  private static boolean isInWindow(HWND hwnd, HWND window) {
    return hwnd.equals(window) || User32Extra.INSTANCE.IsChild(window, hwnd);
  }

  private static boolean isSameProcess(HWND hwnd, HWND window) {
    IntByReference processId = new IntByReference(), windowProcessId = new IntByReference();
    return User32.INSTANCE.GetWindowThreadProcessId(hwnd, processId) != 0 && User32.INSTANCE.GetWindowThreadProcessId(window, windowProcessId) != 0
            && processId.getValue() == windowProcessId.getValue();
  }

  // Posts the message that Windows sends a top-level window when it's activated or deactivated, which a child window never gets: the web browser's window then
  // takes the keyboard focus (its default handling of the message) and activates its page, or deactivates its page at once (as minimized, which the message
  // says)
  private void activate(boolean isActivated, String reason) {
    isActive = isActivated;
    User32.INSTANCE.PostMessage(window, WM_ACTIVATE, new WPARAM(isActivated ? WA_CLICKACTIVE : WA_INACTIVE_MINIMIZED), new LPARAM(0));
    if (Debug.DEBUG) {
      Debug.println("embedded web browser " + (isActivated ? "activated" : "deactivated") + " (" + reason + ')');
    }
  }

  // One of VidMasta's own components being pressed (by the mouse) while the web browser has the keyboard focus (see giveFocusBack()). Not the components of
  // VidMasta's other windows, as activating another window takes the keyboard focus from the web browser.
  private void clicked(AWTEvent event) {
    Object source;
    if (event.getID() != MouseEvent.MOUSE_PRESSED || !hasFocus || (source = event.getSource()) == canvas || !(source instanceof Component)) {
      return;
    }
    Window sourceWindow = (source instanceof Window ? (Window) source : SwingUtilities.getWindowAncestor((Component) source));
    int threadId = eventThreadId;
    if (sourceWindow != null && sourceWindow == SwingUtilities.getWindowAncestor(canvas) && threadId != 0) {
      User32.INSTANCE.PostThreadMessage(threadId, WM_GIVE_FOCUS_BACK, new WPARAM(0), new LPARAM(0));
    }
  }

  // Gives the keyboard focus back to VidMasta's window. Only a thread that shares the window's thread's input (VidMasta's AWT thread, which shares the web
  // browser's) can. The event thread does while its pane window is a child window of the pane's component's window (see createPaneWindow()), and otherwise
  // (also while the pane window is in its hidden window: see park()) shares it for a moment.
  private void giveFocusBack() {
    HWND frame = frameWindow;
    if (!hasFocus || frame == null) {
      return;
    }
    DWORD threadId = new DWORD(Kernel32.INSTANCE.GetCurrentThreadId()), frameThreadId = new DWORD(User32.INSTANCE.GetWindowThreadProcessId(frame, null));
    boolean isAttached = ((paneWindow == null || isParked) && User32.INSTANCE.AttachThreadInput(threadId, frameThreadId, true));
    try {
      User32.INSTANCE.SetFocus(frame);
    } finally {
      if (isAttached) {
        User32.INSTANCE.AttachThreadInput(threadId, frameThreadId, false);
      }
    }
    if (Debug.DEBUG) {
      Debug.println("keyboard focus given back to VidMasta's window from the embedded web browser");
    }
  }

  private List<HWND> topLevelWindows() {
    List<HWND> windows = new ArrayList<>(256);
    User32.INSTANCE.EnumWindows((hwnd, data) -> {
      windows.add(hwnd);
      return true;
    }, null);
    return windows;
  }

  private void findWindow() {
    for (HWND hwnd : topLevelWindows()) {
      if (caught.get() != null) {
        return;
      }
      catchWindow(hwnd);
    }
  }

  private static boolean hasMainWindowClass(HWND hwnd) {
    char[] className = new char[MAIN_WINDOW_CLASS.length() + 2]; // So that a longer name doesn't fit and match
    return User32.INSTANCE.GetClassName(hwnd, className, className.length) == MAIN_WINDOW_CLASS.length() && MAIN_WINDOW_CLASS.equals(Native.toString(
            className));
  }

  // Whether the window is the web browser's main window: a top-level window of its window class with a caption, from webBrowserExe, that didn't exist before.
  // The web browser's other top-level windows of that class (such as the hidden one-pixel window that tests its graphics while it starts) are popup or tool
  // windows.
  private boolean isMainWindow(HWND hwnd) {
    if (!hasMainWindowClass(hwnd) || prevWindows.contains(Pointer.nativeValue(hwnd.getPointer()))) {
      return false;
    }
    int style = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_STYLE), exStyle = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
    return (style & WinUser.WS_CAPTION) == WinUser.WS_CAPTION && (style & (WinUser.WS_POPUP | WinUser.WS_CHILD)) == 0 && (exStyle & WS_EX_TOOLWINDOW) == 0
            && WindowsUtil.isSameFile(webBrowserExe, WindowsUtil.processExe(hwnd));
  }

  // Puts the window into the pane if it's the web browser's main window (see isMainWindow()), unless a window was found before
  private void catchWindow(HWND hwnd) {
    if (!isMainWindow(hwnd) || !caught.compareAndSet(null, hwnd)) {
      return;
    }
    long startTime = System.nanoTime();
    try {
      // The event thread sets up the pane's windows once the pane has shown (see handleEvents()), or gives up
      HWND canvasHwnd;
      while ((canvasHwnd = canvasWindow) == null) {
        if (isClosed.get() || isFailed.get()) {
          return;
        }
        Thread.sleep(10);
      }
      if (isClosed.get()) { // See close()
        return;
      }
      HWND pane = paneWindow, parent = (pane == null ? canvasHwnd : pane);
      int style = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_STYLE), exStyle = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
      // A child window has no frame, and doesn't notify its parent (a window of another process) when it's created or destroyed
      User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_STYLE, (style & ~(WinUser.WS_POPUP | WinUser.WS_CAPTION | WinUser.WS_THICKFRAME | WinUser.WS_SYSMENU
              | WinUser.WS_MINIMIZEBOX | WinUser.WS_MAXIMIZEBOX)) | WinUser.WS_CHILD | WinUser.WS_CLIPSIBLINGS | WinUser.WS_CLIPCHILDREN);
      User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, (exStyle & ~(WS_EX_APPWINDOW | WS_EX_WINDOWEDGE | WS_EX_DLGMODALFRAME | WS_EX_CLIENTEDGE
              | WS_EX_STATICEDGE)) | WS_EX_NOPARENTNOTIFY);
      if (User32.INSTANCE.SetParent(hwnd, parent) == null) {
        int error = Kernel32.INSTANCE.GetLastError();
        User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_STYLE, style);
        User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, exStyle);
        fail("error " + error + " making it a child window");
        return;
      }
      window = hwnd;
      current = hwnd;
      refit(true);
      if (Debug.DEBUG) {
        Debug.println("web browser put in its pane in " + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startTime) + "ms, "
                + ((style & WinUser.WS_VISIBLE) == 0 ? "before" : "AFTER") + " it showed" + (pane == null ? " (without the pane's own window)" : ""));
      }
    } catch (InterruptedException e) {
      fail("interrupted");
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
      fail(t.toString());
    }
  }

  // The pane scrolled the web browser's window (see GuiListener.WebBrowserPaneListener), or changed its height, on the event dispatch thread. The pane gives
  // them in Java's pixels, which are bigger than the screen's (that windows are sized in, see refit()) when Java scales its windows for Windows' display
  // scaling (from Java 9 on).
  private void scroll(int height, int y) {
    GraphicsConfiguration config = canvas.getGraphicsConfiguration();
    double scale = (config == null ? 1 : config.getDefaultTransform().getScaleY());
    scrollHeight = (int) Math.round(height * scale);
    scrollY = (int) Math.round(y * scale);
    refit(false);
  }

  // The user scrolled the pane, or it was resized (see GuiListener.WebBrowserPaneListener), so the user is at the web page: the run goes on for a while (see
  // isAdjusted()). Only once the web browser's window is in the pane, which is after the pane's own layout when it shows. A scroll or resize that comes after
  // none for a few seconds is logged.
  private void adjusted() {
    if (window == null) {
      return;
    }
    long now = System.nanoTime();
    if (Debug.DEBUG && (!isAdjusted || now - adjustTime >= ADJUST_LOG_INTERVAL_NANOS)) {
      Debug.println("embedded web browser's pane scrolled or resized");
    }
    adjustTime = now;
    isAdjusted = true; // After adjustTime, which isAdjusted() reads after this
  }

  // Whether the user scrolled the pane or it was resized (see adjusted()) in the last nanos nanoseconds
  public boolean isAdjusted(long nanos) {
    return isAdjusted && System.nanoTime() - adjustTime < nanos;
  }

  // Fits the pane's window to the pane's component's window, and the web browser's window to the pane's window, if they don't fit (the web browser sizes its
  // window itself when it shows it). The web browser's window can be taller than the pane's window, and scrolled up in it (see scroll()), and it isn't made
  // smaller than its minimum size (see updateMinSize()): the pane's window clips it. Asynchronously, so that a web browser that's busy or hung can't hold up
  // the caller.
  private void refit(boolean isFrameChanged) {
    HWND parent = canvasWindow, holder = holderWindow;
    RECT client = new RECT();
    if (parent != null && User32.INSTANCE.GetClientRect(parent, client)) {
      if (holder != null && isParked) {
        moveHolder(holder, parent);
      }
      fit(paneWindow, parent, 0, client.right, client.bottom, false);
      int windowHeight = Math.max(Math.max(client.bottom, scrollHeight), minHeight);
      fit(window, parent, Math.max(Math.min(scrollY, windowHeight - client.bottom), 0), Math.max(client.right, minWidth), windowHeight, isFrameChanged);
    }
  }

  // Makes the window (if any) that big, at the left of its parent, the client area of the window that contains it, and y pixels above its top
  private static void fit(HWND hwnd, HWND container, int y, int width, int height, boolean isFrameChanged) {
    RECT containerRect = new RECT(), rect = new RECT();
    if (hwnd != null && User32.INSTANCE.GetWindowRect(container, containerRect) && User32.INSTANCE.GetWindowRect(hwnd, rect) && (isFrameChanged
            || rect.left != containerRect.left || rect.top != containerRect.top - y || rect.right - rect.left != width || rect.bottom - rect.top != height)) {
      User32.INSTANCE.SetWindowPos(hwnd, null, 0, -y, width, height, WinUser.SWP_NOZORDER | WinUser.SWP_NOACTIVATE | WinUser.SWP_ASYNCWINDOWPOS
              | (isFrameChanged ? WinUser.SWP_FRAMECHANGED : 0));
    }
  }

  // Asks the web browser's window for its minimum size, as Windows asks a window that's being resized, once it has answered a ping (so it doesn't hang).
  // When its window is made smaller, the web browser makes it that big again itself, so refit() would otherwise resize it again and again while the pane is
  // smaller.
  private void updateMinSize(HWND hwnd, Memory minMaxInfo, DWORDByReference result) {
    minMaxInfo.clear();
    minMaxInfo.setInt(MAX_TRACK_SIZE_OFFSET, Integer.MAX_VALUE); // The largest size, which the window procedure lowers to its own maximum, if it has one
    minMaxInfo.setInt(MAX_TRACK_SIZE_OFFSET + 4, Integer.MAX_VALUE);
    if (User32.INSTANCE.SendMessageTimeout(hwnd, WM_GETMINMAXINFO, new WPARAM(0), new LPARAM(Pointer.nativeValue(minMaxInfo)), WinUser.SMTO_ABORTIFHUNG,
            1_000, result).longValue() != 0) {
      minWidth = Math.max(minMaxInfo.getInt(MIN_TRACK_SIZE_OFFSET), 0);
      minHeight = Math.max(minMaxInfo.getInt(MIN_TRACK_SIZE_OFFSET + 4), 0);
    }
  }

  // Runs the watchdog: finds the web browser's main window if the event thread missed it, keeps it and the pane's window fitted to the pane, and, once it has
  // shown, pings it every half second (and then asks for its minimum size: see updateMinSize()) and stops its process once it hasn't answered for
  // HANG_TIMEOUT_NANOS (counted from the first ping that it didn't answer)
  private void watch() {
    try {
      long nextFindTime = System.nanoTime(), nextPingTime = System.nanoTime(), firstMissTime = 0, parkMissTime = 0;
      int numMisses = 0; // The pings in a row that the web browser didn't answer
      boolean isShown = false;
      DWORDByReference result = new DWORDByReference();
      Memory minMaxInfo = new Memory(MINMAXINFO_SIZE);
      while (!isClosed.get() && !isFailed.get()) {
        Thread.sleep(100);
        refit(false);
        // VidMasta's window minimized without the pane's window in its hidden window, or restored with it still there (see park()), for a second: an event
        // that was missed or a move that failed, so the event thread does it again, once a second while that lasts
        HWND frame = frameWindow;
        int threadId = eventThreadId;
        if (frame != null && paneWindow != null && canvasWindow != null && threadId != 0 && User32Extra.INSTANCE.IsIconic(frame) != isParked) {
          long now = System.nanoTime();
          if (parkMissTime == 0) {
            parkMissTime = now;
          } else if (now - parkMissTime >= TimeUnit.SECONDS.toNanos(1)) {
            parkMissTime = now;
            User32.INSTANCE.PostThreadMessage(threadId, WM_PARK, new WPARAM(0), new LPARAM(0));
            if (Debug.DEBUG) {
              Debug.println("embedded web browser's pane window " + (isParked ? "still in its hidden window" : "not in its hidden window") + " a second after"
                      + " VidMasta's window was " + (isParked ? "restored" : "minimized") + ": moving it again");
            }
          }
        } else {
          parkMissTime = 0;
        }
        HWND hwnd = window;
        if (hwnd == null) {
          if (caught.get() == null && System.nanoTime() - nextFindTime >= 0) {
            findWindow();
            nextFindTime = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(250);
          }
          continue;
        }
        if (!User32.INSTANCE.IsWindow(hwnd)) {
          isWindowClosed = true;
          disableCancel();
          return;
        }
        // Until the web browser shows its window, the window gets no input, so it can't hold up VidMasta's
        if (!isShown) {
          if ((User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_STYLE) & WinUser.WS_VISIBLE) == 0) {
            continue;
          }
          isShown = true;
        }
        long pingTime = System.nanoTime();
        if (pingTime - nextPingTime < 0) {
          continue;
        }
        nextPingTime = pingTime + TimeUnit.MILLISECONDS.toNanos(500);
        // Unanswered if there's no answer within a second, or at once if Windows already calls the window hung (it has had input waiting for 5 seconds), so
        // every half second to every 1.1 seconds (a second's wait, then the 100 ms sleep) while the web browser doesn't answer
        if (User32.INSTANCE.SendMessageTimeout(hwnd, WM_NULL, new WPARAM(0), new LPARAM(0), WinUser.SMTO_ABORTIFHUNG, 1_000, result).longValue() != 0) {
          numMisses = 0;
          updateMinSize(hwnd, minMaxInfo, result);
        } else if (++numMisses == 1) {
          firstMissTime = pingTime;
        } else if (numMisses >= MIN_NUM_MISSED_PINGS && System.nanoTime() - firstMissTime >= HANG_TIMEOUT_NANOS && User32.INSTANCE.IsWindow(hwnd)) {
          if (Debug.DEBUG) {
            Debug.println("embedded web browser stopped: it didn't answer " + numMisses + " pings in " + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()
                    - firstMissTime) + "s");
          }
          disableCancel();
          stopProcess(hwnd);
          enableFrame();
          isWindowClosed = true;
          return;
        }
      }
    } catch (InterruptedException e) {
      // close()
    } catch (Throwable t) {
      if (Debug.DEBUG) {
        Debug.print(t);
      }
    }
  }

  // A modal window of the web browser's (such as its file dialog) disables the window that owns it, which for the window in the pane is VidMasta's window (a
  // child window's owned windows are its top-level window's), until it closes, which it never does once the web browser's process has been stopped. So then
  // VidMasta's window is enabled again, unless VidMasta disabled it itself (as it does for its own modal dialogs).
  private void enableFrame() {
    HWND frame = frameWindow;
    Window frameComponent = SwingUtilities.getWindowAncestor(canvas);
    if (frame == null) {
      return;
    }
    SwingUtilities.invokeLater(() -> {
      try {
        if (!User32.INSTANCE.IsWindowEnabled(frame) && (frameComponent == null || frameComponent.isEnabled()) && Arrays.stream(Window.getWindows()).noneMatch(
                window -> window instanceof Dialog && window.isShowing() && ((Dialog) window).isModal())) {
          User32Extra.INSTANCE.EnableWindow(frame, true);
          if (Debug.DEBUG) {
            Debug.println("VidMasta's window enabled again, as the embedded web browser was stopped while it was disabled");
          }
        }
      } catch (Throwable t) {
        if (Debug.DEBUG) {
          Debug.print(t);
        }
      }
    });
  }

  // Stops the process with the window, and waits up to 5 seconds for the window to go. It goes once its thread has ended, which can be seconds before the
  // process has exited (as on a Windows 10 computer with little memory), so this doesn't wait for that. Not by a process ID saved earlier, which a new
  // process could have by now.
  private static void stopProcess(HWND hwnd) {
    IntByReference processId = new IntByReference();
    User32.INSTANCE.GetWindowThreadProcessId(hwnd, processId);
    HANDLE process;
    if (processId.getValue() == 0 || (process = Kernel32.INSTANCE.OpenProcess(WinNT.PROCESS_TERMINATE | WinNT.SYNCHRONIZE, false, processId.getValue()))
            == null) {
      return;
    }
    try {
      Kernel32.INSTANCE.TerminateProcess(process, 1);
      long endTime = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (Kernel32.INSTANCE.WaitForSingleObject(process, 20) == WinError.WAIT_TIMEOUT && User32.INSTANCE.IsWindow(hwnd) && System.nanoTime() - endTime
              < 0) {
        // The process hasn't exited, and its window is still there
      }
    } finally {
      Kernel32.INSTANCE.CloseHandle(process);
    }
  }
}

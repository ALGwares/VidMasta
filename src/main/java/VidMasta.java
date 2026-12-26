
import debug.Debug;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.JOptionPane;
import main.Main;

// The name of this class (it must be in the default package) is used by Mac's menu bar and Info window.
public class VidMasta {

  public static void main(String[] args) {
    try {
      if (System.getProperty("startFlag", "").contains("true") || ((Supplier<Integer>) () -> {
        try {
          Class<?> versionClass = Class.forName("java.lang.Runtime$Version");
          return (Integer) versionClass.getMethod("feature").invoke(versionClass.getMethod("parse", String.class).invoke(null, System.getProperty(
                  "java.version")));
        } catch (Exception e) { // Ignore
          return 0;
        }
      }).get() < 17) {
        Main.init();
        return;
      }

      String java = System.getProperty("java.home", "java");
      List<String> command = new ArrayList<>(Arrays.asList(java + (java.equals("java") ? "" : File.separator + "bin" + File.separator + "java"), "-cp",
              System.getProperty("java.class.path")));
      for (String modulePackage : new String[]{"java.base/sun.security.action", "java.desktop/sun.awt.shell", "java.base/java.net",
        "java.base/sun.nio.ch", "java.desktop/sun.swing", "java.desktop/javax.swing.plaf.synth", "java.desktop/sun.swing.plaf.synth",
        "java.desktop/sun.swing.table", "java.desktop/javax.swing.plaf.basic", "java.base/java.lang"}) {
        if (hasPackage(modulePackage)) { // Java warns about opening a package it no longer has (such as sun.security.action in newer versions)
          command.add("--add-opens");
          command.add(modulePackage + "=ALL-UNNAMED");
        }
      }
      command.addAll(Arrays.asList("--enable-native-access=ALL-UNNAMED", "-DstartFlag=\"true\"", VidMasta.class.getName()));
      Process process = (new ProcessBuilder(command)).redirectErrorStream(true).start();
      if (Debug.DEBUG) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
          String line;
          while ((line = br.readLine()) != null) {
            Debug.println(line);
          }
        }
        process.waitFor();
      }
    } catch (Exception e) {
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      JOptionPane.showMessageDialog(null, "Startup error: " + e, VidMasta.class.getSimpleName(), JOptionPane.ERROR_MESSAGE);
    }
  }

  // modulePackage is module/package. Reflection, as this class must also run on Java 8, which has no modules.
  private static boolean hasPackage(String modulePackage) {
    int slash = modulePackage.indexOf('/');
    try {
      Class<?> moduleLayerClass = Class.forName("java.lang.ModuleLayer");
      Optional<?> module = (Optional<?>) moduleLayerClass.getMethod("findModule", String.class).invoke(moduleLayerClass.getMethod("boot").invoke(
              null), modulePackage.substring(0, slash));
      return module.isPresent() && ((Set<?>) Class.forName("java.lang.Module").getMethod("getPackages").invoke(module.get())).contains(
              modulePackage.substring(slash + 1));
    } catch (Exception e) { // Open it anyway, as before
      if (Debug.DEBUG) {
        Debug.print(e);
      }
      return true;
    }
  }

  private VidMasta() {
  }
}

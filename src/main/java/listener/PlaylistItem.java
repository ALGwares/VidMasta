package listener;

import java.io.File;

public interface PlaylistItem {

  boolean canPlay();

  boolean isActive();

  boolean isStoppable();

  void play(boolean force);

  void stop();

  boolean canOpen();

  void open();

  String groupID();

  String uri();

  String link();

  File groupFile();

  int groupIndex();

  Long groupDownloadID();

  String name();

  boolean canBan();

  // Whether it downloads a video (from a torrent file or a magnet link), rather than only searching for one (such as the next episode) or for a subtitle
  boolean isDownload();
}

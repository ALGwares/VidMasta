package listener;

import java.io.File;
import java.util.List;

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

  // The IDs of the item's download, which bans are saved by: its ID, then any other that older versions gave it, so that bans they saved still apply
  List<Long> groupDownloadIDs();

  String name();

  boolean canBan();

  // Whether it downloads a video (from a torrent file or a magnet link), rather than only searching for one (such as the next episode) or for a subtitle
  boolean isDownload();
}

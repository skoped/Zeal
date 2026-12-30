# Download manager

`DownloadManager` (`app/src/main/java/com/zeal/app/data/repository/DownloadManager.kt`)
is the single place for every download: ROM `.vrom` files from the ROMs tab,
and the Waydroid `system.zip` / `vendor.zip` files from the Get Android catalog.

- **Queue**: one download runs at a time, the rest wait in order
  (`DownloadQueue`, `app/src/main/java/com/zeal/app/domain/DownloadQueue.kt`).
- **Persistence**: item state is saved to `files/downloads/downloads.json`
  after every change. Partial data stays in `<name>.part` (plus `.part.meta`)
  next to the destination. On app restart, a download that was running becomes
  Paused with its bytes kept; queued items wait; the user presses Resume.
- **Pause and resume**: Pause cancels the transfer coroutine only; the partial
  file and its resume record are kept. Resume queues the item again and
  `ResumableDownloader` continues with `Range: bytes=<done>-`.
- **Transfer behaviour**: the build-3 `ResumableDownloader` is reused unchanged
  (Range resume, ETag/Last-Modified and total size checks, retries with backoff,
  stall watchdog, mirror list from `DownloadMirrors`).
- **Space check**: before an item starts, `ResourceChecks.downloadSpaceRefusal`
  compares free bytes with remaining bytes plus a safety margin; a short phone
  fails the item with a clear message instead of running out of space.
- **Failures**: the item shows Failed with a plain message (for example
  "Download of X failed after 6 attempts: no new data for 30 s") and a Retry
  button. Retry keeps the partial file.
- **UI**: Settings → Downloads lists every item with bytes done, total bytes,
  speed and state, and shows free space. Rows offer Pause, Resume, Retry and
  Remove.

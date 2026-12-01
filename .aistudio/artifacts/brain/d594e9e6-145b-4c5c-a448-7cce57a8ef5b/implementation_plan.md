# Phase 19A — Exercise Media: GIF, Animated WebP, and MP4 (Revised Plan H1–H8)

## Summary
Implementation plan for **Phase 19A: Exercise Media**, supporting GIF, animated WebP, and silent looping MP4 videos mixable per exercise, without changing Room database schemas or adding Gradle dependencies.

## Approved Revisions (H1–H8)
- **H1 (Aspect Ratio)**: `fitInside(containerW, containerH, videoW, videoH): Size` preserves aspect ratio without exceeding container bounds (zero/negative inputs return container size). `OnVideoSizeChangedListener` updates dimensions; `TextureView` is centered inside the square container.
- **H2 (MediaPlayer State Machine)**: Encapsulated in `VideoPlaybackAdapter` using `VideoPlayerHandle` abstraction and factory injection in `VideoMediaDisplay`:
  - Uses `prepareAsync()` and `OnPreparedListener` only.
  - Guards `start()` with `prepared && surfaceReady && resumed` and `pause()` with `prepared && playing`.
  - Cleanup calls `release()` only inside `try/catch` blocks (never `stop()`/`reset()`).
  - Closes `AssetFileDescriptor` in a `finally` block immediately after `setDataSource`.
- **H3 (Compression & Open Failures)**: Adds `androidResources { noCompress += listOf("mp4") }` to `app/build.gradle.kts`; treats `FileNotFoundException` as media failure showing the fallback placeholder.
- **H4 (Manifest Version)**: `app/src/main/assets/exercises/gifset/manifest.json` remains `dataVersion: 1001`; bump rules documented in `docs/EXERCISE_MEDIA.md`.
- **H5 (`isPhotoSet`)**: Uses `mediaType != "GIF" && mediaType != "VIDEO" && mediaType != "NONE" && mediaList.isNotEmpty()`.
- **H6 (`MediaKindTest`)**: Covers uppercase `.GIF`/`.MP4`, `"a.gif.mp4"`, leading-dot `".mp4"` -> `NONE`, empty string, and `"media/x.MP4"`.
- **H7 (MP4 Thumbnails)**: Uses `MediaMetadataRetriever.getFrameAtTime(0, OPTION_CLOSEST_SYNC)`, scales via `calculateInSampleSize`, releases retriever and closes `AssetFileDescriptor` in `finally`, and catches failures safely.
- **H8 (Developer Docs)**: `docs/EXERCISE_MEDIA.md` covers H.264 `yuv420p` baseline/main encoding, `-an`, `<= 720p`, `3–10s`, `-movflags +faststart`, avoiding HEVC/VP9, and `dataVersion` bump instructions.

## File List & Tests
- Production: `app/build.gradle.kts`, `ExerciseMediaKind.kt`, `ExerciseImporter.kt`, `ThumbnailCache.kt`, `VideoPlaybackAdapter.kt`, `VideoMediaDisplay.kt`, `ExerciseDetailScreen.kt`.
- Docs & Changelog: `docs/EXERCISE_MEDIA.md`, `CHANGELOG.md`.
- Tests:
  - Pure JVM: `MediaKindTest.kt`, `VideoPlaybackAdapterTest.kt`
  - Robolectric/Compose ("needs Android Studio run"): `ExerciseImporterMediaTest.kt` (uses `org.json.JSONObject`), `ExerciseMediaLayoutTest.kt`

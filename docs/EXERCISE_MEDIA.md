# Exercise Media Formats

This document explains how exercise demonstration media works, how to add or replace media assets in an exercise pack, and recommended encoding settings.

## Supported Formats

Within an animated pack (`"mediaType": "GIF"` in `manifest.json`), exercises can freely mix formats on a per-exercise basis via the `"media"` field in `exercises.jsonl`:

- **GIF (`.gif`)** — Stored with `media_type = "GIF"`. Decoded via `ImageDecoder` on Android 9+ (API 28+) and first-frame `BitmapFactory` on Android 8.x (API 26–27).
- **Animated WebP (`.webp`)** — Stored with `media_type = "GIF"`. Decoded via `ImageDecoder` on Android 9+ and `BitmapFactory` on Android 8.x.
- **MP4 Video (`.mp4`)** — Stored with `media_type = "VIDEO"`. Played as a silent (`setVolume(0f, 0f)`), infinitely looping video in a `TextureView` sized proportionally inside the detail container via `MediaPlayer`.
- **Multi-photo sequences (`"mediaType": "PHOTOS"`)** — Stored with `media_type = "PHOTOS"`. Uses the `"images"` array in `exercises.jsonl` and cross-fades between static images.
- **Missing or unsupported files** — Resolved as `media_type = "NONE"` and counted in the importer's `noMedia` report. The UI displays the fallback placeholder.

## Exercise List Thumbnails

- GIF and WebP thumbnails decode a downsampled bitmap off the main thread (`Dispatchers.IO`).
- MP4 thumbnails extract a sync frame at `t = 0` via `MediaMetadataRetriever.getFrameAtTime(0, OPTION_CLOSEST_SYNC)`, downsample using `calculateInSampleSize`, and cache in the in-memory LRU `ThumbnailCache`.
- `.mp4` assets are declared uncompressed via `androidResources { noCompress += listOf("mp4") }` in `app/build.gradle.kts` so `AssetManager.openFd(...)` works without streaming decompression.

## Updating Media and Triggering Re-Import

When you add or change a media file, bump `dataVersion` in that pack's `manifest.json` by 1; the app re-imports on next launch; exercise keys stay stable.

For example, in `app/src/main/assets/exercises/gifset/manifest.json`:

1. Place the new or updated `.gif`, `.webp`, or `.mp4` file in `app/src/main/assets/exercises/gifset/media/`.
2. Reference its filename in `app/src/main/assets/exercises/gifset/exercises.jsonl` (e.g., `"media": "0001.mp4"`).
3. Increment `"dataVersion"` by `1` in `manifest.json` (e.g., `1001` -> `1002`).
4. Because exercise primary keys (`${sourceKey}:${id}`) remain unchanged, existing workout logs and saved routines stay linked.

## Recommended MP4 Encoding Settings

For reliable playback across Android devices and small APK size, encode MP4 loops with:

- **Codec & pixel format:** H.264 (`libx264`), `yuv420p`, `baseline` or `main` profile.
- **Audio:** No audio track (`-an`).
- **Resolution:** At most 720p (e.g., `480x480` or `720x720`).
- **Duration:** Short seamless loop, about 3 to 10 seconds.
- **Container flags:** `-movflags +faststart` so metadata (`moov` atom) is at the front of the file.
- **Avoid HEVC (H.265) and VP9 in MP4** because hardware/software decoder support varies across devices.
- Animated WebP and GIF are supported, but H.264 MP4 is usually much smaller for equivalent visual quality.

Example `ffmpeg` command:

```bash
ffmpeg -i input.gif -an -c:v libx264 -profile:v main -pix_fmt yuv420p \
  -vf "scale='min(720,iw)':'min(720,ih)':force_original_aspect_ratio=decrease,pad=ceil(iw/2)*2:ceil(ih/2)*2" \
  -movflags +faststart -t 10 output.mp4
```

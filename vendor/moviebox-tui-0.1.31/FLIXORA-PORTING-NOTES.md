# MovieBox-Tui v0.1.31 source snapshot

Upstream: https://github.com/mesamirh/MovieBox-Tui
Pinned release commit: b2fdf9b

This is an audited source baseline for the FLIXORA Android port. It is not
yet compiled into the APK or connected to ExoPlayer.

FLIXORA retains its native ExoPlayer UI. The Android port must adapt the
provider session/signing and host failover, stream recovery, DASH/HTTP relay
and manifest rewriting, stream cache, and download/range logic behind JNI.
The upstream terminal UI and external-player launcher are intentionally not
part of the Android runtime.

Upstream declares MIT OR Apache-2.0. Both license texts are included here.
Preserve attribution and notices in derived work.

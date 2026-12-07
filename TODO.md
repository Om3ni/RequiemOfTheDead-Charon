# TODO

Debt found outside the change in hand. One line each: what, where, who found it.
Paid items are struck through, never deleted.

- ~~`test.bat:18` and `build.bat:22` put the `*.java` wildcard inside quotes, so the Windows Java launcher passes it to `javac` unexpanded and javac fails with "Invalid filename: ...\*.java". Neither script can compile as written; expand the sources another way (e.g. an `@argfile` built with `dir /b /s`). Found by Claude, 2026-12-06, running `test.bat` with Zulu 25.0.5.1.~~ Paid 2026-12-06: both scripts `cd` to the repo and pass unquoted repo-relative sources.

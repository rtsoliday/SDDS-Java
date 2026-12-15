# SDDS-Java release notes

## 6.0

### Library

* Reads and writes SDDS protocols 1 to 6, including SDDS6 enums in parameters, arrays and columns. Files are written at the lowest protocol version that can hold them, so files without enums stay readable by older programs.
* `longdouble` and `ulong64` values are kept exactly. Adds XZ and LZMA files in pure Java, column-major output, and UTF-8 strings that keep non-UTF-8 bytes.
* `writeFile` checks every page before opening the output, so a value that cannot be written leaves an existing file alone. An I/O failure such as a full disk is different: `writeFile` returns false, but the file has already been cut short, because it is rewritten in place. Write to a new name and rename it where that matters, as SDDSedit does.
* String setters now read `nan` and `inf` as C does, in any case. They used to store 0.
* A NUL byte in a value, row count or array size in ASCII data is now an error, instead of giving a shortened value. The C reader usually fails on these too, though not always.
* No public method was removed.

### SDDSedit

* Rebuilt to follow the Qt `sddseditor` in layout, menus, shortcuts and behavior. See the README and **Info → Help**.
* Adds row filters, sorting, search and replace, formula tools, a date display for time columns, an array viewer, CSV export, plotting through `sddsplot`, HDF export through `sdds2hdf`, and the New File dialog.
* Saves are staged, checked and then swapped in. A read-only file or one locked by an SDDS program is refused. Saving through a link to a versioned file writes a new version. The new file keeps the old one's permissions and group, and a link keeps its spelling, so a relative link stays relative.
* Saves and exports follow chains of links to the file at the end, and resolve `..` as the system does. A loop of links or a folder the system cannot find is refused. If a file's group cannot be kept, the Saved message says so and the new file's group gets only what everyone else had.
* **Info → Help** has an **Enum values** topic, as in the Qt editor.
* `jsddsEdit` now passes a file name to the editor.

### jsdds3dplot

* New standalone Java 11 surface and scatter viewer for SDDS parameter grids and XYZ columns. The `jsdds3dplot` command supports files, `-pipe=input` and `-usage`. The earlier Java 3D and VisAD dependencies are no longer needed.
* Adds bar, waterfall, trajectory, wireframe, heat map and contour views, multi-file overlays, page sweeps, 2D arrays, column matrices and optional inverse-distance interpolation.
* Adds profiles, region and distance measurements, beam statistics and SDDS data export. Plot presets, reproducible commands, live refresh and animated GIF export complement the PNG and JPEG support.

### Requirements and packaging

* Java 11 or newer. The jars now target Java 11 whichever JDK builds them.
* The RPM and all three jars now include `LICENSE`.
* `rpm/build.tcl` now exits with an error when `rpmbuild` fails.
* `java -jar SDDS.jar` was never able to run. The library jar no longer names a main class.

### Platforms tested for 6.0

* Linux x86_64 on 12 distributions and versions using OpenJDK 11, 17, 21 and 25. The installed packages passed C interoperability tests and both applications opened on a virtual display.
* Windows x64 with JDK 17.0.2. Tests covered the installed applications, C interoperability with 8-byte long doubles, editing, plotting, and HDF5 and PNG export.
* Apple silicon on macOS 26.6.2 with Oracle JDK 17.0.2. Tests covered C interoperability, native plotting and selected editor GUI operations.

### Known limits

* `field_length` is shown and can be edited, but the library always writes 0.
* A save replaces the file, so you become its owner, and any other hard links to the old file keep the old contents.
* A plot left open after the editor closes can no longer zoom, because the snapshot it reads is removed with the editor.
* HDF export depends on `sdds2hdf`, which cannot write some types, such as `longdouble` and `ulong64`. The editor then reports the failure and keeps any existing file.
* In SDDS1 to SDDS5 headers, text containing `"` gains a backslash on every save. The C toolkit does the same, and SDDS6 headers do not.
* The library's string setters store 0 for text that is not a number, and numeric setters wrap values out of range for the type. SDDSedit checks values first.

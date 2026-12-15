# SDDS-Java

A pure‑Java implementation of the **Self‑Describing Data Sets (SDDS)** file protocol, developed at the Advanced Photon Source (APS). The library lets any Java application read, manipulate, and write SDDS files – the same binary format used by the C, Fortran, Tcl/Tk, Python and MATLAB toolkits distributed with the APS SDDS suite. A small Swing application, **SDDSedit**, is included for quick inspection and editing of SDDS files.

---

## Features

* **Pure Java** – no native libraries or JNI required.
* Reads and writes SDDS protocols 1 to 6, including native SDDS6 categorical enums.
* Supports all SDDS data types in parameters, columns and arrays, with `longdouble` and `ulong64` values kept exactly.
* Both binary byte orders and both binary major orders, plus ASCII.
* Plain, gzip (`.gz`) and XZ/LZMA (`.xz`, `.lzma`) files, chosen by file name as in the C library.
* Handles unlimited numbers of pages (tables) per file.
* `SDDSedit.jar` – Swing editor for visualising and editing SDDS files.
* `SDDS3Dplot.jar` – interactive 3D plots, profiles, beam statistics and SDDS, image and GIF export.

---

## Quick start

### Prerequisites

* **JDK 11** or newer (tested with OpenJDK 11 and 17). The jars target Java 11 whichever JDK builds them.
* GNU `make` (or run the `javac`/`jar` commands manually).

### Building everything

```bash
# Clone the repo
$ git clone https://github.com/rtsoliday/SDDS-Java.git
$ cd SDDS-Java

# Compile the library, editor and 3D plotter
$ make
```

Artifacts are written to the **`javalib/`** directory:

| Jar | Description |
| --- | --- |
| `SDDS.jar` | Core SDDS library – add to your project’s class‑path. |
| `SDDSedit.jar` | Stand‑alone GUI editor, which includes the library. |
| `SDDS3Dplot.jar` | Stand-alone 3D plotter, which includes the library. |

To rebuild from scratch run `make clean && make`.

---

## Using the library

```java
import SDDS.java.SDDS.*;

public class ExampleWrite {
    public static void main(String[] args) {
        SDDSFile file = new SDDSFile("beam.sdds", true); // true for binary

        file.defineParameter("charge", "Q", "pC", "bunch charge", null, SDDSUtil.SDDS_DOUBLE, null);
        file.defineColumn("x", "x", "m", "horizontal position", null, SDDSUtil.SDDS_DOUBLE, 0);
        file.defineEnumColumn("state", "0:OFF,10:ON,-1:FAULT");

        double[] x = new double[1000];
        int[] state = new int[1000];
        for (int i = 0; i < 1000; i++) {
            x[i] = Math.sin(i * 0.01);
            state[i] = i % 2 == 0 ? 10 : 0;
        }
        file.setParameter("charge", 5.6, 1);
        file.setColumn("x", x, 1);
        file.setColumn("state", state, 1);

        if (!file.writeFile())
            file.printErrors();
    }
}
```

From the source checkout after building the JARs, save the example as `ExampleWrite.java`. On Linux or macOS, run

```bash
$ javac -classpath javalib/SDDS.jar ExampleWrite.java
$ java  -classpath .:javalib/SDDS.jar ExampleWrite
```

On Windows, open Command Prompt in the same directory. Use a semicolon to separate the classpath entries.

```bat
javac -classpath "javalib\SDDS.jar" ExampleWrite.java
java -classpath ".;javalib\SDDS.jar" ExampleWrite
```

---

## Binary long double files on Windows and Apple silicon

Java defaults to 16-byte storage for `longdouble`. When exchanging files with native tools, check the file layout first. For files that use 8-byte values, set `SDDS_LONGDOUBLE_64BITS=1` only for the process or session that handles them. This selects the storage format and does not add precision.

On Windows, open a new Command Prompt in the folder containing the installed JARs. Replace the example path with your file and close the prompt when finished.

```bat
set "SDDS_LONGDOUBLE_64BITS=1"
java -jar SDDSedit.jar "C:\data\legacy.sdds"
```

On Apple silicon, set the variable for one command.

```sh
SDDS_LONGDOUBLE_64BITS=1 jsddsEdit "legacy.sdds"
```

Leave the variable unset for 16-byte files. See the [Windows guide](https://www.aps.anl.gov/Accelerator-Operations-Physics/Software/installationGuide_WIN32#sdds-java) and [macOS guide](https://www.aps.anl.gov/Accelerator-Operations-Physics/Software/installationGuide_OSX#sdds-java).

## SDDS6 enums

SDDS6 adds the `enum` type (type ID 12, `SDDSUtil.SDDS_ENUM`) to parameters, arrays and columns. A value is a signed 32-bit code with a label from a required dictionary such as `0:OFF,10:ON,-1:FAULT`. Files carry codes. This library follows the contract in the SDDS toolkit's [`SDDSlib/doc/enums.md`](https://github.com/rtsoliday/SDDS/blob/master/SDDSlib/doc/enums.md), and writes SDDS6 only when a layout has an enum, so other files stay readable by older programs.

| Task | Methods |
| --- | --- |
| Define | `defineEnumColumn`, `defineEnumParameter`, `defineEnumArray` |
| Query a mapping | `getColumnEnumValues`, `getParameterEnumValues`, `getArrayEnumValues`, and the matching `get...EnumDefinition` |
| Set checked codes | The integer `setColumn`, `setParameter` and `setArray` overloads, and strings holding complete decimal codes |
| Set by label | `setColumnLabels`, `setParameterLabel`, `setArrayLabels` |
| Get codes and labels | `getColumnEnumCodes`, `getColumnEnumLabels`, and the parameter and array equivalents |
| Replace a mapping or change type | `convertColumn`, `convertParameter`, `convertArray`, which remap by exact label or convert to and from `long` and `string` |
| Guard an exporter | `checkEnumExport` |

`SDDSEnumDefinition` is the dictionary itself: lookups in both directions, `remap`, order-independent `equals`, and `setReaderLimits` for the per-thread header limits (16 MiB per layout command and 1 MiB per mapping by default).

Enums are categorical, so numeric setters and casts reject them, and the generic getters return `SDDSEnumValue` objects rather than numbers. An unset value holds code 0, which is valid only if the dictionary maps it; nothing else is substituted, and `writeFile` refuses to write an unmapped value and names it, leaving any existing file alone. An I/O failure such as a full disk is different: `writeFile` returns false, but the file has already been cut short, because it is rewritten in place.

```java
SDDSFile file = new SDDSFile("states.sdds");
file.readFile();
int index = file.getColumnIndex("state");
String mapping = file.getColumnEnumValues(index);   // "0:OFF,10:ON,-1:FAULT"
int[] codes = file.getColumnEnumCodes(index, 1);    // {10, 0, -1}
String[] labels = file.getColumnEnumLabels(index, 1); // {"ON", "OFF", "FAULT"}
file.setColumn(index, new int[] { 42 }, 1, 1);      // false: 42 is not mapped
file.convertColumn(index, SDDSUtil.SDDS_ENUM, "7:OFF,8:ON,9:FAULT"); // codes follow the labels
```

Limits of a pure Java implementation:

* A page is limited to the size of a Java array, about 2<sup>31</sup> rows. Larger pages in a file are reported as errors.
* XZ input supports the LZMA2 filter, which is what the `xz` program and the SDDS toolkit use unless told otherwise. BCJ and delta filters are reported as errors.
* XZ output is valid but its ratio is below that of liblzma, because the encoder is deliberately simple.
* `&associate` commands are ignored, as they are in the toolkit's default build.
* Files compressed with the old `compress` and `freeze` programs (`.Z`, `.F`) are not unpacked.

---

## SDDSedit – graphical editor

```bash
$ java -jar javalib/SDDSedit.jar data.sdds
```

`SDDSedit` is modeled on the Qt `sddseditor` in the SDDS toolkit: the same layout, menus, shortcuts and behavior, in pure Java. **Info → Help** (F1) has the full guide, and it is searchable.

* **Panels.** Parameters, columns and arrays each have a panel that can be collapsed and resized. Parameters wrap into side-by-side groups, and column headers show each type and its units. The outline on the left summarizes the file and jumps to any definition.
* **Editing.** A click edits a cell, and typing replaces its text. To select separate cells, use Command-click on macOS or Ctrl-click on Windows and Linux. Shift-click or drag to select a range. Press Esc to clear the selection. Copy and paste use tab-separated text. Undo and redo cover cell edits and structural changes, but history does not cross a page change, and it keeps only what fits in about a quarter of Java's memory. Values are checked against their type.
* **Rows.** Sort, insert and delete rows, or use **Filter rows** to view only rows that pass an expression such as `x>0 && Status=="OK"`. This never changes the file. A numeric column with Time in its name can display as a local or UTC date.
* **Formulas.** Fill Series, Apply Numerical Expression and Apply Text Formula work on the selected cells. Integers of up to 64 bits are computed exactly, and long double cells keep their digits through `+ - * /`.
* **Arrays.** **Array viewer** opens a window with any two dimensions as the grid, sliders for the others, and an optional heatmap. Its edits share the main window's undo history.
* **Definitions.** The insert and attributes dialogs change definitions, and dragging a column or array header reorders it. **File → New** builds a file from nothing.
* **Saving.** A save is written beside the destination, checked, and only then replaces it, so a failed save leaves the old file as it was. A read-only file, or one locked by an SDDS program, is refused. Saving or exporting through symbolic links replaces the file at the end of them, and `..` means the parent of the real folder, as it does to the system. A loop of links, or a folder the system cannot find, is refused. Saving through a symbolic link to a versioned file such as `data.009` writes `data.010` and moves the link, which keeps its spelling, so a relative link stays relative. The new file keeps the old one's permissions and group, but you become its owner, and any other hard links to the old file keep the old contents. If the group cannot be kept, as when the old file's group is one you have left, the Saved message says so, and the new file's group gets only what everyone else had. The save format switch in the toolbar chooses ASCII or binary.
* **Other programs.** **Plot** runs `sddsplot` on a snapshot, which is removed when the editor closes, so a plot left open after that can no longer zoom. **Export CSV** is built in. **Export HDF** runs `sdds2hdf`, because writing HDF natively needs a library that pure Java does not have, and replaces the destination only if the program succeeds. Both programs must be on the PATH.

Enum values appear as `label (code)` and are edited by choosing from the states in the dictionary. New rows, pages and array elements start at the state of code 0 if the dictionary maps it. Otherwise they stay blank, and saving names the cell that needs a state. To replace a dictionary, edit **Enum mapping** in an element's attributes, writing a comma, colon or backslash in a label as `\,`, `\:` or `\\`: values are converted by label, and the change is refused if a label in use would be lost. The editor does not create enum elements or change their type; use `sddsmakedataset -enumValues` and `sddscast`. **Info → Help → Enum values** has the rest.

The window follows a dark desktop theme where the toolkit reports one. Set `SDDSEDIT_THEME` or the `sddsedit.theme` property to `light` or `dark` to choose.

---

## jsdds3dplot

Run `SDDS3Dplot/jsdds3dplot` from the checkout or `jsdds3dplot` after RPM installation.
On any platform you can use `java -jar javalib/SDDS3Dplot.jar` with the same options.
The JAR contains the SDDS reader and uses only the Java 11+ base and desktop modules.
It needs no VisAD, Java 3D, OpenGL installation or external plotting command.

```bash
# Launch the built-in example, then open or drop an SDDS file
SDDS3Dplot/jsdds3dplot

# Display a grid from sddshist2d
SDDS3Dplot/jsdds3dplot beam.h2d -grid=frequency

# Map an optional fourth column to color
SDDS3Dplot/jsdds3dplot particles.sdds -columns=x,y,energy,phase -mode=points

# Export without opening a window
SDDS3Dplot/jsdds3dplot -pipe=input -page=2 -output=surface.png -size=1200x850 < beam.h2d
SDDS3Dplot/jsdds3dplot -demo -view=0,90 -palette=viridis -output=top.jpg
```

Use `-usage` to list the options. Pages start at 1. The plotter reads ASCII and binary SDDS
files, including named gzip, XZ and LZMA files. Use `-pipe` or `-pipe=input` for uncompressed
SDDS on standard input. Without an input file the viewer shows synthetic example data.

* **Grid parameters.** `Variable1Name` and `Variable2Name` identify the X and Y variables.
  For each variable the reader uses the parameters ending in `Minimum`, `Interval` and
  `Dimension`. The second variable varies fastest. A file with only `NumberOfRows` and
  `NumberOfColumns` as grid parameters uses zero-based row and column coordinates.
  The number of samples must equal the product of the dimensions.
* **XYZ columns.** The first three numeric columns supply X, Y and Z by default when there
  is no grid metadata. Choose **XYZ columns** or use `-columns=X,Y,Z[,Color]` to override it.
  Auto mode draws a surface for a complete rectangular grid of unique coordinate pairs,
  regardless of row order. It draws other samples as points. For parameter grids select
  the height and optional color columns with `-grid=Z[,Color]`.
* **Values.** Coordinates use double precision. The viewer skips nonfinite samples and
  excludes text, character and enum columns from numeric selectors. The reader loads the
  file in memory. XYZ grid detection compares coordinates exactly.

### Layouts and comparisons

Choose **2D array**, **Matrix columns** or **Page sweep** in the Layout selector for
the following additional formats. Use an explicit layout for ambiguous files.

| Option | Input and axis order |
| --- | --- |
| `-array=Z[,X,Y]` | Numeric 2D array. Optional 1D coordinate arrays must match the first and second dimensions respectively. Use `-` for an index axis. |
| `-matrix=X,HLine*` | Rows supply X samples. Each matched numeric column supplies one Y position, numbered from zero. Use `-` for row indices. Quote wildcards in the shell. |
| `-pages=X,Time,Z` | Stack all pages with a numeric parameter on Y. Use `-` for one-based page numbers. All pages need identical X samples. |

For a matrix, type a list of column names or patterns with `*` and `?` in the Z
selector. For a page sweep select the parameter in Y. For a trajectory use
XYZ columns in path order. Waterfalls draw one X trace per Y position.

```bash
SDDS3Dplot/jsdds3dplot scan.sdds -pages=x,Time,current -mode=waterfall
SDDS3Dplot/jsdds3dplot camera.sdds '-matrix=Index,HLine*' -mode=heatmap
SDDS3Dplot/jsdds3dplot field.sdds -array=field,x,y -mode=wireframe
SDDS3Dplot/jsdds3dplot run1.h2d run2.h2d -grid=frequency -opacity=0.65
```

Open up to eight compatible files together. The first supplies the main palette,
page sequence and analysis data. Comparisons use labeled tints and shared limits.
They need matching field labels and units and either one page or the same page
count. Each layer contributes its nearest visible face to the depth-ordered blend.

### View and styling

Drag to rotate, shift-drag to pan, scroll to zoom and double-click to reset.
Heat maps and contour plots use a fixed top view. **Style** and **Apply settings**
control logarithmic scales, contour levels, lighting, opacity, custom palette stops,
titles, labels, font, annotation, export size and SDDS parameter text. Try
`-colors=182044,0fa88b,f9de77` or `-parameters=Time,Current`. Contours are evenly
spaced in displayed Z. Axis limits filter samples, color limits saturate the palette
and log scales omit nonpositive values.

```bash
SDDS3Dplot/jsdds3dplot -demo -mode=surface -lighting -contours=20 -colorScale=log \
    -view=45,30 -size=2400x1800 -output=beam.png
```

### Inspection and SDDS export

Click for a sample on the primary plot. Click again for coordinate changes and
Euclidean distance in raw XYZ units. Interpret that distance only for commensurate
axes. Ctrl-drag for a region. The viewer takes the XY bounds of samples under the
rectangle. A top view gives the most direct selection.

**Inspect** shows profiles through the selected sample or the highest Z sample by
default. **Save SDDS** writes the selected region or one profile with sample
number, X, Y, Z, color, page and an interpolation flag. Sample and page numbers
start at 1. Use `-sample=N` for an exact sample or `-probe=x,y` for the nearest
sample in normalized XY. `-from=N` sets the starting point for distance measurement.

```bash
SDDS3Dplot/jsdds3dplot -demo -region=-1,1,-1,1 -probe=0,0 -stats \
    -slice=x -export=profile.sdds
```

Statistics cover finite samples inside the selected XY bounds, independently of
the camera or visual clipping. RMS and population standard deviation describe Z.
Centroids and RMS widths weight each sample by positive Z without cell-area
weighting or baseline subtraction. FWHM uses linear interpolation at half the
profile maximum on either side of its highest sample. Missing crossings give
`n/a`. Profiles match X or Y coordinates exactly.

For scattered data, optional `-interpolate=64` estimates a 64 by 64 grid using
inverse squared distance in normalized XY, including outside the convex hull.
Coincident observations are averaged at a node. Interpolation changes the
samples used for analysis and export. The viewer labels estimates. The limit
is 512 samples per axis and 500 million sample-to-node distances.

### Playback, presets and batch work

The slider selects a page. **Play** uses the delay in milliseconds. **Reverse**
changes direction and **Loop** restarts at the end. **Fixed scales** computes
limits across pages. Set **Reload (s)** on the Style tab to a positive interval
to watch file modification times. Failed reloads keep the last readable data.

**Export image** uses the image dimensions on **Style** for PNG or JPEG. **Tools**
also offers a capture at the current view size, animated GIF export, reusable
presets and a shell command for the current plot. GIF output visits every page
in the chosen direction. Use `-loop=off` for one pass. Presets contain settings,
including field names and view, in UTF-8 key=value lines. They omit file names.
Later command-line settings override earlier entries.

```bash
SDDS3Dplot/jsdds3dplot -demo -mode=heatmap -contours=12 -saveConfig=heat.plot -command
SDDS3Dplot/jsdds3dplot -demo -config=heat.plot -fixed -fps=4 -output=pages.gif
```

Large plots use parallel projection and reduced detail while dragging.
Files and plotted layers reside in memory. Export dimensions are limited to
20 million pixels. The optional `-accelerate` launch flag requests the Java2D
OpenGL pipeline for display where the JDK and graphics driver support it.
The 3D geometry and depth buffer use the CPU.

---

## Tests

```bash
$ make test      # library and headless plotter tests
$ make test-gui  # editor and plotter tests, which need xvfb-run
```

`tests/fixtures/enums` is a copy of the fixtures shared by the C and C++ readers. When the SDDS toolkit is at `../SDDS/bin/Linux-x86_64` or in the directory named by `SDDS_BIN`, the tests also exchange files with the C programs in every encoding, in both directions. Otherwise those tests are skipped.

On Apple silicon, `make test` also looks in `../SDDS/bin/Darwin-arm64`. For interchange with those C tools, the test process uses `SDDS_LONGDOUBLE_64BITS=1` (8-byte binary storage). To test the default 16-byte Java format separately, run `env -u SDDS_LONGDOUBLE_64BITS make test SDDS_BIN=`. The test setting does not change the installed applications.

The macOS ASCII reader follows the native C scanner for incomplete floating-point tokens. For example, it reads `infin` as infinity and `0x` as zero. Use complete numbers for portable files. macOS C tools can print both signs of NaN as `nan`, so the interchange tests also verify the sign bits after a binary round trip.

---

## Project structure

```
SDDS-Java/
├── SDDS/          # core library source
├── SDDSedit/      # Swing editor
├── SDDS3Dplot/    # 3D plotter, renderer and launcher
├── tests/         # conformance tests
├── rpm/           # helper scripts/specs for building RPMs
├── javalib/       # build output (created by `make`)
└── Makefile       # top‑level dispatcher
```

---

## Acknowledgments
This project is developed and maintained by **[Accelerator Operations & Physics](https://www.aps.anl.gov/Accelerator-Operations-Physics)** at the **Advanced Photon Source** at **Argonne National Laboratory**.

For more details, visit the official **[SDDS documentation](https://www.aps.anl.gov/Accelerator-Operations-Physics/Documentation)**.

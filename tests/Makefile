# Conformance tests for the SDDS Java library, SDDSedit and SDDS3Dplot.
JAVAC=javac
JAVA=java
BUILD=build
CLASSES=$(BUILD)/classes
LIBRARY=../javalib/SDDSedit.jar

.PHONY: test test-gui classes clean

classes:
	@mkdir -p $(CLASSES)
	$(JAVAC) -classpath $(LIBRARY) -d $(CLASSES) SDDS6ConformanceTest.java SDDSedit/SDDSeditGuiTest.java

test: classes test-plot
	$(JAVA) -Dsdds.tests=. -classpath $(CLASSES):$(LIBRARY) SDDS6ConformanceTest

test-gui: classes test-plot-gui
	xvfb-run -a -s "-screen 0 1280x800x24" $(JAVA) -Dsdds.tests=. -classpath $(CLASSES):$(LIBRARY) SDDS.java.SDDSedit.SDDSeditGuiTest

clean:
	@rm -rf $(BUILD)

PLOT_JAR ?= $(dir $(firstword $(subst :, ,$(LIBRARY))))SDDS3Dplot.jar
PLOT_CLASSES = $(BUILD)/plot-classes

.PHONY: plot-classes test-plot test-plot-gui

plot-classes:
	@mkdir -p $(PLOT_CLASSES)
	$(JAVAC) -classpath $(PLOT_JAR) -d $(PLOT_CLASSES) SDDS3Dplot/*.java

test-plot: plot-classes
	$(JAVA) -Djava.awt.headless=true -Dplot.jar=$(PLOT_JAR) -Dplot.work=$(BUILD)/plot-files -classpath $(PLOT_CLASSES):$(PLOT_JAR) SDDS.java.SDDS3Dplot.PlotTest

test-plot-gui: plot-classes
	xvfb-run -a -s "-screen 0 1280x900x24" $(JAVA) -classpath $(PLOT_CLASSES):$(PLOT_JAR) SDDS.java.SDDS3Dplot.PlotGuiTest

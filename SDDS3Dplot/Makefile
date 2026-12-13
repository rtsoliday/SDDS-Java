JAVAC=javac
JAVACFLAGS=--release 11
JAR=jar
LIBDIR=../javalib
CLSDIR=$(LIBDIR)/SDDS
SRCS=$(wildcard *.java)
TARGET=$(LIBDIR)/SDDS3Dplot.jar

.PHONY: all clean
all: $(TARGET)

$(TARGET): $(SRCS) $(wildcard ../SDDS/*.java) $(LIBDIR)/SDDS.jar manifest ../LICENSE
	$(JAVAC) $(JAVACFLAGS) -classpath $(CLSDIR) -d $(CLSDIR) $(SRCS)
	$(JAR) cmf manifest $(TARGET) -C $(CLSDIR) SDDS/java/SDDS3Dplot -C $(CLSDIR) SDDS/java/SDDS -C .. LICENSE

clean:
	@rm -rf $(CLSDIR)/SDDS/java/SDDS3Dplot $(TARGET)

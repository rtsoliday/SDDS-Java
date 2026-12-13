package SDDS.java.SDDS3Dplot;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import javax.imageio.*;
import javax.imageio.metadata.*;
import javax.imageio.stream.ImageOutputStream;

/** Encode one complete image per page, without retaining preceding frames. */
final class Animation {
    static void write(Path target, PlotSeries series, PlotData.Mapping mapping, PlotRenderer.View view)
            throws IOException {
        series.protect(target);
        int pages = series.pages(mapping);
        Path dir = Files.createTempDirectory(target.toAbsolutePath().getParent(), ".movie-");
        Path tmp = dir.resolve("pages.gif");
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        try {
            try (ImageOutputStream out = ImageIO.createImageOutputStream(tmp.toFile())) {
                writer.setOutput(out);
                writer.prepareWriteSequence(null);
                for (int i = 0; i < pages; i++) {
                    if (Thread.currentThread().isInterrupted())
                        throw new IOException("Animation cancelled.");
                    PlotData d = series.data(mapping, view.reverse ? pages - i : i + 1, view);
                    BufferedImage image = PlotRenderer.render(d, view, series.name, view.width, view.height).image;
                    ImageWriteParam param = writer.getDefaultWriteParam();
                    IIOMetadata metadata = writer.getDefaultImageMetadata(new ImageTypeSpecifier(image), param);
                    String format = metadata.getNativeMetadataFormatName();
                    IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
                    IIOMetadataNode control = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
                    control.setAttribute("delayTime", Integer.toString((view.delay + 5) / 10));
                    control.setAttribute("disposalMethod", "none");
                    if (i == 0 && view.loop) {
                        IIOMetadataNode extensions = new IIOMetadataNode("ApplicationExtensions");
                        IIOMetadataNode loop = new IIOMetadataNode("ApplicationExtension");
                        loop.setAttribute("applicationID", "NETSCAPE");
                        loop.setAttribute("authenticationCode", "2.0");
                        loop.setUserObject(new byte[] {1, 0, 0});
                        extensions.appendChild(loop);
                        root.appendChild(extensions);
                    }
                    metadata.setFromTree(format, root);
                    writer.writeToSequence(new IIOImage(image, null, metadata), param);
                }
                writer.endWriteSequence();
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            writer.dispose();
            Files.deleteIfExists(tmp);
            Files.deleteIfExists(dir);
        }
    }
}

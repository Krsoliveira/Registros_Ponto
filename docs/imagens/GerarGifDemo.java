import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadataNode;

// Reúne as capturas do fluxo fictício em uma animação local.
class GerarGifDemo {
    public static void main(String[] args) throws Exception {
        var writer = ImageIO.getImageWritersByFormatName("gif").next();
        try (var saida = ImageIO.createImageOutputStream(Path.of(args[1]).toFile())) {
            writer.setOutput(saida);
            writer.prepareWriteSequence(null);
            for (int i = 1; i <= 4; i++) {
                var original = ImageIO.read(Path.of(args[0], i + ".png").toFile());
                var quadro = new BufferedImage(960, 667, BufferedImage.TYPE_INT_RGB);
                var g = quadro.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(original, 0, 0, 960, 667, null);
                g.dispose();
                var metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(quadro), null);
                var root = new IIOMetadataNode("javax_imageio_gif_image_1.0");
                var controle = new IIOMetadataNode("GraphicControlExtension");
                controle.setAttribute("disposalMethod", "none");
                controle.setAttribute("userInputFlag", "FALSE");
                controle.setAttribute("transparentColorFlag", "FALSE");
                controle.setAttribute("delayTime", i == 4 ? "300" : "180");
                controle.setAttribute("transparentColorIndex", "0");
                root.appendChild(controle);
                if (i == 1) {
                    var extensoes = new IIOMetadataNode("ApplicationExtensions");
                    var loop = new IIOMetadataNode("ApplicationExtension");
                    loop.setAttribute("applicationID", "NETSCAPE");
                    loop.setAttribute("authenticationCode", "2.0");
                    loop.setUserObject(new byte[] {1, 0, 0});
                    extensoes.appendChild(loop);
                    root.appendChild(extensoes);
                }
                metadata.mergeTree("javax_imageio_gif_image_1.0", root);
                writer.writeToSequence(new IIOImage(quadro, null, metadata), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }
}

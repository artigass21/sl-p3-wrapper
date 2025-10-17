package es.uni.legacywrapper.service;

import com.sun.jna.platform.win32.Kernel32;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.RescaleOp;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
public class OCRService {
    private final Tesseract tesseract;

    public OCRService(
            @Value("${legacy.ocr.tessdata:tessdata}") String tessdataLocation,
            @Value("${legacy.ocr.language:spa}") String language,
            @Value("${legacy.ocr.engine-mode:1}") int engineMode,
            @Value("${legacy.ocr.page-mode:6}") int pageSegMode,
            @Value("${legacy.ocr.whitelist:}") String whitelist) {

        Path tessdataPath = Paths.get(tessdataLocation).toAbsolutePath().normalize();
        if (!Files.isDirectory(tessdataPath)) {
            throw new IllegalStateException("No se encuentra la carpeta tessdata en " + tessdataPath);
        }

        tesseract = new Tesseract();
        tesseract.setDatapath(resolveTessdataPath(tessdataPath));
        tesseract.setLanguage(language);
        tesseract.setOcrEngineMode(engineMode);
        tesseract.setPageSegMode(pageSegMode);
        if (whitelist != null && !whitelist.isBlank()) {
            tesseract.setVariable("tessedit_char_whitelist", whitelist);
        }
    }

    private String resolveTessdataPath(Path tessdataPath) {
        if (isWindows()) {
            char[] buffer = new char[1024];
            int result = Kernel32.INSTANCE.GetShortPathName(tessdataPath.toString(), buffer, buffer.length);
            if (result > 0 && result < buffer.length) {
                return new String(buffer, 0, result);
            }
        }
        return tessdataPath.toString();
    }

    private boolean isWindows() {
        String osName = System.getProperty("os.name", "");
        return osName.toLowerCase().contains("win");
    }

    public String ocrFile(File image) throws TesseractException {
        try {
            BufferedImage buffered = ImageIO.read(image);
            if (buffered == null) {
                throw new TesseractException("No se pudo leer la imagen para OCR");
            }
            return tesseract.doOCR(preprocess(buffered));
        } catch (IOException e) {
            throw new TesseractException("No se pudo procesar la imagen: " + e.getMessage());
        }
    }

    public String ocrImage(BufferedImage image) throws TesseractException {
        return tesseract.doOCR(preprocess(image));
    }

    private BufferedImage preprocess(BufferedImage source) {
        if (source == null) {
            return null;
        }
        int scaleFactor = 2; // aumentar la resolución mejora la lectura de caracteres OCR
        int width = Math.max(1, source.getWidth() * scaleFactor);
        int height = Math.max(1, source.getHeight() * scaleFactor);
        BufferedImage scaledGray = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g2d = scaledGray.createGraphics();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2d.drawImage(source, 0, 0, width, height, null);
        } finally {
            g2d.dispose();
        }
        // aumenta ligeramente el contraste para separar texto sobre fondo negro
        RescaleOp contrast = new RescaleOp(1.6f, 0f, null);
        contrast.filter(scaledGray, scaledGray);
        return scaledGray;
    }
}

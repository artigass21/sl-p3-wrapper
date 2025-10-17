package es.uni.legacywrapper.service;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import es.uni.legacywrapper.model.ProgramDto;
import jakarta.annotation.PostConstruct;
import net.sourceforge.tess4j.TesseractException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.AWTException;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class WrapperService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WrapperService.class);
    private static final int LIST_ALL_COLUMNS = 5;
    private static final int[] LIST_ALL_COLUMN_WEIGHTS = { 223, 707, 403, 188, 207 };

    private final OCRService ocrService;
    private final ParserService parserService;

    private final Path launcherPath;
    private final Path workingDirectory;
    private final String dosboxProcessName;
    private final long launchWaitMs;
    private final String windowTitle;
    private final long focusWaitMs;
    private final Rectangle captureRect;
    private final Rectangle listCaptureRect;
    private final int captureRetries;
    private final long captureRetryWaitMs;
    private final boolean captureDebug;
    private final Path captureDebugDir;
    private final int keyDelayMs;
    private final int sequenceDelayMs;
    private final boolean forceUppercase;
    private final List<String> returnSequence;
    private final List<String> countSequence;
    private final List<String> findSequence;
    private final List<String> findDetailsSequence;
    private final List<String> findDetailsPostSequence;
    private final List<String> tapeSequence;

    // NUEVO: secuencia para listar todo (opción 6 + ENTER)
    private final List<String> listAllSequence;

    private final boolean windowsEnvironment;

    private final AtomicReference<Process> dosboxProcess = new AtomicReference<>();
    private final ReentrantLock interactionLock = new ReentrantLock(true);

    private Robot robot;

    public WrapperService(OCRService ocrService,
            ParserService parserService,
            @Value("${legacy.dosbox.launcher:Database-MSDOS/database.bat}") String launcher,
            @Value("${legacy.dosbox.working-dir:}") String workingDir,
            @Value("${legacy.dosbox.process:DOSBox.exe}") String processName,
            @Value("${legacy.launch.wait-ms:5000}") long launchWaitMs,
            @Value("${legacy.window.title:DOSBox}") String windowTitle,
            @Value("${legacy.window.focus-wait-ms:1200}") long focusWaitMs,
            @Value("${legacy.capture.x}") int captureX,
            @Value("${legacy.capture.y}") int captureY,
            @Value("${legacy.capture.width}") int captureWidth,
            @Value("${legacy.capture.height}") int captureHeight,
            @Value("${legacy.capture.list.x:-1}") int listCaptureX,
            @Value("${legacy.capture.list.y:-1}") int listCaptureY,
            @Value("${legacy.capture.list.width:-1}") int listCaptureWidth,
            @Value("${legacy.capture.list.height:-1}") int listCaptureHeight,
            @Value("${legacy.capture.retries:2}") int captureRetries,
            @Value("${legacy.capture.retry-wait-ms:600}") long captureRetryWaitMs,
            @Value("${legacy.capture.debug:false}") boolean captureDebug,
            @Value("${legacy.robot.key-delay-ms:75}") int keyDelayMs,
            @Value("${legacy.robot.sequence-delay-ms:400}") int sequenceDelayMs,
            @Value("${legacy.text.force-uppercase:true}") boolean forceUppercase,
            @Value("${legacy.sequence.return:}") String returnSequence,
            @Value("${legacy.sequence.count}") String countSequence,
            @Value("${legacy.sequence.find}") String findSequence,
            @Value("${legacy.sequence.find-details}") String findDetailsSequence,
            @Value("${legacy.sequence.find-details-post}") String findDetailsPostSequence,
            @Value("${legacy.sequence.tape}") String tapeSequence,
            @Value("${legacy.sequence.list-all}") String listAllSequence) {

        this.ocrService = ocrService;
        this.parserService = parserService;

        Path basePath = Paths.get("").toAbsolutePath().normalize();
        this.launcherPath = resolveExisting(basePath.resolve(launcher).normalize(), "Script database.bat");
        if (workingDir == null || workingDir.isBlank()) {
            this.workingDirectory = launcherPath.getParent();
        } else {
            Path workPath = basePath.resolve(workingDir).normalize();
            this.workingDirectory = resolveExisting(workPath, "Directorio de trabajo de DOSBox");
        }

        this.dosboxProcessName = processName;
        this.launchWaitMs = launchWaitMs;
        this.windowTitle = windowTitle;
        this.focusWaitMs = focusWaitMs;
        this.captureRect = new Rectangle(captureX, captureY, captureWidth, captureHeight);
        this.listCaptureRect = buildListCaptureRect(this.captureRect, listCaptureX, listCaptureY, listCaptureWidth,
                listCaptureHeight);
        this.captureRetries = Math.max(1, captureRetries);
        this.captureRetryWaitMs = captureRetryWaitMs;
        this.captureDebug = captureDebug;
        Path debugDir = null;
        if (captureDebug) {
            debugDir = basePath.resolve("target/capture-debug");
            try {
                Files.createDirectories(debugDir);
            } catch (IOException e) {
                LOGGER.warn("No se pudo crear la carpeta de capturas de depuracion: {}", e.getMessage());
            }
        }
        this.captureDebugDir = debugDir;
        this.keyDelayMs = Math.max(0, keyDelayMs);
        this.sequenceDelayMs = Math.max(0, sequenceDelayMs);
        this.forceUppercase = forceUppercase;
        this.returnSequence = parseSequence(returnSequence);
        this.countSequence = requireSequence("legacy.sequence.count", countSequence);
        this.findSequence = requireSequence("legacy.sequence.find", findSequence);
        this.findDetailsSequence = requireSequence("legacy.sequence.find-details", findDetailsSequence);
        this.findDetailsPostSequence = requireSequence("legacy.sequence.find-details-post", findDetailsPostSequence);
        this.tapeSequence = requireSequence("legacy.sequence.tape", tapeSequence);

        // NUEVO: guardar la secuencia de "listar todo"
        this.listAllSequence = requireSequence("legacy.sequence.list-all", listAllSequence);
        this.windowsEnvironment = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    @PostConstruct
    public void init() throws AWTException {
        System.setProperty("java.awt.headless", "false");
        robot = new Robot();
        robot.setAutoDelay(Math.max(1, keyDelayMs));
    }

    public int getRecordCount() throws Exception {
        return executeWithOcr(countSequence, null, parserService::parseCount);
    }

    public ProgramDto findProgramByName(String name) throws Exception {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre de programa no puede estar vacio");
        }
        return executeWithOcr(findSequence, name, parserService::parseSingleProgram);
    }

    public ProgramDto findProgramDetails(String name) throws Exception {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre de programa no puede estar vacio");
        }
        return executeWithOcrSplit(findDetailsSequence, findDetailsPostSequence, name,
                parserService::parseSingleProgram);
    }

    public List<ProgramDto> listProgramsByTape(String tape) throws Exception {
        if (tape == null || tape.isBlank()) {
            throw new IllegalArgumentException("La cinta no puede estar vacia");
        }
        return executeWithOcr(tapeSequence, tape, parserService::parseProgramsList);
    }

    public void startDosbox(String requestedBatPath) throws IOException, InterruptedException {
        Path bat = launcherPath;
        if (requestedBatPath != null && !requestedBatPath.isBlank()) {
            Path candidate = Paths.get(requestedBatPath.trim());
            if (!candidate.isAbsolute()) {
                candidate = Paths.get("").toAbsolutePath().resolve(candidate).normalize();
            }
            bat = resolveExisting(candidate, "Script .bat proporcionado por el usuario");
        }
        launchDosbox(bat);
    }

    public void stopDosbox() {
        Process process = dosboxProcess.getAndSet(null);
        if (process != null && process.isAlive()) {
            process.destroy();
        }
        if (!windowsEnvironment) {
            return;
        }
        try {
            new ProcessBuilder("taskkill", "/F", "/IM", dosboxProcessName)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
                    .waitFor();
        } catch (Exception e) {
            LOGGER.warn("No se pudo finalizar {}: {}", dosboxProcessName, e.getMessage());
        }
    }

    public boolean isDosboxRunning() {
        Process process = dosboxProcess.get();
        if (process != null && process.isAlive()) {
            return true;
        }
        if (!windowsEnvironment) {
            return false;
        }
        try {
            Process check = new ProcessBuilder("tasklist", "/FI", "IMAGENAME eq " + dosboxProcessName)
                    .redirectErrorStream(true)
                    .start();
            String output;
            try (InputStream input = check.getInputStream()) {
                output = new String(input.readAllBytes());
            }
            check.waitFor();
            return output.toLowerCase(Locale.ROOT).contains(dosboxProcessName.toLowerCase(Locale.ROOT));
        } catch (IOException e) {
            LOGGER.debug("Fallo al comprobar si DOSBox esta en ejecucion: {}", e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private <T> T executeWithOcr(List<String> sequence, String dynamicText, Function<String, T> parser)
            throws Exception {
        interactionLock.lock();
        boolean executedSequence = false;
        try {
            ensureDosboxReady();
            focusWindow();
            runSequence(sequence, dynamicText);
            executedSequence = true;
            BufferedImage capture = captureWithRetry(captureRect, "main");
            String ocrText = ocrService.ocrImage(capture);
            if (captureDebug) {
                LOGGER.info("OCR bruto:\n{}", ocrText);
            }
            if (ocrText == null || ocrText.isBlank()) {
                throw new IllegalStateException("No se ha obtenido salida OCR del sistema legado");
            }
            return parser.apply(ocrText);
        } catch (TesseractException e) {
            throw new IllegalStateException("Fallo en OCR: " + e.getMessage(), e);
        } finally {
            if (executedSequence) {
                runReturnSequence();
            }
            interactionLock.unlock();
        }
    }

    private <T> T executeWithOcrColumns(List<String> sequence, Function<String, T> parser) throws Exception {
        interactionLock.lock();
        boolean executedSequence = false;
        try {
            ensureDosboxReady();
            focusWindow();
            runSequence(sequence, null);
            executedSequence = true;
            List<BufferedImage> columns = captureColumns(listCaptureRect, LIST_ALL_COLUMNS);
            if (columns.isEmpty()) {
                throw new IllegalStateException("No se ha obtenido captura de columnas del sistema legado");
            }
            List<String> columnTexts = new ArrayList<>(columns.size());
            for (int i = 0; i < columns.size(); i++) {
                BufferedImage columnImage = columns.get(i);
                String columnText = ocrService.ocrImage(columnImage);
                if (captureDebug) {
                    LOGGER.info("OCR columna {}:\n{}", i + 1, columnText);
                }
                columnTexts.add(columnText == null ? "" : columnText);
            }
            String merged = mergeColumnTexts(columnTexts);
            if (merged.isBlank()) {
                throw new IllegalStateException("No se ha podido reconstruir el listado a partir del OCR");
            }
            if (captureDebug) {
                LOGGER.info("OCR combinado:\n{}", merged);
            }
            return parser.apply(merged);
        } catch (TesseractException e) {
            throw new IllegalStateException("Fallo en OCR: " + e.getMessage(), e);
        } finally {
            if (executedSequence) {
                runReturnSequence();
            }
            interactionLock.unlock();
        }
    }

    private <T> T executeWithOcrSplit(List<String> firstSequence, List<String> secondSequence, String dynamicText,
            Function<String, T> parser)
            throws Exception {
        interactionLock.lock();
        boolean executedSequence = false;
        try {
            ensureDosboxReady();
            focusWindow();
            // Ejecutar primera secuencia
            runSequence(firstSequence, dynamicText);
            executedSequence = true;
            // Hacer captura después de la primera secuencia
            BufferedImage capture = captureWithRetry(captureRect, "main");
            String ocrText = ocrService.ocrImage(capture);
            if (captureDebug) {
                LOGGER.info("OCR bruto:\n{}", ocrText);
            }
            if (ocrText == null || ocrText.isBlank()) {
                throw new IllegalStateException("No se ha obtenido salida OCR del sistema legado");
            }
            // Ejecutar segunda secuencia (sin captura)
            runSequence(secondSequence, null);
            return parser.apply(ocrText);
        } catch (TesseractException e) {
            throw new IllegalStateException("Fallo en OCR: " + e.getMessage(), e);
        } finally {
            if (executedSequence) {
                runReturnSequence();
            }
            interactionLock.unlock();
        }
    }

    private void ensureDosboxReady() throws IOException, InterruptedException {
        if (isDosboxRunning()) {
            if (!hasValidProcessHandle()) {
                return;
            }
            Process existing = dosboxProcess.get();
            if (existing != null && !existing.isAlive()) {
                dosboxProcess.compareAndSet(existing, null);
            }
        }

        Process process = dosboxProcess.get();
        if (process == null || !process.isAlive()) {
            launchDosbox(launcherPath);
        }
    }

    private boolean hasValidProcessHandle() {
        Process process = dosboxProcess.get();
        return process != null && process.isAlive();
    }

    private void launchDosbox(Path script) throws IOException, InterruptedException {
        if (!windowsEnvironment) {
            throw new IllegalStateException("Solo se admite la automatizacion en Windows");
        }
        if (script == null) {
            throw new IllegalStateException("No se ha configurado el lanzador de DOSBox");
        }
        ProcessBuilder builder = new ProcessBuilder("cmd.exe", "/c", "\"" + script.toString() + "\"");
        builder.directory(workingDirectory.toFile());
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process = builder.start();
        dosboxProcess.set(process);
        LOGGER.info("Arrancando DOSBox mediante {}", script);
        if (launchWaitMs > 0) {
            Thread.sleep(launchWaitMs);
        }
    }

    private void focusWindow() throws InterruptedException {
        String normalizedTitle = windowTitle.toLowerCase(Locale.ROOT);
        HWND hwnd = null;
        for (int attempt = 0; attempt < 5 && hwnd == null; attempt++) {
            hwnd = findWindowHandle(normalizedTitle);
            if (hwnd == null) {
                Thread.sleep(250);
            }
        }
        if (hwnd == null) {
            throw new IllegalStateException("No se localiza la ventana de DOSBox. Ajusta legacy.window.title");
        }
        User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_RESTORE);
        positionWindowTopLeft(hwnd);
        User32.INSTANCE.SetForegroundWindow(hwnd);
        if (focusWaitMs > 0) {
            Thread.sleep(focusWaitMs);
        }
    }

    private void positionWindowTopLeft(HWND hwnd) {
        int flags = WinUser.SWP_NOSIZE | WinUser.SWP_NOZORDER | WinUser.SWP_NOOWNERZORDER | WinUser.SWP_SHOWWINDOW;
        User32.INSTANCE.SetWindowPos(hwnd, null, 40, 0, 0, 0, flags);
    }

    private HWND findWindowHandle(String normalizedTitle) {
        final HWND[] result = new HWND[1];
        User32.INSTANCE.EnumWindows((hwnd, data) -> {
            if (!User32.INSTANCE.IsWindowVisible(hwnd)) {
                return true;
            }
            char[] buffer = new char[512];
            User32.INSTANCE.GetWindowText(hwnd, buffer, 512);
            String title = Native.toString(buffer);
            if (title != null && !title.isBlank()
                    && title.toLowerCase(Locale.ROOT).contains(normalizedTitle)) {
                result[0] = hwnd;
                return false;
            }
            return true;
        }, Pointer.NULL);
        return result[0];
    }

    private void runSequence(List<String> sequence, String dynamicText) throws InterruptedException {
        for (String rawToken : sequence) {
            String token = rawToken.trim();
            if (token.isEmpty()) {
                continue;
            }
            if (token.regionMatches(true, 0, "WAIT:", 0, 5)) {
                String waitValue = token.substring(5);
                try {
                    long wait = Long.parseLong(waitValue);
                    if (wait > 0) {
                        Thread.sleep(wait);
                    }
                } catch (NumberFormatException e) {
                    LOGGER.warn("Token WAIT invalido '{}': {}", token, e.getMessage());
                }
                continue;
            }
            if ("TEXT".equalsIgnoreCase(token)) {
                if (dynamicText != null) {
                    typeText(dynamicText);
                }
                continue;
            }
            if (!handleSpecialToken(token)) {
                typeText(token);
            }
        }
        if (sequenceDelayMs > 0) {
            Thread.sleep(sequenceDelayMs);
        }
    }

    private void runReturnSequence() {
        if (returnSequence.isEmpty()) {
            return;
        }
        try {
            runSequence(returnSequence, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean handleSpecialToken(String token) throws InterruptedException {
        switch (token.toUpperCase(Locale.ROOT)) {
            case "ENTER" -> {
                pressKey(KeyEvent.VK_ENTER);
                return true;
            }
            case "ESC" -> {
                pressKey(KeyEvent.VK_ESCAPE);
                return true;
            }
            case "UP" -> {
                pressKey(KeyEvent.VK_UP);
                return true;
            }
            case "DOWN" -> {
                pressKey(KeyEvent.VK_DOWN);
                return true;
            }
            case "LEFT" -> {
                pressKey(KeyEvent.VK_LEFT);
                return true;
            }
            case "RIGHT" -> {
                pressKey(KeyEvent.VK_RIGHT);
                return true;
            }
            case "TAB" -> {
                pressKey(KeyEvent.VK_TAB);
                return true;
            }
            case "BACKSPACE" -> {
                pressKey(KeyEvent.VK_BACK_SPACE);
                return true;
            }
            case "SPACE" -> {
                pressKey(KeyEvent.VK_SPACE);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private void typeText(String text) throws InterruptedException {
        String value = forceUppercase ? text.toUpperCase(Locale.ROOT) : text;
        for (char ch : value.toCharArray()) {
            typeChar(ch);
        }
    }

    private void typeChar(char ch) throws InterruptedException {
        if (Character.isWhitespace(ch)) {
            pressKey(KeyEvent.VK_SPACE);
            return;
        }

        switch (ch) {
            case '-' -> {
                pressKey(KeyEvent.VK_MINUS);
                return;
            }
            case '_' -> {
                pressShifted(KeyEvent.VK_MINUS);
                return;
            }
            case '.' -> {
                pressKey(KeyEvent.VK_PERIOD);
                return;
            }
            case ',' -> {
                pressKey(KeyEvent.VK_COMMA);
                return;
            }
            case '/' -> {
                pressKey(KeyEvent.VK_SLASH);
                return;
            }
            case ':' -> {
                pressShifted(KeyEvent.VK_SEMICOLON);
                return;
            }
            case ';' -> {
                pressKey(KeyEvent.VK_SEMICOLON);
                return;
            }
        }

        if (Character.isLetter(ch)) {
            int keyCode = KeyEvent.getExtendedKeyCodeForChar(Character.toUpperCase(ch));
            if (keyCode == KeyEvent.VK_UNDEFINED) {
                LOGGER.warn("No se puede mapear el caracter '{}'", ch);
                return;
            }
            if (Character.isUpperCase(ch)) {
                pressShifted(keyCode);
            } else {
                pressKey(keyCode);
            }
            return;
        }

        int keyCode = KeyEvent.getExtendedKeyCodeForChar(ch);
        if (keyCode != KeyEvent.VK_UNDEFINED) {
            pressKey(keyCode);
        } else {
            LOGGER.warn("No se puede mapear el caracter '{}'", ch);
        }
    }

    private void pressShifted(int keyCode) throws InterruptedException {
        robot.keyPress(KeyEvent.VK_SHIFT);
        robot.keyPress(keyCode);
        robot.keyRelease(keyCode);
        robot.keyRelease(KeyEvent.VK_SHIFT);
        pauseBetweenKeys();
    }

    private void pressKey(int keyCode) throws InterruptedException {
        robot.keyPress(keyCode);
        robot.keyRelease(keyCode);
        pauseBetweenKeys();
    }

    private void pauseBetweenKeys() throws InterruptedException {
        if (keyDelayMs > 0) {
            Thread.sleep(keyDelayMs);
        }
    }

    private BufferedImage captureWithRetry(Rectangle rect, String debugLabel) throws InterruptedException {
        if (rect == null) {
            throw new IllegalStateException("Region de captura no definida");
        }
        BufferedImage last = null;
        for (int attempt = 0; attempt < captureRetries; attempt++) {
            try {
                last = robot.createScreenCapture(rect);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Region de captura invalida", e);
            }
            if (captureRetryWaitMs > 0 && attempt + 1 < captureRetries) {
                Thread.sleep(captureRetryWaitMs);
            }
        }
        saveDebugCapture(last, debugLabel);
        return last;
    }

    private List<BufferedImage> captureColumns(Rectangle rect, int columns) throws InterruptedException {
        if (columns <= 0) {
            return Collections.emptyList();
        }
        Rectangle effectiveRect = rect != null ? rect : captureRect;
        BufferedImage full = captureWithRetry(effectiveRect, "list-full");
        if (full == null) {
            return Collections.emptyList();
        }
        List<BufferedImage> slices = splitColumns(full, columns);
        if (captureDebug) {
            saveDebugColumnCaptures(slices, "list");
        }
        return slices;
    }

    private void saveDebugCapture(BufferedImage image, String label) {
        if (!captureDebug || image == null || captureDebugDir == null) {
            return;
        }
        try {
            String suffix = (label == null || label.isBlank()) ? "" : ("-" + label);
            Path file = captureDebugDir.resolve("capture" + suffix + "-" + System.currentTimeMillis() + ".png");
            ImageIO.write(image, "png", file.toFile());
            LOGGER.info("Captura guardada en {}", file);
        } catch (IOException e) {
            LOGGER.warn("No se pudo guardar la captura de depuracion: {}", e.getMessage());
        }
    }

    private void saveDebugColumnCaptures(List<BufferedImage> slices, String prefix) {
        if (!captureDebug || captureDebugDir == null || slices == null || slices.isEmpty()) {
            return;
        }
        long baseTimestamp = System.currentTimeMillis();
        for (int i = 0; i < slices.size(); i++) {
            BufferedImage slice = slices.get(i);
            if (slice == null) {
                continue;
            }
            try {
                String prefixValue = (prefix == null || prefix.isBlank()) ? "" : (prefix + "-");
                Path file = captureDebugDir.resolve(
                        "capture-" + prefixValue + baseTimestamp + "-col" + (i + 1) + ".png");
                ImageIO.write(slice, "png", file.toFile());
                LOGGER.info("Captura de columna {} guardada en {}", i + 1, file);
            } catch (IOException e) {
                LOGGER.warn("No se pudo guardar la captura de columna {}: {}", i + 1, e.getMessage());
            }
        }
    }

    private Rectangle buildListCaptureRect(Rectangle baseRect, int listX, int listY, int listWidth, int listHeight) {
        if (baseRect == null) {
            throw new IllegalArgumentException("No se ha configurado la region base de captura");
        }
        boolean hasOverride = listX >= 0 || listY >= 0 || listWidth >= 0 || listHeight >= 0;
        if (!hasOverride) {
            return baseRect;
        }
        int x = listX >= 0 ? listX : baseRect.x;
        int y = listY >= 0 ? listY : baseRect.y;
        int width = listWidth >= 0 ? listWidth : baseRect.width;
        int height = listHeight >= 0 ? listHeight : baseRect.height;
        width = Math.max(1, width);
        height = Math.max(1, height);
        return new Rectangle(x, y, width, height);
    }

    private Path resolveExisting(Path path, String description) {
        if (!Files.exists(path)) {
            throw new IllegalStateException(description + " no encontrado en " + path);
        }
        return path;
    }

    private List<BufferedImage> splitColumns(BufferedImage full, int columns) {
        if (full == null || columns <= 0) {
            return Collections.emptyList();
        }
        int effectiveColumns = Math.min(columns, Math.max(1, full.getWidth()));
        List<BufferedImage> slices = new ArrayList<>(effectiveColumns);
        int totalWidth = full.getWidth();
        int offset = 0;
        if (effectiveColumns == LIST_ALL_COLUMN_WEIGHTS.length) {
            int totalWeight = 0;
            for (int weight : LIST_ALL_COLUMN_WEIGHTS) {
                totalWeight += Math.max(1, weight);
            }
            int remainingWidth = totalWidth;
            int remainingWeight = totalWeight;
            for (int i = 0; i < effectiveColumns; i++) {
                int weight = Math.max(1, LIST_ALL_COLUMN_WEIGHTS[i]);
                int width;
                if (i == effectiveColumns - 1) {
                    width = Math.max(1, remainingWidth);
                } else {
                    width = (int) Math.round((double) weight * remainingWidth / remainingWeight);
                    width = Math.max(1, width);
                    int minRemaining = Math.max(1, effectiveColumns - i - 1);
                    if (width > remainingWidth - minRemaining) {
                        width = remainingWidth - minRemaining;
                    }
                }
                if (offset + width > totalWidth) {
                    width = totalWidth - offset;
                }
                if (width <= 0) {
                    break;
                }
                slices.add(full.getSubimage(offset, 0, width, full.getHeight()));
                offset += width;
                remainingWidth = Math.max(0, totalWidth - offset);
                remainingWeight -= weight;
                if (remainingWidth <= 0) {
                    break;
                }
            }
        } else {
            int baseWidth = Math.max(1, totalWidth / effectiveColumns);
            int remainder = totalWidth - (baseWidth * effectiveColumns);
            for (int i = 0; i < effectiveColumns; i++) {
                int width = baseWidth;
                if (remainder > 0) {
                    width++;
                    remainder--;
                }
                if (offset + width > totalWidth) {
                    width = totalWidth - offset;
                }
                if (width <= 0) {
                    break;
                }
                slices.add(full.getSubimage(offset, 0, width, full.getHeight()));
                offset += width;
            }
        }
        return slices;
    }

    private String mergeColumnTexts(List<String> columnTexts) {
        if (columnTexts == null || columnTexts.isEmpty()) {
            return "";
        }
        List<List<String>> columns = new ArrayList<>(columnTexts.size());
        for (int i = 0; i < columnTexts.size(); i++) {
            columns.add(cleanColumnLines(i, columnTexts.get(i)));
        }
        if (columns.isEmpty() || columns.get(0).isEmpty()) {
            return "";
        }
        int rows = columns.get(0).size();
        StringBuilder sb = new StringBuilder();
        int previousId = 0;
        for (int row = 0; row < rows; row++) {
            String rawId = valueAt(columns, 0, row);
            int normalizedId = normalizeIdValue(rawId, previousId);
            if (normalizedId <= 0) {
                continue;
            }
            String id = Integer.toString(normalizedId);
            String name = valueAt(columns, 1, row);
            String type = valueAt(columns, 2, row);
            String tape = valueAt(columns, 3, row);
            String register = valueAt(columns, 4, row);
            if (register.isBlank()) {
                register = id;
            }
            if (name.isBlank() && type.isBlank() && tape.isBlank() && register.isBlank()) {
                continue;
            }
            List<String> parts = new ArrayList<>(5);
            parts.add(id);
            if (!name.isBlank()) {
                parts.add(name);
            }
            if (!type.isBlank()) {
                parts.add(type);
            }
            if (!tape.isBlank()) {
                parts.add(tape);
            }
            if (!register.isBlank()) {
                parts.add(register);
            }
            sb.append(String.join(" ", parts));
            if (row + 1 < rows) {
                sb.append(System.lineSeparator());
            }
            previousId = normalizedId;
        }
        return sb.toString();
    }

    private int normalizeIdValue(String raw, int previousId) {
        int expected = previousId > 0 ? previousId + 1 : -1;
        if (raw == null || raw.isBlank()) {
            return expected > 0 ? expected : -1;
        }
        String cleaned = raw.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        if (cleaned.isEmpty()) {
            return expected > 0 ? expected : -1;
        }
        StringBuilder digits = new StringBuilder(cleaned.length());
        for (char ch : cleaned.toCharArray()) {
            if (Character.isDigit(ch)) {
                digits.append(ch);
                continue;
            }
            switch (ch) {
                case 'O', 'Q', 'D' -> digits.append('0');
                case 'G' -> digits.append('0');
                case 'I', 'L', '|' -> digits.append('1');
                case 'B' -> digits.append('8');
                case 'S' -> digits.append('5');
                case 'Z' -> digits.append('2');
                default -> {
                }
            }
        }
        String candidate = digits.toString();
        int parsed = parseIntOr(candidate, -1);
        if (expected > 0) {
            if (parsed <= 0) {
                parsed = expected;
            } else if (shouldPreferExpected(candidate, expected)) {
                parsed = expected;
            }
        }
        if (parsed <= 0) {
            parsed = parseIntOr(candidate, -1);
        }
        return parsed;
    }

    private boolean shouldPreferExpected(String candidate, int expected) {
        if (candidate == null || candidate.isEmpty()) {
            return true;
        }
        String expectedStr = String.valueOf(expected);
        if (candidate.equals(expectedStr)) {
            return false;
        }
        if (candidate.length() == expectedStr.length()) {
            for (int i = 0; i < candidate.length(); i++) {
                char expectedChar = expectedStr.charAt(i);
                char candidateChar = candidate.charAt(i);
                if (expectedChar == candidateChar) {
                    continue;
                }
                if (!isConfusableDigit(expectedChar, candidateChar)) {
                    return false;
                }
            }
            return true;
        }
        if (candidate.length() == 1 && expectedStr.length() == 1) {
            return isConfusableDigit(expectedStr.charAt(0), candidate.charAt(0));
        }
        return false;
    }

    private boolean isConfusableDigit(char expected, char candidate) {
        return switch (expected) {
            case '8' -> candidate == '0' || candidate == '3';
            case '0' -> candidate == '8';
            case '1' -> candidate == '7';
            case '7' -> candidate == '1';
            default -> false;
        };
    }

    private int parseIntOr(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private List<String> cleanColumnLines(int columnIndex, String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }
        String[] split = raw.split("\\r?\\n");
        List<String> lines = new ArrayList<>(split.length);
        for (String line : split) {
            String trimmed = line == null ? "" : line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (isHeaderLine(trimmed)) {
                continue;
            }
            String normalized = columnIndex == 0
                    ? trimmed.toUpperCase(Locale.ROOT)
                    : normalizeColumnValue(columnIndex, trimmed);
            if (!normalized.isBlank()) {
                lines.add(normalized);
            }
        }
        return lines;
    }

    private boolean isHeaderLine(String text) {
        String upper = text.toUpperCase(Locale.ROOT);
        return upper.startsWith("N\u00b0")
                || upper.startsWith("N\u00ba")
                || upper.equals("N")
                || upper.startsWith("NOMBRE")
                || upper.startsWith("ID")
                || upper.startsWith("TIPO")
                || upper.startsWith("CINTA")
                || upper.startsWith("REGISTRO");
    }

    private String normalizeColumnValue(int columnIndex, String text) {
        if (text == null) {
            return "";
        }
        String value = text;
        switch (columnIndex) {
            case 0 -> value = text.trim().toUpperCase(Locale.ROOT);
            case 1 -> value = text.replace('0', 'O').replace('1', 'I').replaceAll("\\s+", " ").trim();
            case 2 -> value = text.replace('0', 'O').replaceAll("\\s+", " ").trim();
            case 3 -> value = text.replaceAll("[^A-Z0-9]", "").trim();
            case 4 -> value = text.replaceAll("[^0-9]", "").trim();
            default -> value = text.trim();
        }
        return value;
    }

    private String valueAt(List<List<String>> columns, int columnIndex, int rowIndex) {
        if (columns == null || columnIndex < 0 || rowIndex < 0) {
            return "";
        }
        if (columnIndex >= columns.size()) {
            return "";
        }
        List<String> column = columns.get(columnIndex);
        if (column == null || rowIndex >= column.size()) {
            return "";
        }
        String value = column.get(rowIndex);
        return value == null ? "" : value.trim();
    }

    private List<String> parseSequence(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toUnmodifiableList());
    }

    private List<String> requireSequence(String propertyName, String raw) {
        List<String> sequence = parseSequence(raw);
        if (sequence.isEmpty()) {
            throw new IllegalStateException("La propiedad " + propertyName + " no puede estar vacia");
        }
        return sequence;
    }

    public List<ProgramDto> listAllPrograms() throws Exception {
        return executeWithOcrColumns(listAllSequence, parserService::parseProgramsList);
    }

}

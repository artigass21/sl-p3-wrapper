package es.uni.legacywrapper.service;

import es.uni.legacywrapper.model.ProgramDto;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ParserService {

    private static final Map<String, String> KNOWN_TYPES = buildKnownTypes();

    // Ejemplo: parsea texto para obtener un número de registros
    public int parseCount(String text) {
        // Busca primeros dígitos en la salida
        Pattern p = Pattern.compile("CONT\\w*\\s+([0-9\\s]{1,6})\\s+ARCHIV", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(text);
        if (m.find()) {
            return parseDigits(m.group(1));
        }

        p = Pattern.compile("(\\d+)\\s*registros|Total:\\s*([0-9\\s]+)", Pattern.CASE_INSENSITIVE);
        m = p.matcher(text);
        if (m.find()) {
            for (int i = 1; i <= m.groupCount(); i++) {
                if (m.group(i) != null) {
                    return parseDigits(m.group(i));
                }
            }
        }
        // fallback: buscar cualquier dígito pero priorizando los más largos
        p = Pattern.compile("(\\d{2,})");
        m = p.matcher(text);
        int fallback = 0;
        while (m.find()) {
            int candidate = parseDigits(m.group(1));
            if (candidate <= 0) {
                continue;
            }
            if (candidate <= 10000) {
                return candidate;
            }
            if (fallback == 0) {
                fallback = candidate;
            }
        }
        if (fallback > 0) {
            return fallback;
        }
        return 0;
    }

    private int parseDigits(String raw) {
        String digits = raw.replaceAll("\\s+", "");
        if (digits.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    // Parseo sencillo para un único programa (depende de formato OCR)
    public ProgramDto parseSingleProgram(String text) {
        String[] lines = text.split("\\r?\\n");
        ProgramDto p = new ProgramDto();

        // Buscar en cada línea el patrón del programa
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty())
                continue;

            // Patrón para líneas como: "412 M ARMY MOVES ARCADE CINTAC5"
            // El OCR lee el guión "-" como "M", así que saltamos esa M después del índice
            // Grupos: (índice) (nombre de múltiples palabras) (tipo) (cinta con letras y
            // números)
            Pattern programPattern = Pattern.compile(
                    "^(\\d+)\\s+M\\s+([A-Z][A-Z\\s]+?)\\s+(ARCADE|JUEGO|GAME|UTIL|UTILIDAD|[A-Z]+)\\s+(CINT[A-Z]*([A-Z0-9]+))\\s*$");
            Matcher matcher = programPattern.matcher(line);

            if (matcher.find()) {
                p.setId(matcher.group(1).trim());

                // Limpiar el nombre: quitar espacios extra y corregir errores comunes de OCR
                String name = matcher.group(2).trim()
                        .replaceAll("\\s+", " ") // Normalizar espacios
                        .replace("MJVES", "MOVES") // Corrección específica OCR
                        .replace("0", "O") // Corregir 0 por O si es necesario en nombres
                        .replace("1", "I"); // Corregir 1 por I si es necesario en nombres
                p.setName(name);

                p.setType(matcher.group(3).trim());

                // Extraer la cinta: sabemos que después de CINT viene la cinta real
                // Ejemplo: CINTAC5 -> 5, CINTAA -> A, CINTAB2 -> B2
                String tapeInfo = matcher.group(5); // Captura solo la parte después de CINT
                p.setTapes(tapeInfo);

                // Si encontramos un programa válido, lo devolvemos
                if (!p.getId().isEmpty() && !p.getName().isEmpty()) {
                    return p;
                }
            }

            // Patrón alternativo más flexible para casos donde el formato varíe
            // También saltamos la M que representa el guión mal interpretado
            Pattern fallbackPattern = Pattern.compile("^(\\d+)\\s+M\\s+(.+?)\\s+(CINT[A-Z]*([A-Z0-9]+))\\s*$");
            Matcher fallbackMatcher = fallbackPattern.matcher(line);
            if (fallbackMatcher.find() && p.getId() == null) {
                p.setId(fallbackMatcher.group(1).trim());
                String content = fallbackMatcher.group(2).trim();

                // Intentar separar nombre y tipo del contenido
                String[] parts = content.split("\\s+");
                if (parts.length >= 2) {
                    // Asumir que la última palabra antes de CINT es el tipo
                    StringBuilder nameBuilder = new StringBuilder();
                    String type = "";

                    for (int i = 0; i < parts.length; i++) {
                        if (parts[i].matches("ARCADE|JUEGO|GAME|UTIL|UTILIDAD")) {
                            type = parts[i];
                            // Todo lo anterior es el nombre
                            for (int j = 0; j < i; j++) {
                                if (j > 0)
                                    nameBuilder.append(" ");
                                nameBuilder.append(parts[j]);
                            }
                            break;
                        }
                    }

                    if (!nameBuilder.toString().isEmpty()) {
                        p.setName(nameBuilder.toString().replace("MJVES", "MOVES"));
                        p.setType(type);
                    }
                }

                // Extraer la cinta real después de CINT
                String tapeInfo = fallbackMatcher.group(4); // Solo la parte de la cinta
                p.setTapes(tapeInfo);
            }
        }

        // Método original como último recurso
        if (p.getId() == null || p.getName() == null) {
            for (String l : lines) {
                l = l.trim();
                if (l.toLowerCase().startsWith("nombre") || l.toLowerCase().startsWith("name")) {
                    p.setName(l.split(":")[1].trim());
                } else if (l.toLowerCase().startsWith("tipo")) {
                    p.setType(l.split(":")[1].trim());
                } else if (l.toLowerCase().startsWith("cinta")) {
                    p.setTapes(l.split(":")[1].trim());
                } else {
                    // try to capture id if present
                    if (p.getId() == null) {
                        Pattern idp = Pattern.compile("^(\\d+)\\s+");
                        Matcher m = idp.matcher(l);
                        if (m.find())
                            p.setId(m.group(1));
                    }
                }
            }
        }

        return p;
    }

    public List<ProgramDto> parseProgramsList(String text) {
        List<ProgramDto> out = new ArrayList<>();
        String[] lines = text.split("\\r?\\n");
        Pattern idPattern = Pattern.compile("^(\\d+)\\s+(.*)$");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }

            Matcher matcher = idPattern.matcher(line);
            if (!matcher.find()) {
                continue;
            }

            String id = matcher.group(1).trim();
            String remainder = matcher.group(2).trim();
            List<String> tokens = new ArrayList<>(Arrays.asList(remainder.split("\\s+")));
            if (tokens.size() < 2) {
                continue;
            }

            String registerCandidate = tokens.get(tokens.size() - 1);
            if (registerCandidate.matches("\\d+")) {
                tokens.remove(tokens.size() - 1);
            }

            if (tokens.isEmpty()) {
                continue;
            }

            String tape = tokens.remove(tokens.size() - 1);
            String type = extractType(tokens);
            if (type.isEmpty() && !tokens.isEmpty()) {
                type = cleanName(tokens.remove(tokens.size() - 1));
            }
            String name = cleanName(String.join(" ", tokens).trim());

            if (name.isEmpty()) {
                continue;
            }

            ProgramDto dto = new ProgramDto();
            dto.setId(id);
            dto.setName(name);
            dto.setType(type);
            dto.setTapes(tape);
            out.add(dto);
        }
        // Si no encuentra líneas con el patrón, prueba a agrupar por columnas
        // manualmente
        return out;
    }

    private static Map<String, String> buildKnownTypes() {
        Map<String, String> map = new LinkedHashMap<>();
        registerType(map, "Conversacional", "CONVERSACIONAL", "CONVERSACIONNAL", "CONVERSACINAL", "CONVERSACONAL");
        registerType(map, "Utilidad", "UTILIDAD", "UTIL", "UTILIDADA", "UTILIDADD");
        registerType(map, "Arcade", "ARCADE", "ARCADF");
        registerType(map, "Juego de Mesa", "JUEGODEMESA", "JUEGOMESA", "JUEGODEMES", "JUEGODERESA");
        registerType(map, "Simulador", "SIMULADOR", "SIMULAD0R");
        registerType(map, "S. Deportivo", "SDEPORTIVO", "SDEPORTIV0", "SDEPORTIV", "SDEP0RTIVO");
        registerType(map, "VideoAventura", "VIDEOAVENTURA", "VIDEOAVENTUR", "VIDEOAVENTURAS", "VIDEOAVENTUR4");
        return map;
    }

    private static void registerType(Map<String, String> map, String canonical, String... variants) {
        for (String variant : variants) {
            map.put(normalize(variant), canonical);
        }
    }

    private static String extractType(List<String> tokens) {
        for (int start = tokens.size(); start > 0; start--) {
            String candidate = String.join(" ", tokens.subList(start - 1, tokens.size()));
            String normalized = normalize(candidate);
            String canonical = KNOWN_TYPES.get(normalized);
            if (canonical != null) {
                tokens.subList(start - 1, tokens.size()).clear();
                return canonical;
            }
        }
        return "";
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String upper = text.toUpperCase(Locale.ROOT)
                .replace('0', 'O');
        return upper.replaceAll("[^A-Z]", "");
    }

    private static String cleanName(String text) {
        String fixed = text.replace('0', 'O')
                .replace('1', 'I');
        return fixed.replaceAll("\\s+", " ").trim();
    }
}

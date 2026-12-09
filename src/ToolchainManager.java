import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.regex.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Tool detection and verified downloads for VEXJAVA.
 * JDK binaries are downloaded from the Eclipse Adoptium API and verified using
 * the SHA-256 supplied by that API. Inno Setup installers are downloaded only
 * from the official jrsoftware.org download page and Authenticode-verified.
 */
public final class ToolchainManager {
    private static final String ADOPTIUM_API = "https://api.adoptium.net/v3";
    private static final String INNO_DOWNLOADS = "https://jrsoftware.org/inno-setup/downloads";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(Duration.ofSeconds(25))
            .build();

    private ToolchainManager() { }

    public interface ProgressListener {
        void update(int percent, String message);
    }

    static final class ReleaseDownload {
        final String version;
        final String url;
        ReleaseDownload(String version, String url) { this.version = version; this.url = url; }
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public static String osDescription() {
        return System.getProperty("os.name", "Unknown OS") + " / "
                + System.getProperty("os.arch", "unknown");
    }

    public static File findJdk(Path appHome) {
        LinkedHashSet<Path> candidates = new LinkedHashSet<>();
        // Prefer a VEXJAVA-managed toolchain so the detected runtime matches
        // the version the user downloaded through this application.
        if (appHome != null) addCandidate(candidates, appHome.resolve("toolchains").toString());
        addCandidate(candidates, System.getenv("JAVA_HOME"));
        addCandidate(candidates, System.getenv("JDK_HOME"));
        String javaHome = System.getProperty("java.home", "");
        addCandidate(candidates, javaHome);
        if (!javaHome.isBlank()) {
            Path p = Paths.get(javaHome).toAbsolutePath().normalize();
            if (p.getParent() != null) candidates.add(p.getParent());
        }
        addCandidate(candidates, System.getenv("ProgramFiles") == null ? null
                : System.getenv("ProgramFiles") + "\\Eclipse Adoptium");
        addCandidate(candidates, System.getenv("ProgramFiles") == null ? null
                : System.getenv("ProgramFiles") + "\\Java");
        addCandidate(candidates, System.getenv("LOCALAPPDATA") == null ? null
                : System.getenv("LOCALAPPDATA") + "\\Programs\\Eclipse Adoptium");
        addCandidate(candidates, System.getProperty("user.home") + "\\.jdks");

        for (Path candidate : candidates) {
            File match = findJdkUnder(candidate, 3);
            if (match != null) return match;
        }
        return null;
    }

    private static File findJdkUnder(Path candidate, int maxDepth) {
        if (candidate == null || !Files.isDirectory(candidate)) return null;
        File direct = candidate.toFile();
        if (isJdkHome(direct)) return direct;
        try (var stream = Files.walk(candidate, maxDepth)) {
            return stream.filter(Files::isDirectory)
                    .filter(p -> isJdkHome(p.toFile()))
                    .sorted(Comparator.comparingInt(Path::getNameCount))
                    .map(Path::toFile).findFirst().orElse(null);
        } catch (IOException | SecurityException ignored) {
            return null;
        }
    }

    public static boolean isJdkHome(File home) {
        if (home == null || !home.isDirectory()) return false;
        File bin = new File(home, "bin");
        String suffix = isWindows() ? ".exe" : "";
        return new File(bin, "javac" + suffix).isFile()
                && new File(bin, "jar" + suffix).isFile()
                && new File(bin, "jpackage" + suffix).isFile();
    }

    public static File findInnoCompiler(String configuredPath, Path appHome) {
        if (configuredPath != null && !configuredPath.isBlank()) {
            File configured = new File(configuredPath.trim());
            if (configured.isDirectory()) configured = new File(configured, "ISCC.exe");
            if (configured.isFile() && configured.getName().equalsIgnoreCase("ISCC.exe")) {
                return configured;
            }
        }
        LinkedHashSet<Path> candidates = new LinkedHashSet<>();
        addCandidate(candidates, System.getenv("INNO_SETUP_HOME"));
        addCandidate(candidates, System.getenv("ProgramFiles") == null ? null
                : System.getenv("ProgramFiles") + "\\Inno Setup 7");
        addCandidate(candidates, System.getenv("ProgramFiles") == null ? null
                : System.getenv("ProgramFiles") + "\\Inno Setup 6");
        addCandidate(candidates, System.getenv("ProgramFiles(x86)") == null ? null
                : System.getenv("ProgramFiles(x86)") + "\\Inno Setup 7");
        addCandidate(candidates, System.getenv("ProgramFiles(x86)") == null ? null
                : System.getenv("ProgramFiles(x86)") + "\\Inno Setup 6");
        if (appHome != null) addCandidate(candidates, appHome.resolve("inno").toString());
        for (Path p : candidates) {
            File direct = p.resolve("ISCC.exe").toFile();
            if (direct.isFile()) return direct;
            if (Files.isDirectory(p)) {
                try (var stream = Files.walk(p, 3)) {
                    File found = stream.filter(Files::isRegularFile)
                            .filter(x -> x.getFileName().toString().equalsIgnoreCase("ISCC.exe"))
                            .map(Path::toFile).findFirst().orElse(null);
                    if (found != null) return found;
                } catch (IOException | SecurityException ignored) { }
            }
        }
        if (isWindows()) {
            try {
                Process p = new ProcessBuilder("where.exe", "ISCC.exe")
                        .redirectErrorStream(true).start();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        File f = new File(line.trim());
                        if (f.isFile()) return f;
                    }
                }
                p.waitFor();
            } catch (Exception ignored) { }
        }
        return null;
    }

    private static void addCandidate(Set<Path> set, String value) {
        if (value == null || value.isBlank()) return;
        try { set.add(Paths.get(value).toAbsolutePath().normalize()); }
        catch (InvalidPathException ignored) { }
    }

    public static File downloadAndInstallLatestLtsJdk(Path appHome, ProgressListener progress)
            throws Exception {
        requireWindows();
        progress.update(1, "Запрос актуального LTS-релиза Eclipse Temurin...");
        String available = getText(ADOPTIUM_API + "/info/available_releases");
        Matcher ltsMatcher = Pattern.compile("\\\"most_recent_lts\\\"\\s*:\\s*(\\d+)").matcher(available);
        if (!ltsMatcher.find()) throw new IOException("Adoptium API не вернул номер LTS JDK.");
        String lts = ltsMatcher.group(1);
        String assetsUrl = ADOPTIUM_API + "/assets/latest/" + lts
                + "/hotspot?architecture=x64&image_type=jdk&os=windows&page_size=1";
        String json = getText(assetsUrl);
        String packageJson = firstJsonObjectAfter(json, "\"package\"");
        String link = jsonString(packageJson, "link");
        String checksum = jsonString(packageJson, "checksum");
        String name = jsonString(packageJson, "name");
        String semver = jsonString(firstJsonObjectAfter(json, "\"version\""), "semver");
        if (link.isBlank() || checksum.isBlank() || name.isBlank()) {
            throw new IOException("Ответ Adoptium неполный: нет URL, имени архива или SHA-256.");
        }
        if (!checksum.matches("(?i)[a-f0-9]{64}")) {
            throw new IOException("Adoptium вернул некорректный SHA-256.");
        }

        Path home = appHome.resolve("toolchains");
        Files.createDirectories(home);
        String folderVersion = semver.isBlank() ? lts : semver.replaceAll("[^A-Za-z0-9._+-]", "_");
        Path target = home.resolve("temurin-" + folderVersion).normalize();
        if (!target.startsWith(home.normalize())) throw new IOException("Некорректная директория назначения.");
        File existing = findJdkUnder(target, 4);
        if (existing != null && isJdkHome(existing)) {
            progress.update(100, "Подходящая JDK уже установлена: " + existing);
            return existing;
        }
        if (Files.exists(target)) deleteTree(target);
        Files.createDirectories(target);

        Path archive = home.resolve(name.replaceAll("[^A-Za-z0-9._+-]", "_"));
        progress.update(4, "Скачивание " + name + "...");
        download(link, archive, (percent, message) -> progress.update(4 + percent * 72 / 100, message));
        progress.update(78, "Проверка SHA-256 архива...");
        String actual = sha256(archive);
        if (!actual.equalsIgnoreCase(checksum)) {
            Files.deleteIfExists(archive);
            deleteTree(target);
            throw new SecurityException("SHA-256 не совпал. Архив удалён, установка отменена.");
        }
        progress.update(82, "Распаковка JDK в локальную папку VEXJAVA...");
        extractZipSafely(archive, target, progress);
        Files.deleteIfExists(archive);
        File installed = findJdkUnder(target, 5);
        if (installed == null || !isJdkHome(installed)) {
            deleteTree(target);
            throw new IOException("Распаковка завершилась, но javac, jar или jpackage не найдены.");
        }
        progress.update(100, "JDK " + (semver.isBlank() ? lts : semver) + " готова: " + installed);
        return installed;
    }

    static ReleaseDownload parseLatestInnoDownload(String html) throws IOException {
        Pattern pattern = Pattern.compile("(?i)href\\s*=\\s*[\"']([^\"']*innosetup-(\\d+(?:\\.\\d+)+)-x64\\.exe)[\"']");
        Matcher matcher = pattern.matcher(html == null ? "" : html);
        String bestUrl = null;
        String bestVersion = null;
        while (matcher.find()) {
            String version = matcher.group(2);
            if (bestVersion == null || compareVersions(version, bestVersion) > 0) {
                bestVersion = version;
                bestUrl = URI.create(INNO_DOWNLOADS).resolve(matcher.group(1)).toString();
            }
        }
        if (bestUrl == null) throw new IOException("На официальной странице не найден стабильный x64-инсталлятор Inno Setup.");
        return new ReleaseDownload(bestVersion, bestUrl);
    }

    public static File downloadLatestInnoSetup(Path appHome, ProgressListener progress)
            throws Exception {
        requireWindows();
        progress.update(1, "Получение списка стабильных релизов с jrsoftware.org...");
        String html = getText(INNO_DOWNLOADS);
        ReleaseDownload release = parseLatestInnoDownload(html);
        String bestVersion = release.version;
        String bestUrl = release.url;
        String fileName = "innosetup-" + bestVersion + "-x64.exe";
        Path downloads = appHome.resolve("downloads");
        Files.createDirectories(downloads);
        Path destination = downloads.resolve(fileName);
        progress.update(5, "Скачивание Inno Setup " + bestVersion + "...");
        download(bestUrl, destination, (percent, message) -> progress.update(5 + percent * 75 / 100, message));
        progress.update(82, "Проверка цифровой подписи издателя...");
        String verification = verifyAuthenticode(destination.toFile());
        if (!verification.startsWith("VALID:")) {
            Files.deleteIfExists(destination);
            throw new SecurityException("Подпись Inno Setup не прошла проверку: " + verification
                    + ". Файл удалён, запуск запрещён.");
        }
        progress.update(100, "Загрузка завершена. " + verification.substring("VALID:".length()));
        return destination.toFile();
    }

    public static void launchInteractiveInstaller(File installer) throws Exception {
        requireWindows();
        if (installer == null || !installer.isFile()) throw new FileNotFoundException("Файл установщика не найден.");
        String verification = verifyAuthenticode(installer);
        if (!verification.startsWith("VALID:")) {
            throw new SecurityException("Подпись установщика не прошла повторную проверку: " + verification);
        }
        new ProcessBuilder(installer.getAbsolutePath()).start();
    }

    private static String verifyAuthenticode(File file) throws Exception {
        if (!isWindows()) return "UNAVAILABLE: проверка Authenticode доступна только в Windows.";
        String escaped = file.getAbsolutePath().replace("'", "''");
        String script = "$s=Get-AuthenticodeSignature -LiteralPath '" + escaped
                + "'; if ($s.Status -ne 'Valid') { Write-Output ('INVALID:'+$s.Status); exit 2 }; "
                + "$subject=$s.SignerCertificate.Subject; if ($subject -notmatch 'Pyrsys') { Write-Output ('INVALID:Unexpected publisher '+$subject); exit 3 }; "
                + "Write-Output ('VALID:'+$subject)";
        Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-Command", script).redirectErrorStream(true).start();
        String output;
        try (InputStream in = p.getInputStream()) {
            output = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
        int code = p.waitFor();
        if (code != 0 || !output.startsWith("VALID:")) return "INVALID:" + output;
        return output;
    }

    private static String getText(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(2))
                .header("User-Agent", "VEXJAVA-ToolchainManager/1.0")
                .header("Accept", "application/json,text/html,*/*")
                .GET().build();
        HttpResponse<String> response = HTTP.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("HTTP " + response.statusCode() + " при запросе " + url);
        }
        return response.body();
    }

    private static void download(String url, Path destination, ProgressListener progress)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(30))
                .header("User-Agent", "VEXJAVA-ToolchainManager/1.0")
                .GET().build();
        HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            response.body().close();
            throw new IOException("HTTP " + response.statusCode() + " при скачивании файла.");
        }
        long total = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        long announced = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        if (announced > 2_000_000_000L) {
            response.body().close();
            throw new IOException("Скачиваемый файл превышает безопасный лимит 2 ГБ.");
        }
        try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(destination,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[128 * 1024];
            long copied = 0;
            int read;
            int last = -1;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                copied += read;
                if (copied > 2_000_000_000L) throw new IOException("Скачиваемый файл превысил лимит 2 ГБ.");
                if (total > 0) {
                    int pct = (int) Math.min(100, copied * 100 / total);
                    if (pct != last) {
                        progress.update(pct, "Скачано " + humanBytes(copied)
                                + (total > 0 ? " из " + humanBytes(total) : ""));
                        last = pct;
                    }
                }
            }
        } catch (Exception ex) {
            Files.deleteIfExists(destination);
            throw ex;
        }
    }

    static void extractZipSafely(Path archive, Path target, ProgressListener progress)
            throws IOException {
        Path normalizedRoot = target.toAbsolutePath().normalize();
        byte[] buffer = new byte[128 * 1024];
        long total = Files.size(archive);
        long processed = 0;
        long uncompressedTotal = 0;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(archive)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > 100_000) throw new IOException("В архиве слишком много файлов.");
                String portableName = entry.getName().replace('\\', '/');
                if (portableName.startsWith("/") || portableName.matches("(?i)^[a-z]:.*")) {
                    throw new IOException("Архив содержит абсолютный путь: " + entry.getName());
                }
                Path output = normalizedRoot.resolve(portableName).normalize();
                if (!output.startsWith(normalizedRoot)) throw new IOException("Обнаружен небезопасный путь в ZIP.");
                if (entry.isDirectory()) {
                    Files.createDirectories(output);
                } else {
                    Files.createDirectories(output.getParent());
                    try (OutputStream out = Files.newOutputStream(output,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                        int n;
                        while ((n = zip.read(buffer)) != -1) {
                            out.write(buffer, 0, n);
                            processed += n;
                            uncompressedTotal += n;
                            if (uncompressedTotal > 2_000_000_000L) {
                                throw new IOException("Распакованный архив превысил лимит 2 ГБ.");
                            }
                            if (total > 0) {
                                int pct = 82 + (int) Math.min(16, processed * 16 / Math.max(1, total));
                                progress.update(pct, "Распаковка JDK: " + entry.getName());
                            }
                        }
                    }
                }
                zip.closeEntry();
            }
        }
    }

    static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[128 * 1024];
            int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    static String firstJsonObjectAfter(String json, String key) throws IOException {
        int keyAt = json.indexOf(key);
        if (keyAt < 0) throw new IOException("В JSON отсутствует " + key);
        int start = json.indexOf('{', keyAt + key.length());
        if (start < 0) throw new IOException("Некорректный JSON около " + key);
        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
            } else {
                if (c == '"') inString = true;
                else if (c == '{') depth++;
                else if (c == '}' && --depth == 0) return json.substring(start, i + 1);
            }
        }
        throw new IOException("Незавершённый JSON-объект: " + key);
    }

    static String jsonString(String json, String key) {
        Matcher m = Pattern.compile("\\\"" + Pattern.quote(key)
                + "\\\"\\s*:\\s*\\\"((?:\\\\.|[^\\\"\\\\])*)\\\"").matcher(json);
        if (!m.find()) return "";
        return m.group(1).replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    static int compareVersions(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? parseInt(x[i]) : 0;
            int yi = i < y.length ? parseInt(y[i]) : 0;
            if (xi != yi) return Integer.compare(xi, yi);
        }
        return 0;
    }

    private static int parseInt(String value) {
        try { return Integer.parseInt(value.replaceAll("\\D.*$", "")); }
        catch (NumberFormatException ignored) { return 0; }
    }

    private static String humanBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private static void requireWindows() {
        if (!isWindows()) throw new UnsupportedOperationException(
                "Автоматическая загрузка инструментов Windows доступна только в Windows. "
                        + "Текущая система: " + osDescription());
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}

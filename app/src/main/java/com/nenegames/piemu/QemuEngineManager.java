package com.nenegames.piemu;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import org.json.JSONObject;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Installs a separately distributed, validated Android ARM64 QEMU package. */
public final class QemuEngineManager {
    private static final String EXPECTED_ABI = "arm64-v8a";
    private static final long MAX_DOWNLOAD_BYTES = 2L * 1024 * 1024 * 1024;
    private static final long MAX_EXTRACTED_BYTES = 3L * 1024 * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 512;
    private static final int MAX_MANIFEST_BYTES = 64 * 1024;
    private static final long PROCESS_TIMEOUT_MS = 8000;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final AtomicBoolean installing = new AtomicBoolean(false);
    private volatile HttpURLConnection activeConnection;

    public interface Listener {
        void onProgress(int percent, String message);
        void onInstalled(String version, String qemuVersion);
        void onError(String message);
    }

    public QemuEngineManager(Context context) { this.context = context.getApplicationContext(); }

    public boolean isSupportedHost() {
        for (String abi : Build.SUPPORTED_ABIS) if (EXPECTED_ABI.equals(abi)) return true;
        return false;
    }

    /** Fast metadata check; full hash and executable checks run during installation. */
    public boolean isInstalled() {
        File root = engineRoot();
        File binary = new File(root, "bin/qemu-system-aarch64");
        if (!binary.isFile() || !binary.canExecute()) return false;
        try {
            JSONObject manifest = readManifest(root);
            return EXPECTED_ABI.equals(manifest.optString("abi"))
                    && manifest.optString("qemuSha256", "").matches("(?i)[0-9a-f]{64}")
                    && manifest.optString("machine", "").contains("raspi3b");
        } catch (Exception ignored) { return false; }
    }

    public String installedVersion() {
        try { return readManifest(engineRoot()).optString("version", "desconhecida"); }
        catch (Exception ignored) { return "não instalado"; }
    }

    public void cancel() {
        cancelled.set(true);
        HttpURLConnection connection = activeConnection;
        if (connection != null) connection.disconnect();
    }

    public void install(Listener listener) {
        if (!installing.compareAndSet(false, true)) {
            listener.onError("Já existe uma instalação do motor em andamento.");
            return;
        }
        cancelled.set(false);
        executor.execute(() -> {
            try { downloadAndInstall(listener); }
            finally { installing.set(false); activeConnection = null; }
        });
    }

    private void downloadAndInstall(Listener listener) {
        File base = context.getFilesDir();
        File archive = new File(base, "piemu-qemu-engine.zip.part");
        File staging = new File(base, "qemu-engine-staging");
        File destination = engineRoot();
        File backup = new File(base, "qemu-engine-backup");
        HttpURLConnection connection = null;
        try {
            if (!isSupportedHost()) throw new IllegalStateException("O motor desta versão exige ARM64 (arm64-v8a). O APK ainda pode funcionar em ARM32.");
            String packageUrl = BuildConfig.QEMU_ENGINE_URL;
            if (packageUrl == null || packageUrl.trim().isEmpty()) {
                throw new IllegalStateException("O pacote QEMU Android ainda não foi publicado. Não existe um binário Android/Bionic validado para baixar.");
            }
            if (!packageUrl.startsWith("https://github.com/nenegames8809363/PiEmu/releases/download/")) {
                throw new SecurityException("URL do motor recusada: use somente um asset HTTPS de release do repositório oficial PiEmu.");
            }
            checkCancelled();
            listener.onProgress(0, "Conectando ao repositório do PiEmu...");
            connection = (HttpURLConnection) URI.create(packageUrl).toURL().openConnection();
            activeConnection = connection;
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "PiEmu-Android");
            connection.connect();
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IllegalStateException("Download indisponível (HTTP " + status + "). Nenhum arquivo foi instalado.");
            long total = parseContentLength(connection.getHeaderField("Content-Length"));
            if (total > MAX_DOWNLOAD_BYTES) throw new IllegalStateException("O pacote excede o limite de 2 GiB.");

            long received = 0;
            try (InputStream in = new BufferedInputStream(connection.getInputStream()); FileOutputStream out = new FileOutputStream(archive)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    checkCancelled();
                    received += count;
                    if (received > MAX_DOWNLOAD_BYTES) throw new IllegalStateException("O download excedeu o limite de 2 GiB.");
                    out.write(buffer, 0, count);
                    int percent = total > 0 ? (int)Math.min(90, received * 90 / total) : -1;
                    listener.onProgress(percent, "Baixando motor QEMU · " + humanBytes(received) + (total > 0 ? " / " + humanBytes(total) : ""));
                }
                out.getFD().sync();
            }

            checkCancelled();
            listener.onProgress(92, "Extraindo e verificando pacote...");
            deleteRecursively(staging);
            if (!staging.mkdirs()) throw new IllegalStateException("Não foi possível criar a pasta temporária do motor.");
            extractSafely(archive, staging);
            validatePackage(staging);
            File binary = new File(staging, "bin/qemu-system-aarch64");
            if (!binary.setExecutable(true, true) && !binary.canExecute()) throw new IllegalStateException("O Android não permitiu marcar o QEMU como executável.");

            listener.onProgress(96, "Testando QEMU e suporte à máquina raspi3b...");
            String qemuVersion = runCommand(staging, "QEMU não respondeu à verificação de versão.", "--version");
            String machines = runCommand(staging, "QEMU não respondeu à consulta de máquinas.", "-machine", "help");
            if (!machines.contains("raspi3b")) throw new IllegalStateException("O executável não oferece a máquina raspi3b. Pacote rejeitado.");
            checkCancelled();

            listener.onProgress(98, "Instalando motor validado...");
            deleteRecursively(backup);
            boolean hadPrevious = destination.exists();
            if (hadPrevious && !destination.renameTo(backup)) throw new IllegalStateException("Não foi possível preservar a instalação anterior.");
            if (!staging.renameTo(destination)) {
                if (hadPrevious) backup.renameTo(destination);
                throw new IllegalStateException("Não foi possível concluir a instalação do motor.");
            }
            try {
                validatePackage(destination);
                runCommand(destination, "A validação final do QEMU falhou.", "--version");
            } catch (Exception failure) {
                deleteRecursively(destination);
                if (hadPrevious && !backup.renameTo(destination)) throw new IllegalStateException("A instalação falhou e a versão anterior não pôde ser restaurada.", failure);
                throw failure;
            }
            deleteRecursively(backup);
            archive.delete();
            JSONObject manifest = readManifest(destination);
            listener.onProgress(100, "Motor instalado e validado.");
            listener.onInstalled(manifest.optString("version", "custom"), qemuVersion);
        } catch (InterruptedException cancelledError) {
            listener.onError("Instalação cancelada.");
        } catch (Exception error) {
            listener.onError(cancelled.get() ? "Instalação cancelada." :
                    (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()));
        } finally {
            if (connection != null) connection.disconnect();
            activeConnection = null;
            archive.delete();
            deleteRecursively(staging);
        }
    }

    private void checkCancelled() throws InterruptedException { if (cancelled.get()) throw new InterruptedException("cancelled"); }

    private void validatePackage(File root) throws Exception {
        File binary = new File(root, "bin/qemu-system-aarch64");
        if (!binary.isFile() || binary.length() < 1024 * 1024) throw new IllegalStateException("Executável QEMU ausente ou inválido.");
        try (InputStream in = new FileInputStream(binary)) {
            byte[] h = new byte[20]; int offset = 0;
            while (offset < h.length) { int n = in.read(h, offset, h.length - offset); if (n < 0) break; offset += n; }
            if (offset != 20 || h[0] != 0x7f || h[1] != 'E' || h[2] != 'L' || h[3] != 'F' || h[4] != 2 || h[5] != 1 || (h[18] & 0xff) != 183 || h[19] != 0)
                throw new IllegalStateException("O executável não é ELF64 little-endian para ARM64.");
        }
        JSONObject manifest = readManifest(root);
        if (!EXPECTED_ABI.equals(manifest.optString("abi"))) throw new IllegalStateException("Arquitetura incompatível: esperado " + EXPECTED_ABI + ".");
        String hash = manifest.optString("qemuSha256", "").toLowerCase(Locale.ROOT);
        if (!hash.matches("[0-9a-f]{64}") || !hash.equals(sha256(binary))) throw new IllegalStateException("Falha na verificação SHA-256 do QEMU.");
        if (!manifest.optString("machine", "").contains("raspi3b")) throw new IllegalStateException("O manifesto não declara a máquina raspi3b.");
        if (manifest.optString("version", "").trim().isEmpty()) throw new IllegalStateException("O manifesto não informa a versão do motor.");
    }

    private String runCommand(File root, String errorMessage, String... arguments) throws Exception {
        File binary = new File(root, "bin/qemu-system-aarch64");
        Process process = null;
        try {
            ArrayList<String> command = new ArrayList<>();
            command.add(binary.getAbsolutePath());
            command.addAll(Arrays.asList(arguments));
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true);
            builder.environment().put("LD_LIBRARY_PATH", new File(root, "lib").getAbsolutePath());
            process = builder.start();
            final Process runningProcess = process;
            final ByteArrayOutputStream captured = new ByteArrayOutputStream();
            Thread outputReader = new Thread(() -> {
                byte[] buffer = new byte[8192];
                try (InputStream stream = runningProcess.getInputStream()) {
                    int n;
                    while ((n = stream.read(buffer)) != -1) {
                        if (captured.size() < 1024 * 1024) {
                            int keep = Math.min(n, 1024 * 1024 - captured.size());
                            captured.write(buffer, 0, keep);
                        }
                    }
                } catch (Exception ignored) { }
            }, "PiEmu-QEMU-output");
            outputReader.setDaemon(true);
            outputReader.start();
            long deadline = SystemClock.elapsedRealtime() + PROCESS_TIMEOUT_MS;
            while (isProcessRunning(process) && SystemClock.elapsedRealtime() < deadline) { checkCancelled(); Thread.sleep(50); }
            if (isProcessRunning(process)) {
                process.destroy();
                outputReader.join(500);
                throw new IllegalStateException(errorMessage);
            }
            outputReader.join(1000);
            if (process.exitValue() != 0) throw new IllegalStateException(errorMessage);
            return captured.toString("UTF-8").trim();
        } finally { if (process != null && isProcessRunning(process)) process.destroy(); }
    }

    private boolean isProcessRunning(Process process) {
        try { process.exitValue(); return false; }
        catch (IllegalThreadStateException running) { return true; }
    }

    private long parseContentLength(String value) {
        if (value == null) return -1;
        try { return Long.parseLong(value.trim()); }
        catch (NumberFormatException ignored) { return -1; }
    }

    private JSONObject readManifest(File root) throws Exception {
        File file = new File(root, "engine.json");
        if (!file.isFile() || file.length() <= 0 || file.length() > MAX_MANIFEST_BYTES) throw new IllegalStateException("Manifesto engine.json ausente ou inválido.");
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int n; while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return new JSONObject(out.toString("UTF-8"));
        }
    }

    private void extractSafely(File archive, File destination) throws Exception {
        String root = destination.getCanonicalPath() + File.separator;
        long extracted = 0; int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
            ZipEntry entry; byte[] buffer = new byte[32 * 1024];
            while ((entry = zip.getNextEntry()) != null) {
                checkCancelled();
                if (++entries > MAX_ZIP_ENTRIES) throw new SecurityException("O pacote contém entradas demais.");
                String name = entry.getName();
                if (name == null || name.isEmpty() || name.startsWith("/") || name.startsWith("\\") || name.contains("\\") || name.indexOf('\0') >= 0)
                    throw new SecurityException("O pacote contém um caminho inválido.");
                File output = new File(destination, name);
                if (!output.getCanonicalPath().startsWith(root)) throw new SecurityException("O pacote tenta sair da pasta de instalação.");
                if (entry.isDirectory()) {
                    if (!output.mkdirs() && !output.isDirectory()) throw new IllegalStateException("Falha ao criar pasta do motor.");
                } else {
                    File parent = output.getParentFile();
                    if (!parent.mkdirs() && !parent.isDirectory()) throw new IllegalStateException("Falha ao preparar arquivos do motor.");
                    long entryBytes = 0;
                    try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(output))) {
                        int n; while ((n = zip.read(buffer)) != -1) {
                            checkCancelled(); entryBytes += n; extracted += n;
                            if (extracted > MAX_EXTRACTED_BYTES) throw new SecurityException("O pacote excede o limite de extração de 3 GiB.");
                            out.write(buffer, 0, n);
                        }
                    }
                    if (entry.getSize() >= 0 && entryBytes != entry.getSize()) throw new IllegalStateException("Uma entrada do ZIP está truncada.");
                }
                zip.closeEntry();
            }
        }
    }

    private String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) { byte[] b = new byte[64 * 1024]; int n; while ((n = in.read(b)) != -1) digest.update(b, 0, n); }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format(Locale.US, "%02x", value & 0xff));
        return result.toString();
    }

    private File engineRoot() { return new File(context.getFilesDir(), "qemu-engine"); }
    private String humanBytes(long bytes) {
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
    }
    private void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) { File[] children = file.listFiles(); if (children != null) for (File child : children) deleteRecursively(child); }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}

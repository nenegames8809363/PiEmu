package com.nenegames.piemu;

import android.content.Context;
import android.os.Build;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Downloads, validates and installs a PiEmu QEMU engine package.
 * Package contract: engine.json, bin/qemu-system-aarch64, optional lib/*.so.
 * The engine asset is published separately from the Android APK.
 */
public final class QemuEngineManager {
    // Created by the dedicated QEMU Android build/release workflow once the upstream port passes CI.
    public static final String ENGINE_PACKAGE_URL =
            "https://github.com/nenegames8809363/PiEmu/releases/download/qemu-android-v0.1.0/piemu-qemu-android-arm64.zip";

    private static final String EXPECTED_ABI = "arm64-v8a";
    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public interface Listener {
        void onProgress(int percent, String message);
        void onInstalled(String version, String qemuVersion);
        void onError(String message);
    }

    public QemuEngineManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean isSupportedHost() {
        return EXPECTED_ABI.equals(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
    }

    public boolean isInstalled() {
        File root = engineRoot();
        File binary = new File(root, "bin/qemu-system-aarch64");
        File manifest = new File(root, "engine.json");
        return binary.isFile() && binary.canExecute() && manifest.isFile();
    }

    public String installedVersion() {
        try (InputStream in = new FileInputStream(new File(engineRoot(), "engine.json"))) {
            byte[] data = new byte[in.available()];
            int read = in.read(data);
            JSONObject json = new JSONObject(new String(data, 0, Math.max(0, read), "UTF-8"));
            return json.optString("version", "desconhecida");
        } catch (Exception ignored) {
            return "não instalado";
        }
    }

    public void cancel() {
        cancelled.set(true);
    }

    public void install(Listener listener) {
        cancelled.set(false);
        executor.execute(() -> downloadAndInstall(listener));
    }

    private void downloadAndInstall(Listener listener) {
        File base = context.getFilesDir();
        File archive = new File(base, "piemu-qemu-engine.zip.part");
        File staging = new File(base, "qemu-engine-staging");
        HttpURLConnection connection = null;
        try {
            if (!isSupportedHost()) {
                throw new IllegalStateException("O motor QEMU Android desta versão exige um dispositivo ARM64 (arm64-v8a). O APK continua podendo oferecer suporte ARM32.");
            }
            listener.onProgress(0, "Conectando ao repositório do PiEmu...");
            connection = (HttpURLConnection) new URL(ENGINE_PACKAGE_URL).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "PiEmu-Android");
            connection.connect();
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException("Pacote QEMU ainda não publicado ou indisponível (HTTP " + status + "). O instalador não vai fingir que instalou o motor.");
            }
            long total = connection.getContentLength();
            long received = 0;
            try (InputStream in = new BufferedInputStream(connection.getInputStream());
                 FileOutputStream out = new FileOutputStream(archive)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (cancelled.get()) throw new InterruptedException("Instalação cancelada.");
                    out.write(buffer, 0, count);
                    received += count;
                    int percent = total > 0 ? (int) Math.min(95, received * 95 / total) : -1;
                    listener.onProgress(percent, "Baixando motor QEMU · " + humanBytes(received) +
                            (total > 0 ? " / " + humanBytes(total) : ""));
                }
                out.getFD().sync();
            }
            if (cancelled.get()) throw new InterruptedException("Instalação cancelada.");
            listener.onProgress(96, "Verificando pacote e arquitetura...");
            deleteRecursively(staging);
            if (!staging.mkdirs()) throw new IllegalStateException("Não foi possível criar a pasta temporária do motor.");
            extractSafely(archive, staging);
            validatePackage(staging);
            listener.onProgress(98, "Preparando executável...");
            File binary = new File(staging, "bin/qemu-system-aarch64");
            if (!binary.setExecutable(true, true) && !binary.canExecute()) {
                throw new IllegalStateException("O Android não permitiu marcar o QEMU como executável.");
            }
            File destination = engineRoot();
            deleteRecursively(destination);
            if (!staging.renameTo(destination)) throw new IllegalStateException("Não foi possível concluir a instalação do motor.");
            archive.delete();
            listener.onProgress(100, "Validando inicialização do QEMU...");
            String version = runVersionCheck(destination);
            JSONObject manifest = readManifest(destination);
            listener.onInstalled(manifest.optString("version", "custom"), version);
        } catch (InterruptedException e) {
            archive.delete();
            deleteRecursively(staging);
            listener.onError("Instalação cancelada.");
        } catch (Exception e) {
            archive.delete();
            deleteRecursively(staging);
            listener.onError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void validatePackage(File root) throws Exception {
        File manifestFile = new File(root, "engine.json");
        File binary = new File(root, "bin/qemu-system-aarch64");
        if (!manifestFile.isFile() || !binary.isFile() || binary.length() < 1024 * 1024) {
            throw new IllegalStateException("Pacote inválido: faltam engine.json ou o binário QEMU real.");
        }
        JSONObject manifest = readManifest(root);
        if (!EXPECTED_ABI.equals(manifest.optString("abi"))) {
            throw new IllegalStateException("Arquitetura do motor incompatível. Esperado: " + EXPECTED_ABI + ".");
        }
        String expectedHash = manifest.optString("qemuSha256", "").toLowerCase(Locale.ROOT);
        if (expectedHash.length() != 64 || !expectedHash.equals(sha256(binary))) {
            throw new IllegalStateException("Falha na verificação SHA-256 do executável QEMU.");
        }
        String machine = manifest.optString("machine", "");
        if (!machine.contains("raspi3b")) {
            throw new IllegalStateException("Este pacote não declara suporte à máquina raspi3b.");
        }
    }

    private String runVersionCheck(File root) throws Exception {
        File binary = new File(root, "bin/qemu-system-aarch64");
        ProcessBuilder builder = new ProcessBuilder(binary.getAbsolutePath(), "--version");
        builder.redirectErrorStream(true);
        builder.environment().put("LD_LIBRARY_PATH", new File(root, "lib").getAbsolutePath());
        Process process = builder.start();
        long deadline = android.os.SystemClock.elapsedRealtime() + 8000;
        while (true) {
            try {
                return readVersionOutput(process);
            } catch (IllegalThreadStateException stillRunning) {
                if (android.os.SystemClock.elapsedRealtime() >= deadline) {
                    process.destroy();
                    throw new IllegalStateException("O QEMU não respondeu à verificação de versão.");
                }
                Thread.sleep(100);
            }
        }
    }

    private String readVersionOutput(Process process) throws Exception {
        int exit;
        try { exit = process.exitValue(); }
        catch (IllegalThreadStateException running) { throw running; }
        byte[] output = new byte[4096];
        int count = process.getInputStream().read(output);
        if (exit != 0) {
            throw new IllegalStateException("O executável QEMU não iniciou. Verifique as bibliotecas Android incluídas no pacote.");
        }
        return count > 0 ? new String(output, 0, count, "UTF-8").trim() : "QEMU iniciado";
    }

    private JSONObject readManifest(File root) throws Exception {
        File file = new File(root, "engine.json");
        try (InputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int count = in.read(bytes);
            return new JSONObject(new String(bytes, 0, Math.max(0, count), "UTF-8"));
        }
    }

    private void extractSafely(File archive, File destination) throws Exception {
        String root = destination.getCanonicalPath() + File.separator;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
            ZipEntry entry;
            byte[] buffer = new byte[32 * 1024];
            while ((entry = zip.getNextEntry()) != null) {
                File output = new File(destination, entry.getName());
                if (!output.getCanonicalPath().startsWith(root)) throw new SecurityException("O pacote contém um caminho inválido.");
                if (entry.isDirectory()) {
                    if (!output.mkdirs() && !output.isDirectory()) throw new IllegalStateException("Falha ao criar pasta do motor.");
                } else {
                    File parent = output.getParentFile();
                    if (!parent.mkdirs() && !parent.isDirectory()) throw new IllegalStateException("Falha ao preparar arquivos do motor.");
                    try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(output))) {
                        int count;
                        while ((count = zip.read(buffer)) != -1) out.write(buffer, 0, count);
                    }
                }
                zip.closeEntry();
            }
        }
    }

    private String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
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
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}

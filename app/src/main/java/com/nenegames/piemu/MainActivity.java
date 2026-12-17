package com.nenegames.piemu;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ProgressBar;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String PREFS = "piemu_beta";
    private static final String LIBRARY_KEY = "library_json";
    private static final int REQUEST_IMPORT = 4101;
    private static final String RASPBERRY_OS_URL = "https://www.raspberrypi.com/software/operating-systems/";

    private static final int BG = Color.rgb(23, 26, 32);
    private static final int PANEL = Color.rgb(34, 39, 47);
    private static final int PANEL_LIGHT = Color.rgb(46, 52, 61);
    private static final int TEXT = Color.rgb(243, 245, 247);
    private static final int MUTED = Color.rgb(160, 169, 179);
    private static final int GREEN = Color.rgb(120, 179, 42);
    private static final int RASPBERRY = Color.rgb(195, 15, 75);

    static {
        System.loadLibrary("piemu");
    }

    private native String nativeBackendStatus();
    private native String nativeBoardInfo();

    private final ArrayList<LibraryItem> library = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView metricsText;
    private long lastCpuTotal = -1;
    private long lastCpuIdle = -1;
    private boolean showingSettings = false;
    private QemuEngineManager engineManager;

    private final Runnable metricsRunnable = new Runnable() {
        @Override public void run() {
            updateMetrics();
            handler.postDelayed(this, 2500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        loadLibrary();
        engineManager = new QemuEngineManager(this);
        applyKeepAwake(getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("keep_awake", true));
        showHome();
        handler.post(metricsRunnable);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(metricsRunnable);
        if (engineManager != null) engineManager.cancel();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (showingSettings) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable rounded(int color, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) drawable.setStroke(dp(strokeDp), strokeColor);
        return drawable;
    }

    private TextView label(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setIncludeFontPadding(true);
        return view;
    }

    private TextView action(String value, int background, int foreground, Runnable click) {
        TextView view = label(value, 12, foreground, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(14), dp(11), dp(14), dp(11));
        view.setBackground(rounded(background, 13, Color.TRANSPARENT, 0));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(v -> click.run());
        return view;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private void loadLibrary() {
        library.clear();
        String raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(LIBRARY_KEY, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                LibraryItem item = new LibraryItem();
                item.uri = object.optString("uri", "");
                item.name = object.optString("name", "Unknown image");
                item.mime = object.optString("mime", "application/octet-stream");
                item.size = object.optLong("size", -1);
                item.importedAt = object.optLong("importedAt", 0);
                if (!item.uri.isEmpty()) library.add(item);
            }
        } catch (JSONException ignored) {
            library.clear();
        }
    }

    private void saveLibrary() {
        JSONArray array = new JSONArray();
        for (LibraryItem item : library) {
            JSONObject object = new JSONObject();
            try {
                object.put("uri", item.uri);
                object.put("name", item.name);
                object.put("mime", item.mime);
                object.put("size", item.size);
                object.put("importedAt", item.importedAt);
                array.put(object);
            } catch (JSONException ignored) { }
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(LIBRARY_KEY, array.toString()).apply();
    }

    private void showHome() {
        showingSettings = false;
        LinearLayout root = vertical();
        root.setBackgroundColor(BG);

        root.addView(createHeader(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(76)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = vertical();
        content.setPadding(dp(18), dp(18), dp(18), dp(24));

        TextView heading = label("SUA BIBLIOTECA", 13, MUTED, true);
        heading.setLetterSpacing(0.12f);
        content.addView(heading);
        TextView subheading = label("Imagens e sistemas importados", 21, TEXT, true);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(5);
        subParams.bottomMargin = dp(16);
        content.addView(subheading, subParams);

        if (library.isEmpty()) {
            content.addView(createEmptyState());
        } else {
            GridLayout grid = new GridLayout(this);
            int columns = getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
            grid.setColumnCount(columns);
            for (LibraryItem item : library) {
                GridLayout.LayoutParams params = new GridLayout.LayoutParams();
                params.width = 0;
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                params.setMargins(dp(4), dp(4), dp(4), dp(8));
                grid.addView(createLibraryCard(item), params);
            }
            content.addView(grid);
        }

        content.addView(createEngineCard());

        LinearLayout sourceCard = vertical();
        sourceCard.setPadding(dp(16), dp(15), dp(16), dp(15));
        sourceCard.setBackground(rounded(PANEL, 18, Color.TRANSPARENT, 0));
        TextView sourceTitle = label("PRECISA DE UM SISTEMA?", 13, TEXT, true);
        TextView sourceDesc = label("Acesse os downloads oficiais do Raspberry Pi OS. A imagem é baixada separadamente e depois importada aqui.", 12, MUTED, false);
        sourceDesc.setPadding(0, dp(5), 0, dp(12));
        sourceCard.addView(sourceTitle);
        sourceCard.addView(sourceDesc);
        sourceCard.addView(action("ABRIR DOWNLOADS OFICIAIS", PANEL_LIGHT, TEXT, this::openRaspberryDownloads));
        LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(-1, -2);
        sourceParams.topMargin = dp(14);
        content.addView(sourceCard, sourceParams);

        TextView note = label("BETA 0.3.1 · Gerenciador do motor experimental · QEMU upstream em portabilidade", 10, MUTED, false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(18), 0, dp(6));
        content.addView(note);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(createFooter());
        setContentView(root);
        updateMetrics();
    }

    private View createEngineCard() {
        LinearLayout card = vertical();
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(rounded(PANEL, 18, PANEL_LIGHT, 1));
        TextView title = label("MOTOR DE EMULAÇÃO", 13, TEXT, true);
        TextView status = label(engineManager.isInstalled()
                ? "QEMU instalado · versão " + engineManager.installedVersion()
                : "QEMU upstream · ainda não instalado neste dispositivo", 12, MUTED, false);
        status.setPadding(0, dp(5), 0, dp(12));
        card.addView(title);
        card.addView(status);
        card.addView(action(engineManager.isInstalled() ? "VERIFICAR MOTOR" : "INSTALAR MOTOR QEMU",
                GREEN, Color.WHITE, this::showEngineInstallDialog));
        TextView detail = label("O pacote é separado do APK e só será aceito após validar arquitetura, SHA-256 e inicialização do executável.", 10, MUTED, false);
        detail.setPadding(0, dp(10), 0, 0);
        card.addView(detail);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(14);
        card.setLayoutParams(params);
        return card;
    }

    private void showEngineInstallDialog() {
        if (engineManager.isInstalled()) {
            new AlertDialog.Builder(this)
                    .setTitle("Motor QEMU instalado")
                    .setMessage("Versão do pacote: " + engineManager.installedVersion() + "\n\nO gerenciador validou o pacote e executou a verificação de versão. A inicialização completa de sistemas convidados ainda depende da integração do loop QEMU e da saída de vídeo/serial.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        if (!engineManager.isSupportedHost()) {
            new AlertDialog.Builder(this)
                    .setTitle("Arquitetura não suportada")
                    .setMessage("O primeiro pacote QEMU upstream está planejado para ARM64 (arm64-v8a). O APK pode continuar instalado em ARM32, mas este motor específico não executa em hosts ARM32.")
                    .setPositiveButton("OK", null).show();
            return;
        }

        LinearLayout content = vertical();
        content.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView message = label("O PiEmu vai baixar o pacote do motor separadamente. O arquivo será validado antes de ser instalado.", 13, MUTED, false);
        content.addView(message);
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(8));
        progressParams.topMargin = dp(18);
        progressParams.bottomMargin = dp(8);
        content.addView(progress, progressParams);
        TextView state = label("Aguardando...", 11, MUTED, false);
        content.addView(state);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Instalar motor QEMU")
                .setView(content)
                .setNegativeButton("CANCELAR", (d, which) -> engineManager.cancel())
                .create();
        dialog.setOnCancelListener(d -> engineManager.cancel());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(TEXT);

        engineManager.install(new QemuEngineManager.Listener() {
            @Override public void onProgress(int percent, String text) {
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (percent >= 0) { progress.setIndeterminate(false); progress.setProgress(percent); }
                    else progress.setIndeterminate(true);
                    state.setText(text);
                });
            }
            @Override public void onInstalled(String version, String qemuVersion) {
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (dialog.isShowing()) dialog.dismiss();
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Motor instalado e validado")
                            .setMessage("Pacote: " + version + "\n" + qemuVersion + "\n\nO executável respondeu à verificação. A execução de imagens ainda está em fase de integração.")
                            .setPositiveButton("OK", null).show();
                    showHome();
                });
            }
            @Override public void onError(String error) {
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (dialog.isShowing()) dialog.dismiss();
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Não foi possível instalar")
                            .setMessage(error)
                            .setPositiveButton("ENTENDI", null).show();
                });
            }
        });
    }

    private View createHeader() {
        LinearLayout header = horizontal();
        header.setPadding(dp(14), dp(9), dp(14), dp(9));
        header.setBackgroundColor(Color.rgb(31, 35, 42));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.pi_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        header.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(52)));

        TextView title = label("PiEmu", 23, TEXT, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-2, -2);
        titleParams.leftMargin = dp(7);
        header.addView(title, titleParams);

        metricsText = label("CPU --%\nBAT --%", 10, MUTED, true);
        metricsText.setGravity(Gravity.CENTER);
        boolean showHud = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("show_hud", true);
        metricsText.setVisibility(showHud ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams metricsParams = new LinearLayout.LayoutParams(showHud ? 0 : 0, -2, showHud ? 1f : 0f);
        metricsParams.leftMargin = showHud ? dp(8) : 0;
        metricsParams.rightMargin = showHud ? dp(7) : 0;
        header.addView(metricsText, metricsParams);

        TextView importButton = action("IMPORT", GREEN, Color.WHITE, this::launchImportPicker);
        header.addView(importButton, new LinearLayout.LayoutParams(dp(78), dp(43)));
        return header;
    }

    private View createFooter() {
        LinearLayout footer = horizontal();
        footer.setPadding(dp(16), dp(10), dp(16), dp(10));
        footer.setBackgroundColor(Color.rgb(31, 35, 42));
        footer.setGravity(Gravity.CENTER_VERTICAL);

        TextView settings = action("⚙  CONFIGURAÇÕES", PANEL_LIGHT, TEXT, this::showSettings);
        footer.addView(settings, new LinearLayout.LayoutParams(-2, dp(43)));

        TextView version = label("PiEmu beta 1", 10, MUTED, false);
        version.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        footer.addView(version, new LinearLayout.LayoutParams(0, -1, 1f));
        return footer;
    }

    private View createEmptyState() {
        LinearLayout empty = vertical();
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), dp(28), dp(20), dp(28));
        empty.setBackground(rounded(PANEL, 20, PANEL_LIGHT, 1));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.pi_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        empty.addView(logo, new LinearLayout.LayoutParams(dp(76), dp(86)));

        TextView title = label("Sua biblioteca está vazia", 17, TEXT, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(12);
        empty.addView(title, titleParams);

        TextView desc = label("Importe uma imagem de sistema para criar seu primeiro card.", 12, MUTED, false);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(dp(6), dp(6), dp(6), dp(15));
        empty.addView(desc);

        empty.addView(action("ESCOLHER ARQUIVO", GREEN, Color.WHITE, this::launchImportPicker));
        return empty;
    }

    private View createLibraryCard(LibraryItem item) {
        LinearLayout card = vertical();
        card.setPadding(dp(12), dp(13), dp(12), dp(12));
        card.setBackground(rounded(PANEL, 18, PANEL_LIGHT, 1));

        FrameLayout iconFrame = new FrameLayout(this);
        iconFrame.setBackground(rounded(Color.rgb(27, 31, 38), 14, Color.TRANSPARENT, 0));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.pi_logo);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(58), dp(65), Gravity.CENTER);
        iconFrame.addView(icon, iconParams);
        LinearLayout.LayoutParams frameParams = new LinearLayout.LayoutParams(-1, dp(92));
        frameParams.bottomMargin = dp(10);
        card.addView(iconFrame, frameParams);

        TextView name = label(item.name, 14, TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(name);

        TextView meta = label(formatBytes(item.size) + " · " + fileKind(item.name), 10, MUTED, false);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-1, -2);
        metaParams.topMargin = dp(4);
        metaParams.bottomMargin = dp(11);
        card.addView(meta, metaParams);

        TextView details = action("DETALHES", PANEL_LIGHT, TEXT, () -> showItemDetails(item));
        card.addView(details, new LinearLayout.LayoutParams(-1, dp(38)));

        TextView run = action("INICIAR", Color.rgb(63, 82, 48), Color.rgb(204, 239, 173), () -> showBackendUnavailable(item));
        LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(-1, dp(38));
        runParams.topMargin = dp(6);
        card.addView(run, runParams);

        card.setOnLongClickListener(v -> {
            confirmRemove(item);
            return true;
        });
        return card;
    }

    private void launchImportPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_IMPORT);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Nenhum seletor de arquivos disponível.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_IMPORT || resultCode != RESULT_OK || data == null || data.getData() == null) return;

        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException denied) {
            Toast.makeText(this,
                    "Este provedor não permitiu acesso persistente. Escolha outro arquivo pelo seletor do Android.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        LibraryItem item = readItem(uri);
        for (LibraryItem existing : library) {
            if (existing.uri.equals(item.uri)) {
                Toast.makeText(this, "Esse arquivo já está na biblioteca.", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        library.add(0, item);
        saveLibrary();
        showHome();
        Toast.makeText(this, "Imagem adicionada à biblioteca.", Toast.LENGTH_SHORT).show();
    }

    private LibraryItem readItem(Uri uri) {
        LibraryItem item = new LibraryItem();
        item.uri = uri.toString();
        item.name = "Imagem importada";
        item.mime = getContentResolver().getType(uri);
        item.size = -1;
        item.importedAt = System.currentTimeMillis();
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0) item.name = cursor.getString(nameIndex);
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) item.size = cursor.getLong(sizeIndex);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return item;
    }

    private void showItemDetails(LibraryItem item) {
        String info = "Nome: " + item.name + "\n" +
                "Formato: " + fileKind(item.name) + "\n" +
                "Tamanho: " + formatBytes(item.size) + "\n" +
                "Importado: " + DateFormat.getDateTimeInstance().format(new Date(item.importedAt)) + "\n\n" +
                "O arquivo permanece no local original. O PiEmu guarda uma permissão de leitura para não duplicar imagens grandes.\n\n" +
                "Estado: aguardando integração do motor QEMU.";
        new AlertDialog.Builder(this)
                .setTitle(item.name)
                .setMessage(info)
                .setPositiveButton("OK", null)
                .setNeutralButton("REMOVER", (dialog, which) -> removeItem(item))
                .show();
    }

    private void confirmRemove(LibraryItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Remover da biblioteca?")
                .setMessage("O PiEmu vai remover o card e a permissão de acesso. O arquivo original não será apagado.")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("REMOVER", (dialog, which) -> removeItem(item))
                .show();
    }

    private void removeItem(LibraryItem item) {
        library.remove(item);
        try {
            getContentResolver().releasePersistableUriPermission(Uri.parse(item.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) { }
        saveLibrary();
        showHome();
    }

    private void showBackendUnavailable(LibraryItem item) {
        String backend;
        try {
            backend = nativeBackendStatus();
        } catch (Throwable error) {
            backend = "O núcleo nativo não respondeu: " + error.getClass().getSimpleName();
        }
        new AlertDialog.Builder(this)
                .setTitle("Motor experimental")
                .setMessage("Imagem selecionada: " + item.name + "\n\n" + backend + "\n\n" + (engineManager.isInstalled() ? "O pacote QEMU passou pela verificação básica, mas o adaptador de execução da máquina e a saída serial/vídeo ainda não foram concluídos. O PiEmu não vai fingir que iniciou o sistema." : "Instale o motor QEMU primeiro. O suporte completo de inicialização ainda está em desenvolvimento."))
                .setPositiveButton("ENTENDI", null)
                .show();
    }

    private void showSettings() {
        showingSettings = true;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        LinearLayout root = vertical();
        root.setBackgroundColor(BG);
        LinearLayout top = horizontal();
        top.setPadding(dp(16), dp(14), dp(16), dp(14));
        top.setBackgroundColor(Color.rgb(31, 35, 42));
        top.addView(action("‹ VOLTAR", PANEL_LIGHT, TEXT, this::showHome));
        TextView title = label("CONFIGURAÇÕES", 17, TEXT, true);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = vertical();
        content.setPadding(dp(18), dp(18), dp(18), dp(24));
        content.addView(sectionTitle("PLACA VIRTUAL"));
        content.addView(infoRow("Modelo", "Raspberry Pi 3 Model B"));
        content.addView(infoRow("SoC", "Broadcom BCM2837"));
        content.addView(infoRow("CPU", "4 × ARM Cortex-A53 · ARMv8-A"));
        content.addView(infoRow("RAM máxima do modelo", "1 GB"));

        content.addView(sectionTitle("RECURSOS DO CONVIDADO"));
        content.addView(spinnerRow("Memória atribuída", new String[]{"512 MB", "768 MB", "1024 MB"}, prefs.getInt("ram_mb", 1024) == 512 ? 0 : prefs.getInt("ram_mb", 1024) == 768 ? 1 : 2, "ram_mb", new int[]{512, 768, 1024}));
        content.addView(spinnerRow("Núcleos virtuais", new String[]{"1 núcleo", "2 núcleos", "3 núcleos", "4 núcleos"}, Math.max(0, Math.min(3, prefs.getInt("cpu_cores", 4) - 1)), "cpu_cores", new int[]{1, 2, 3, 4}));
        content.addView(infoRow("Tradução de CPU", "TCG · aceleração experimental não configurada"));

        content.addView(sectionTitle("INTERFACE"));
        CheckBox hud = checkboxRow("Mostrar HUD de desempenho", prefs.getBoolean("show_hud", true));
        hud.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean("show_hud", checked).apply());
        content.addView(hud);
        CheckBox keep = checkboxRow("Manter tela ligada durante a execução", prefs.getBoolean("keep_awake", true));
        keep.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("keep_awake", checked).apply();
            applyKeepAwake(checked);
        });
        content.addView(keep);

        content.addView(sectionTitle("MOTOR DE EMULAÇÃO"));
        content.addView(infoRow("Estado", engineManager.isInstalled() ? "Instalado" : "Não instalado"));
        content.addView(infoRow("Arquitetura do motor", "ARM64 · upstream QEMU"));
        TextView installEngine = action("GERENCIAR MOTOR QEMU", GREEN, Color.WHITE, this::showEngineInstallDialog);
        LinearLayout.LayoutParams engineParams = new LinearLayout.LayoutParams(-1, dp(44));
        engineParams.bottomMargin = dp(8);
        content.addView(installEngine, engineParams);

        content.addView(sectionTitle("INFORMAÇÕES"));
        content.addView(infoRow("Versão", "0.3.1-beta1"));
        content.addView(infoRow("Motor", "QEMU upstream · portabilidade Android experimental"));
        content.addView(infoRow("Núcleo nativo", safeNativeBoardInfo()));

        TextView reset = action("RESTAURAR PADRÕES", PANEL_LIGHT, TEXT, () -> {
            prefs.edit().putInt("ram_mb", 1024).putInt("cpu_cores", 4).putBoolean("show_hud", true).putBoolean("keep_awake", true).apply();
            showSettings();
        });
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(-1, dp(44));
        resetParams.topMargin = dp(15);
        content.addView(reset, resetParams);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    private TextView sectionTitle(String value) {
        TextView title = label(value, 11, GREEN, true);
        title.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(19);
        params.bottomMargin = dp(8);
        title.setLayoutParams(params);
        return title;
    }

    private View infoRow(String name, String value) {
        LinearLayout row = horizontal();
        row.setPadding(dp(13), dp(13), dp(13), dp(13));
        row.setBackground(rounded(PANEL, 12, Color.TRANSPARENT, 0));
        TextView left = label(name, 12, MUTED, false);
        TextView right = label(value, 12, TEXT, true);
        right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(right, new LinearLayout.LayoutParams(0, -2, 1.35f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(5);
        row.setLayoutParams(params);
        return row;
    }

    private View spinnerRow(String title, String[] options, int selected, String key, int[] values) {
        LinearLayout box = vertical();
        box.setPadding(dp(13), dp(10), dp(13), dp(8));
        box.setBackground(rounded(PANEL, 12, Color.TRANSPARENT, 0));
        box.addView(label(title, 12, MUTED, false));
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected);
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(key, values[position]).apply();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        box.addView(spinner);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(5);
        box.setLayoutParams(params);
        return box;
    }

    private CheckBox checkboxRow(String title, boolean checked) {
        CheckBox check = new CheckBox(this);
        check.setText(title);
        check.setTextColor(TEXT);
        check.setTextSize(13);
        check.setButtonTintList(android.content.res.ColorStateList.valueOf(GREEN));
        check.setChecked(checked);
        check.setPadding(dp(8), dp(5), dp(8), dp(5));
        check.setBackground(rounded(PANEL, 12, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        check.setLayoutParams(params);
        return check;
    }

    private String safeNativeBoardInfo() {
        try { return nativeBoardInfo(); }
        catch (Throwable error) { return "Indisponível"; }
    }


    private void applyKeepAwake(boolean enabled) {
        if (enabled) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void openRaspberryDownloads() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RASPBERRY_OS_URL)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Não foi possível abrir o navegador.", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateMetrics() {
        if (metricsText == null || showingSettings) return;
        String cpu = readHostCpuPercent();
        String battery = readBatteryPercent();
        metricsText.setText("CPU " + cpu + "\nBAT " + battery);
    }

    private String readBatteryPercent() {
        BatteryManager manager = (BatteryManager) getSystemService(BATTERY_SERVICE);
        if (manager == null) return "--%";
        int value = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return value >= 0 && value <= 100 ? value + "%" : "--%";
    }

    private String readHostCpuPercent() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/stat"))) {
            String line = reader.readLine();
            if (line == null || !line.startsWith("cpu ")) return "--%";
            String[] parts = line.trim().split("\\s+");
            long total = 0;
            for (int i = 1; i < parts.length; i++) total += Long.parseLong(parts[i]);
            long idle = Long.parseLong(parts[4]) + (parts.length > 5 ? Long.parseLong(parts[5]) : 0);
            if (lastCpuTotal >= 0 && total > lastCpuTotal) {
                long totalDelta = total - lastCpuTotal;
                long idleDelta = idle - lastCpuIdle;
                int percent = (int) Math.max(0, Math.min(100, ((totalDelta - idleDelta) * 100) / totalDelta));
                lastCpuTotal = total;
                lastCpuIdle = idle;
                return percent + "%";
            }
            lastCpuTotal = total;
            lastCpuIdle = idle;
        } catch (Exception ignored) { }
        return "--%";
    }

    private String fileKind(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".img")) return "RAW DISK IMAGE";
        if (lower.endsWith(".img.xz") || lower.endsWith(".xz")) return "XZ COMPRESSED";
        if (lower.endsWith(".img.gz") || lower.endsWith(".gz")) return "GZIP COMPRESSED";
        if (lower.endsWith(".qcow2")) return "QCOW2 DISK IMAGE";
        if (lower.endsWith(".iso")) return "ISO IMAGE";
        if (lower.endsWith(".elf")) return "ELF KERNEL";
        if (lower.endsWith(".bin")) return "BINARY IMAGE";
        if (lower.endsWith(".zip")) return "ZIP ARCHIVE";
        return "UNKNOWN FORMAT";
    }

    private String formatBytes(long bytes) {
        if (bytes < 0) return "Tamanho desconhecido";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    private static class LibraryItem {
        String uri;
        String name;
        String mime;
        long size;
        long importedAt;
    }
}

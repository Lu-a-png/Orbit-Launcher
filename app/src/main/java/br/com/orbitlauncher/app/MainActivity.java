package br.com.orbitlauncher.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orbit Launcher 0.1.6 — launcher leve estilo Tanix para o Hongtop P30 Pro.
 * Views programáticas, zero dependências e sem serviço em segundo plano.
 * Internet só para consultar/baixar atualização do repositório oficial.
 */
public class MainActivity extends Activity {

    private static final String NATIVE_PKG = "com.hx.projectorlauncher";
    private static final String PREFS = "orbit";
    private static final String[] DEFAULT_FAV_NEEDLES = {"meetube", "saimo", "veloplay", "myliso", "liso"};

    enum Screen { HOME, VIDEOS, MUSIC, APPS, FILES, PERSONALIZE, ENTRADAS, PROJETOR, ADD, RECENT, CATEGORY }

    static final class AppEntry {
        final String label;
        final String pkg;
        final String activity;
        final long firstInstallTime;
        final long lastUpdateTime;
        final long versionCode;
        final int appCategory;
        AppEntry(String label, String pkg, String activity,
                 long firstInstallTime, long lastUpdateTime, long versionCode,
                 int appCategory) {
            this.label = label; this.pkg = pkg; this.activity = activity;
            this.firstInstallTime = firstInstallTime;
            this.lastUpdateTime = lastUpdateTime;
            this.versionCode = versionCode;
            this.appCategory = appCategory;
        }
    }

    static final class Palette {
        final String name; final int bg, card, selected, accent, text, muted, onAccent;
        Palette(String name, int bg, int card, int selected, int accent, int text, int muted, int onAccent) {
            this.name = name; this.bg = bg; this.card = card; this.selected = selected;
            this.accent = accent; this.text = text; this.muted = muted; this.onAccent = onAccent;
        }
    }

    private static final Palette[] PALETTES = {
            new Palette("Azul noite", 0xFF0A0E1F, 0xFF141A35, 0xFF23305F, 0xFF3DA9FC, 0xFFE6E9F5, 0xFF8A90B0, 0xFF04122B),
            new Palette("Roxo orbital", 0xFF12081F, 0xFF211136, 0xFF38205C, 0xFFA855F7, 0xFFF1EAFE, 0xFFA79BC4, 0xFF160826),
            new Palette("Verde petróleo", 0xFF041512, 0xFF0B2924, 0xFF13463D, 0xFF2DD4BF, 0xFFE6FFFA, 0xFF8FB8AF, 0xFF03211C),
            new Palette("Preto e laranja", 0xFF080808, 0xFF1B1B1B, 0xFF332211, 0xFFFF7A1A, 0xFFF5F5F5, 0xFFA8A8A8, 0xFF211000),
    };

    private SharedPreferences prefs;
    private FrameLayout root;
    private ImageView bgView;
    private LinearLayout content;
    private TextView clockView;
    private Screen screen = Screen.HOME;
    private List<AppEntry> apps = new ArrayList<>();
    private boolean appsLoaded = false;
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Map<String, Drawable> iconCache = Collections.synchronizedMap(new HashMap<>());
    private final Handler clockHandler = new Handler(Looper.getMainLooper());

    // Foco: a seleção acompanha o controle. Cada controle registrável tem uma
    // chave estável; render() recria as views e restaura o foco pela chave,
    // sem o usuário precisar clicar de novo para "achar" onde estava.
    private final Map<String, View> focusTargets = new LinkedHashMap<>();
    private String desiredFocusKey = "content:first";
    private boolean restoringFocus = false;
    private boolean firstContentRegistered = false;
    private boolean freeingMemory = false;
    // 0.1.6 velocidade percebida: trava de OK duplo por vista e assinatura
    // da lista de apps para não re-renderizar à toa ao voltar.
    private final Map<View, Long> lastClickByView = new WeakHashMap<>();
    private String appsSignature = null;
    private ScrollView personalizeScroll = null;
    private FrameLayout undoBar = null;
    private View undoButton = null;
    private final Handler undoHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingUndoHide = null;
    // Brilho: baseline/confiança da trava da primeira escrita do sistema.
    private static final String PREF_BRIGHT_BASE_VALUE = "sysBrightBaseValue";
    private static final String PREF_BRIGHT_BASE_MODE = "sysBrightBaseMode";
    private static final String PREF_BRIGHT_TRUSTED = "sysBrightTrusted";
    private boolean reopenQuickOnResume = false;
    private final Handler brightnessHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSystemBrightness = null;
    private boolean brightnessTrustOpen = false;
    private final Handler focusHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingTabSwitch = null;
    // Atualizador: estado em memória + dispensada/última checagem persistidas.
    private static final String PREF_UPDATE_LAST_CHECK = "updateLastCheckMs";
    private static final String PREF_UPDATE_DISMISSED = "updateDismissedCode";
    private OrbitLogic.UpdateInfo pendingUpdate = null;
    private boolean checkingUpdate = false;
    private final AtomicBoolean cancelUpdateCheck = new AtomicBoolean(false);
    private HttpURLConnection activeCheckConnection = null;
    private AlertDialog updateCheckingDialog = null;
    private TextView updateCheckingMsg = null;
    private int updateCheckGeneration = 0;
    private boolean downloadingUpdate = false;
    private final AtomicBoolean cancelUpdateDownload = new AtomicBoolean(false);
    private HttpURLConnection activeUpdateConnection = null;
    private OrbitLogic.UpdateInfo pendingInstallUpdate = null;
    private boolean reopenUpdateOnResume = false;
    private String updateStatusText = null;
    // 0.1.4: categoria própria aberta, diálogos abertos e protetor de tela.
    private String currentCategory = null;
    private int openDialogs = 0;
    private long lastInteractionMs = System.currentTimeMillis();
    private FrameLayout screensaverView = null;
    private TextView screensaverClock = null;
    private int screensaverStep = 0;
    private final Handler idleHandler = new Handler(Looper.getMainLooper());
    private static final int REQ_EXPORT_BACKUP = 4101;
    private static final int REQ_IMPORT_BACKUP = 4102;
    private final Runnable idleTick = new Runnable() {
        @Override public void run() {
            maybeShowScreensaver();
            idleHandler.postDelayed(this, 15000);
        }
    };
    private final Runnable screensaverTick = new Runnable() {
        @Override public void run() {
            if (screensaverView == null) return;
            updateScreensaverClock();
            idleHandler.postDelayed(this, 30000);
        }
    };
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            if (clockView != null) {
                clockView.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
            }
            clockHandler.postDelayed(this, 20000);
        }
    };

    private Palette palette() {
        int idx = prefs.getInt("palette", 3);
        if (idx < 0 || idx >= PALETTES.length) idx = 3;
        return PALETTES[idx];
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyBrightness();

        root = new FrameLayout(this);
        bgView = new ImageView(this);
        bgView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bgView.setImageResource(R.drawable.orbit_fundo);
        root.addView(bgView, new FrameLayout.LayoutParams(-1, -1));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(36), dp(24), dp(36), dp(24));
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        render();
        loadApps();
        maybeAutoCheckUpdate();
        resetIdleTimer();
    }

    @Override
    protected void onResume() {
        super.onResume();
        clockHandler.post(clockTick);
        resetIdleTimer();
        if (appsLoaded) loadApps(); // reflete instalação/remoção ao voltar
        if (reopenQuickOnResume) {
            // Voltou da concessão ou da tela do fabricante: reabre o Rápido
            // relendo concessão e valor real do brilho do sistema.
            reopenQuickOnResume = false;
            if (content != null) content.post(this::showQuickSettings);
        }
        if (reopenUpdateOnResume) {
            // Voltou da concessão de instalar: só baixa depois da concessão.
            reopenUpdateOnResume = false;
            OrbitLogic.UpdateInfo info = pendingInstallUpdate;
            if (info != null && content != null) {
                content.post(() -> continueUpdateAfterInstallPermission(info));
            }
        }
    }

    @Override
    protected void onPause() {
        clockHandler.removeCallbacks(clockTick);
        idleHandler.removeCallbacks(idleTick);
        hideScreensaver();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        idleHandler.removeCallbacksAndMessages(null);
        io.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (screensaverView != null) {
            hideScreensaver();
            resetIdleTimer();
            return;
        }
        if (screen != Screen.HOME) {
            goToScreen(Screen.HOME, "tab:HOME");
        }
        // Na tela inicial, Voltar não faz nada: comportamento de launcher,
        // sem prender o usuário (HOME do controle volta ao nativo enquanto
        // o Orbit não for a tela inicial padrão).
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (screensaverView != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                hideScreensaver();
                resetIdleTimer();
            }
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) resetIdleTimer();
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (screensaverView != null) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                hideScreensaver();
                resetIdleTimer();
            }
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) resetIdleTimer();
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (screensaverView == null
                && event.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE) {
            lastInteractionMs = System.currentTimeMillis();
        }
        return super.dispatchGenericMotionEvent(event);
    }

    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showQuickSettings();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ---------- carregamento de apps (fora da thread principal) ----------

    private void loadApps() {
        io.execute(() -> {
            List<AppEntry> found = queryApps();
            List<String> entries = new ArrayList<>();
            for (AppEntry app : found) {
                entries.add(app.pkg + "|" + app.label + "|" + app.activity
                        + "|" + app.versionCode + "|" + app.lastUpdateTime
                        + "|" + app.firstInstallTime + "|" + app.appCategory);
            }
            String signature = OrbitLogic.appsSignature(entries);
            runOnUiThread(() -> {
                boolean changed = !appsLoaded
                        || !OrbitLogic.sameAppsSignature(appsSignature, signature);
                apps = found;
                appsSignature = signature;
                appsLoaded = true;
                // Volta sem mudança: tela e foco ficam exatamente como estavam.
                if (changed) render();
            });
        });
    }

    private List<AppEntry> queryApps() {
        PackageManager pm = getPackageManager();
        Map<String, AppEntry> byPkg = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
            List<ResolveInfo> list;
            try {
                list = pm.queryIntentActivities(intent, 0);
            } catch (Exception e) {
                list = Collections.emptyList();
            }
            for (ResolveInfo ri : list) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || pkg.equals(getPackageName())) continue;
                if (byPkg.containsKey(pkg)) continue;
                CharSequence label = ri.loadLabel(pm);
                long firstInstall = 0, lastUpdate = 0, versionCode = 0;
                try {
                    PackageInfo info = pm.getPackageInfo(pkg, 0);
                    firstInstall = info.firstInstallTime;
                    lastUpdate = info.lastUpdateTime;
                    versionCode = Build.VERSION.SDK_INT >= 28
                            ? info.getLongVersionCode() : info.versionCode;
                } catch (Exception ignored) {}
                int appCategory = OrbitLogic.APP_CATEGORY_UNDEFINED;
                try {
                    if (ri.activityInfo.applicationInfo != null) {
                        appCategory = ri.activityInfo.applicationInfo.category;
                    }
                } catch (Exception ignored) {}
                byPkg.put(pkg, new AppEntry(
                        label != null ? label.toString() : pkg, pkg, ri.activityInfo.name,
                        firstInstall, lastUpdate, versionCode, appCategory));
            }
        }
        List<AppEntry> out = new ArrayList<>(byPkg.values());
        out.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
        return out;
    }

    private AppEntry findByNeedles(String... needles) {
        for (String needle : needles) {
            for (AppEntry app : apps) {
                if (OrbitLogic.matchesAny(app.label, app.pkg, needle)) return app;
            }
        }
        return null;
    }

    private List<String> favoritePkgs() {
        String raw = prefs.getString("favorites", "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String p : raw.split(",")) {
                if (!p.trim().isEmpty()) out.add(p.trim());
            }
        }
        return out;
    }

    private void saveFavorites(List<String> pkgs) {
        prefs.edit().putString("favorites", String.join(",", pkgs)).apply();
    }

    // ---------- 0.1.4: ocultos, recentes e categorias ----------

    private List<String> hiddenPkgs() {
        String raw = prefs.getString("hiddenApps", "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String pkg : raw.split(",")) {
                if (!pkg.trim().isEmpty() && !out.contains(pkg.trim())) out.add(pkg.trim());
            }
        }
        return out;
    }

    private void saveHidden(List<String> pkgs) {
        prefs.edit().putString("hiddenApps", String.join(",", pkgs)).apply();
    }

    private boolean isHidden(AppEntry app) {
        return hiddenPkgs().contains(app.pkg);
    }

    /** Apps visíveis: ocultos somem de grade, abas e favoritos. */
    private List<AppEntry> visibleApps() {
        List<String> hidden = hiddenPkgs();
        List<AppEntry> out = new ArrayList<>();
        for (AppEntry app : apps) {
            if (!hidden.contains(app.pkg)) out.add(app);
        }
        return out;
    }

    private Map<String, Long> recentUseMap() {
        Map<String, Long> out = new HashMap<>();
        String raw = prefs.getString("recentApps", "");
        if (raw == null || raw.isEmpty()) return out;
        for (String item : raw.split(";")) {
            int eq = item.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                out.put(item.substring(0, eq), Long.parseLong(item.substring(eq + 1)));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private void recordRecentUse(String pkg) {
        Map<String, Long> map = recentUseMap();
        map.put(pkg, System.currentTimeMillis());
        // Mantém só os 30 usos mais novos para a preferência não crescer.
        List<Map.Entry<String, Long>> entries = new ArrayList<>(map.entrySet());
        entries.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(30, entries.size()); i++) {
            if (i > 0) sb.append(';');
            sb.append(entries.get(i).getKey()).append('=').append(entries.get(i).getValue());
        }
        prefs.edit().putString("recentApps", sb.toString()).apply();
    }

    private List<AppEntry> recentApps() {
        List<String> existing = new ArrayList<>();
        for (AppEntry app : apps) existing.add(app.pkg);
        List<String> ordered = OrbitLogic.recentPkgs(
                recentUseMap(), existing, hiddenPkgs(), OrbitLogic.RECENT_LIMIT);
        List<AppEntry> out = new ArrayList<>();
        for (String pkg : ordered) {
            for (AppEntry app : apps) {
                if (app.pkg.equals(pkg)) { out.add(app); break; }
            }
        }
        return out;
    }

    private Map<String, List<String>> categories() {
        String raw = prefs.getString("categories", "");
        List<String> items = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String item : raw.split("\u001f")) {
                if (!item.trim().isEmpty()) items.add(item);
            }
        }
        return OrbitLogic.categoryMap(items);
    }

    private void saveCategories(Map<String, List<String>> map) {
        prefs.edit().putString("categories",
                String.join("\u001f", OrbitLogic.categoryList(map))).apply();
    }

    private List<AppEntry> categoryApps(String name) {
        List<String> pkgs = categories().getOrDefault(name, Collections.emptyList());
        List<String> visible = OrbitLogic.visiblePkgs(pkgs, hiddenPkgs());
        List<AppEntry> out = new ArrayList<>();
        for (String pkg : visible) {
            for (AppEntry app : apps) {
                if (app.pkg.equals(pkg)) { out.add(app); break; }
            }
        }
        return out;
    }

    private String categoryOf(String pkg) {
        for (Map.Entry<String, List<String>> e : categories().entrySet()) {
            if (e.getValue().contains(pkg)) return e.getKey();
        }
        return null;
    }

    /** Tamanho dos blocos com migração do antigo grande/médio (bigBlocks). */
    private int blockSize() {
        if (prefs.contains("blockSize")) {
            return OrbitLogic.clampBlockSize(prefs.getInt("blockSize", 1));
        }
        return prefs.getBoolean("bigBlocks", true) ? 2 : 1;
    }

    private List<AppEntry> favorites() {
        List<AppEntry> out = new ArrayList<>();
        List<String> hidden = hiddenPkgs();
        for (String pkg : favoritePkgs()) {
            for (AppEntry app : apps) {
                if (app.pkg.equals(pkg) && !hidden.contains(pkg)
                        && !out.contains(app)) out.add(app);
            }
        }
        // Favoritos padrão só quando nunca houve lista salva; se o usuário
        // ocultou os favoritos, o início fica vazio em vez de ressuscitá-los.
        if (out.isEmpty() && favoritePkgs().isEmpty()) {
            for (String needle : DEFAULT_FAV_NEEDLES) {
                AppEntry app = findByNeedles(needle);
                if (app != null && !hidden.contains(app.pkg)
                        && !out.contains(app)) out.add(app);
                if (out.size() >= 4) break;
            }
            for (AppEntry app : visibleApps()) {
                if (out.size() >= 4) break;
                if (!out.contains(app)) out.add(app);
            }
        }
        return out.size() > OrbitLogic.MAX_FAVORITES
                ? out.subList(0, OrbitLogic.MAX_FAVORITES) : out;
    }

    // ---------- construção de UI ----------

    private GradientDrawable cardBg(int color, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        if (focused) d.setStroke(dp(3), Color.WHITE);
        return d;
    }

    /** Redução de movimento do sistema: escala de animação desligada. */
    private boolean reducedMotion() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }

    /** Escala de foco curta; desligada quando o sistema pede menos movimento. */
    private void focusScale(View view, boolean focused) {
        if (reducedMotion()) {
            view.animate().cancel();
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        view.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f)
                .setDuration(90).start();
    }

    /**
     * Trava de OK duplo por vista (regra 7): o primeiro OK age e reage na
     * hora; repetições dentro da janela são ignoradas.
     */
    private boolean acceptClick(View view) {
        long now = System.currentTimeMillis();
        Long last = lastClickByView.get(view);
        if (!OrbitLogic.shouldAcceptClick(last == null ? 0 : last, now,
                OrbitLogic.CLICK_GUARD_MS)) {
            return false;
        }
        lastClickByView.put(view, now);
        return true;
    }

    /** Estado apertado imediato: fundo/contorno existentes, sem animação nova. */
    private void pressFeedback(View view) {
        Palette p = palette();
        boolean accent = "accent".equals(view.getTag());
        view.setBackground(cardBg(accent ? p.accent : p.selected, true));
        view.postDelayed(() -> {
            boolean focused = view.hasFocus();
            view.setBackground(cardBg(accent ? p.accent
                    : (focused ? p.selected : p.card), focused));
        }, 180);
    }

    private void makeFocusable(View v, Runnable onClick, Runnable onLongClick) {
        makeFocusable(v, null, onClick, onLongClick, true);
    }

    private void makeFocusable(View v, String focusKey, Runnable onClick, Runnable onLongClick) {
        makeFocusable(v, focusKey, onClick, onLongClick, true);
    }

    private void makeFocusable(View v, String focusKey, Runnable onClick,
                               Runnable onLongClick, boolean guardClick) {
        Palette p = palette();
        v.setId(View.generateViewId());
        v.setFocusable(true);
        v.setFocusableInTouchMode(true);
        v.setClickable(true);
        v.setBackground(cardBg(p.card, false));
        v.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && focusKey != null) desiredFocusKey = focusKey;
            view.setBackground(cardBg(hasFocus ? p.selected : p.card, hasFocus));
            focusScale(view, hasFocus);
        });
        addHoverFocus(v);
        if (focusKey != null) registerFocusTarget(focusKey, v);
        if (onClick != null) {
            v.setOnClickListener(view -> {
                if (guardClick && !acceptClick(view)) return;
                pressFeedback(view);
                onClick.run();
            });
        }
        if (onLongClick != null) {
            v.setLongClickable(true);
            v.setOnLongClickListener(view -> {
                if (!acceptClick(view)) return true;
                pressFeedback(view);
                onLongClick.run();
                return true;
            });
        }
    }

    /** Controle com air mouse/ponteiro: passar por cima move o foco. */
    private void addHoverFocus(View v) {
        v.setOnHoverListener((view, event) -> {
            int action = event.getActionMasked();
            if ((action == MotionEvent.ACTION_HOVER_ENTER
                    || action == MotionEvent.ACTION_HOVER_MOVE) && !view.hasFocus()) {
                view.requestFocus();
            }
            return false;
        });
    }

    private void registerFocusTarget(String key, View v) {
        focusTargets.put(key, v);
        if (!firstContentRegistered && !key.startsWith("tab:") && !key.startsWith("top:")
                && !key.startsWith("update:")) {
            focusTargets.put("content:first", v);
            firstContentRegistered = true;
        }
    }

    private Screen activeTabScreen() {
        return screen == Screen.ADD ? Screen.APPS : screen;
    }

    /** Identidade da aba ativa, incluindo categoria própria pelo nome. */
    private String activeTabId() {
        if (screen == Screen.CATEGORY && currentCategory != null) {
            return "CAT:" + currentCategory;
        }
        return activeTabScreen().name();
    }

    private void goToScreen(Screen target, String focusKey) {
        cancelPendingTabSwitch();
        screen = target;
        if (focusKey != null) desiredFocusKey = focusKey;
        render();
    }

    private void cancelPendingTabSwitch() {
        if (pendingTabSwitch != null) {
            focusHandler.removeCallbacks(pendingTabSwitch);
            pendingTabSwitch = null;
        }
    }

    /**
     * Categoria acompanha o foco: focar/hover na aba já troca o conteúdo,
     * com debounce curto para atravessar abas rápido sem renderizar cada uma.
     */
    private void scheduleTabSwitch(Screen target, String categoryName) {
        cancelPendingTabSwitch();
        String targetId = target == Screen.CATEGORY
                ? "CAT:" + categoryName : target.name();
        pendingTabSwitch = () -> {
            pendingTabSwitch = null;
            if (OrbitLogic.shouldSwitchCategory(activeTabId(),
                    targetId, restoringFocus)) {
                screen = target;
                currentCategory = categoryName;
                desiredFocusKey = "tab:" + targetId;
                render();
            }
        };
        focusHandler.postDelayed(pendingTabSwitch, 70);
    }

    private void restoreFocusSoon() {
        if (content != null) content.post(this::restoreFocus);
    }

    private void restoreFocus() {
        View target = focusTargets.get(desiredFocusKey);
        if (target == null) target = focusTargets.get("content:first");
        if (target == null) target = focusTargets.get("tab:" + activeTabId());
        if (target == null && !focusTargets.isEmpty()) {
            target = focusTargets.values().iterator().next();
        }
        if (target != null && !target.hasFocus()) {
            restoringFocus = true;
            target.requestFocus();
            restoringFocus = false;
        }
    }

    private void focusFirstIn(LinearLayout col) {
        col.post(() -> {
            for (int i = 0; i < col.getChildCount(); i++) {
                View child = col.getChildAt(i);
                if (child.isFocusable()) {
                    child.requestFocus();
                    return;
                }
            }
        });
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /**
     * Ícone com cache em memória e em disco (cacheDir/icons). A chave leva
     * pacote+versão+atualização: app atualizado gera arquivo novo e o velho
     * sai na limpeza por tamanho. Leitura fora da thread principal.
     */
    private void loadIcon(ImageView iv, AppEntry app) {
        String key = OrbitLogic.iconCacheFileName(
                app.pkg, app.versionCode, app.lastUpdateTime);
        Drawable cached = iconCache.get(key);
        if (cached != null) {
            iv.setBackground(null);
            iv.setImageDrawable(cached);
            return;
        }
        // Placeholder neutro do mesmo tamanho, sem fingir ser outro app.
        iv.setImageDrawable(null);
        iv.setBackground(cardBg(palette().selected, false));
        iv.setTag(key);
        io.execute(() -> {
            Drawable icon = loadIconFromDiskOrPackage(app, key);
            if (icon == null) return;
            if (iconCache.size() > 80) iconCache.clear();
            iconCache.put(key, icon);
            runOnUiThread(() -> {
                if (key.equals(iv.getTag())) {
                    iv.setBackground(null);
                    iv.setImageDrawable(icon);
                }
            });
        });
    }

    private Drawable loadIconFromDiskOrPackage(AppEntry app, String key) {
        File dir = new File(getCacheDir(), "icons");
        File file = new File(dir, key);
        try {
            if (file.isFile() && file.length() > 0) {
                Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bmp != null) {
                    file.setLastModified(System.currentTimeMillis());
                    return new BitmapDrawable(getResources(), bmp);
                }
                file.delete();
            }
        } catch (Exception ignored) {}
        try {
            Drawable icon = getPackageManager().getApplicationIcon(app.pkg);
            saveIconToDisk(dir, file, icon);
            return icon;
        } catch (Exception e) {
            return null; // mantém o placeholder neutro
        }
    }

    private void saveIconToDisk(File dir, File file, Drawable icon) {
        try {
            if (!dir.exists() && !dir.mkdirs()) return;
            int size = dp(96);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            icon.setBounds(0, 0, size, size);
            icon.draw(canvas);
            try (FileOutputStream out = new FileOutputStream(file)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            pruneIconCache(dir);
        } catch (Exception ignored) {
            // cache é otimização; falhar aqui nunca quebra a tela
        }
    }

    /** Limite simples: acima de 8 MB, apaga os ícones menos usados. */
    private void pruneIconCache(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        long limit = 8L * 1024 * 1024;
        if (total <= limit) return;
        Arrays.sort(files,
                (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= limit) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    private View appTile(AppEntry app, int iconDp, int textSp) {
        return appTile(app, iconDp, textSp, "app:" + app.pkg);
    }

    private View appTile(AppEntry app, int iconDp, int textSp, String focusKey) {
        Palette p = palette();
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(10), dp(12), dp(10), dp(12));

        ImageView iv = new ImageView(this);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(iv, new LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)));
        loadIcon(iv, app);

        if (OrbitLogic.isNewApp(app.firstInstallTime, System.currentTimeMillis())) {
            TextView badge = text("NOVO", 11, p.onAccent, true);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(dp(8), dp(2), dp(8), dp(2));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(p.accent);
            badgeBg.setCornerRadius(dp(10));
            badge.setBackground(badgeBg);
            LinearLayout.LayoutParams badgeLp =
                    new LinearLayout.LayoutParams(-2, -2);
            badgeLp.topMargin = dp(6);
            tile.addView(badge, badgeLp);
        }

        TextView label = text(app.label, textSp, p.text, true);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        tile.addView(label, lp);

        boolean isNew = OrbitLogic.isNewApp(
                app.firstInstallTime, System.currentTimeMillis());
        tile.setContentDescription(app.label + (isNew ? ", novo" : "")
                + ", abrir. Segurar OK para opções");
        makeFocusable(tile, focusKey, () -> launchApp(app), () -> showAppOptions(app));
        return tile;
    }

    private View actionTile(String glyph, String label, Runnable action) {
        return actionTile(glyph, label, null, action);
    }

    private View actionTile(String glyph, String label, String focusKey, Runnable action) {
        Palette p = palette();
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(8), dp(10), dp(8), dp(10));
        TextView g = text(glyph, 26, p.accent, true);
        g.setGravity(Gravity.CENTER);
        g.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(g);
        TextView l = text(label, 15, p.text, true);
        l.setGravity(Gravity.CENTER);
        l.setMaxLines(2);
        tile.addView(l);
        tile.setContentDescription(label);
        makeFocusable(tile, focusKey, action, null);
        return tile;
    }

    private LinearLayout row(float weight) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(r, new LinearLayout.LayoutParams(-1, 0, weight));
        return r;
    }

    private void addToRow(LinearLayout r, View v, float weight, boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        if (!first) lp.leftMargin = dp(14);
        r.addView(v, lp);
    }

    private void render() {
        Palette p = palette();
        root.setBackgroundColor(p.bg);
        bgView.setVisibility(prefs.getBoolean("showBg", true) ? View.VISIBLE : View.GONE);
        content.removeAllViews();
        clockView = null;
        focusTargets.clear();
        firstContentRegistered = false;

        content.setContentDescription(null);
        renderTopBar();
        if (!appsLoaded) {
            renderSkeleton();
            restoreFocusSoon();
            return;
        }
        switch (screen) {
            case HOME: renderHome(); break;
            case VIDEOS: renderFiltered("Vídeos", true,
                    "Nenhum app de vídeo encontrado neste aparelho."); break;
            case MUSIC: renderFiltered("Música", false,
                    "Nenhum app de música encontrado neste aparelho."); break;
            case APPS: renderGrid("Todos os apps", visibleApps(), false); break;
            case ADD: renderGrid("Adicionar aos favoritos", visibleApps(), true); break;
            case RECENT: {
                List<AppEntry> recents = recentApps();
                if (recents.isEmpty()) {
                    renderEmpty("Recentes",
                            "Nenhum app aberto pelo Orbit ainda. "
                                    + "Os últimos abertos aparecem aqui.");
                } else {
                    renderGrid("Recentes", recents, false);
                }
                break;
            }
            case CATEGORY: {
                String name = currentCategory != null ? currentCategory : "Categoria";
                List<AppEntry> inCategory = categoryApps(name);
                if (inCategory.isEmpty()) {
                    renderEmpty(name, "Nenhum app nesta categoria. Segure OK num app "
                            + "e escolha “Mover para categoria”.");
                } else {
                    renderGrid(name, inCategory, false);
                }
                break;
            }
            case FILES: renderFiles(); break;
            case PERSONALIZE: renderPersonalize(); break;
            case ENTRADAS: renderProjector("Entradas de vídeo"); break;
            case PROJETOR: renderProjector("Ajustes do projetor"); break;
        }
        restoreFocusSoon();
    }

    /**
     * Esqueleto da primeira carga: fileiras de blocos vazios do mesmo
     * tamanho do início final, para a tela não pular quando os apps chegam.
     */
    private void renderSkeleton() {
        Palette p = palette();
        content.setContentDescription("Carregando aplicativos");
        LinearLayout bigRow = row(1.55f);
        float[] bigWeights = {1.4f, 1f, 1f, 1f};
        for (int i = 0; i < bigWeights.length; i++) {
            View block = new View(this);
            block.setBackground(cardBg(p.card, false));
            addToRow(bigRow, block, bigWeights[i], i == 0);
        }
        LinearLayout spacer = new LinearLayout(this);
        content.addView(spacer, new LinearLayout.LayoutParams(-1, dp(14)));
        LinearLayout small = row(0.85f);
        for (int i = 0; i < 6; i++) {
            View block = new View(this);
            block.setBackground(cardBg(p.card, false));
            addToRow(small, block, 1f, i == 0);
        }
    }

    private void renderTopBar() {
        Palette p = palette();
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(bar, 0, new LinearLayout.LayoutParams(-1, dp(52)));

        ImageView logo = new ImageView(this);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        logo.setImageResource(R.drawable.orbit_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bar.addView(logo, new LinearLayout.LayoutParams(dp(150), dp(46)));

        // Abas fixas + Recentes + categorias próprias, roláveis com o
        // controle quando houver categoria demais para a largura da tela.
        HorizontalScrollView tabsScroll = new HorizontalScrollView(this);
        tabsScroll.setFocusable(false);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroll.addView(tabsRow);
        bar.addView(tabsScroll, new LinearLayout.LayoutParams(0, -2, 1f));

        addTab(tabsRow, "Início", Screen.HOME, null);
        addTab(tabsRow, "Vídeos", Screen.VIDEOS, null);
        addTab(tabsRow, "Música", Screen.MUSIC, null);
        addTab(tabsRow, "Recentes", Screen.RECENT, null);
        addTab(tabsRow, "Apps", Screen.APPS, null);
        for (String categoryName : categories().keySet()) {
            addTab(tabsRow, categoryName, Screen.CATEGORY, categoryName);
        }
        addTab(tabsRow, "Arquivos", Screen.FILES, null);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(dp(8), 1));

        if (prefs.getBoolean("showStatus", true)) {
            TextView wifi = text("Wi-Fi", 15, p.muted, false);
            wifi.setPadding(dp(14), dp(8), dp(14), dp(8));
            makePillFocusable(wifi, "top:wifi", p, this::openWifi);
            bar.addView(wifi);

            if (hasRemovableStorage()) {
                TextView usb = text("USB", 15, p.muted, false);
                usb.setPadding(dp(6), dp(6), dp(6), dp(6));
                bar.addView(usb);
            }
            clockView = text("", 20, p.text, true);
            clockView.setPadding(dp(10), 0, 0, 0);
            bar.addView(clockView);
            clockTick.run();
            clockHandler.removeCallbacks(clockTick);
            clockHandler.postDelayed(clockTick, 20000);
        }

        TextView quick = text("Rápido", 15, p.accent, true);
        quick.setPadding(dp(14), dp(8), dp(14), dp(8));
        makePillFocusable(quick, "top:quick", p, this::showQuickSettings);
        bar.addView(quick);
    }

    /** Recria só a barra superior (toggle de relógio/status), foco fica onde está. */
    private void refreshTopBar() {
        if (content.getChildCount() > 0) content.removeViewAt(0);
        clockView = null;
        renderTopBar();
    }

    private void addTab(LinearLayout tabsRow, String label,
                        Screen target, String categoryName) {
        Palette p = palette();
        String tabId = target == Screen.CATEGORY
                ? "CAT:" + categoryName : target.name();
        boolean active = activeTabId().equals(tabId);
        String focusKey = "tab:" + tabId;
        TextView tab = text(label, 17, active ? p.onAccent : p.muted, active);
        tab.setContentDescription("Aba " + label + (active ? ", atual" : ""));
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine(true);
        tab.setPadding(dp(18), dp(8), dp(18), dp(8));
        tab.setId(View.generateViewId());
        tab.setFocusable(true);
        tab.setFocusableInTouchMode(true);
        tab.setClickable(true);
        applyPillStyle(tab, p, active, false);
        tab.setOnFocusChangeListener((v, hasFocus) -> {
            // Foco = seleção: a aba focada acende na hora e o conteúdo
            // acompanha, sem segundo clique/OK.
            applyPillStyle((TextView) v, p, active || hasFocus, hasFocus);
            if (hasFocus) {
                desiredFocusKey = focusKey;
                if (OrbitLogic.shouldSwitchCategory(activeTabId(),
                        tabId, restoringFocus)) {
                    scheduleTabSwitch(target, categoryName);
                }
            }
        });
        addHoverFocus(tab);
        registerFocusTarget(focusKey, tab);
        tab.setOnClickListener(v -> {
            if (!acceptClick(v)) return;
            applyPillStyle(tab, p, true, true);
            currentCategory = categoryName;
            goToScreen(target, focusKey);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(8);
        tabsRow.addView(tab, lp);
    }

    private void applyPillStyle(TextView t, Palette p, boolean filled, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(24));
        d.setColor(filled ? p.accent : Color.TRANSPARENT);
        if (focused) d.setStroke(dp(3), Color.WHITE);
        t.setBackground(d);
        t.setTextColor(filled ? p.onAccent : p.muted);
        t.setTypeface(filled ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void makePillFocusable(TextView t, String focusKey, Palette p, Runnable action) {
        t.setContentDescription(t.getText());
        t.setId(View.generateViewId());
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setClickable(true);
        applyPillStyle(t, p, false, false);
        t.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) desiredFocusKey = focusKey;
            applyPillStyle((TextView) v, p, hasFocus, hasFocus);
        });
        addHoverFocus(t);
        registerFocusTarget(focusKey, t);
        t.setOnClickListener(v -> {
            if (!acceptClick(v)) return;
            applyPillStyle(t, p, true, true);
            action.run();
        });
    }

    private boolean hasRemovableStorage() {
        try {
            StorageManager sm = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
            if (sm == null) return false;
            for (StorageVolume v : sm.getStorageVolumes()) {
                if (v.isRemovable()) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void renderHome() {
        int block = blockSize();
        List<AppEntry> favs = favorites();

        if (shouldShowPendingUpdateCard()) {
            content.addView(updateCard(), new LinearLayout.LayoutParams(-1, dp(76)));
            LinearLayout updateSpacer = new LinearLayout(this);
            content.addView(updateSpacer, new LinearLayout.LayoutParams(-1, dp(12)));
        }

        boolean twoFavRows = favs.size() > 4;
        LinearLayout bigRow = row(twoFavRows ? 1.15f : 1.55f);
        if (favs.isEmpty()) {
            TextView empty = text("Nenhum aplicativo lançável encontrado.", 18, palette().muted, false);
            empty.setGravity(Gravity.CENTER);
            addToRow(bigRow, empty, 1f, true);
        } else {
            int firstRowCount = Math.min(4, favs.size());
            for (int i = 0; i < firstRowCount; i++) {
                float w = (i == 0) ? 1.4f : 1f;
                int icon = block == 2 ? 96 : block == 1 ? 84 : 64;
                int textSize = block == 2 ? 20 : block == 1 ? 18 : 15;
                addToRow(bigRow, appTile(favs.get(i), icon, textSize), w, i == 0);
            }
            if (favs.size() < 4) {
                addToRow(bigRow, actionTile("+", "Adicionar favorito", "home:addfav",
                        () -> goToScreen(Screen.ADD, "content:first")), 1f, false);
            }
        }
        if (twoFavRows) {
            LinearLayout favSpacer = new LinearLayout(this);
            content.addView(favSpacer, new LinearLayout.LayoutParams(-1, dp(12)));
            LinearLayout secondRow = row(0.95f);
            int icon2 = block == 2 ? 72 : block == 1 ? 64 : 48;
            int text2 = block == 2 ? 17 : block == 1 ? 15 : 13;
            for (int i = 4; i < favs.size(); i++) {
                addToRow(secondRow, appTile(favs.get(i), icon2, text2), 1f, i == 4);
            }
            if (favs.size() < OrbitLogic.MAX_FAVORITES) {
                addToRow(secondRow, actionTile("+", "Adicionar favorito", "home:addfav",
                        () -> goToScreen(Screen.ADD, "content:first")), 1f, false);
            }
        }

        LinearLayout spacer = new LinearLayout(this);
        content.addView(spacer, new LinearLayout.LayoutParams(-1, dp(14)));

        LinearLayout small = row(0.85f);
        addToRow(small, actionTile("⇄", "Entradas", "home:entradas",
                () -> goToScreen(Screen.ENTRADAS, "content:first")), 1f, true);
        addToRow(small, actionTile("◎", "Projetor", "home:projetor",
                this::openNativeLauncher), 1f, false);
        addToRow(small, actionTile("▦", "Arquivos", "home:arquivos",
                () -> goToScreen(Screen.FILES, "content:first")), 1f, false);
        addToRow(small, actionTile("⚙", "Ajustes", "home:ajustes",
                this::openAndroidSettings), 1f, false);
        addToRow(small, actionTile("◐", "Liberar memória", "home:memoria",
                this::freeMemory), 1f, false);
        // "Adicionar" já está na fileira de favoritos; aqui só quando ela
        // está vazia e o botão de lá não aparece.
        if (favs.isEmpty()) {
            addToRow(small, actionTile("+", "Adicionar", "home:adicionar",
                    () -> goToScreen(Screen.ADD, "content:first")), 1f, false);
        }
    }

    private void renderEmpty(String title, String emptyMsg) {
        Palette p = palette();
        content.addView(text(title, 26, p.text, true),
                new LinearLayout.LayoutParams(-1, dp(48)));
        TextView empty = text(emptyMsg, 18, p.muted, false);
        empty.setGravity(Gravity.CENTER);
        content.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private void renderFiltered(String title, boolean video, String emptyMsg) {
        List<AppEntry> filtered = new ArrayList<>();
        for (AppEntry app : visibleApps()) {
            boolean match = video
                    ? OrbitLogic.isVideoApp(app.label, app.pkg, app.appCategory)
                    : OrbitLogic.isMusicApp(app.label, app.pkg, app.appCategory);
            if (match) filtered.add(app);
        }
        if (filtered.isEmpty()) {
            Palette p = palette();
            TextView t = text(title, 26, p.text, true);
            content.addView(t);
            TextView empty = text(emptyMsg, 18, p.muted, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            lp.topMargin = dp(24);
            empty.setGravity(Gravity.CENTER);
            content.addView(empty, lp);
            return;
        }
        renderGrid(title, filtered, false);
    }

    private void renderGrid(String title, List<AppEntry> list, boolean addMode) {
        Palette p = palette();
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text(title, 26, p.text, true));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        header.addView(text(list.size() + " apps", 16, p.muted, false));
        content.addView(header, new LinearLayout.LayoutParams(-1, dp(48)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setFillViewport(true);
        int block = blockSize();
        int columns = OrbitLogic.gridColumnsForBlockSize(block);
        int iconDp = block == 2 ? 80 : block == 1 ? 64 : 48;
        int textSp = block == 2 ? 17 : block == 1 ? 15 : 13;
        int tileH = block == 2 ? 176 : block == 1 ? 150 : 122;
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(columns);
        grid.setPadding(0, dp(8), 0, dp(8));
        int tileW = Math.max(dp(110),
                (getResources().getDisplayMetrics().widthPixels - dp(72)) / columns - dp(12));
        for (AppEntry app : list) {
            View tile = appTile(app, iconDp, textSp);
            if (addMode) {
                tile.setContentDescription(app.label + ", fixar no início");
                tile.setOnClickListener(v -> {
                    if (!acceptClick(v)) return;
                    pressFeedback(v);
                    List<String> favs = favoritePkgs();
                    if (favs.isEmpty()) {
                        for (AppEntry f : favorites()) favs.add(f.pkg);
                    }
                    List<String> before = new ArrayList<>(favs);
                    List<String> updated = OrbitLogic.addFavorite(favs, app.pkg);
                    if (updated == null) {
                        Toast.makeText(this, "Início cheio: já são "
                                + OrbitLogic.MAX_FAVORITES + " favoritos. "
                                + "Desafixe um para adicionar outro.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    saveFavorites(updated);
                    goToScreen(Screen.HOME, "app:" + app.pkg);
                    showUndo(app.label + " fixado no início.", () -> {
                        saveFavorites(before);
                        render();
                        toast("Desfeito.");
                    });
                });
            }
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = tileW;
            lp.height = dp(tileH);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            grid.addView(tile, lp);
        }
        scroll.addView(grid);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView hint = text(addMode
                ? "OK fixar no início · Voltar"
                : "OK abrir · Segurar OK para opções · Voltar", 14, p.muted, false);
        content.addView(hint, new LinearLayout.LayoutParams(-1, dp(28)));
    }

    private View listButton(String label, String subtitle, Runnable action) {
        return listButton(label, subtitle, null, action, true);
    }

    private View listButton(String label, String subtitle, String focusKey, Runnable action) {
        return listButton(label, subtitle, focusKey, action, true);
    }

    private View listButton(String label, String subtitle, String focusKey,
                            Runnable action, boolean guardClick) {
        Palette p = palette();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(14));
        box.addView(text(label, 19, p.text, true));
        if (subtitle != null && !subtitle.isEmpty()) {
            box.addView(text(subtitle, 14, p.muted, false));
        }
        box.setContentDescription(label
                + (subtitle != null && !subtitle.isEmpty() ? ". " + subtitle : ""));
        makeFocusable(box, focusKey, action, null, guardClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        box.setLayoutParams(lp);
        return box;
    }

    /** Toggle do Personalizar: muda só o rótulo, sem reconstruir a tela. */
    private void setListButtonLabel(View box, String label) {
        if (box instanceof LinearLayout
                && ((LinearLayout) box).getChildAt(0) instanceof TextView) {
            ((TextView) ((LinearLayout) box).getChildAt(0)).setText(label);
        }
        box.setContentDescription(label);
    }

    private void renderProjector(String title) {
        Palette p = palette();
        content.addView(text(title, 26, p.text, true),
                new LinearLayout.LayoutParams(-1, dp(48)));
        TextView note = text(
                "HDMI, foco e trapézio são do sistema do projetor; "
                        + "brilho abre a tela do fabricante ou o launcher nativo.",
                16, p.muted, false);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.bottomMargin = dp(18);
        content.addView(note, nlp);

        LinearLayout r = row(1f);
        addToRow(r, actionTile("☀", "Brilho do projetor", "projetor:brilho",
                () -> openProjectorBrightness(false)), 1.2f, true);
        addToRow(r, actionTile("◎", "Abrir launcher nativo do projetor", "projetor:nativo", this::openNativeLauncher), 1.4f, false);
        addToRow(r, actionTile("⚙", "Ajustes do Android", "projetor:ajustes", this::openAndroidSettings), 1f, false);
        addToRow(r, actionTile("←", "Voltar ao início", "projetor:voltar",
                () -> goToScreen(Screen.HOME, "tab:HOME")), 1f, false);
    }

    private void renderFiles() {
        Palette p = palette();
        content.addView(text("Arquivos e mídia local", 26, p.text, true),
                new LinearLayout.LayoutParams(-1, dp(48)));

        StringBuilder volumes = new StringBuilder();
        try {
            StorageManager sm = (StorageManager) getSystemService(Context.STORAGE_SERVICE);
            if (sm != null) {
                for (StorageVolume v : sm.getStorageVolumes()) {
                    CharSequence desc = v.getDescription(this);
                    if (volumes.length() > 0) volumes.append(" · ");
                    volumes.append(desc != null ? desc : "Armazenamento");
                    if (v.isRemovable()) volumes.append(" (removível)");
                }
            }
        } catch (Exception ignored) {}
        if (volumes.length() > 0) {
            TextView v = text(volumes.toString(), 15, p.muted, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(16);
            content.addView(v, lp);
        }

        AppEntry cx = findFileManagerApp();
        LinearLayout r = row(1f);
        addToRow(r, actionTile("▦",
                cx != null ? "Abrir " + cx.label : "Gerenciador de arquivos",
                "arquivos:gerenciador", () -> openFileManager(cx)), 1.4f, true);
        addToRow(r, actionTile("▤", "Documentos do sistema", "arquivos:documentos",
                this::openDocuments), 1f, false);
        addToRow(r, actionTile("⚙", "Armazenamento nos Ajustes", "arquivos:armazenamento",
                this::openStorageSettings), 1f, false);
    }

    private void renderPersonalize() {
        Palette p = palette();
        content.addView(text("Personalizar início", 26, p.text, true),
                new LinearLayout.LayoutParams(-1, dp(48)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        personalizeScroll = scroll;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        col.addView(text("Paleta de cores", 17, p.accent, true));
        LinearLayout palRow = new LinearLayout(this);
        palRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(-1, dp(92));
        prlp.topMargin = dp(10);
        prlp.bottomMargin = dp(18);
        col.addView(palRow, prlp);
        int current = prefs.getInt("palette", 3);
        for (int i = 0; i < PALETTES.length; i++) {
            final int idx = i;
            Palette pal = PALETTES[i];
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            TextView dot = text("●", 26, pal.accent, true);
            dot.setGravity(Gravity.CENTER);
            tile.addView(dot);
            TextView name = text(pal.name + (idx == current ? " ✓" : ""), 14, p.text, idx == current);
            name.setGravity(Gravity.CENTER);
            tile.addView(name);
            tile.setContentDescription("Paleta " + pal.name
                    + (idx == current ? ", atual" : ""));
            makeFocusable(tile, "personalizar:paleta:" + idx, () -> {
                prefs.edit().putInt("palette", idx).apply();
                desiredFocusKey = "personalizar:paleta:" + idx;
                int scrollY = personalizeScroll != null
                        ? personalizeScroll.getScrollY() : 0;
                render();
                if (personalizeScroll != null) {
                    personalizeScroll.post(() -> personalizeScroll.scrollTo(0, scrollY));
                }
            }, null, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) lp.leftMargin = dp(12);
            palRow.addView(tile, lp);
        }

        final View[] statusBtn = new View[1];
        statusBtn[0] = listButton(
                "Relógio e status: " + (prefs.getBoolean("showStatus", true) ? "mostrando" : "oculto"),
                "Wi-Fi, USB e hora na barra superior", "personalizar:status",
                () -> {
                    boolean show = !prefs.getBoolean("showStatus", true);
                    prefs.edit().putBoolean("showStatus", show).apply();
                    setListButtonLabel(statusBtn[0],
                            "Relógio e status: " + (show ? "mostrando" : "oculto"));
                    refreshTopBar();
                }, false);
        col.addView(statusBtn[0]);
        final View[] bgBtn = new View[1];
        bgBtn[0] = listButton(
                "Fundo Orbit: " + (prefs.getBoolean("showBg", true) ? "ligado" : "desligado"),
                "Imagem orbital atrás dos blocos", "personalizar:fundo",
                () -> {
                    boolean show = !prefs.getBoolean("showBg", true);
                    prefs.edit().putBoolean("showBg", show).apply();
                    setListButtonLabel(bgBtn[0],
                            "Fundo Orbit: " + (show ? "ligado" : "desligado"));
                    bgView.setVisibility(show ? View.VISIBLE : View.GONE);
                }, false);
        col.addView(bgBtn[0]);
        final View[] blockBtn = new View[1];
        blockBtn[0] = listButton(
                "Tamanho dos blocos: " + OrbitLogic.blockSizeName(blockSize()),
                "Pequeno, médio ou grande — grade de apps e favoritos",
                "personalizar:blocos",
                () -> {
                    int next = (blockSize() + 1) % 3;
                    prefs.edit().putInt("blockSize", next).apply();
                    setListButtonLabel(blockBtn[0], "Tamanho dos blocos: "
                            + OrbitLogic.blockSizeName(next));
                }, false);
        col.addView(blockBtn[0]);
        col.addView(listButton(
                "Apps ocultos (" + hiddenPkgs().size() + ")",
                "Ver e desocultar apps escondidos da grade", "personalizar:ocultos",
                this::showHiddenApps));
        col.addView(listButton(
                "Categorias (" + categories().size() + ")",
                "Criar, renomear e apagar categorias próprias", "personalizar:categorias",
                this::showCategoriesManager));
        int saverMinutes = OrbitLogic.clampScreensaverMinutes(
                prefs.getInt("screensaverMinutes", 0));
        final View[] saverBtn = new View[1];
        saverBtn[0] = listButton(
                "Protetor de tela: " + (saverMinutes == 0
                        ? "desligado" : saverMinutes + " min sem mexer"),
                "Tela preta com relógio se movendo; qualquer tecla volta",
                "personalizar:protetor",
                () -> {
                    int currentSaver = OrbitLogic.clampScreensaverMinutes(
                            prefs.getInt("screensaverMinutes", 0));
                    int[] options = {0, 2, 5, 10};
                    int next = 0;
                    for (int i = 0; i < options.length; i++) {
                        if (options[i] == currentSaver) {
                            next = options[(i + 1) % options.length];
                            break;
                        }
                    }
                    prefs.edit().putInt("screensaverMinutes", next).apply();
                    setListButtonLabel(saverBtn[0], "Protetor de tela: "
                            + (next == 0 ? "desligado" : next + " min sem mexer"));
                    resetIdleTimer();
                }, false);
        col.addView(saverBtn[0]);
        col.addView(listButton("Exportar backup",
                "Salvar favoritos, ocultos, categorias e ajustes em arquivo",
                "personalizar:exportar", this::startExportBackup));
        col.addView(listButton("Importar backup",
                "Restaurar configurações de um arquivo exportado pelo Orbit",
                "personalizar:importar", this::startImportBackup));
        col.addView(listButton(
                "Verificar atualização · versão " + installedVersionName(),
                updateStatusText != null ? updateStatusText
                        : "Consulta o repositório oficial do Orbit e baixa dentro do app",
                "personalizar:atualizacao",
                () -> checkForUpdate(true)));
        col.addView(listButton("Restaurar padrões",
                "Preto e laranja, relógio e fundo ligados, blocos grandes, favoritos padrão. "
                        + "O brilho original salvo e a atualização dispensada são preservados.",
                "personalizar:restaurar",
                () -> showConfirmDialog("Restaurar padrões?",
                        "Favoritos, apps ocultos, categorias, paleta e ajustes "
                                + "voltam ao padrão e não dá para desfazer. "
                                + "O brilho original salvo e a atualização "
                                + "dispensada são preservados.",
                        "Restaurar", this::restoreDefaults)));
    }

    private void restoreDefaults() {
        // Baseline/confiança do brilho são segurança, não enfeite:
        // preservar para "Restaurar brilho original" continuar possível.
        int baseValue = prefs.getInt(PREF_BRIGHT_BASE_VALUE, -1);
        int baseMode = prefs.getInt(PREF_BRIGHT_BASE_MODE, -1);
        boolean trusted = prefs.getBoolean(PREF_BRIGHT_TRUSTED, false);
        long dismissedUpdate = prefs.getLong(PREF_UPDATE_DISMISSED, 0);
        long lastUpdateCheck = prefs.getLong(PREF_UPDATE_LAST_CHECK, 0);
        SharedPreferences.Editor editor = prefs.edit().clear();
        if (baseValue >= 0) editor.putInt(PREF_BRIGHT_BASE_VALUE, baseValue);
        if (baseMode >= 0) editor.putInt(PREF_BRIGHT_BASE_MODE, baseMode);
        editor.putBoolean(PREF_BRIGHT_TRUSTED, trusted);
        if (dismissedUpdate > 0) {
            editor.putLong(PREF_UPDATE_DISMISSED, dismissedUpdate);
        }
        if (lastUpdateCheck > 0) {
            editor.putLong(PREF_UPDATE_LAST_CHECK, lastUpdateCheck);
        }
        editor.apply();
        applyBrightness();
        Toast.makeText(this, "Padrões restaurados", Toast.LENGTH_SHORT).show();
        goToScreen(Screen.HOME, "content:first");
    }

    // ---------- diálogos e protetor de tela ----------

    /** Mostra diálogo contando como aberto: protetor não dispara por cima. */
    private void showTracked(AlertDialog dialog) {
        openDialogs++;
        dialog.setOnDismissListener(d -> {
            cancelPendingSystemBrightness();
            openDialogs = Math.max(0, openDialogs - 1);
            resetIdleTimer();
            restoreFocusSoon();
        });
        try {
            dialog.show();
        } catch (Exception e) {
            openDialogs = Math.max(0, openDialogs - 1);
            toast("Não foi possível abrir esta tela agora. Tente de novo.");
        }
    }

    private void resetIdleTimer() {
        lastInteractionMs = System.currentTimeMillis();
        idleHandler.removeCallbacks(idleTick);
        idleHandler.postDelayed(idleTick, 15000);
    }

    private void maybeShowScreensaver() {
        int minutes = OrbitLogic.clampScreensaverMinutes(
                prefs.getInt("screensaverMinutes", 0));
        boolean blocked = downloadingUpdate || checkingUpdate
                || brightnessTrustOpen || openDialogs > 0
                || screensaverView != null;
        if (!OrbitLogic.screensaverDue(lastInteractionMs,
                System.currentTimeMillis(), minutes, blocked)) {
            return;
        }
        showScreensaver();
    }

    private void showScreensaver() {
        if (screensaverView != null || root == null) return;
        screensaverView = new FrameLayout(this);
        screensaverView.setBackgroundColor(Color.BLACK);
        screensaverView.setFocusable(true);
        screensaverView.setFocusableInTouchMode(true);
        screensaverClock = text("", 72, Color.WHITE, true);
        screensaverClock.setGravity(Gravity.CENTER);
        screensaverView.addView(screensaverClock,
                new FrameLayout.LayoutParams(-2, -2));
        root.addView(screensaverView, new FrameLayout.LayoutParams(-1, -1));
        screensaverStep = 0;
        updateScreensaverClock();
        screensaverView.requestFocus();
        idleHandler.postDelayed(screensaverTick, 30000);
    }

    /** Relógio muda de lugar devagar para não marcar a tela do projetor. */
    private void updateScreensaverClock() {
        if (screensaverView == null || screensaverClock == null) return;
        screensaverClock.setText(new SimpleDateFormat("HH:mm",
                Locale.getDefault()).format(new Date()));
        float[][] spots = {
                {0.08f, 0.10f}, {0.62f, 0.08f}, {0.35f, 0.42f},
                {0.10f, 0.68f}, {0.60f, 0.70f}, {0.35f, 0.25f}};
        float[] spot = spots[screensaverStep % spots.length];
        screensaverStep++;
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
        lp.leftMargin = Math.round(width * spot[0]);
        lp.topMargin = Math.round(height * spot[1]);
        screensaverClock.setLayoutParams(lp);
    }

    private void hideScreensaver() {
        idleHandler.removeCallbacks(screensaverTick);
        if (screensaverView != null && root != null) {
            root.removeView(screensaverView);
        }
        screensaverView = null;
        screensaverClock = null;
        restoreFocusSoon();
    }

    // ---------- 0.1.4: ocultos, categorias e backup ----------

    private LinearLayout scrollDialogColumn(Palette p) {
        LinearLayout col = dialogColumn(p);
        return col;
    }

    private AlertDialog showListDialog(String title, LinearLayout col) {
        Palette p = palette();
        LinearLayout outer = dialogColumn(p);
        outer.addView(text(title, 22, p.text, true));
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        // Move os itens já montados para dentro da rolagem.
        while (col.getChildCount() > 0) {
            View child = col.getChildAt(0);
            col.removeViewAt(0);
            inner.addView(child);
        }
        scroll.addView(inner);
        outer.addView(scroll, new LinearLayout.LayoutParams(dp(680), dp(520)));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(outer).create();
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        focusFirstIn(inner);
        return dialog;
    }

    private void showHiddenApps() {
        Palette p = palette();
        LinearLayout col = scrollDialogColumn(p);
        List<String> hidden = hiddenPkgs();
        if (hidden.isEmpty()) {
            col.addView(text("Nenhum app oculto. Para ocultar, segure OK num app "
                    + "e escolha “Ocultar app”.", 16, p.muted, false));
        }
        final AlertDialog[] holder = new AlertDialog[1];
        for (String pkg : hidden) {
            String label = pkg;
            for (AppEntry app : apps) {
                if (app.pkg.equals(pkg)) { label = app.label; break; }
            }
            final String targetPkg = pkg;
            final String targetLabel = label;
            col.addView(dialogButton("Desocultar " + targetLabel, () -> {
                List<String> list = hiddenPkgs();
                list.remove(targetPkg);
                saveHidden(list);
                if (holder[0] != null) holder[0].dismiss();
                toast(targetLabel + " voltou para a grade.");
                render();
            }));
        }
        col.addView(dialogButton("Fechar", () -> {
            if (holder[0] != null) holder[0].dismiss();
        }));
        holder[0] = showListDialog("Apps ocultos", col);
    }

    private void showCategoriesManager() {
        Palette p = palette();
        LinearLayout col = scrollDialogColumn(p);
        final AlertDialog[] holder = new AlertDialog[1];
        col.addView(dialogButton("Nova categoria", () -> {
            if (holder[0] != null) holder[0].dismiss();
            showCategoryNameDialog(null, name -> {
                Map<String, List<String>> map = categories();
                map.put(name, new ArrayList<>());
                saveCategories(map);
                toast("Categoria " + name + " criada. Mova apps segurando OK neles.");
                render();
            });
        }));
        for (String name : categories().keySet()) {
            final String categoryName = name;
            int count = categories().getOrDefault(name, Collections.emptyList()).size();
            col.addView(dialogButton(categoryName + " (" + count + " apps)", () -> {
                if (holder[0] != null) holder[0].dismiss();
                showCategoryActions(categoryName);
            }));
        }
        col.addView(dialogButton("Fechar", () -> {
            if (holder[0] != null) holder[0].dismiss();
        }));
        holder[0] = showListDialog("Categorias", col);
    }

    private void showCategoryActions(String name) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text(name, 22, p.text, true));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        col.addView(dialogButton("Abrir categoria", () -> {
            dialog.dismiss();
            currentCategory = name;
            goToScreen(Screen.CATEGORY, "tab:CAT:" + name);
        }));
        col.addView(dialogButton("Renomear", () -> {
            dialog.dismiss();
            showCategoryNameDialog(name, newName -> {
                Map<String, List<String>> map = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> e : categories().entrySet()) {
                    map.put(e.getKey().equals(name) ? newName : e.getKey(), e.getValue());
                }
                saveCategories(map);
                if (name.equals(currentCategory)) currentCategory = newName;
                toast("Categoria renomeada para " + newName + ".");
                render();
            });
        }));
        col.addView(dialogButton("Apagar categoria", () -> {
            dialog.dismiss();
            showConfirmDialog("Apagar " + name + "?",
                    "Os apps não são apagados; só saem desta categoria e "
                            + "continuam na grade de Apps.",
                    "Apagar", () -> {
                        Map<String, List<String>> map = categories();
                        map.remove(name);
                        saveCategories(map);
                        if (name.equals(currentCategory)) {
                            currentCategory = null;
                            screen = Screen.APPS;
                        }
                        toast("Categoria " + name + " apagada.");
                        render();
                    });
        }));
        col.addView(dialogButton("Voltar", dialog::dismiss));
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        focusFirstIn(col);
    }

    private interface NameChosen { void onName(String name); }

    private void showCategoryNameDialog(String currentName, NameChosen chosen) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text(currentName == null ? "Nova categoria" : "Renomear categoria",
                22, p.text, true));
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(p.text);
        input.setHint("Nome da categoria");
        input.setHintTextColor(p.muted);
        input.setContentDescription("Nome da categoria");
        if (currentName != null) {
            input.setText(currentName);
            input.setSelection(currentName.length());
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(620), -2);
        ilp.topMargin = dp(14);
        col.addView(input, ilp);
        // Mensagem fixa embaixo do campo, atualizada ao digitar (regra 3).
        TextView error = text("", 14, p.accent, false);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(dp(620), -2);
        elp.topMargin = dp(8);
        col.addView(error, elp);
        Runnable validate = () -> {
            List<String> existing = new ArrayList<>(categories().keySet());
            existing.remove(currentName);
            String problem = OrbitLogic.categoryNameError(
                    input.getText().toString(), existing);
            error.setText(problem != null ? problem
                    : "Até 24 caracteres, sem repetir uma aba. Ex.: Desenhos");
            error.setTextColor(problem != null ? p.accent : p.muted);
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                validate.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) validate.run();
        });
        validate.run();
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        col.addView(dialogButton("Salvar", () -> {
            List<String> existing = new ArrayList<>(categories().keySet());
            existing.remove(currentName);
            String valid = OrbitLogic.validCategoryName(
                    input.getText().toString(), existing);
            if (valid == null) {
                validate.run();
                input.requestFocus();
                return;
            }
            dialog.dismiss();
            chosen.onName(valid);
        }));
        col.addView(dialogButton("Cancelar", dialog::dismiss));
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        input.post(() -> {
            input.requestFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input,
                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void showConfirmDialog(String title, String message,
                                   String confirmLabel, Runnable confirmed) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text(title, 22, p.text, true));
        TextView msg = text(message, 16, p.muted, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(640), -2);
        mlp.topMargin = dp(12);
        col.addView(msg, mlp);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        col.addView(dialogButton(confirmLabel, () -> {
            dialog.dismiss();
            confirmed.run();
        }));
        View cancel = dialogButton("Cancelar", dialog::dismiss);
        col.addView(cancel);
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        // Foco nasce na opção segura: OK reflexo não confirma destruição.
        cancel.post(cancel::requestFocus);
    }

    private void showMoveToCategory(AppEntry app) {
        Palette p = palette();
        LinearLayout col = scrollDialogColumn(p);
        final AlertDialog[] holder = new AlertDialog[1];
        String current = categoryOf(app.pkg);
        if (current != null) {
            col.addView(dialogButton("Tirar da categoria " + current, () -> {
                List<String> before = OrbitLogic.categoryList(categories());
                Map<String, List<String>> map = categories();
                List<String> pkgs = map.get(current);
                if (pkgs != null) pkgs.remove(app.pkg);
                saveCategories(map);
                if (holder[0] != null) holder[0].dismiss();
                render();
                showUndo(app.label + " saiu de " + current + ".", () -> {
                    saveCategories(OrbitLogic.categoryMap(before));
                    render();
                    toast("Desfeito.");
                });
            }));
        }
        for (String name : categories().keySet()) {
            if (name.equals(current)) continue;
            final String target = name;
            col.addView(dialogButton(target, () -> {
                moveAppToCategory(app, target);
                if (holder[0] != null) holder[0].dismiss();
            }));
        }
        col.addView(dialogButton("Nova categoria…", () -> {
            if (holder[0] != null) holder[0].dismiss();
            showCategoryNameDialog(null, name -> {
                Map<String, List<String>> map = categories();
                map.put(name, new ArrayList<>());
                saveCategories(map);
                moveAppToCategory(app, name);
            });
        }));
        col.addView(dialogButton("Cancelar", () -> {
            if (holder[0] != null) holder[0].dismiss();
        }));
        holder[0] = showListDialog("Mover " + app.label + " para", col);
    }

    private void moveAppToCategory(AppEntry app, String target) {
        List<String> before = OrbitLogic.categoryList(categories());
        Map<String, List<String>> map = categories();
        for (List<String> pkgs : map.values()) pkgs.remove(app.pkg);
        List<String> pkgs = map.get(target);
        if (pkgs == null) {
            pkgs = new ArrayList<>();
            map.put(target, pkgs);
        }
        if (!pkgs.contains(app.pkg)) pkgs.add(app.pkg);
        saveCategories(map);
        render();
        showUndo(app.label + " agora está em " + target + ".", () -> {
            saveCategories(OrbitLogic.categoryMap(before));
            render();
            toast("Desfeito.");
        });
    }

    // Backup via seletor de arquivos do Android (sem permissão nova).

    private OrbitLogic.BackupData currentBackupData() {
        return new OrbitLogic.BackupData(
                favoritePkgs(), hiddenPkgs(), prefs.getInt("palette", 3),
                prefs.getBoolean("showBg", true),
                prefs.getBoolean("showStatus", true),
                blockSize(),
                OrbitLogic.clampScreensaverMinutes(
                        prefs.getInt("screensaverMinutes", 0)),
                OrbitLogic.categoryList(categories()));
    }

    private void startExportBackup() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "orbit-backup.json");
        try {
            startActivityForResult(intent, REQ_EXPORT_BACKUP);
        } catch (Exception e) {
            toast("Não foi possível abrir o seletor de arquivos neste aparelho.");
        }
    }

    private void startImportBackup() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT_BACKUP);
        } catch (Exception e) {
            toast("Não foi possível abrir o seletor de arquivos neste aparelho.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        resetIdleTimer();
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_BACKUP) {
            String json = OrbitLogic.serializeBackup(currentBackupData());
            ProgressDialog progress = showProgressDialog(
                    "Exportar backup", "Gravando o arquivo…");
            io.execute(() -> {
                String error = null;
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IllegalStateException("sem saída");
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                } catch (Exception e) {
                    error = "Não foi possível gravar o backup no arquivo escolhido.";
                }
                String finalError = error;
                progress.dismiss();
                runOnUiThread(() -> toast(finalError != null ? finalError
                        : "Backup exportado: favoritos, ocultos, categorias e ajustes."));
            });
        } else if (requestCode == REQ_IMPORT_BACKUP) {
            ProgressDialog progress = showProgressDialog(
                    "Importar backup", "Lendo o arquivo…");
            io.execute(() -> {
                OrbitLogic.BackupData parsed = null;
                String error = null;
                try {
                    String content = readTextFromUri(uri);
                    progress.setStage("Conferindo o backup…");
                    parsed = OrbitLogic.parseBackup(content);
                } catch (IllegalArgumentException e) {
                    error = e.getMessage();
                } catch (Exception e) {
                    error = "Não foi possível ler o arquivo escolhido.";
                }
                OrbitLogic.BackupData finalParsed = parsed;
                String finalError = error;
                progress.dismiss();
                runOnUiThread(() -> {
                    if (finalError != null || finalParsed == null) {
                        showUpdateMessageDialog("Backup não importado",
                                (finalError != null ? finalError
                                        : "Arquivo de backup inválido.")
                                        + " Nada foi alterado.");
                        return;
                    }
                    showConfirmDialog("Importar backup?",
                            "Favoritos: " + finalParsed.favorites.size()
                                    + " · Ocultos: " + finalParsed.hidden.size()
                                    + " · Categorias: " + finalParsed.categories.size()
                                    + ". As configurações atuais serão substituídas.",
                            "Importar", () -> applyBackup(finalParsed));
                });
            });
        }
    }

    private String readTextFromUri(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("sem entrada");
            StringBuilder sb = new StringBuilder();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, read);
                if (sb.length() > 262144) {
                    throw new IllegalArgumentException(
                            "Arquivo de backup grande demais.");
                }
            }
            return sb.toString();
        }
    }

    /** Aplica o backup já validado de uma vez só, sem meio-termo. */
    private void applyBackup(OrbitLogic.BackupData data) {
        prefs.edit()
                .putString("favorites", String.join(",", data.favorites))
                .putString("hiddenApps", String.join(",", data.hidden))
                .putInt("palette", data.palette)
                .putBoolean("showBg", data.showBg)
                .putBoolean("showStatus", data.showStatus)
                .putInt("blockSize", data.blockSize)
                .putInt("screensaverMinutes", data.screensaverMinutes)
                .putString("categories", String.join("\u001f", data.categories))
                .apply();
        currentCategory = null;
        resetIdleTimer();
        toast("Backup importado. Configurações restauradas.");
        goToScreen(Screen.HOME, "content:first");
    }

    // ---------- opções do app ----------

    private void showAppOptions(AppEntry app) {
        Palette p = palette();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(20));
        col.setBackgroundColor(p.card);
        col.addView(text(app.label, 22, p.text, true));

        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();

        List<String> favs = favoritePkgs();
        boolean isFav = favs.contains(app.pkg)
                || favorites().stream().anyMatch(f -> f.pkg.equals(app.pkg));

        col.addView(dialogButton("Abrir", () -> { dialog.dismiss(); launchApp(app); }));
        col.addView(dialogButton(isFav ? "Desafixar do início" : "Fixar no início", () -> {
            List<String> before = favoritePkgs();
            if (before.isEmpty()) for (AppEntry f : favorites()) before.add(f.pkg);
            List<String> list = new ArrayList<>(before);
            if (list.contains(app.pkg)) {
                list = OrbitLogic.toggle(list, app.pkg);
            } else {
                List<String> updated = OrbitLogic.addFavorite(list, app.pkg);
                if (updated == null) {
                    toast("Início cheio: já são " + OrbitLogic.MAX_FAVORITES
                            + " favoritos. Desafixe um para adicionar outro.");
                    return;
                }
                list = updated;
            }
            saveFavorites(list);
            dialog.dismiss();
            render();
            showUndo(app.label + (list.contains(app.pkg)
                    ? " fixado no início." : " desafixado do início."), () -> {
                saveFavorites(before);
                render();
                toast("Desfeito.");
            });
        }));
        if (isFav) {
            col.addView(dialogButton("Mover favorito para a esquerda", () -> {
                moveFavorite(app, -1); dialog.dismiss(); render();
            }));
            col.addView(dialogButton("Mover favorito para a direita", () -> {
                moveFavorite(app, 1); dialog.dismiss(); render();
            }));
        }
        boolean hidden = isHidden(app);
        col.addView(dialogButton(hidden ? "Desocultar app" : "Ocultar app", () -> {
            List<String> before = hiddenPkgs();
            List<String> list = new ArrayList<>(before);
            if (hidden) list.remove(app.pkg);
            else if (!list.contains(app.pkg)) list.add(app.pkg);
            saveHidden(list);
            dialog.dismiss();
            desiredFocusKey = "content:first";
            render();
            showUndo(hidden ? app.label + " voltou para a grade."
                    : app.label + " oculto.", () -> {
                saveHidden(before);
                render();
                toast("Desfeito.");
            });
        }));
        String currentCat = categoryOf(app.pkg);
        col.addView(dialogButton("Mover para categoria"
                + (currentCat != null ? " (hoje: " + currentCat + ")" : ""), () -> {
            dialog.dismiss();
            showMoveToCategory(app);
        }));
        col.addView(dialogButton("Informações do app", () -> {
            dialog.dismiss();
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + app.pkg)));
            } catch (Exception e) {
                toast("Não foi possível abrir as informações deste app.");
            }
        }));
        col.addView(dialogButton("Desinstalar", () -> {
            dialog.dismiss();
            try {
                startActivity(new Intent(Intent.ACTION_DELETE,
                        Uri.parse("package:" + app.pkg)));
            } catch (Exception e) {
                toast("Não foi possível abrir a desinstalação deste app.");
            }
        }));
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        focusFirstIn(col);
    }

    /**
     * Aviso com Desfazer focável por alguns segundos (regra 6): ação simples
     * e reversível aplica na hora, mas errar o app não exige caçar o caminho
     * de volta. Some sozinho e devolve o foco para a tela.
     */
    private void showUndo(String message, Runnable undo) {
        hideUndo(false);
        Palette p = palette();
        FrameLayout bar = new FrameLayout(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(12), dp(12), dp(12));
        row.setBackground(cardBg(p.selected, true));
        TextView msg = text(message, 16, p.text, false);
        row.addView(msg, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView undoBtn = text("Desfazer", 16, p.accent, true);
        undoBtn.setGravity(Gravity.CENTER);
        undoBtn.setPadding(dp(18), dp(10), dp(18), dp(10));
        undoBtn.setContentDescription("Desfazer: " + message);
        makeFocusable(undoBtn, () -> {
            hideUndo(false);
            undo.run();
        }, null);
        row.addView(undoBtn);
        FrameLayout.LayoutParams rowLp = new FrameLayout.LayoutParams(
                dp(760), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        rowLp.bottomMargin = dp(28);
        bar.addView(row, rowLp);
        root.addView(bar, new FrameLayout.LayoutParams(-1, -1));
        undoBar = bar;
        undoButton = undoBtn;
        undoBtn.post(undoBtn::requestFocus);
        pendingUndoHide = () -> hideUndo(true);
        undoHandler.postDelayed(pendingUndoHide, 6000);
        resetIdleTimer();
    }

    private void hideUndo(boolean restoreFocus) {
        if (pendingUndoHide != null) {
            undoHandler.removeCallbacks(pendingUndoHide);
            pendingUndoHide = null;
        }
        boolean undoHadFocus = undoButton != null && undoButton.hasFocus();
        if (undoBar != null && root != null) root.removeView(undoBar);
        undoBar = null;
        undoButton = null;
        if (restoreFocus && undoHadFocus) restoreFocusSoon();
    }

    private void moveFavorite(AppEntry app, int delta) {
        List<String> list = favoritePkgs();
        if (list.isEmpty()) for (AppEntry f : favorites()) list.add(f.pkg);
        int idx = list.indexOf(app.pkg);
        if (idx < 0) return;
        saveFavorites(OrbitLogic.move(list, idx, idx + delta));
    }

    private View dialogButton(String label, Runnable action) {
        Palette p = palette();
        TextView t = text(label, 18, p.text, false);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setContentDescription(label);
        makeFocusable(t, action, null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    // ---------- configurações rápidas ----------

    private void showQuickSettings() {
        try {
            buildQuickSettings();
        } catch (Exception e) {
            toast("Não foi possível abrir o Rápido agora. Tente de novo.");
        }
    }

    private void buildQuickSettings() {
        Palette p = palette();
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(20));
        col.setBackgroundColor(p.card);

        String now = new SimpleDateFormat("HH:mm · EEEE, d 'de' MMMM",
                new Locale("pt", "BR")).format(new Date());
        col.addView(text(now, 20, p.text, true));

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.addView(col, new ScrollView.LayoutParams(dp(700), -2));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();

        // Volume e brilho primeiro (uso mais comum); botões entram depois,
        // neste recipiente adicionado ao fim da montagem.
        LinearLayout buttonsCol = new LinearLayout(this);
        buttonsCol.setOrientation(LinearLayout.VERTICAL);
        long[] mem = memorySnapshot();
        buttonsCol.addView(dialogButton("Liberar memória · "
                + OrbitLogic.formatMb(mem[0]) + " livres de "
                + OrbitLogic.formatMb(mem[1]), () -> {
            dialog.dismiss();
            freeMemory();
        }));
        buttonsCol.addView(dialogButton("Brilho do projetor", () -> {
            dialog.dismiss();
            openProjectorBrightness(true);
        }));
        buttonsCol.addView(dialogButton("Wi-Fi", () -> { dialog.dismiss(); openWifi(); }));
        buttonsCol.addView(dialogButton("Bluetooth", () -> {
            dialog.dismiss();
            openBluetoothSettings();
        }));
        buttonsCol.addView(dialogButton("Personalizar o Orbit", () -> {
            dialog.dismiss();
            goToScreen(Screen.PERSONALIZE,
                    "personalizar:paleta:" + prefs.getInt("palette", 3));
        }));
        buttonsCol.addView(dialogButton("Ajustes do Android", () -> {
            dialog.dismiss(); openAndroidSettings();
        }));
        buttonsCol.addView(dialogButton("Verificar atualização · versão "
                + installedVersionName(), () -> {
            dialog.dismiss();
            checkForUpdate(true);
        }));

        final SeekBar[] volumeBar = new SeekBar[1];
        int audioMax = 0;
        int audioCur = 0;
        if (audio != null) {
            try {
                audioMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                audioCur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            } catch (Exception ignored) {
                audioMax = 0;
            }
        }
        if (audio != null && audioMax > 0) {
            int max = audioMax;
            int cur = Math.max(0, Math.min(audioCur, max));
            TextView volLabel = text("Volume: " + cur + " de " + max, 16, p.muted, false);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-1, -2);
            vlp.topMargin = dp(16);
            col.addView(volLabel, vlp);
            SeekBar vol = new SeekBar(this);
            volumeBar[0] = vol;
            vol.setContentDescription("Volume");
            makeSeekBarFocusable(vol);
            vol.setMax(max);
            vol.setProgress(cur);
            vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    try {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                    } catch (Exception ignored) {}
                    volLabel.setText("Volume: " + progress + " de " + max);
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
            col.addView(vol);
        }

        addSystemBrightnessControls(col, p, dialog);

        float bright = prefs.getFloat("brightness", 1f);
        TextView brightLabel = text("Brilho só do Orbit: " + Math.round(bright * 100) + "%",
                16, p.muted, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(12);
        col.addView(brightLabel, blp);
        SeekBar brightBar = new SeekBar(this);
        brightBar.setContentDescription("Brilho só do Orbit");
        makeSeekBarFocusable(brightBar);
        brightBar.setMax(90);
        brightBar.setProgress(Math.max(0, Math.round(bright * 100) - 10));
        brightBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                float value = (progress + 10) / 100f;
                prefs.edit().putFloat("brightness", value).apply();
                applyBrightness();
                brightLabel.setText("Brilho só do Orbit: " + Math.round(value * 100) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        col.addView(brightBar);
        TextView orbitNote = text("Só a tela do Orbit; não muda o projetor.",
                13, p.muted, false);
        col.addView(orbitNote);
        col.addView(buttonsCol);

        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        if (volumeBar[0] != null) {
            volumeBar[0].post(volumeBar[0]::requestFocus);
        } else {
            focusFirstIn(buttonsCol);
        }
    }

    // ---------- brilho camada 2: slider do sistema com trava ----------

    private int readSystemBrightness() {
        try {
            return Settings.System.getInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, 128);
        } catch (Exception e) {
            return 128;
        }
    }

    private int readSystemBrightnessMode() {
        try {
            return Settings.System.getInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        } catch (Exception e) {
            return Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL;
        }
    }

    private boolean canWriteSystemSettings() {
        try {
            return Settings.System.canWrite(this);
        } catch (Exception e) {
            return false;
        }
    }

    private String systemBrightnessLabelText() {
        int value = readSystemBrightness();
        int mode = readSystemBrightnessMode();
        return "Brilho do sistema: " + OrbitLogic.systemBrightnessToPercent(value)
                + "% (valor " + value + " de 255, "
                + (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                        ? "automático" : "manual") + ")";
    }

    private void addSystemBrightnessControls(LinearLayout col, Palette p, AlertDialog quickDialog) {
        TextView label = text(systemBrightnessLabelText(), 16, p.muted, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        col.addView(label, lp);

        SeekBar bar = new SeekBar(this);
        bar.setContentDescription("Brilho do sistema");
        makeSeekBarFocusable(bar);
        bar.setMax(100);
        bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
        col.addView(bar);

        TextView note = text("Brilho do Android, com piso de "
                + OrbitLogic.SYSTEM_BRIGHTNESS_FLOOR + " de 255 para não apagar a imagem.",
                13, p.muted, false);
        col.addView(note);

        if (!canWriteSystemSettings()) {
            bar.setEnabled(false);
            bar.setFocusable(false);
            TextView blocked = text("Slider bloqueado: falta a concessão "
                    + "“modificar configurações do sistema”.", 14, p.accent, true);
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
            blp2.topMargin = dp(8);
            col.addView(blocked, blp2);
            col.addView(dialogButton("Permitir modificar configurações", () -> {
                quickDialog.dismiss();
                openWriteSettingsPermission();
            }));
        } else {
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    label.setText("Brilho do sistema: " + progress + "% (valor "
                            + OrbitLogic.percentToSystemBrightness(progress) + " de 255)");
                    scheduleSystemBrightness(progress, bar, label);
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
        }

        if (prefs.getInt(PREF_BRIGHT_BASE_VALUE, -1) >= 0) {
            col.addView(dialogButton("Restaurar brilho original", () -> {
                if (!canWriteSystemSettings()) {
                    toast("Falta a concessão “modificar configurações do sistema” "
                            + "para restaurar o brilho original.");
                    return;
                }
                int baseValue = prefs.getInt(PREF_BRIGHT_BASE_VALUE, -1);
                int baseMode = prefs.getInt(PREF_BRIGHT_BASE_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                if (writeSystemBrightness(baseValue, baseMode)) {
                    bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
                    label.setText(systemBrightnessLabelText());
                    toast("Brilho original restaurado: " + readSystemBrightness() + " de 255.");
                } else {
                    toast("Não foi possível restaurar o brilho original; "
                            + "o valor atual continua " + readSystemBrightness() + " de 255.");
                    label.setText(systemBrightnessLabelText());
                }
            }));
        }
    }

    private void openWriteSettingsPermission() {
        reopenQuickOnResume = true;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            reopenQuickOnResume = false;
            toast("Não foi possível abrir a tela de concessão neste aparelho. "
                    + "Procure em Ajustes › Apps › Acesso especial › "
                    + "Modificar configurações do sistema.");
        }
    }

    private void cancelPendingSystemBrightness() {
        if (pendingSystemBrightness != null) {
            brightnessHandler.removeCallbacks(pendingSystemBrightness);
            pendingSystemBrightness = null;
        }
    }

    private void scheduleSystemBrightness(int percent, SeekBar bar, TextView label) {
        cancelPendingSystemBrightness();
        pendingSystemBrightness = () -> {
            pendingSystemBrightness = null;
            applySystemBrightnessChoice(percent, bar, label);
        };
        brightnessHandler.postDelayed(pendingSystemBrightness, 350);
    }

    private void applySystemBrightnessChoice(int percent, SeekBar bar, TextView label) {
        if (!canWriteSystemSettings()) {
            toast("Sem a concessão “modificar configurações do sistema”, "
                    + "o brilho do sistema não foi alterado.");
            bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
            label.setText(systemBrightnessLabelText());
            return;
        }
        int target = OrbitLogic.percentToSystemBrightness(percent);
        boolean trusted = prefs.getBoolean(PREF_BRIGHT_TRUSTED, false);
        if (OrbitLogic.needsBrightnessTrust(trusted)) {
            startBrightnessTrust(target, bar, label);
            return;
        }
        if (writeSystemBrightness(target,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)) {
            int accepted = readSystemBrightness();
            bar.setProgress(OrbitLogic.systemBrightnessToPercent(accepted));
            label.setText(systemBrightnessLabelText());
        } else {
            toast("O sistema recusou o novo brilho; continua "
                    + readSystemBrightness() + " de 255.");
            bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
            label.setText(systemBrightnessLabelText());
        }
    }

    /** Escreve modo+valor e confirma relendo; false se o firmware recusar. */
    private boolean writeSystemBrightness(int value, int mode) {
        try {
            boolean okMode = Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE, mode);
            boolean okValue = Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, value);
            return okMode && okValue && readSystemBrightness() == value;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Trava da primeira vez: salva o original, aplica e pede confirmação
     * visual em 10 segundos. Sem confirmação explícita, reverte sozinho —
     * em alguns firmwares o brilho do Android pode apagar ou inverter a luz.
     */
    private void startBrightnessTrust(int target, SeekBar bar, TextView label) {
        if (brightnessTrustOpen) return;
        int originalValue = readSystemBrightness();
        int originalMode = readSystemBrightnessMode();
        if (prefs.getInt(PREF_BRIGHT_BASE_VALUE, -1) < 0) {
            prefs.edit()
                    .putInt(PREF_BRIGHT_BASE_VALUE, originalValue)
                    .putInt(PREF_BRIGHT_BASE_MODE, originalMode)
                    .apply();
        }
        if (!writeSystemBrightness(target,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)) {
            toast("O sistema recusou o novo brilho; continua "
                    + readSystemBrightness() + " de 255.");
            bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
            label.setText(systemBrightnessLabelText());
            return;
        }
        brightnessTrustOpen = true;
        Palette p = palette();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(20));
        col.setBackgroundColor(p.card);
        col.addView(text("Você consegue ver esta tela?", 24, p.text, true));
        TextView countdown = text("Brilho do sistema aplicado: " + target + " de 255. "
                + "Se não confirmar, volta ao anterior (" + originalValue
                + " de 255) em 10 segundos.", 17, p.text, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(620), -2);
        clp.topMargin = dp(12);
        col.addView(countdown, clp);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        final boolean[] decided = {false};
        final int[] secondsLeft = {10};
        final Runnable[] tick = new Runnable[1];

        Runnable revert = () -> {
            if (decided[0]) return;
            decided[0] = true;
            brightnessHandler.removeCallbacks(tick[0]);
            boolean ok = writeSystemBrightness(originalValue, originalMode);
            brightnessTrustOpen = false;
            dialog.dismiss();
            bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
            label.setText(systemBrightnessLabelText());
            toast(ok ? "Brilho voltou ao anterior: " + originalValue + " de 255."
                    : "Não foi possível reverter automaticamente; valor atual: "
                            + readSystemBrightness() + " de 255.");
        };
        tick[0] = new Runnable() {
            @Override public void run() {
                if (decided[0]) return;
                secondsLeft[0]--;
                if (secondsLeft[0] <= 0) {
                    revert.run();
                    return;
                }
                countdown.setText("Brilho do sistema aplicado: " + target + " de 255. "
                        + "Se não confirmar, volta ao anterior (" + originalValue
                        + " de 255) em " + secondsLeft[0] + " segundos.");
                brightnessHandler.postDelayed(this, 1000);
            }
        };
        col.addView(dialogButton("Consigo ver, manter", () -> {
            if (decided[0]) return;
            decided[0] = true;
            brightnessHandler.removeCallbacks(tick[0]);
            prefs.edit().putBoolean(PREF_BRIGHT_TRUSTED, true).apply();
            brightnessTrustOpen = false;
            dialog.dismiss();
            bar.setProgress(OrbitLogic.systemBrightnessToPercent(readSystemBrightness()));
            label.setText(systemBrightnessLabelText());
            toast("Brilho do sistema mantido: " + readSystemBrightness() + " de 255.");
        }));
        View back = dialogButton("Voltar ao anterior", revert);
        col.addView(back);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> revert.run());
        showTracked(dialog);
        // Foco na opção segura; confirmar exige navegar até "Consigo ver".
        back.post(back::requestFocus);
        brightnessHandler.postDelayed(tick[0], 1000);
    }

    // ---------- brilho camada 1: tela do fabricante ----------

    private static final class VendorScreen {
        final ComponentName component;
        final String label;
        final int score;
        VendorScreen(ComponentName component, String label, int score) {
            this.component = component; this.label = label; this.score = score;
        }
    }

    /**
     * Procura tela exportada de imagem/brilho do fabricante entre os pacotes
     * visíveis ao Orbit (sem QUERY_ALL_PACKAGES). Actions conhecidas primeiro;
     * depois activities de sistema pontuadas por nome/rótulo.
     */
    private VendorScreen findVendorBrightnessScreen() {
        PackageManager pm = getPackageManager();
        Map<String, VendorScreen> found = new LinkedHashMap<>();

        // Action conhecida do firmware Jixin (grafia do próprio firmware).
        // Não assumimos que exista no Hongtop: só entra se resolver aqui.
        String[] knownActions = {"jixin.intent.action.BRIGHNESS_MODE"};
        for (String action : knownActions) {
            try {
                ResolveInfo ri = pm.resolveActivity(new Intent(action),
                        PackageManager.MATCH_DEFAULT_ONLY);
                if (ri != null && ri.activityInfo != null && ri.activityInfo.exported
                        && !ri.activityInfo.packageName.equals(getPackageName())
                        && !ri.activityInfo.packageName.equals("com.android.settings")) {
                    ComponentName cn = new ComponentName(
                            ri.activityInfo.packageName, ri.activityInfo.name);
                    CharSequence label = ri.loadLabel(pm);
                    found.put(cn.flattenToString(), new VendorScreen(cn,
                            label != null ? label.toString() : cn.getShortClassName(), 1000));
                }
            } catch (Exception ignored) {}
        }

        try {
            List<PackageInfo> packages = pm.getInstalledPackages(PackageManager.GET_ACTIVITIES);
            for (PackageInfo pi : packages) {
                collectVendorScreens(pm, pi, found);
            }
        } catch (Exception ignored) {}
        try {
            collectVendorScreens(pm,
                    pm.getPackageInfo(NATIVE_PKG, PackageManager.GET_ACTIVITIES), found);
        } catch (Exception ignored) {}

        VendorScreen best = null;
        for (VendorScreen candidate : found.values()) {
            if (best == null || candidate.score > best.score) best = candidate;
        }
        return best;
    }

    private void collectVendorScreens(PackageManager pm, PackageInfo pi,
                                      Map<String, VendorScreen> found) {
        if (pi == null || pi.activities == null || pi.applicationInfo == null) return;
        String pkg = pi.packageName;
        if (pkg == null || pkg.equals(getPackageName())
                || pkg.equals("com.android.settings")) return;
        int flags = pi.applicationInfo.flags;
        boolean isSystem = (flags & ApplicationInfo.FLAG_SYSTEM) != 0
                || (flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                || pkg.equals(NATIVE_PKG);
        if (!isSystem) return;
        for (ActivityInfo ai : pi.activities) {
            if (ai == null || !ai.exported || !ai.enabled) continue;
            if (pkg.equals(NATIVE_PKG) && ai.name.equals(NATIVE_PKG + ".MainActivity")) {
                continue; // esse é o fallback nativo, não a tela de brilho
            }
            CharSequence label = ai.loadLabel(pm);
            int score = OrbitLogic.vendorScreenScore(pkg, ai.name,
                    label != null ? label.toString() : null, true, true, true);
            if (score < 0) continue;
            ComponentName cn = new ComponentName(pkg, ai.name);
            VendorScreen candidate = new VendorScreen(cn,
                    label != null ? label.toString() : ai.name, score);
            VendorScreen previous = found.get(cn.flattenToString());
            if (previous == null || candidate.score > previous.score) {
                found.put(cn.flattenToString(), candidate);
            }
        }
    }

    private boolean hasNativeLauncher() {
        try {
            getPackageManager().getPackageInfo(NATIVE_PKG, 0);
            return true;
        } catch (Exception e) {
            return getPackageManager().getLaunchIntentForPackage(NATIVE_PKG) != null;
        }
    }

    private boolean hasDisplaySettings() {
        try {
            return getPackageManager().resolveActivity(
                    new Intent(Settings.ACTION_DISPLAY_SETTINGS),
                    PackageManager.MATCH_DEFAULT_ONLY) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private void openProjectorBrightness(boolean fromQuick) {
        VendorScreen vendor = findVendorBrightnessScreen();
        String route = OrbitLogic.brightnessFallback(
                vendor != null, hasNativeLauncher(), hasDisplaySettings());
        if (fromQuick) reopenQuickOnResume = true;
        try {
            switch (route) {
                case "vendor": {
                    Intent intent = new Intent()
                            .setComponent(vendor.component)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    toast("Abrindo o ajuste de imagem/brilho do sistema do projetor: "
                            + vendor.label + ".");
                    return;
                }
                case "native":
                    toast("Não achei tela de brilho do fabricante; abrindo o "
                            + "launcher nativo do projetor.");
                    openNativeLauncher();
                    return;
                case "display":
                    startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                    toast("Não achei tela de brilho do fabricante nem o launcher "
                            + "nativo; abrindo configurações de exibição do Android.");
                    return;
                default:
                    toast("Não achei tela de brilho do fabricante; abrindo Ajustes do Android.");
                    openAndroidSettings();
            }
        } catch (Exception e) {
            reopenQuickOnResume = false;
            toast("A tela de brilho do fabricante não abriu. Abrindo o launcher "
                    + "nativo do projetor.");
            openNativeLauncher();
        }
    }

    private void makeSeekBarFocusable(SeekBar bar) {
        Palette p = palette();
        bar.setFocusable(true);
        bar.setFocusableInTouchMode(true);
        bar.setBackground(cardBg(p.card, false));
        bar.setOnFocusChangeListener((v, hasFocus) ->
                v.setBackground(cardBg(hasFocus ? p.selected : p.card, hasFocus)));
        addHoverFocus(bar);
    }

    // ---------- liberar memória (manual, medido, honesto) ----------

    /** {disponível, total} em bytes, leitura real do sistema. */
    private long[] memorySnapshot() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return new long[]{0, 0};
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            return new long[]{info.availMem, info.totalMem};
        } catch (Exception e) {
            return new long[]{0, 0};
        }
    }

    /**
     * Libera o que dá de verdade num Android sem root: caches próprios do
     * Orbit e pedido de encerramento dos processos em segundo plano dos
     * apps do usuário (killBackgroundProcesses). Não apaga dados de outros
     * apps, não mexe em sistema/launcher nativo e mede antes/depois para
     * mostrar o resultado real, mesmo que seja quase nada.
     */
    private void freeMemory() {
        if (freeingMemory) return;
        freeingMemory = true;
        ProgressDialog progress = showProgressDialog("Liberar memória",
                "Encerrando apps em segundo plano…");
        io.execute(() -> {
            long[] before = memorySnapshot();
            iconCache.clear();
            List<String> requested = new ArrayList<>();
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            PackageManager pm = getPackageManager();
            if (am != null) {
                for (AppEntry app : apps) {
                    int flags = 0;
                    try {
                        ApplicationInfo ai = pm.getApplicationInfo(app.pkg, 0);
                        flags = ai != null ? ai.flags : 0;
                    } catch (Exception ignored) {
                        continue;
                    }
                    if (!OrbitLogic.isMemoryKillCandidate(
                            app.pkg, getPackageName(), NATIVE_PKG, flags)) {
                        continue;
                    }
                    try {
                        am.killBackgroundProcesses(app.pkg);
                        requested.add(app.label);
                    } catch (Exception ignored) {
                        // firmware pode recusar; o antes/depois mostra o efeito real
                    }
                }
            }
            System.gc();
            progress.setStage("Medindo o resultado…");
            sleepQuietly(450);
            long[] after = memorySnapshot();
            if (Math.abs(OrbitLogic.toMb(after[0]) - OrbitLogic.toMb(before[0])) < 5) {
                sleepQuietly(550);
                after = memorySnapshot();
            }
            long[] finalAfter = after;
            progress.dismiss();
            runOnUiThread(() -> {
                freeingMemory = false;
                showMemoryResult(before, finalAfter, requested);
            });
        });
    }

    private void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void showMemoryResult(long[] before, long[] after, List<String> requested) {
        Palette p = palette();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(20));
        col.setBackgroundColor(p.card);
        col.addView(text("Liberar memória", 22, p.text, true));

        TextView msg = text(OrbitLogic.memoryResultMessage(
                before[0], after[0], after[1], requested.size()), 17, p.text, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(620), -2);
        mlp.topMargin = dp(12);
        col.addView(msg, mlp);

        if (!requested.isEmpty()) {
            int shown = Math.min(requested.size(), 8);
            String names = String.join(", ", requested.subList(0, shown));
            if (requested.size() > shown) {
                names += " e mais " + (requested.size() - shown);
            }
            TextView list = text("Pedido de encerramento: " + names
                    + ". Nenhum dado foi apagado; apps podem reabrir em segundo plano.",
                    14, p.muted, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(620), -2);
            llp.topMargin = dp(10);
            col.addView(list, llp);
        }

        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        col.addView(dialogButton("Fechar", dialog::dismiss));
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        focusFirstIn(col);
    }

    // ---------- atualizador interno ----------

    private long installedVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private String installedVersionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName != null ? info.versionName : "?";
        } catch (Exception e) {
            return "?";
        }
    }

    private boolean shouldShowPendingUpdateCard() {
        return pendingUpdate != null && OrbitLogic.shouldShowUpdateCard(
                installedVersionCode(), pendingUpdate.versionCode,
                prefs.getLong(PREF_UPDATE_DISMISSED, 0));
    }

    private View updateCard() {
        Palette p = palette();
        OrbitLogic.UpdateInfo info = pendingUpdate;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.card);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(2), p.accent);
        card.setBackground(bg);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, dp(12), 0);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(text("Nova atualização disponível", 19, p.text, true));
        TextView badge = text("NOVO", 12, p.onAccent, true);
        badge.setPadding(dp(10), dp(3), dp(10), dp(3));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(p.accent);
        badgeBg.setCornerRadius(dp(12));
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-2, -2);
        badgeLp.leftMargin = dp(10);
        titleRow.addView(badge, badgeLp);
        texts.addView(titleRow);
        texts.addView(text("Orbit Launcher " + info.versionName
                + " · você está na " + installedVersionName(), 15, p.muted, false));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView later = text("Depois", 16, p.text, true);
        later.setGravity(Gravity.CENTER);
        later.setSingleLine(true);
        later.setPadding(dp(18), dp(12), dp(18), dp(12));
        makeFocusable(later, "update:later", () -> dismissPendingUpdate(info), null);
        card.addView(later);

        TextView now = text("Atualizar agora", 16, p.onAccent, true);
        now.setGravity(Gravity.CENTER);
        now.setSingleLine(true);
        now.setPadding(dp(20), dp(12), dp(20), dp(12));
        makeFocusable(now, "update:now", () -> showUpdatePopup(info), null);
        now.setTag("accent");
        now.setBackground(cardBg(p.accent, false));
        now.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) desiredFocusKey = "update:now";
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.accent);
            d.setCornerRadius(dp(14));
            if (hasFocus) d.setStroke(dp(3), Color.WHITE);
            v.setBackground(d);
            focusScale(v, hasFocus);
        });
        LinearLayout.LayoutParams nowLp = new LinearLayout.LayoutParams(-2, -2);
        nowLp.leftMargin = dp(10);
        card.addView(now, nowLp);
        return card;
    }

    private void dismissPendingUpdate(OrbitLogic.UpdateInfo info) {
        prefs.edit().putLong(PREF_UPDATE_DISMISSED, info.versionCode).apply();
        updateStatusText = "Atualização " + info.versionName + " dispensada por agora.";
        desiredFocusKey = "content:first";
        render();
        toast("Tudo bem. A versão " + info.versionName
                + " não vai aparecer de novo no card; verificar manualmente continua possível.");
    }

    private void maybeAutoCheckUpdate() {
        long now = System.currentTimeMillis();
        if (!OrbitLogic.isAutoUpdateCheckDue(
                prefs.getLong(PREF_UPDATE_LAST_CHECK, 0), now)) {
            return;
        }
        checkForUpdate(false);
    }

    private void checkForUpdate(boolean manual) {
        if (checkingUpdate) {
            if (manual) toast("Já estou verificando atualização…");
            return;
        }
        checkingUpdate = true;
        cancelUpdateCheck.set(false);
        final int generation = ++updateCheckGeneration;
        prefs.edit().putLong(PREF_UPDATE_LAST_CHECK, System.currentTimeMillis()).apply();
        if (manual) showUpdateCheckingDialog(generation);
        io.execute(() -> {
            try {
                OrbitLogic.UpdateInfo info = fetchUpdateInfo(stage ->
                        runOnUiThread(() -> {
                            if (generation == updateCheckGeneration
                                    && updateCheckingDialog != null
                                    && updateCheckingDialog.isShowing()
                                    && updateCheckingMsg != null) {
                                updateCheckingMsg.setText("Versão instalada: "
                                        + installedVersionName() + "\n" + stage);
                            }
                        }));
                runOnUiThread(() -> {
                    if (generation != updateCheckGeneration || cancelUpdateCheck.get()) return;
                    checkingUpdate = false;
                    dismissUpdateCheckingDialog();
                    handleUpdateCheckResult(info, manual);
                });
            } catch (Exception e) {
                String message = updateErrorMessage(e);
                runOnUiThread(() -> {
                    if (generation != updateCheckGeneration || cancelUpdateCheck.get()) return;
                    checkingUpdate = false;
                    dismissUpdateCheckingDialog();
                    updateStatusText = message;
                    if (manual) showUpdateMessageDialog("Não foi possível verificar", message);
                    // Automática falha em silêncio na tela inicial, mas nunca
                    // vira "atualizado" falso: o estado fica registrado.
                });
            }
        });
    }

    private void cancelUpdateCheck() {
        cancelUpdateCheck.set(true);
        updateCheckGeneration++;
        checkingUpdate = false;
        HttpURLConnection conn = activeCheckConnection;
        if (conn != null) conn.disconnect();
        dismissUpdateCheckingDialog();
        toast("Verificação cancelada.");
    }

    private void dismissUpdateCheckingDialog() {
        if (updateCheckingDialog != null && updateCheckingDialog.isShowing()) {
            updateCheckingDialog.dismiss();
        }
        updateCheckingDialog = null;
        updateCheckingMsg = null;
    }

    private void handleUpdateCheckResult(OrbitLogic.UpdateInfo info, boolean manual) {
        long installed = installedVersionCode();
        if (!OrbitLogic.shouldOfferUpdate(installed, info.versionCode)) {
            pendingUpdate = null;
            updateStatusText = "Orbit atualizado na versão " + installedVersionName() + ".";
            if (manual) {
                showUpdateMessageDialog("Orbit atualizado",
                        "Você já está na versão " + installedVersionName()
                                + ". A versão anunciada é " + info.versionName
                                + ", então nada foi oferecido para instalar por cima.");
            } else if (screen == Screen.HOME) {
                render();
            }
            return;
        }
        pendingUpdate = info;
        updateStatusText = "Nova versão " + info.versionName + " disponível.";
        if (manual) {
            showUpdatePopup(info);
        } else if (screen == Screen.HOME) {
            // Card aparece sem roubar o foco atual dos favoritos/categorias.
            render();
        }
    }

    private interface CheckStage {
        void onStage(String stage);
    }

    private OrbitLogic.UpdateInfo fetchUpdateInfo(CheckStage stage) throws Exception {
        if (!OrbitLogic.isAllowedUpdateMetadataUrl(OrbitLogic.UPDATE_VERSION_URL)) {
            throw new IllegalStateException("Fonte de atualização não permitida.");
        }
        stage.onStage("Conectando ao repositório oficial…");
        HttpURLConnection conn = (HttpURLConnection)
                new URL(OrbitLogic.UPDATE_VERSION_URL).openConnection();
        activeCheckConnection = conn;
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "OrbitLauncher/" + installedVersionName());
        try {
            int code = conn.getResponseCode();
            if (code == 404) {
                throw new IllegalStateException(
                        "Arquivo de versão ainda não publicado no repositório oficial.");
            }
            if (code < 200 || code >= 300) {
                throw new IllegalStateException(
                        "Servidor de atualização respondeu HTTP " + code + ".");
            }
            String finalUrl = conn.getURL().toString();
            if (!OrbitLogic.isAllowedUpdateMetadataUrl(finalUrl)) {
                throw new IllegalStateException("Fonte de atualização redirecionou para fora do oficial.");
            }
            stage.onStage("Lendo a versão anunciada…");
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                int total = 0;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > 65536) {
                        throw new IllegalStateException("Arquivo de versão grande demais.");
                    }
                    out.write(buffer, 0, read);
                }
                return OrbitLogic.parseUpdateInfo(
                        new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            conn.disconnect();
            if (activeCheckConnection == conn) activeCheckConnection = null;
        }
    }

    private String updateErrorMessage(Exception e) {
        String msg = e.getMessage();
        if (msg != null && !msg.trim().isEmpty()) {
            return "Não foi possível verificar agora: " + msg
                    + " Confira a internet do projetor e tente de novo.";
        }
        return "Não foi possível verificar agora. Confira a internet do projetor e tente de novo.";
    }

    private void showUpdateCheckingDialog(int generation) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text("Verificar atualização", 22, p.text, true));
        TextView msg = text("Versão instalada: " + installedVersionName()
                + "\nConectando ao repositório oficial…", 17, p.muted, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(620), -2);
        lp.topMargin = dp(12);
        col.addView(msg, lp);
        TextView elapsed = text("", 14, p.muted, false);
        col.addView(elapsed);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        updateCheckingDialog = dialog;
        updateCheckingMsg = msg;
        View cancel = dialogButton("Cancelar verificação", this::cancelUpdateCheck);
        col.addView(cancel);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> cancelUpdateCheck());
        showTracked(dialog);
        cancel.post(cancel::requestFocus);
        long startedAt = System.currentTimeMillis();
        Handler ticker = new Handler(Looper.getMainLooper());
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (generation != updateCheckGeneration || !dialog.isShowing()) return;
                long seconds = (System.currentTimeMillis() - startedAt) / 1000;
                if (seconds >= 2) {
                    elapsed.setText("Verificando há " + seconds + " s…");
                }
                ticker.postDelayed(this, 1000);
            }
        };
        ticker.postDelayed(tick, 1000);
    }

    private LinearLayout dialogColumn(Palette p) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(20));
        col.setBackgroundColor(p.card);
        return col;
    }

    /** Diálogo de etapa real de trabalho, sem barra inventada. */
    private final class ProgressDialog {
        final AlertDialog dialog;
        final TextView stageView;
        ProgressDialog(AlertDialog dialog, TextView stageView) {
            this.dialog = dialog;
            this.stageView = stageView;
        }
        void setStage(String stage) {
            runOnUiThread(() -> {
                if (dialog.isShowing()) stageView.setText(stage);
            });
        }
        void dismiss() {
            runOnUiThread(() -> {
                if (dialog.isShowing()) dialog.dismiss();
            });
        }
    }

    private ProgressDialog showProgressDialog(String title, String stage) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text(title, 22, p.text, true));
        TextView stageView = text(stage, 17, p.muted, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(620), -2);
        lp.topMargin = dp(12);
        col.addView(stageView, lp);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        showTracked(dialog);
        return new ProgressDialog(dialog, stageView);
    }

    private void showUpdateMessageDialog(String title, String message) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text(title, 22, p.text, true));
        TextView msg = text(message, 17, p.muted, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(620), -2);
        lp.topMargin = dp(12);
        col.addView(msg, lp);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        col.addView(dialogButton("Fechar", dialog::dismiss));
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        focusFirstIn(col);
    }

    private void showUpdatePopup(OrbitLogic.UpdateInfo info) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text("Atualização disponível", 24, p.text, true));
        TextView version = text("Você está na " + installedVersionName()
                + " → nova " + info.versionName, 17, p.muted, false);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(dp(660), -2);
        vlp.topMargin = dp(8);
        col.addView(version, vlp);

        TextView heading = text("O QUE MUDA", 14, p.accent, true);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(18);
        col.addView(heading, hlp);

        LinearLayout notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        if (info.notes.isEmpty()) {
            notes.addView(text("• Melhorias e correções desta versão.", 16, p.text, false));
        } else {
            for (String note : info.notes) {
                TextView item = text("• " + note, 16, p.text, false);
                item.setPadding(0, dp(4), 0, dp(4));
                notes.addView(item);
            }
        }
        ScrollView notesScroll = new ScrollView(this);
        notesScroll.setFocusable(false);
        notesScroll.addView(notes);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dp(660), dp(220));
        nlp.topMargin = dp(6);
        col.addView(notesScroll, nlp);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(660), dp(58));
        blp.topMargin = dp(16);
        col.addView(buttons, blp);

        TextView later = updateDialogButton("Agora não", false, () -> dialog.dismiss());
        buttons.addView(later, new LinearLayout.LayoutParams(0, -1, 1f));
        TextView now = updateDialogButton("Atualizar agora", true, () -> {
            dialog.dismiss();
            startUpdateInstallFlow(info);
        });
        LinearLayout.LayoutParams nowLp = new LinearLayout.LayoutParams(0, -1, 1f);
        nowLp.leftMargin = dp(12);
        buttons.addView(now, nowLp);

        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        now.post(now::requestFocus);
    }

    private TextView updateDialogButton(String label, boolean primary, Runnable action) {
        Palette p = palette();
        TextView t = text(label, 17, primary ? p.onAccent : p.text, true);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        makeFocusable(t, action, null);
        if (primary) {
            t.setTag("accent");
            t.setBackground(cardBg(p.accent, false));
            t.setOnFocusChangeListener((v, hasFocus) -> {
                GradientDrawable d = new GradientDrawable();
                d.setColor(p.accent);
                d.setCornerRadius(dp(14));
                if (hasFocus) d.setStroke(dp(3), Color.WHITE);
                v.setBackground(d);
                focusScale(v, hasFocus);
            });
        }
        return t;
    }

    private void startUpdateInstallFlow(OrbitLogic.UpdateInfo info) {
        if (downloadingUpdate) {
            toast("Já há um download de atualização em andamento.");
            return;
        }
        if (!getPackageManager().canRequestPackageInstalls()) {
            pendingInstallUpdate = info;
            showInstallPermissionDialog(info);
            return;
        }
        downloadUpdate(info);
    }

    private void showInstallPermissionDialog(OrbitLogic.UpdateInfo info) {
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text("Permitir instalar atualização", 22, p.text, true));
        TextView msg = text("Para baixar e instalar o Orbit " + info.versionName
                + " dentro do próprio launcher, o Android pede a concessão "
                + "“instalar aplicativos desconhecidos” para o Orbit. "
                + "Nada será baixado antes dessa permissão.", 17, p.muted, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(640), -2);
        lp.topMargin = dp(12);
        col.addView(msg, lp);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        col.addView(dialogButton("Abrir concessão de instalação", () -> {
            dialog.dismiss();
            reopenUpdateOnResume = true;
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                reopenUpdateOnResume = false;
                showUpdateMessageDialog("Concessão não abriu",
                        "Não foi possível abrir a tela de concessão neste aparelho. "
                                + "Procure em Ajustes › Apps › Orbit Launcher › "
                                + "Instalar aplicativos desconhecidos e tente de novo.");
            }
        }));
        col.addView(dialogButton("Agora não", () -> {
            pendingInstallUpdate = null;
            dialog.dismiss();
        }));
        dialog.setCanceledOnTouchOutside(true);
        showTracked(dialog);
        focusFirstIn(col);
    }

    private void continueUpdateAfterInstallPermission(OrbitLogic.UpdateInfo info) {
        if (getPackageManager().canRequestPackageInstalls()) {
            pendingInstallUpdate = null;
            downloadUpdate(info);
        } else {
            showUpdateMessageDialog("Permissão ainda não concedida",
                    "A atualização não foi baixada. Quando quiser, toque em "
                            + "Atualizar agora e conceda “instalar aplicativos "
                            + "desconhecidos” para o Orbit.");
        }
    }

    /** Botão cinza com linha laranja contornando a borda conforme o progresso. */
    private final class DownloadBorderView extends View {
        private int percent = 0;
        DownloadBorderView(Context context) {
            super(context);
            setFocusable(false);
        }
        void setPercent(int value) {
            percent = Math.max(0, Math.min(100, value));
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Palette p = palette();
            float stroke = dp(3);
            RectF rect = new RectF(stroke, stroke,
                    getWidth() - stroke, getHeight() - stroke);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(0xFF2A2A2A);
            fill.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(rect, dp(14), dp(14), fill);
            Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
            track.setColor(0xFF555555);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(stroke);
            canvas.drawRoundRect(rect, dp(14), dp(14), track);
            if (percent <= 0) return;
            Path path = new Path();
            path.addRoundRect(rect, dp(14), dp(14), Path.Direction.CW);
            PathMeasure measure = new PathMeasure(path, false);
            Path segment = new Path();
            measure.getSegment(0, measure.getLength() * percent / 100f, segment, true);
            Paint progress = new Paint(Paint.ANTI_ALIAS_FLAG);
            progress.setColor(p.accent);
            progress.setStyle(Paint.Style.STROKE);
            progress.setStrokeWidth(stroke);
            progress.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawPath(segment, progress);
        }
    }

    private void downloadUpdate(OrbitLogic.UpdateInfo info) {
        downloadingUpdate = true;
        cancelUpdateDownload.set(false);
        Palette p = palette();
        LinearLayout col = dialogColumn(p);
        col.addView(text("Baixando Orbit " + info.versionName, 22, p.text, true));
        TextView status = text("Preparando download…", 16, p.muted, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(640), -2);
        slp.topMargin = dp(12);
        col.addView(status, slp);

        FrameLayout progressBox = new FrameLayout(this);
        DownloadBorderView border = new DownloadBorderView(this);
        progressBox.addView(border, new FrameLayout.LayoutParams(-1, -1));
        TextView progressLabel = text("Baixando… 0%", 17, Color.WHITE, true);
        progressLabel.setGravity(Gravity.CENTER);
        progressLabel.setSingleLine(true);
        progressBox.addView(progressLabel, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(640), dp(58));
        plp.topMargin = dp(16);
        col.addView(progressBox, plp);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(col).create();
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        TextView cancel = updateDialogButton("Cancelar download", false, () -> {
            cancelUpdateDownload.set(true);
            HttpURLConnection conn = activeUpdateConnection;
            if (conn != null) conn.disconnect();
            status.setText("Cancelando…");
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(640), dp(58));
        clp.topMargin = dp(12);
        col.addView(cancel, clp);
        showTracked(dialog);
        cancel.post(cancel::requestFocus);

        io.execute(() -> {
            File downloaded = null;
            try {
                downloaded = downloadUpdateApk(info, new DownloadProgress() {
                    @Override public void onProgress(long done, long total) {
                        runOnUiThread(() -> {
                            int pct = OrbitLogic.downloadPercent(done, total);
                            border.setPercent(pct);
                            progressLabel.setText("Baixando… " + pct + "%");
                            status.setText(OrbitLogic.formatDownloadProgress(done, total));
                        });
                    }
                    @Override public void onStage(String stage) {
                        runOnUiThread(() -> {
                            progressLabel.setText(stage);
                            status.setText(stage);
                        });
                    }
                });
                File finalFile = downloaded;
                runOnUiThread(() -> {
                    downloadingUpdate = false;
                    activeUpdateConnection = null;
                    dialog.dismiss();
                    installDownloadedUpdate(info, finalFile);
                });
            } catch (Exception e) {
                if (downloaded != null && downloaded.exists()) downloaded.delete();
                boolean cancelled = cancelUpdateDownload.get();
                String message = cancelled
                        ? "Download cancelado. Nenhum arquivo parcial será instalado."
                        : updateErrorMessage(e);
                runOnUiThread(() -> {
                    downloadingUpdate = false;
                    activeUpdateConnection = null;
                    dialog.dismiss();
                    showUpdateMessageDialog(
                            cancelled ? "Download cancelado" : "Download não concluído",
                            message);
                });
            }
        });
    }

    private interface DownloadProgress {
        void onProgress(long downloaded, long total);
        default void onStage(String stage) {}
    }

    private File downloadUpdateApk(OrbitLogic.UpdateInfo info,
                                   DownloadProgress progress) throws Exception {
        if (!OrbitLogic.isAllowedUpdateApkUrl(info.apkUrl)) {
            throw new IllegalStateException("URL de atualização fora do repositório oficial.");
        }
        File dir = new File(getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Não foi possível preparar a pasta de atualização.");
        }
        File[] old = dir.listFiles();
        if (old != null) {
            for (File file : old) file.delete();
        }

        HttpURLConnection conn = (HttpURLConnection) new URL(info.apkUrl).openConnection();
        activeUpdateConnection = conn;
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("Accept", "application/vnd.android.package-archive");
        conn.setRequestProperty("User-Agent", "OrbitLauncher/" + installedVersionName());
        File partial = new File(dir, "OrbitLauncher-" + info.versionCode + ".apk.part");
        File target = new File(dir, "OrbitLauncher-" + info.versionCode + ".apk");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("Servidor respondeu HTTP " + code
                        + " ao baixar a atualização.");
            }
            String finalHost = conn.getURL().getHost();
            // GitHub redireciona o asset para o armazenamento dele; qualquer
            // outro destino é recusado antes de gravar o arquivo.
            if (!"github.com".equalsIgnoreCase(finalHost)
                    && !"raw.githubusercontent.com".equalsIgnoreCase(finalHost)
                    && !"objects.githubusercontent.com".equalsIgnoreCase(finalHost)
                    && !"release-assets.githubusercontent.com".equalsIgnoreCase(finalHost)) {
                throw new IllegalStateException(
                        "Download redirecionou para fora do GitHub oficial.");
            }
            long total = conn.getContentLengthLong();
            long available = new StatFs(dir.getAbsolutePath()).getAvailableBytes();
            long needed = total > 0 ? total + 2L * 1024 * 1024 : 10L * 1024 * 1024;
            if (available < needed) {
                throw new IllegalStateException("Espaço livre insuficiente para baixar "
                        + "a atualização (" + OrbitLogic.formatMb(available)
                        + " livres). Libere espaço e tente de novo.");
            }
            long downloaded = 0;
            long lastReport = 0;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(partial)) {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (cancelUpdateDownload.get()) {
                        throw new IllegalStateException("Download cancelado.");
                    }
                    out.write(buffer, 0, read);
                    downloaded += read;
                    if (downloaded - lastReport >= 65536 || downloaded == total) {
                        lastReport = downloaded;
                        progress.onProgress(downloaded, total);
                    }
                }
                out.flush();
            }
            if (cancelUpdateDownload.get()) {
                throw new IllegalStateException("Download cancelado.");
            }
            if (downloaded <= 0 || !partial.isFile() || partial.length() <= 0) {
                throw new IllegalStateException("Arquivo baixado vazio.");
            }
            if (total > 0 && downloaded != total) {
                throw new IllegalStateException("Download incompleto: "
                        + OrbitLogic.formatDownloadProgress(downloaded, total) + ".");
            }
            progress.onStage("Conferindo o arquivo…");
            validateDownloadedApk(partial, info);
            if (target.exists()) target.delete();
            if (!partial.renameTo(target)) {
                throw new IllegalStateException("Não foi possível finalizar o arquivo baixado.");
            }
            progress.onProgress(downloaded, total > 0 ? total : downloaded);
            return target;
        } catch (Exception e) {
            if (partial.exists()) partial.delete();
            if (target.exists()) target.delete();
            throw e;
        } finally {
            conn.disconnect();
            activeUpdateConnection = null;
        }
    }

    private void validateDownloadedApk(File apk, OrbitLogic.UpdateInfo info) {
        PackageInfo archive = getPackageManager()
                .getPackageArchiveInfo(apk.getAbsolutePath(), 0);
        if (archive == null) {
            throw new IllegalStateException("Arquivo baixado não é um APK válido.");
        }
        if (!getPackageName().equals(archive.packageName)) {
            throw new IllegalStateException("APK baixado é de outro aplicativo ("
                    + archive.packageName + "); instalação cancelada.");
        }
        long archiveCode = Build.VERSION.SDK_INT >= 28
                ? archive.getLongVersionCode() : archive.versionCode;
        if (archiveCode != info.versionCode) {
            throw new IllegalStateException("APK baixado é a versão de código "
                    + archiveCode + ", diferente da anunciada " + info.versionCode
                    + "; instalação cancelada.");
        }
        if (!OrbitLogic.shouldOfferUpdate(installedVersionCode(), archiveCode)) {
            throw new IllegalStateException(
                    "APK baixado não é mais novo que o instalado; instalação cancelada.");
        }
    }

    private void installDownloadedUpdate(OrbitLogic.UpdateInfo info, File apk) {
        try {
            validateDownloadedApk(apk, info);
        } catch (Exception e) {
            apk.delete();
            showUpdateMessageDialog("Atualização recusada", updateErrorMessage(e));
            return;
        }
        Uri uri = new Uri.Builder()
                .scheme("content")
                .authority(getPackageName() + ".fileprovider")
                .appendPath(apk.getName())
                .build();
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            grantUriPermission("com.android.packageinstaller", uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
            // A flag da intent continua concedendo leitura ao instalador escolhido.
        }
        try {
            startActivity(intent);
            toast("Abrindo o instalador do Orbit " + info.versionName + "…");
        } catch (Exception e) {
            showUpdateMessageDialog("Instalador não abriu",
                    "O APK foi baixado e conferido, mas o instalador do Android "
                            + "não respondeu neste aparelho. Tente verificar a "
                            + "atualização de novo.");
        }
    }

    private void applyBrightness() {
        float value = prefs.getFloat("brightness", 1f);
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        attrs.screenBrightness = Math.max(0.1f, Math.min(1f, value));
        getWindow().setAttributes(attrs);
    }

    // ---------- ações externas honestas ----------

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void launchApp(AppEntry app) {
        PackageManager pm = getPackageManager();
        Intent intent = pm.getLeanbackLaunchIntentForPackage(app.pkg);
        if (intent == null) intent = pm.getLaunchIntentForPackage(app.pkg);
        if (intent == null && app.activity != null) {
            intent = new Intent(Intent.ACTION_MAIN)
                    .setComponent(new ComponentName(app.pkg, app.activity));
        }
        if (intent == null) {
            toast("Não foi possível abrir " + app.label + ".");
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            recordRecentUse(app.pkg);
        } catch (Exception e) {
            toast("Não foi possível abrir " + app.label + ".");
        }
    }

    private void openNativeLauncher() {
        Intent explicit = new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(NATIVE_PKG, NATIVE_PKG + ".MainActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(explicit);
            return;
        } catch (Exception ignored) {}
        Intent launch = getPackageManager().getLaunchIntentForPackage(NATIVE_PKG);
        if (launch != null) {
            try {
                startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception ignored) {}
        }
        toast("Launcher nativo do projetor não respondeu. Abrindo Ajustes do Android.");
        openAndroidSettings();
    }

    private void openAndroidSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        } catch (Exception e) {
            toast("Ajustes do Android não responderam neste aparelho.");
        }
    }

    private void openWifi() {
        try {
            startActivity(new Intent(Settings.Panel.ACTION_WIFI));
            return;
        } catch (Exception ignored) {}
        try {
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        } catch (Exception e) {
            toast("Ajustes de Wi-Fi não responderam neste aparelho.");
        }
    }

    /** Gerenciador real do aparelho (FileManager do firmware incluído). */
    private AppEntry findFileManagerApp() {
        AppEntry fallback = null;
        for (AppEntry app : visibleApps()) {
            if (!OrbitLogic.isFileManagerApp(app.label, app.pkg)) continue;
            String norm = OrbitLogic.normalize(app.label) + OrbitLogic.normalize(app.pkg);
            if (norm.contains("filemanager") || norm.contains("fileexplorer")
                    || norm.contains("cxfile")) {
                return app;
            }
            if (fallback == null) fallback = app;
        }
        return fallback;
    }

    /** Tenta abrir; só conta como aberto se houver activity e não lançar. */
    private boolean tryStart(Intent intent) {
        try {
            if (getPackageManager().resolveActivity(intent, 0) == null) return false;
            startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void openBluetoothSettings() {
        if (tryStart(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))) return;
        // Firmware sem a tela padrão: procura tela de Bluetooth do fabricante
        // entre as activities de configurações exportadas.
        try {
            Intent probe = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : getPackageManager().queryIntentActivities(probe, 0)) {
                if (ri.activityInfo == null) continue;
                String hay = OrbitLogic.normalize(ri.activityInfo.packageName)
                        + OrbitLogic.normalize(ri.activityInfo.name);
                if (hay.contains("bluetooth")) {
                    Intent direct = new Intent(Intent.ACTION_MAIN)
                            .setComponent(new ComponentName(
                                    ri.activityInfo.packageName, ri.activityInfo.name))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (tryStart(direct)) return;
                }
            }
        } catch (Exception ignored) {}
        toast("A tela de Bluetooth não respondeu; abrindo os Ajustes do Android.");
        openAndroidSettings();
    }

    private void openFileManager(AppEntry cx) {
        AppEntry manager = cx != null ? cx : findFileManagerApp();
        if (manager != null) {
            launchApp(manager);
            return;
        }
        toast("Nenhum gerenciador de arquivos encontrado. Abrindo documentos do sistema.");
        openDocuments();
    }

    private void openDocuments() {
        Intent openDoc = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        if (tryStart(openDoc)) return;
        Intent getContent = new Intent(Intent.ACTION_GET_CONTENT)
                .setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        if (tryStart(getContent)) return;
        AppEntry manager = findFileManagerApp();
        if (manager != null) {
            toast("Documentos do sistema não responderam; abrindo "
                    + manager.label + ".");
            launchApp(manager);
            return;
        }
        toast("Documentos do sistema não responderam. Abrindo armazenamento nos Ajustes.");
        openStorageSettings();
    }

    private void openStorageSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
        } catch (Exception e) {
            openAndroidSettings();
        }
    }
}

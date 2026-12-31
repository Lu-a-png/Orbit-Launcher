package br.com.orbitlauncher.app;

import java.net.URI;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lógica pura (testável) de normalização, favoritos, foco, memória e brilho. */
public final class OrbitLogic {
    private OrbitLogic() {}

    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        return n;
    }

    public static boolean matchesAny(String label, String pkg, String... needles) {
        String hay = normalize(label) + "|" + normalize(pkg);
        for (String needle : needles) {
            if (hay.contains(normalize(needle))) return true;
        }
        return false;
    }

    /** Move item da lista; retorna nova lista, sem mutar a original. */
    public static List<String> move(List<String> list, int from, int to) {
        List<String> copy = new ArrayList<>(list);
        if (from < 0 || from >= copy.size() || to < 0 || to >= copy.size()) return copy;
        String item = copy.remove(from);
        copy.add(to, item);
        return copy;
    }

    public static List<String> toggle(List<String> list, String value) {
        List<String> copy = new ArrayList<>(list);
        if (copy.contains(value)) copy.remove(value);
        else copy.add(value);
        return copy;
    }

    /**
     * A categoria acompanha o foco: focar/hover numa aba diferente troca o
     * conteúdo sem segundo clique. Durante a restauração programática do foco
     * (após renderizar) não troca de novo, para não entrar em loop.
     */
    public static boolean shouldSwitchCategory(String current, String target,
                                               boolean restoringFocus) {
        if (restoringFocus || target == null) return false;
        return !target.equals(current);
    }

    /** Megabytes (MiB) arredondados, nunca negativos. */
    public static long toMb(long bytes) {
        if (bytes <= 0) return 0;
        return Math.round(bytes / 1048576.0);
    }

    public static String formatMb(long bytes) {
        return toMb(bytes) + " MB";
    }

    /**
     * Resultado honesto da liberação de memória, a partir da medição real
     * antes/depois. Não promete limpeza total: o Android pode reiniciar apps
     * e a memória disponível oscila sozinha.
     */
    public static String memoryResultMessage(long beforeBytes, long afterBytes,
                                             long totalBytes, int requestedCount) {
        long before = toMb(beforeBytes);
        long after = toMb(afterBytes);
        long total = toMb(totalBytes);
        long delta = after - before;
        StringBuilder sb = new StringBuilder();
        sb.append(before).append(" MB → ").append(after)
          .append(" MB disponíveis de ").append(total).append(" MB. ");
        if (delta >= 5) {
            sb.append("Liberou cerca de ").append(delta).append(" MB.");
        } else if (delta <= -5) {
            sb.append("A memória disponível caiu ").append(-delta)
              .append(" MB durante a medição; o Android pode ter reiniciado algo em segundo plano.");
        } else {
            sb.append("Quase nada foi liberado agora; pode não haver processo em segundo plano para encerrar.");
        }
        if (requestedCount > 0) {
            sb.append(" Encerramento pedido para ").append(requestedCount)
              .append(requestedCount == 1 ? " app" : " apps")
              .append(" em segundo plano (o Android decide o que realmente fecha).");
        } else {
            sb.append(" Nenhum app do usuário em segundo plano foi encontrado para encerrar.");
        }
        return sb.toString();
    }

    /**
     * Só apps do usuário lançáveis entram no pedido de encerramento em
     * segundo plano. Orbit, launcher nativo, sistema e pacotes críticos do
     * Android ficam fora. flags são ApplicationInfo.flags (FLAG_SYSTEM=1,
     * FLAG_UPDATED_SYSTEM_APP=128).
     */
    public static boolean isMemoryKillCandidate(String pkg, String ownPkg,
                                                String nativePkg, int appInfoFlags) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (pkg.equals(ownPkg) || pkg.equals(nativePkg)) return false;
        if ((appInfoFlags & 1) != 0) return false;   // FLAG_SYSTEM
        if ((appInfoFlags & 128) != 0) return false; // FLAG_UPDATED_SYSTEM_APP
        if (pkg.equals("android") || pkg.startsWith("com.android.")) return false;
        if (pkg.startsWith("com.google.android.gms")
                || pkg.startsWith("com.google.android.gsf")) return false;
        return true;
    }

    // ---------- brilho do sistema (camada 2) ----------

    /** Piso conservador: nunca escrever 0, que pode apagar a imagem. */
    public static final int SYSTEM_BRIGHTNESS_FLOOR = 10;
    public static final int SYSTEM_BRIGHTNESS_MAX = 255;

    public static int clampSystemBrightness(int value) {
        return Math.max(SYSTEM_BRIGHTNESS_FLOOR,
                Math.min(SYSTEM_BRIGHTNESS_MAX, value));
    }

    /** Percentual do slider (0-100) para valor do sistema, respeitando o piso. */
    public static int percentToSystemBrightness(int percent) {
        int pct = Math.max(0, Math.min(100, percent));
        return clampSystemBrightness(Math.round(pct * SYSTEM_BRIGHTNESS_MAX / 100f));
    }

    /** Valor real do sistema para percentual exibido. */
    public static int systemBrightnessToPercent(int value) {
        int v = Math.max(0, Math.min(SYSTEM_BRIGHTNESS_MAX, value));
        return Math.round(v * 100f / SYSTEM_BRIGHTNESS_MAX);
    }

    /**
     * Trava da primeira vez: sem confiança registrada, a primeira escrita
     * precisa de confirmação visual com reversão automática.
     */
    public static boolean needsBrightnessTrust(boolean trusted) {
        return !trusted;
    }

    /** Só confirmação explícita mantém; timeout ou Voltar revertem. */
    public static boolean keepBrightnessAfterTrust(boolean confirmedExplicitly) {
        return confirmedExplicitly;
    }

    // ---------- tela do fabricante (camada 1) ----------

    private static final String[] VENDOR_PACKAGE_HINTS = {
            "hx", "projector", "softwinner", "allwinner", "jixin", "droidlogic",
            "rockchip", "amlogic", "xgimi", "fengmi", "wanbo", "vendor"};
    private static final String[] STRONG_BRIGHTNESS_HINTS = {
            "brightness", "brilho"};
    private static final String[] PICTURE_HINTS = {
            "picture", "image", "imagem", "pqsetting", "pq"};

    /**
     * Pontua uma activity candidata a tela de brilho/imagem do fabricante.
     * Retorna -1 se inelegível. Só entra activity exportada, habilitada e de
     * app de sistema, com termo forte de brilho no nome/rótulo, ou termo de
     * imagem em pacote que pareça do fabricante/projetor. Isso evita abrir
     * tela genérica errada só porque o nome contém "image".
     */
    public static int vendorScreenScore(String pkg, String activity, String label,
                                        boolean isSystemApp, boolean exported,
                                        boolean enabled) {
        if (pkg == null || activity == null || !isSystemApp || !exported || !enabled) {
            return -1;
        }
        String pkgN = normalize(pkg);
        String actN = normalize(activity);
        String labelN = normalize(label);
        boolean vendorPkg = false;
        for (String hint : VENDOR_PACKAGE_HINTS) {
            if (pkgN.contains(hint)) { vendorPkg = true; break; }
        }
        boolean strong = (label != null && label.contains("亮度"));
        for (String hint : STRONG_BRIGHTNESS_HINTS) {
            if (actN.contains(hint) || labelN.contains(hint)) strong = true;
        }
        boolean picture = false;
        for (String hint : PICTURE_HINTS) {
            if (actN.contains(hint) || labelN.contains(hint)) picture = true;
        }
        if (!strong && !(picture && vendorPkg)) return -1;
        int score = strong ? 100 : 50;
        if (vendorPkg) score += 40;
        if (pkgN.contains("projector") || pkgN.contains("hx")) score += 20;
        if (labelN.contains("brightness") || labelN.contains("brilho")) score += 10;
        return score;
    }

    /** Ordem de reserva da camada 1, do melhor para o último recurso. */
    public static String brightnessFallback(boolean hasVendorScreen,
                                            boolean hasNativeLauncher,
                                            boolean hasDisplaySettings) {
        if (hasVendorScreen) return "vendor";
        if (hasNativeLauncher) return "native";
        if (hasDisplaySettings) return "display";
        return "settings";
    }

    // ---------- atualizador interno ----------

    public static final String UPDATE_VERSION_URL =
            "https://raw.githubusercontent.com/Lu-a-png/Orbit-Launcher/main/versao.json";
    public static final long UPDATE_AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L;

    /** Dados públicos de uma versão anunciada no versao.json. */
    public static final class UpdateInfo {
        public final String versionName;
        public final long versionCode;
        public final String apkUrl;
        public final List<String> notes;

        public UpdateInfo(String versionName, long versionCode, String apkUrl,
                          List<String> notes) {
            this.versionName = versionName == null ? "" : versionName.trim();
            this.versionCode = versionCode;
            this.apkUrl = apkUrl == null ? "" : apkUrl.trim();
            this.notes = notes == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(notes));
        }
    }

    /**
     * Parser pequeno e defensivo do versao.json oficial:
     * {"version_name":"0.1.4","version_code":5,"apk_url":"https://...",
     *  "notas":["item 1","item 2"]}
     * Aliases aceitos: versao/versionName, versionCode e apk. Não usa
     * org.json para a lógica continuar testável fora do Android.
     */
    public static UpdateInfo parseUpdateInfo(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Arquivo de versão vazio.");
        }
        String versionName = firstJsonString(json,
                "version_name", "versionName", "versao");
        Long versionCode = firstJsonLong(json, "version_code", "versionCode");
        String apkUrl = firstJsonString(json, "apk_url", "apk");
        if (versionName == null || versionName.trim().isEmpty()) {
            throw new IllegalArgumentException("Arquivo de versão sem version_name.");
        }
        if (versionCode == null || versionCode <= 0) {
            throw new IllegalArgumentException("Arquivo de versão sem version_code válido.");
        }
        if (apkUrl == null || apkUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("Arquivo de versão sem apk_url.");
        }
        if (!isAllowedUpdateApkUrl(apkUrl)) {
            throw new IllegalArgumentException(
                    "URL de atualização fora do repositório oficial do Orbit.");
        }
        return new UpdateInfo(versionName, versionCode, apkUrl, parseJsonStringArray(json, "notas"));
    }

    private static String firstJsonString(String json, String... keys) {
        for (String key : keys) {
            Pattern p = Pattern.compile(
                    "\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
            Matcher m = p.matcher(json);
            if (m.find()) return unescapeJson(m.group(1));
        }
        return null;
    }

    private static Long firstJsonLong(String json, String... keys) {
        for (String key : keys) {
            Pattern p = Pattern.compile(
                    "\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+)");
            Matcher m = p.matcher(json);
            if (m.find()) {
                try {
                    return Long.parseLong(m.group(1));
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
            // Alguns arquivos antigos trazem o código como texto.
            String asText = firstJsonString(json, key);
            if (asText != null) {
                try {
                    return Long.parseLong(asText.trim());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static List<String> parseJsonStringArray(String json, String key) {
        List<String> out = new ArrayList<>();
        Pattern arrayPattern = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*\\[(.*?)]",
                Pattern.DOTALL);
        Matcher arrayMatcher = arrayPattern.matcher(json);
        if (!arrayMatcher.find()) return out;
        Matcher itemMatcher = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"")
                .matcher(arrayMatcher.group(1));
        while (itemMatcher.find() && out.size() < 20) {
            String item = unescapeJson(itemMatcher.group(1)).trim();
            if (!item.isEmpty()) out.add(item);
        }
        return out;
    }

    private static String unescapeJson(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                out.append(c);
                continue;
            }
            char next = s.charAt(++i);
            switch (next) {
                case 'n': out.append('\n'); break;
                case 'r': out.append('\r'); break;
                case 't': out.append('\t'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (NumberFormatException e) {
                            out.append('u');
                        }
                    } else {
                        out.append('u');
                    }
                    break;
                default: out.append(next); break;
            }
        }
        return out.toString();
    }

    /**
     * Só HTTPS do próprio repositório: raw.githubusercontent.com para o
     * versao.json e github.com/.../releases/download/... para o APK.
     * Redirect de download do GitHub é tratado no cliente HTTP, que também
     * confere o host final antes de gravar o arquivo.
     */
    public static boolean isAllowedUpdateApkUrl(String rawUrl) {
        if (rawUrl == null) return false;
        try {
            URI uri = new URI(rawUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            String path = uri.getPath();
            if (host == null || path == null) return false;
            if ("github.com".equalsIgnoreCase(host)) {
                return path.startsWith("/Lu-a-png/Orbit-Launcher/releases/download/")
                        && path.endsWith("/OrbitLauncher.apk");
            }
            if ("raw.githubusercontent.com".equalsIgnoreCase(host)) {
                return path.startsWith("/Lu-a-png/Orbit-Launcher/")
                        && path.endsWith("/OrbitLauncher.apk");
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isAllowedUpdateMetadataUrl(String rawUrl) {
        return UPDATE_VERSION_URL.equals(rawUrl == null ? null : rawUrl.trim());
    }

    /** Igual ou menor nunca oferece; só versão maior oferece. */
    public static boolean shouldOfferUpdate(long installedVersionCode,
                                            long announcedVersionCode) {
        return announcedVersionCode > installedVersionCode;
    }

    /** Card só para versão maior e ainda não dispensada pelo usuário. */
    public static boolean shouldShowUpdateCard(long installedVersionCode,
                                               long announcedVersionCode,
                                               long dismissedVersionCode) {
        return shouldOfferUpdate(installedVersionCode, announcedVersionCode)
                && announcedVersionCode != dismissedVersionCode;
    }

    public static boolean isAutoUpdateCheckDue(long lastCheckMs, long nowMs) {
        if (lastCheckMs <= 0) return true;
        if (nowMs < lastCheckMs) return true; // relógio voltou: não travar para sempre
        return nowMs - lastCheckMs >= UPDATE_AUTO_CHECK_INTERVAL_MS;
    }

    public static int downloadPercent(long downloadedBytes, long totalBytes) {
        if (downloadedBytes <= 0 || totalBytes <= 0) return 0;
        long pct = Math.round(downloadedBytes * 100.0 / totalBytes);
        return (int) Math.max(0, Math.min(100, pct));
    }

    public static String formatDownloadProgress(long downloadedBytes, long totalBytes) {
        if (totalBytes > 0) {
            return downloadPercent(downloadedBytes, totalBytes) + "% · "
                    + formatMb(downloadedBytes) + " de " + formatMb(totalBytes);
        }
        return formatMb(downloadedBytes) + " baixados";
    }

    // ---------- 0.1.4: ocultos, recentes, novos, categorias, backup ----------

    public static final long NEW_APP_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L;
    public static final int RECENT_LIMIT = 12;

    /** App novo de verdade: instalado nos últimos 7 dias pelo firstInstallTime. */
    public static boolean isNewApp(long firstInstallTimeMs, long nowMs) {
        if (firstInstallTimeMs <= 0 || nowMs < firstInstallTimeMs) return false;
        return nowMs - firstInstallTimeMs <= NEW_APP_WINDOW_MS;
    }

    /**
     * Recentes ordenados do uso mais novo para o mais antigo, só com apps
     * que ainda existem e não estão ocultos, até o limite.
     */
    public static List<String> recentPkgs(Map<String, Long> lastUseByPkg,
                                          Collection<String> existingPkgs,
                                          Collection<String> hiddenPkgs,
                                          int limit) {
        List<String> out = new ArrayList<>();
        if (lastUseByPkg == null || existingPkgs == null || limit <= 0) return out;
        Set<String> existing = new HashSet<>(existingPkgs);
        Set<String> hidden = hiddenPkgs == null
                ? Collections.<String>emptySet() : new HashSet<>(hiddenPkgs);
        List<Map.Entry<String, Long>> entries = new ArrayList<>(lastUseByPkg.entrySet());
        entries.sort((a, b) -> {
            long av = a.getValue() == null ? 0 : a.getValue();
            long bv = b.getValue() == null ? 0 : b.getValue();
            int byTime = Long.compare(bv, av);
            return byTime != 0 ? byTime : a.getKey().compareTo(b.getKey());
        });
        for (Map.Entry<String, Long> e : entries) {
            if (out.size() >= limit) break;
            if (e.getValue() == null || e.getValue() <= 0) continue;
            if (!existing.contains(e.getKey()) || hidden.contains(e.getKey())) continue;
            if (!out.contains(e.getKey())) out.add(e.getKey());
        }
        return out;
    }

    /** Filtra ocultos preservando a ordem original. */
    public static List<String> visiblePkgs(List<String> pkgs, Collection<String> hiddenPkgs) {
        List<String> out = new ArrayList<>();
        if (pkgs == null) return out;
        Set<String> hidden = hiddenPkgs == null
                ? Collections.<String>emptySet() : new HashSet<>(hiddenPkgs);
        for (String pkg : pkgs) {
            if (pkg != null && !hidden.contains(pkg) && !out.contains(pkg)) out.add(pkg);
        }
        return out;
    }

    private static final String[] RESERVED_CATEGORY_NAMES = {
            "inicio", "videos", "musica", "apps", "arquivos", "recentes",
            "novos", "personalizar", "rapido", "entradas", "projetor"};

    /**
     * Nome de categoria válido: 1 a 24 caracteres, sem separadores do formato
     * de armazenamento, sem repetir nome existente nem nome de aba fixa.
     * Retorna o nome limpo ou null se inválido.
     */
    public static String validCategoryName(String rawName, Collection<String> existingNames) {
        if (rawName == null) return null;
        String name = rawName.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 24) return null;
        if (name.contains("|") || name.contains(",") || name.contains("[")
                || name.contains("]") || name.contains("\"") || name.contains("\\")) {
            return null;
        }
        String normalized = normalize(name);
        if (normalized.isEmpty()) return null;
        for (String reserved : RESERVED_CATEGORY_NAMES) {
            if (reserved.equals(normalized)) return null;
        }
        if (existingNames != null) {
            for (String existing : existingNames) {
                if (existing != null && normalize(existing).equals(normalized)) return null;
            }
        }
        return name;
    }

    /** Tamanho de bloco: 0 pequeno, 1 médio, 2 grande. Fora disso, médio. */
    public static int clampBlockSize(int value) {
        return Math.max(0, Math.min(2, value));
    }

    public static int gridColumnsForBlockSize(int blockSize) {
        switch (clampBlockSize(blockSize)) {
            case 0: return 8;
            case 2: return 5;
            default: return 6;
        }
    }

    public static String blockSizeName(int blockSize) {
        switch (clampBlockSize(blockSize)) {
            case 0: return "pequeno";
            case 2: return "grande";
            default: return "médio";
        }
    }

    /** Opções do protetor de tela, em minutos; 0 = desligado. */
    public static int clampScreensaverMinutes(int minutes) {
        return (minutes == 2 || minutes == 5 || minutes == 10) ? minutes : 0;
    }

    public static boolean screensaverDue(long lastInteractionMs, long nowMs,
                                         int minutes, boolean blocked) {
        int mins = clampScreensaverMinutes(minutes);
        if (mins == 0 || blocked || lastInteractionMs <= 0) return false;
        if (nowMs < lastInteractionMs) return false;
        return nowMs - lastInteractionMs >= mins * 60L * 1000L;
    }

    /** Nome do arquivo de cache do ícone; muda quando o app atualiza. */
    public static String iconCacheFileName(String pkg, long versionCode, long lastUpdateMs) {
        String safe = pkg == null ? "app" : pkg.replaceAll("[^A-Za-z0-9._-]", "_");
        return safe + "_" + versionCode + "_" + lastUpdateMs + ".png";
    }

    /** Configurações exportáveis do Orbit (backup JSON). */
    public static final class BackupData {
        public final List<String> favorites;
        public final List<String> hidden;
        public final int palette;
        public final boolean showBg;
        public final boolean showStatus;
        public final int blockSize;
        public final int screensaverMinutes;
        /** Cada item: "Nome|pkg1,pkg2" (categoria e seus apps). */
        public final List<String> categories;

        public BackupData(List<String> favorites, List<String> hidden, int palette,
                          boolean showBg, boolean showStatus, int blockSize,
                          int screensaverMinutes, List<String> categories) {
            this.favorites = favorites == null ? new ArrayList<>() : new ArrayList<>(favorites);
            this.hidden = hidden == null ? new ArrayList<>() : new ArrayList<>(hidden);
            this.palette = palette;
            this.showBg = showBg;
            this.showStatus = showStatus;
            this.blockSize = blockSize;
            this.screensaverMinutes = screensaverMinutes;
            this.categories = categories == null ? new ArrayList<>() : new ArrayList<>(categories);
        }
    }

    private static String escapeJson(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        return out.toString();
    }

    private static String jsonStringArray(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(escapeJson(items.get(i))).append('"');
        }
        return sb.append(']').toString();
    }

    public static String serializeBackup(BackupData data) {
        if (data == null) throw new IllegalArgumentException("Nada para exportar.");
        return "{\"orbit_backup\":1"
                + ",\"favorites\":" + jsonStringArray(data.favorites)
                + ",\"hidden\":" + jsonStringArray(data.hidden)
                + ",\"palette\":" + data.palette
                + ",\"show_bg\":" + data.showBg
                + ",\"show_status\":" + data.showStatus
                + ",\"block_size\":" + clampBlockSize(data.blockSize)
                + ",\"screensaver_minutes\":" + clampScreensaverMinutes(data.screensaverMinutes)
                + ",\"categories\":" + jsonStringArray(data.categories)
                + "}";
    }

    private static boolean jsonBoolean(String json, String key, boolean fallback) {
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*(true|false)").matcher(json);
        return m.find() ? Boolean.parseBoolean(m.group(1)) : fallback;
    }

    private static List<String> cleanPkgList(List<String> raw, int max) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String pkg : raw) {
            if (pkg == null) continue;
            String clean = pkg.trim();
            if (clean.isEmpty() || clean.contains(",") || clean.contains("|")
                    || clean.contains(" ") || clean.contains("\"")) {
                throw new IllegalArgumentException("Arquivo de backup com pacote inválido.");
            }
            if (!out.contains(clean)) out.add(clean);
            if (out.size() > max) {
                throw new IllegalArgumentException("Arquivo de backup grande demais.");
            }
        }
        return out;
    }

    /**
     * Lê e valida o backup inteiro antes de aplicar qualquer coisa: arquivo
     * inválido lança IllegalArgumentException em português e nada muda.
     */
    public static BackupData parseBackup(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Arquivo de backup vazio.");
        }
        if (json.length() > 262144) {
            throw new IllegalArgumentException("Arquivo de backup grande demais.");
        }
        Long marker = firstJsonLong(json, "orbit_backup");
        if (marker == null || marker != 1L) {
            throw new IllegalArgumentException(
                    "Este arquivo não é um backup do Orbit Launcher.");
        }
        List<String> favorites = cleanPkgList(parseJsonStringArray(json, "favorites"), MAX_FAVORITES);
        List<String> hidden = cleanPkgList(parseJsonStringArray(json, "hidden"), 500);
        Long palette = firstJsonLong(json, "palette");
        if (palette == null || palette < 0 || palette > 3) {
            throw new IllegalArgumentException("Arquivo de backup com paleta inválida.");
        }
        Long blockSize = firstJsonLong(json, "block_size");
        if (blockSize == null || blockSize < 0 || blockSize > 2) {
            throw new IllegalArgumentException(
                    "Arquivo de backup com tamanho de bloco inválido.");
        }
        Long screensaver = firstJsonLong(json, "screensaver_minutes");
        if (screensaver == null
                || clampScreensaverMinutes(screensaver.intValue()) != screensaver.intValue()) {
            throw new IllegalArgumentException(
                    "Arquivo de backup com protetor de tela inválido.");
        }
        List<String> rawCategories = parseJsonStringArray(json, "categories");
        if (rawCategories.size() > 30) {
            throw new IllegalArgumentException("Arquivo de backup com categorias demais.");
        }
        List<String> categories = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String raw : rawCategories) {
            int sep = raw == null ? -1 : raw.indexOf('|');
            if (sep <= 0) {
                throw new IllegalArgumentException(
                        "Arquivo de backup com categoria inválida.");
            }
            String name = validCategoryName(raw.substring(0, sep), names);
            if (name == null) {
                throw new IllegalArgumentException(
                        "Arquivo de backup com categoria inválida ou repetida.");
            }
            String rest = raw.substring(sep + 1).trim();
            List<String> pkgs = new ArrayList<>();
            if (!rest.isEmpty()) {
                for (String pkg : rest.split(",")) pkgs.add(pkg);
            }
            pkgs = cleanPkgList(pkgs, 500);
            names.add(name);
            categories.add(name + "|" + String.join(",", pkgs));
        }
        return new BackupData(favorites, hidden, palette.intValue(),
                jsonBoolean(json, "show_bg", true),
                jsonBoolean(json, "show_status", true),
                blockSize.intValue(), screensaver.intValue(), categories);
    }

    /** Mapa categoria -> pacotes a partir da lista "Nome|pkg1,pkg2". */
    public static Map<String, List<String>> categoryMap(List<String> categories) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (categories == null) return out;
        for (String raw : categories) {
            if (raw == null) continue;
            int sep = raw.indexOf('|');
            if (sep <= 0) continue;
            String name = raw.substring(0, sep).trim();
            List<String> pkgs = new ArrayList<>();
            String rest = raw.substring(sep + 1).trim();
            if (!rest.isEmpty()) {
                for (String pkg : rest.split(",")) {
                    String clean = pkg.trim();
                    if (!clean.isEmpty() && !pkgs.contains(clean)) pkgs.add(clean);
                }
            }
            out.put(name, pkgs);
        }
        return out;
    }

    public static List<String> categoryList(Map<String, List<String>> map) {
        List<String> out = new ArrayList<>();
        if (map == null) return out;
        for (Map.Entry<String, List<String>> e : map.entrySet()) {
            out.add(e.getKey() + "|" + String.join(",", e.getValue()));
        }
        return out;
    }

    // ---------- 0.1.5: classificação de apps e favoritos ----------

    /** Teto de favoritos do início; adicionar nunca remove outro. */
    public static final int MAX_FAVORITES = 8;

    /**
     * Adiciona favorito sem remover ninguém: já presente devolve igual;
     * no teto devolve null para a tela avisar em português.
     */
    public static List<String> addFavorite(List<String> current, String pkg) {
        List<String> copy = current == null ? new ArrayList<>() : new ArrayList<>(current);
        if (pkg == null || pkg.isEmpty() || copy.contains(pkg)) return copy;
        if (copy.size() >= MAX_FAVORITES) return null;
        copy.add(pkg);
        return copy;
    }

    // Valores de ApplicationInfo.category (API 26+), repetidos aqui para a
    // lógica continuar testável fora do Android.
    public static final int APP_CATEGORY_UNDEFINED = -1;
    public static final int APP_CATEGORY_AUDIO = 1;
    public static final int APP_CATEGORY_VIDEO = 2;

    /** Quem nunca é vídeo/música: ajustes, lojas, arquivos e ferramentas. */
    private static final String[] NON_MEDIA_NEEDLES = {
            "configuracoes", "configuracao", "settings", "ajustes",
            "store", "loja", "aptoide", "aurorastore", "playstore", "vending",
            "filemanager", "fileexplorer", "cxfile", "exploradordearquivos",
            "gerenciadordearquivos", "documentsui",
            "tools", "toolbox", "manager", "adb", "launcher"};

    private static final String[] VIDEO_APP_NEEDLES = {
            "meetube", "saimo", "veloplay", "myliso", "otaku", "cinegato",
            "everycine", "youtube", "netflix", "primevideo", "disneyplus",
            "hbomax", "globoplay", "streaming", "iptv", "filmes", "series",
            "plex", "kodi", "stremio", "twitch", "vimeo", "dailymotion",
            "paramount", "starplus", "appletv", "hulu", "crunchyroll"};

    private static final String[] MUSIC_APP_NEEDLES = {
            "spotify", "deezer", "soundcloud", "tidal", "youtubemusic",
            "applemusic", "amazonmusic", "musica", "music", "radio",
            "podcast", "tunein", "lastfm"};

    private static boolean isNonMedia(String label, String pkg) {
        return matchesAny(label, pkg, NON_MEDIA_NEEDLES);
    }

    /**
     * Vídeo de verdade: categoria do sistema quando declarada ou app
     * conhecido de vídeo/streaming. Nada de "tv"/"video" soltos no nome —
     * era isso que trazia Aptoide TV, Configurações e ferramentas.
     */
    public static boolean isVideoApp(String label, String pkg, int appCategory) {
        if (isNonMedia(label, pkg)) return false;
        if (appCategory == APP_CATEGORY_VIDEO) return true;
        if (matchesAny(label, pkg, VIDEO_APP_NEEDLES)) return true;
        return false;
    }

    /** Música de verdade: categoria de áudio ou app conhecido, sem loja/ajuste. */
    public static boolean isMusicApp(String label, String pkg, int appCategory) {
        if (isNonMedia(label, pkg)) return false;
        if (appCategory == APP_CATEGORY_AUDIO) return true;
        return matchesAny(label, pkg, MUSIC_APP_NEEDLES);
    }

    private static final String[] FILE_MANAGER_NEEDLES = {
            "filemanager", "fileexplorer", "cxfile", "cxexplorador",
            "exploradordearquivos", "gerenciadordearquivos", "arquivos",
            "documentsui", "solidexplorer", "esfile", "xplore", "mixplorer",
            "totalcommander", "ghostcommander", "rootexplorer", "fxfile"};

    /** Gerenciador de arquivos real, incluindo o FileManager do firmware. */
    public static boolean isFileManagerApp(String label, String pkg) {
        return matchesAny(label, pkg, FILE_MANAGER_NEEDLES);
    }

    // ---------- 0.1.6: velocidade percebida (lógica pura) ----------

    /** Janela da trava contra OK duplo em ações que abrem tela/app/diálogo. */
    public static final long CLICK_GUARD_MS = 600L;

    /**
     * Aceita o clique se passou a janela desde o último aceito na mesma
     * vista. Relógio andando para trás não trava o usuário.
     */
    public static boolean shouldAcceptClick(long lastClickMs, long nowMs, long windowMs) {
        if (lastClickMs <= 0 || windowMs <= 0) return true;
        if (nowMs < lastClickMs) return true;
        return nowMs - lastClickMs >= windowMs;
    }

    /**
     * Assinatura estável da lista de apps (pacote|rótulo|versão|atualização
     * por item, na ordem exibida). Igual = nada mudou, não re-renderiza.
     */
    public static String appsSignature(List<String> entries) {
        if (entries == null || entries.isEmpty()) return "";
        return String.join("\n", entries);
    }

    public static boolean sameAppsSignature(String before, String after) {
        if (before == null || after == null) return before == after;
        return before.equals(after);
    }

    /**
     * Erro do nome de categoria em português, para mostrar embaixo do campo
     * enquanto digita; null quando o nome é válido. Mesmas regras de
     * validCategoryName, mas dizendo qual regra quebrou.
     */
    public static String categoryNameError(String rawName, Collection<String> existingNames) {
        String hint = "Até 24 caracteres, sem repetir uma aba. Ex.: Desenhos";
        if (rawName == null || rawName.trim().isEmpty()) {
            return "Digite um nome para a categoria. " + hint;
        }
        String name = rawName.trim().replaceAll("\\s+", " ");
        if (name.length() > 24) {
            return "Nome longo demais (" + name.length() + " de 24 caracteres). " + hint;
        }
        if (name.contains("|") || name.contains(",") || name.contains("[")
                || name.contains("]") || name.contains("\"") || name.contains("\\")) {
            return "Use só letras, números e espaços no nome. " + hint;
        }
        String normalized = normalize(name);
        if (normalized.isEmpty()) {
            return "Use letras ou números no nome. " + hint;
        }
        for (String reserved : RESERVED_CATEGORY_NAMES) {
            if (reserved.equals(normalized)) {
                return "“" + name + "” já é uma aba do Orbit. " + hint;
            }
        }
        if (existingNames != null) {
            for (String existing : existingNames) {
                if (existing != null && normalize(existing).equals(normalized)) {
                    return "Já existe uma categoria chamada “" + existing + "”. " + hint;
                }
            }
        }
        return null;
    }
}

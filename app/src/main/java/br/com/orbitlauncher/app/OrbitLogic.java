package br.com.orbitlauncher.app;

import java.net.URI;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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
}

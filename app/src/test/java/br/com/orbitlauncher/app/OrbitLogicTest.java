package br.com.orbitlauncher.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class OrbitLogicTest {
    @Test public void normalizeRemoveAcentosEEspacos() {
        assertEquals("meetubetv", OrbitLogic.normalize("MeeTube TV"));
        assertEquals("musica", OrbitLogic.normalize("Música"));
        assertEquals("", OrbitLogic.normalize(null));
    }

    @Test public void matchesPorRotulo() {
        assertTrue(OrbitLogic.matchesAny("Saimo TV", "com.exemplo", "saimo"));
        assertFalse(OrbitLogic.matchesAny("Calculadora", "com.exemplo", "saimo", "velo"));
    }

    @Test public void moveTrocaOrdemSemMutarOriginal() {
        List<String> original = Arrays.asList("a", "b", "c");
        assertEquals(Arrays.asList("b", "a", "c"), OrbitLogic.move(original, 0, 1));
        assertEquals(Arrays.asList("a", "b", "c"), original);
        assertEquals(original, OrbitLogic.move(original, 0, 9));
    }

    @Test public void toggleFixaEDesafixa() {
        assertEquals(Arrays.asList("a", "b"), OrbitLogic.toggle(Arrays.asList("a"), "b"));
        assertEquals(Arrays.asList("a"), OrbitLogic.toggle(Arrays.asList("a", "b"), "b"));
    }

    @Test public void categoriaAcompanhaFocoSemLoop() {
        // Focar outra aba troca; focar a atual não; restaurar foco não troca.
        assertTrue(OrbitLogic.shouldSwitchCategory("HOME", "VIDEOS", false));
        assertFalse(OrbitLogic.shouldSwitchCategory("VIDEOS", "VIDEOS", false));
        assertFalse(OrbitLogic.shouldSwitchCategory("HOME", "VIDEOS", true));
        assertFalse(OrbitLogic.shouldSwitchCategory("HOME", null, false));
    }

    @Test public void memoriaFormataMb() {
        assertEquals(0, OrbitLogic.toMb(0));
        assertEquals(0, OrbitLogic.toMb(-5));
        assertEquals(173, OrbitLogic.toMb(173L * 1024 * 1024));
        assertEquals("963 MB", OrbitLogic.formatMb(963L * 1024 * 1024));
    }

    @Test public void memoriaResultadoHonesto() {
        long mb = 1024L * 1024;
        String liberou = OrbitLogic.memoryResultMessage(173 * mb, 241 * mb, 963 * mb, 5);
        assertTrue(liberou.contains("173 MB → 241 MB"));
        assertTrue(liberou.contains("Liberou cerca de 68 MB"));
        assertTrue(liberou.contains("5 apps"));

        String quaseNada = OrbitLogic.memoryResultMessage(200 * mb, 202 * mb, 963 * mb, 0);
        assertTrue(quaseNada.contains("Quase nada foi liberado"));
        assertTrue(quaseNada.contains("Nenhum app"));

        String caiu = OrbitLogic.memoryResultMessage(240 * mb, 210 * mb, 963 * mb, 2);
        assertTrue(caiu.contains("caiu 30 MB"));
    }

    @Test public void memoriaSoEncerraAppDoUsuario() {
        String own = "br.com.orbitlauncher.app";
        String nativePkg = "com.hx.projectorlauncher";
        assertTrue(OrbitLogic.isMemoryKillCandidate("com.exemplo.streaming", own, nativePkg, 0));
        assertFalse(OrbitLogic.isMemoryKillCandidate(own, own, nativePkg, 0));
        assertFalse(OrbitLogic.isMemoryKillCandidate(nativePkg, own, nativePkg, 0));
        assertFalse(OrbitLogic.isMemoryKillCandidate("com.exemplo.sistema", own, nativePkg, 1));
        assertFalse(OrbitLogic.isMemoryKillCandidate("com.exemplo.atualizado", own, nativePkg, 128));
        assertFalse(OrbitLogic.isMemoryKillCandidate("com.android.settings", own, nativePkg, 0));
        assertFalse(OrbitLogic.isMemoryKillCandidate("com.google.android.gms", own, nativePkg, 0));
        assertFalse(OrbitLogic.isMemoryKillCandidate(null, own, nativePkg, 0));
    }

    @Test public void brilhoSistemaConversaoComPiso() {
        assertEquals(255, OrbitLogic.percentToSystemBrightness(100));
        assertEquals(128, OrbitLogic.percentToSystemBrightness(50));
        // Piso conservador: 0% no slider nunca escreve 0 no sistema.
        assertEquals(OrbitLogic.SYSTEM_BRIGHTNESS_FLOOR,
                OrbitLogic.percentToSystemBrightness(0));
        assertEquals(OrbitLogic.SYSTEM_BRIGHTNESS_FLOOR,
                OrbitLogic.clampSystemBrightness(0));
        assertEquals(255, OrbitLogic.clampSystemBrightness(999));
        assertEquals(100, OrbitLogic.systemBrightnessToPercent(255));
        assertEquals(50, OrbitLogic.systemBrightnessToPercent(128));
        assertEquals(0, OrbitLogic.systemBrightnessToPercent(0));
    }

    @Test public void brilhoTravaPrimeiraVez() {
        assertTrue(OrbitLogic.needsBrightnessTrust(false));
        assertFalse(OrbitLogic.needsBrightnessTrust(true));
        // Só confirmação explícita mantém; timeout/Voltar revertem.
        assertTrue(OrbitLogic.keepBrightnessAfterTrust(true));
        assertFalse(OrbitLogic.keepBrightnessAfterTrust(false));
    }

    @Test public void telaFabricantePontuacaoEPrioridade() {
        int vendorPicture = OrbitLogic.vendorScreenScore(
                "com.hx.projectorlauncher", "com.hx.projectorlauncher.PictureSettings",
                "Imagem", true, true, true);
        int genericPicture = OrbitLogic.vendorScreenScore(
                "com.exemplo.sistema", "com.exemplo.sistema.ImageActivity",
                "Imagem", true, true, true);
        int strongBrightness = OrbitLogic.vendorScreenScore(
                "com.exemplo.sistema", "com.exemplo.sistema.BrightnessModeActivity",
                "Brightness", true, true, true);
        assertTrue(vendorPicture > 0);
        // "image" em pacote genérico não abre tela errada.
        assertEquals(-1, genericPicture);
        assertTrue(strongBrightness > 0);
        // Inelegíveis: app do usuário, não exportada, desabilitada, sem termo.
        assertEquals(-1, OrbitLogic.vendorScreenScore(
                "com.hx.projectorlauncher", "com.hx.projectorlauncher.PictureSettings",
                "Imagem", false, true, true));
        assertEquals(-1, OrbitLogic.vendorScreenScore(
                "com.hx.projectorlauncher", "com.hx.projectorlauncher.PictureSettings",
                "Imagem", true, false, true));
        assertEquals(-1, OrbitLogic.vendorScreenScore(
                "com.hx.projectorlauncher", "com.hx.projectorlauncher.PictureSettings",
                "Imagem", true, true, false));
        assertEquals(-1, OrbitLogic.vendorScreenScore(
                "com.hx.projectorlauncher", "com.hx.projectorlauncher.MainActivity",
                "Início", true, true, true));
        // Rótulo chinês de brilho também conta como termo forte.
        assertTrue(OrbitLogic.vendorScreenScore(
                "com.exemplo.sistema", "com.exemplo.sistema.ModeActivity",
                "亮度模式", true, true, true) > 0);
    }

    @Test public void brilhoFallbackOrdem() {
        assertEquals("vendor", OrbitLogic.brightnessFallback(true, true, true));
        assertEquals("native", OrbitLogic.brightnessFallback(false, true, true));
        assertEquals("display", OrbitLogic.brightnessFallback(false, false, true));
        assertEquals("settings", OrbitLogic.brightnessFallback(false, false, false));
    }

    @Test public void atualizadorParseFormatoOficial() {
        OrbitLogic.UpdateInfo info = OrbitLogic.parseUpdateInfo(
                "{\"version_name\":\"0.1.4\",\"version_code\":5,"
                        + "\"apk_url\":\"https://github.com/Lu-a-png/Orbit-Launcher/"
                        + "releases/download/v0.1.4/OrbitLauncher.apk\","
                        + "\"notas\":[\"item curto 1\",\"item curto 2\"]}");
        assertEquals("0.1.4", info.versionName);
        assertEquals(5, info.versionCode);
        assertEquals(Arrays.asList("item curto 1", "item curto 2"), info.notes);
    }

    @Test public void atualizadorParseAliasesENotasVazias() {
        OrbitLogic.UpdateInfo info = OrbitLogic.parseUpdateInfo(
                "{\"versao\":\"0.1.4\",\"versionCode\":\"5\","
                        + "\"apk\":\"https://github.com/Lu-a-png/Orbit-Launcher/"
                        + "releases/download/v0.1.4/OrbitLauncher.apk\",\"notas\":[]}");
        assertEquals("0.1.4", info.versionName);
        assertEquals(5, info.versionCode);
        assertTrue(info.notes.isEmpty());
    }

    @Test public void atualizadorIgualOuMenorNuncaOferece() {
        assertFalse(OrbitLogic.shouldOfferUpdate(4, 4));
        assertFalse(OrbitLogic.shouldOfferUpdate(4, 3));
        assertTrue(OrbitLogic.shouldOfferUpdate(4, 5));
        assertTrue(OrbitLogic.shouldShowUpdateCard(4, 5, 0));
        assertFalse(OrbitLogic.shouldShowUpdateCard(4, 5, 5));
        assertFalse(OrbitLogic.shouldShowUpdateCard(5, 5, 0));
    }

    @Test public void atualizadorUrlSomenteRepositorioOficial() {
        assertTrue(OrbitLogic.isAllowedUpdateApkUrl(
                "https://github.com/Lu-a-png/Orbit-Launcher/releases/download/"
                        + "v0.1.4/OrbitLauncher.apk"));
        assertFalse(OrbitLogic.isAllowedUpdateApkUrl(
                "http://github.com/Lu-a-png/Orbit-Launcher/releases/download/"
                        + "v0.1.4/OrbitLauncher.apk"));
        assertFalse(OrbitLogic.isAllowedUpdateApkUrl(
                "https://github.com/outra-pessoa/Orbit-Launcher/releases/download/"
                        + "v0.1.4/OrbitLauncher.apk"));
        assertFalse(OrbitLogic.isAllowedUpdateApkUrl(
                "https://exemplo.com/OrbitLauncher.apk"));
        assertTrue(OrbitLogic.isAllowedUpdateMetadataUrl(OrbitLogic.UPDATE_VERSION_URL));
    }

    @Test(expected = IllegalArgumentException.class)
    public void atualizadorRejeitaUrlForaDoRepositorio() {
        OrbitLogic.parseUpdateInfo(
                "{\"version_name\":\"9.9.9\",\"version_code\":99,"
                        + "\"apk_url\":\"https://exemplo.com/OrbitLauncher.apk\"}");
    }

    @Test public void atualizadorVerificacaoAutomaticaUmaVezPorDia() {
        long now = 10L * OrbitLogic.UPDATE_AUTO_CHECK_INTERVAL_MS;
        assertTrue(OrbitLogic.isAutoUpdateCheckDue(0, now));
        assertFalse(OrbitLogic.isAutoUpdateCheckDue(now - 1000, now));
        assertTrue(OrbitLogic.isAutoUpdateCheckDue(
                now - OrbitLogic.UPDATE_AUTO_CHECK_INTERVAL_MS, now));
    }

    @Test public void atualizadorProgressoDownload() {
        long mb = 1024L * 1024;
        assertEquals(0, OrbitLogic.downloadPercent(0, 10 * mb));
        assertEquals(50, OrbitLogic.downloadPercent(5 * mb, 10 * mb));
        assertEquals(100, OrbitLogic.downloadPercent(12 * mb, 10 * mb));
        assertEquals("50% · 5 MB de 10 MB",
                OrbitLogic.formatDownloadProgress(5 * mb, 10 * mb));
        assertEquals("5 MB baixados", OrbitLogic.formatDownloadProgress(5 * mb, -1));
    }

    // ---------- 0.1.4 ----------

    @Test public void recentesOrdenaFiltraELimita() {
        Map<String, Long> use = new HashMap<>();
        use.put("a", 100L); use.put("b", 300L); use.put("c", 200L);
        use.put("oculto", 400L); use.put("sumiu", 500L); use.put("zero", 0L);
        assertEquals(Arrays.asList("b", "c", "a"), OrbitLogic.recentPkgs(
                use, Arrays.asList("a", "b", "c", "oculto", "zero"),
                Arrays.asList("oculto"), 12));
        assertEquals(Arrays.asList("b", "c"), OrbitLogic.recentPkgs(
                use, Arrays.asList("a", "b", "c"), null, 2));
        assertTrue(OrbitLogic.recentPkgs(null, Arrays.asList("a"), null, 12).isEmpty());
    }

    @Test public void ocultosSomemDaListaVisivel() {
        assertEquals(Arrays.asList("a", "c"), OrbitLogic.visiblePkgs(
                Arrays.asList("a", "b", "c", "a"), Arrays.asList("b")));
        assertEquals(Arrays.asList("a"), OrbitLogic.visiblePkgs(
                Arrays.asList("a"), null));
    }

    @Test public void appNovoSoInstalacaoRecenteDeVerdade() {
        long now = 100L * OrbitLogic.NEW_APP_WINDOW_MS;
        assertTrue(OrbitLogic.isNewApp(now - 1000, now));
        assertTrue(OrbitLogic.isNewApp(now - OrbitLogic.NEW_APP_WINDOW_MS, now));
        assertFalse(OrbitLogic.isNewApp(now - OrbitLogic.NEW_APP_WINDOW_MS - 1, now));
        assertFalse(OrbitLogic.isNewApp(0, now));
        assertFalse(OrbitLogic.isNewApp(now + 1000, now));
    }

    @Test public void categoriaNomeValidoSemRepetirNemReservado() {
        assertEquals("Filmes da família", OrbitLogic.validCategoryName(
                "  Filmes   da família ", Arrays.asList("Jogos")));
        assertEquals(null, OrbitLogic.validCategoryName("jogos", Arrays.asList("Jogos")));
        assertEquals(null, OrbitLogic.validCategoryName("Apps", null));
        assertEquals(null, OrbitLogic.validCategoryName("Recentes", null));
        assertEquals(null, OrbitLogic.validCategoryName("", null));
        assertEquals(null, OrbitLogic.validCategoryName("a|b", null));
        assertEquals(null, OrbitLogic.validCategoryName(
                "nome comprido demais para a aba", null));
    }

    @Test public void backupIdaEVolta() {
        OrbitLogic.BackupData data = new OrbitLogic.BackupData(
                Arrays.asList("com.a", "com.b"), Arrays.asList("com.oculto"),
                3, true, false, 0, 5,
                Arrays.asList("Jogos|com.a,com.c", "Vazia|"));
        OrbitLogic.BackupData parsed =
                OrbitLogic.parseBackup(OrbitLogic.serializeBackup(data));
        assertEquals(data.favorites, parsed.favorites);
        assertEquals(data.hidden, parsed.hidden);
        assertEquals(3, parsed.palette);
        assertTrue(parsed.showBg);
        assertFalse(parsed.showStatus);
        assertEquals(0, parsed.blockSize);
        assertEquals(5, parsed.screensaverMinutes);
        assertEquals(data.categories, parsed.categories);
        assertEquals(Arrays.asList("com.a", "com.c"),
                OrbitLogic.categoryMap(parsed.categories).get("Jogos"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void backupSemMarcadorRejeitado() {
        OrbitLogic.parseBackup("{\"favorites\":[]}");
    }

    @Test(expected = IllegalArgumentException.class)
    public void backupCategoriaRepetidaRejeitada() {
        OrbitLogic.parseBackup("{\"orbit_backup\":1,\"palette\":3,"
                + "\"block_size\":1,\"screensaver_minutes\":0,"
                + "\"categories\":[\"Jogos|com.a\",\"jogos|com.b\"]}");
    }

    @Test(expected = IllegalArgumentException.class)
    public void backupValorForaDaFaixaRejeitado() {
        OrbitLogic.parseBackup("{\"orbit_backup\":1,\"palette\":9,"
                + "\"block_size\":1,\"screensaver_minutes\":0}");
    }

    @Test public void blocoEProtetorFaixas() {
        assertEquals(8, OrbitLogic.gridColumnsForBlockSize(0));
        assertEquals(6, OrbitLogic.gridColumnsForBlockSize(1));
        assertEquals(5, OrbitLogic.gridColumnsForBlockSize(2));
        assertEquals(1, OrbitLogic.clampBlockSize(99) == 2 ? 1 : 0);
        assertEquals("pequeno", OrbitLogic.blockSizeName(0));
        assertEquals(0, OrbitLogic.clampScreensaverMinutes(3));
        assertEquals(5, OrbitLogic.clampScreensaverMinutes(5));
        long now = 10L * 60 * 1000;
        assertTrue(OrbitLogic.screensaverDue(now - 5 * 60 * 1000, now, 5, false));
        assertFalse(OrbitLogic.screensaverDue(now - 5 * 60 * 1000, now, 5, true));
        assertFalse(OrbitLogic.screensaverDue(now - 60 * 1000, now, 5, false));
        assertFalse(OrbitLogic.screensaverDue(now - 60 * 60 * 1000, now, 0, false));
    }

    @Test public void cacheIconeMudaComVersaoDoApp() {
        String a = OrbitLogic.iconCacheFileName("com.exemplo.app", 10, 1000);
        String b = OrbitLogic.iconCacheFileName("com.exemplo.app", 11, 2000);
        assertEquals("com.exemplo.app_10_1000.png", a);
        assertFalse(a.equals(b));
        assertEquals("com_exemplo_app_1_2.png",
                OrbitLogic.iconCacheFileName("com/exemplo app", 1, 2));
    }

    @Test public void videosSoAppDeVideoDeVerdade() {
        int semCategoria = OrbitLogic.APP_CATEGORY_UNDEFINED;
        // Casos do print do projetor: nenhum destes é vídeo.
        assertFalse(OrbitLogic.isVideoApp("Configurações", "com.android.settings", semCategoria));
        assertFalse(OrbitLogic.isVideoApp("FileManager", "com.hx.filemanager", semCategoria));
        assertFalse(OrbitLogic.isVideoApp("HX Store", "com.hx.store", semCategoria));
        assertFalse(OrbitLogic.isVideoApp("TVBoxTools Launcher Manager ADB",
                "com.exemplo.tvboxtools", semCategoria));
        assertFalse(OrbitLogic.isVideoApp("Aptoide TV", "cm.aptoidetv.pt", semCategoria));
        // Vídeo de verdade continua entrando.
        assertTrue(OrbitLogic.isVideoApp("MeeTube TV", "com.meetube", semCategoria));
        assertTrue(OrbitLogic.isVideoApp("CinegatoTV", "com.cinegato", semCategoria));
        assertTrue(OrbitLogic.isVideoApp("Every Cine", "com.everycine", semCategoria));
        assertTrue(OrbitLogic.isVideoApp("Velo Play", "com.veloplay", semCategoria));
        assertTrue(OrbitLogic.isVideoApp("Player Qualquer", "com.player",
                OrbitLogic.APP_CATEGORY_VIDEO));
        assertFalse(OrbitLogic.isVideoApp("Calculadora", "com.calc", semCategoria));
    }

    @Test public void musicaSemLojaNemAjustes() {
        int semCategoria = OrbitLogic.APP_CATEGORY_UNDEFINED;
        assertTrue(OrbitLogic.isMusicApp("Spotify", "com.spotify.music", semCategoria));
        assertTrue(OrbitLogic.isMusicApp("Rádio FM", "com.radiofm", semCategoria));
        assertTrue(OrbitLogic.isMusicApp("Player", "com.player",
                OrbitLogic.APP_CATEGORY_AUDIO));
        assertFalse(OrbitLogic.isMusicApp("HX Store", "com.hx.store", semCategoria));
        assertFalse(OrbitLogic.isMusicApp("Configurações", "com.android.settings", semCategoria));
        assertFalse(OrbitLogic.isMusicApp("FileManager", "com.hx.filemanager", semCategoria));
    }

    @Test public void gerenciadorReconheceFileManagerDoFirmware() {
        assertTrue(OrbitLogic.isFileManagerApp("FileManager", "com.hx.filemanager"));
        assertTrue(OrbitLogic.isFileManagerApp("CX File Explorer", "com.cxinventor.file.explorer"));
        assertTrue(OrbitLogic.isFileManagerApp("Arquivos", "com.android.documentsui"));
        assertFalse(OrbitLogic.isFileManagerApp("MeeTube TV", "com.meetube"));
    }

    @Test public void favoritosAdicionarNuncaRemoveOutro() {
        List<String> quatro = Arrays.asList("a", "b", "c", "d");
        List<String> cinco = OrbitLogic.addFavorite(quatro, "e");
        assertEquals(Arrays.asList("a", "b", "c", "d", "e"), cinco);
        assertEquals(quatro, OrbitLogic.addFavorite(quatro, "b"));
        List<String> cheio = Arrays.asList("a", "b", "c", "d", "e", "f", "g", "h");
        assertEquals(OrbitLogic.MAX_FAVORITES, cheio.size());
        assertNull(OrbitLogic.addFavorite(cheio, "i"));
        assertEquals(cheio, OrbitLogic.addFavorite(cheio, "a"));
    }

    @Test public void travaOkDuploRespeitaJanela() {
        assertTrue(OrbitLogic.shouldAcceptClick(0, 1000, OrbitLogic.CLICK_GUARD_MS));
        assertFalse(OrbitLogic.shouldAcceptClick(1000, 1300, OrbitLogic.CLICK_GUARD_MS));
        assertFalse(OrbitLogic.shouldAcceptClick(1000, 1599, OrbitLogic.CLICK_GUARD_MS));
        assertTrue(OrbitLogic.shouldAcceptClick(1000, 1600, OrbitLogic.CLICK_GUARD_MS));
        // Relógio para trás não trava o usuário.
        assertTrue(OrbitLogic.shouldAcceptClick(2000, 1000, OrbitLogic.CLICK_GUARD_MS));
    }

    @Test public void assinaturaAppsDetectaMudanca() {
        List<String> antes = Arrays.asList("a|A|1", "b|B|2");
        String sig = OrbitLogic.appsSignature(antes);
        assertTrue(OrbitLogic.sameAppsSignature(sig,
                OrbitLogic.appsSignature(Arrays.asList("a|A|1", "b|B|2"))));
        assertFalse(OrbitLogic.sameAppsSignature(sig,
                OrbitLogic.appsSignature(Arrays.asList("a|A|1", "b|B|3"))));
        assertFalse(OrbitLogic.sameAppsSignature(sig,
                OrbitLogic.appsSignature(Arrays.asList("b|B|2", "a|A|1"))));
        assertFalse(OrbitLogic.sameAppsSignature(sig,
                OrbitLogic.appsSignature(Arrays.asList("a|A|1"))));
        assertEquals("", OrbitLogic.appsSignature(null));
        assertTrue(OrbitLogic.sameAppsSignature("", OrbitLogic.appsSignature(null)));
    }

    @Test public void categoriaErroDizQualRegraQuebrou() {
        List<String> existentes = Arrays.asList("Desenhos");
        assertNull(OrbitLogic.categoryNameError("Filmes", existentes));
        assertTrue(OrbitLogic.categoryNameError("", existentes).contains("Digite um nome"));
        assertTrue(OrbitLogic.categoryNameError("desenhos", existentes).contains("Já existe"));
        assertTrue(OrbitLogic.categoryNameError("Vídeos", existentes).contains("já é uma aba"));
        assertTrue(OrbitLogic.categoryNameError(
                "Um nome de categoria bem longo demais", existentes).contains("longo demais"));
        assertTrue(OrbitLogic.categoryNameError("A|B", existentes).contains("letras"));
        // Erro e validade concordam.
        assertNull(OrbitLogic.validCategoryName("desenhos", existentes));
        assertEquals("Filmes", OrbitLogic.validCategoryName("Filmes", existentes));
    }
}

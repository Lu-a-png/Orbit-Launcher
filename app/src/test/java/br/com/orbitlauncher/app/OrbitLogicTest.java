package br.com.orbitlauncher.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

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
}

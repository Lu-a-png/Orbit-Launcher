package br.com.orbitlauncher.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Provider mínimo e somente leitura para entregar o APK baixado ao
 * instalador do Android sem file:// e sem dependência AndroidX.
 * Só serve arquivos dentro de cacheDir/updates e só com concessão
 * temporária de leitura feita pela intent de instalação.
 */
public class UpdateFileProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolveFile(Uri uri) throws FileNotFoundException {
        if (getContext() == null) throw new FileNotFoundException("Sem contexto.");
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("\\")
                || !name.endsWith(".apk")) {
            throw new FileNotFoundException("Arquivo de atualização inválido.");
        }
        File dir = new File(getContext().getCacheDir(), "updates");
        File file = new File(dir, name);
        try {
            String dirPath = dir.getCanonicalPath();
            String filePath = file.getCanonicalPath();
            if (!filePath.startsWith(dirPath + File.separator)) {
                throw new FileNotFoundException("Arquivo fora da pasta de atualizações.");
            }
        } catch (FileNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new FileNotFoundException("Não foi possível resolver o arquivo.");
        }
        if (!file.isFile()) throw new FileNotFoundException("APK baixado não encontrado.");
        return file;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Somente leitura.");
        return ParcelFileDescriptor.open(resolveFile(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        MatrixCursor cursor = new MatrixCursor(
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File file = resolveFile(uri);
            cursor.addRow(new Object[]{file.getName(), file.length()});
        } catch (FileNotFoundException ignored) {
            // Cursor vazio: o instalador mostra o erro dele sem expor caminho.
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Somente leitura.");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Somente leitura.");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        throw new UnsupportedOperationException("Somente leitura.");
    }
}

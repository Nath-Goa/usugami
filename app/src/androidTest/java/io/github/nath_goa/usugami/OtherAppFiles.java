package io.github.nath_goa.usugami;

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
 * Files of another app, for the tests that share some to Usugami where there is no Downloads to put them
 * in, below Android 10: at /type/name, written and read through their address. It runs in the test
 * app's own process, which has none of Usugami's libraries, Kotlin's among them: so it is in Java.
 */
public class OtherAppFiles extends ContentProvider {
    private File file(Uri uri) {
        return new File(getContext().getCacheDir(), new File(uri.getLastPathSegment()).getName());
    }

    @Override public boolean onCreate() {
        return true;
    }

    @Override public String getType(Uri uri) {
        return uri.getPathSegments().get(0);
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode));
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String[] columns = projection != null ? projection : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : columns) {
            if (column.equals(OpenableColumns.DISPLAY_NAME)) row.add(uri.getLastPathSegment());
            else if (column.equals(OpenableColumns.SIZE)) row.add(file(uri).length());
            else row.add(null);
        }
        return cursor;
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        return file(uri).delete() ? 1 : 0;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}

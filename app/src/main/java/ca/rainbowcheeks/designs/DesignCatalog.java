package ca.rainbowcheeks.designs;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class DesignCatalog extends SQLiteOpenHelper {
    private static final String TABLE = "designs";
    static final String FACE_PAINTING = "Face painting";
    static final String BALLOONS = "Balloons";

    DesignCatalog(Context context) {
        super(context, "designs.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE designs (id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "name TEXT NOT NULL, category TEXT NOT NULL, asset TEXT, photo BLOB)");
        seed(db, "Butterfly", FACE_PAINTING, "butterfly");
        seed(db, "Tiger", FACE_PAINTING, "tiger");
        seed(db, "Unicorn", FACE_PAINTING, "unicorn");
        seed(db, "Balloon Dog", BALLOONS, "dog");
        seed(db, "Balloon Flower", BALLOONS, "flower");
        seed(db, "Balloon Sword", BALLOONS, "sword");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int previousVersion, int nextVersion) {
        throw new IllegalStateException("Missing catalog migration");
    }

    private void seed(SQLiteDatabase db, String name, String category, String asset) {
        ContentValues design = new ContentValues();
        design.put("name", name);
        design.put("category", category);
        design.put("asset", asset);
        db.insertOrThrow(TABLE, null, design);
    }

    String list() {
        JSONArray designs = new JSONArray();
        try (Cursor rows = getReadableDatabase().query(TABLE,
                new String[]{"id", "name", "category", "asset"}, null, null, null, null, "id")) {
            while (rows.moveToNext()) {
                JSONObject design = new JSONObject();
                design.put("id", rows.getLong(0));
                design.put("name", rows.getString(1));
                design.put("category", rows.getString(2));
                design.put("asset", rows.getString(3));
                designs.put(design);
            }
        } catch (JSONException exception) {
            throw new IllegalStateException(exception);
        }
        return designs.toString();
    }

    String photo(long id) {
        try (Cursor rows = getReadableDatabase().query(TABLE,
                new String[]{"photo"}, "id = ?", key(id), null, null, null)) {
            return rows.moveToFirst() && !rows.isNull(0) ? photoUrl(rows.getBlob(0)) : "";
        }
    }

    boolean save(long id, String name, String category, byte[] photo) {
        ContentValues design = new ContentValues();
        design.put("name", name);
        design.put("category", category);
        if (photo != null) {
            design.put("photo", photo);
            design.putNull("asset");
        }
        SQLiteDatabase db = getWritableDatabase();
        if (id == 0) return photo != null && db.insert(TABLE, null, design) > 0;
        return db.update(TABLE, design, "id = ?", key(id)) == 1;
    }

    boolean delete(long id) {
        return getWritableDatabase().delete(TABLE, "id = ?", key(id)) == 1;
    }

    static String photoUrl(byte[] bytes) {
        return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    private String[] key(long id) {
        return new String[]{Long.toString(id)};
    }
}

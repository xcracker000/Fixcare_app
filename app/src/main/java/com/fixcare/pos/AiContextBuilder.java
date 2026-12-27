package com.fixcare.pos;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

final class AiContextBuilder {
    private static final String[] TABLES = {
            "products", "sales", "sale_items", "repairs", "expenses", "ledger", "settings"
    };

    private AiContextBuilder() { }

    static String build(SQLiteDatabase db) throws Exception {
        JSONObject context = new JSONObject();
        for (String table : TABLES) {
            JSONArray rows = new JSONArray();
            Cursor cursor = db.rawQuery("SELECT * FROM " + table, null);
            try {
                while (cursor.moveToNext()) {
                    JSONObject row = new JSONObject();
                    for (int i = 0; i < cursor.getColumnCount(); i++) {
                        String column = cursor.getColumnName(i);
                        if ("photo".equals(column) || "secretRef".equals(column)) continue;
                        switch (cursor.getType(i)) {
                            case Cursor.FIELD_TYPE_INTEGER:
                                row.put(column, cursor.getLong(i));
                                break;
                            case Cursor.FIELD_TYPE_FLOAT:
                                row.put(column, cursor.getDouble(i));
                                break;
                            case Cursor.FIELD_TYPE_STRING:
                                row.put(column, cursor.getString(i));
                                break;
                            case Cursor.FIELD_TYPE_NULL:
                                row.put(column, JSONObject.NULL);
                                break;
                            default:
                                row.put(column, "[binary data omitted]");
                                break;
                        }
                    }
                    rows.put(row);
                }
            } finally {
                cursor.close();
            }
            context.put(table, rows);
        }
        return context.toString();
    }
}

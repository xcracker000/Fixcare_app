package com.fixcare.pos;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

final class AiContextBuilder {
    private static final String[][] TABLES = {
            {"stock", "products"},
            {"sales", "sales"},
            {"sales", "sale_items"},
            {"repairs", "repairs"},
            {"expenses", "expenses"},
            {"ledger", "ledger"}
    };

    private AiContextBuilder() { }

    static String build(SQLiteDatabase db) throws Exception {
        return build(db, new java.util.HashSet<>(java.util.Arrays.asList(
                "stock", "sales", "repairs", "expenses", "ledger")), false);
    }

    static String build(SQLiteDatabase db, Set<String> selectedCategories, boolean redactCustomerData) throws Exception {
        JSONObject context = new JSONObject();
        for (String[] mapping : TABLES) {
            if (!selectedCategories.contains(mapping[0])) continue;
            String table = mapping[1];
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
                                row.put(column, redactCustomerData && isCustomerData(column)
                                        ? "[redacted]" : cursor.getString(i));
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

    private static boolean isCustomerData(String column) {
        return "customer".equalsIgnoreCase(column) || "phone".equalsIgnoreCase(column)
                || "imei".equalsIgnoreCase(column) || "consentName".equalsIgnoreCase(column);
    }
}

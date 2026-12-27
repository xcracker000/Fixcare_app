package com.fixcare.pos;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class DbHelper extends SQLiteOpenHelper {
    private static final String NAME = "fixcare.db";
    private static final int VERSION = 6;

    public DbHelper(Context c) {
        super(c, NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE products(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, type TEXT, cost REAL DEFAULT 0, price REAL DEFAULT 0, qty INTEGER DEFAULT 0, imei TEXT, addedAt TEXT, photo BLOB, minQty INTEGER DEFAULT 0, supplier TEXT)");
        d.execSQL("CREATE TABLE sales(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, customer TEXT, phone TEXT, pay TEXT, total REAL DEFAULT 0, cost REAL DEFAULT 0, profit REAL DEFAULT 0)");
        d.execSQL("CREATE TABLE sale_items(id INTEGER PRIMARY KEY AUTOINCREMENT, saleId INTEGER, name TEXT, imei TEXT, cost REAL DEFAULT 0, price REAL DEFAULT 0, productId INTEGER, quantity INTEGER DEFAULT 1)");
        d.execSQL("CREATE TABLE repairs(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, customer TEXT, phone TEXT, device TEXT, imei TEXT, issue TEXT, partsCost REAL DEFAULT 0, charge REAL DEFAULT 0, status TEXT, issues TEXT, checks TEXT, secretRef TEXT, dueDate TEXT, warrantyUntil TEXT, consentAt TEXT, consentName TEXT, secretExpiresAt TEXT)");
        d.execSQL("CREATE TABLE repair_photos(id INTEGER PRIMARY KEY AUTOINCREMENT, repairId INTEGER NOT NULL, photo BLOB NOT NULL)");
        d.execSQL("CREATE TABLE repair_events(id INTEGER PRIMARY KEY AUTOINCREMENT, repairId INTEGER NOT NULL, date TEXT NOT NULL, status TEXT NOT NULL, note TEXT)");
        d.execSQL("CREATE TABLE stock_movements(id INTEGER PRIMARY KEY AUTOINCREMENT, productId INTEGER NOT NULL, date TEXT NOT NULL, quantity INTEGER NOT NULL, supplier TEXT, cost REAL DEFAULT 0)");
        d.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, displayName TEXT NOT NULL, role TEXT NOT NULL, salt TEXT NOT NULL, passwordHash TEXT NOT NULL)");
        d.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, desc TEXT, amount REAL DEFAULT 0)");
        d.execSQL("CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT)");
        d.execSQL("CREATE TABLE ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, name TEXT, phone TEXT, type TEXT, amount REAL DEFAULT 0, note TEXT, settled INTEGER DEFAULT 0)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase d, int o, int n) {
        if (o < 2) {
            // v2: personal കണക്ക് book (ledger) — കിട്ടാനുള്ളത് / കൊടുക്കാനുള്ളത്
            d.execSQL("CREATE TABLE IF NOT EXISTS ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, name TEXT, phone TEXT, type TEXT, amount REAL DEFAULT 0, note TEXT, settled INTEGER DEFAULT 0)");
        }
        if (o < 3) {
            d.execSQL("ALTER TABLE products ADD COLUMN photo BLOB");
        }
        if (o < 4) {
            d.execSQL("ALTER TABLE sale_items ADD COLUMN productId INTEGER");
            d.execSQL("ALTER TABLE sale_items ADD COLUMN quantity INTEGER DEFAULT 1");
        }
        if (o < 5) {
            d.execSQL("ALTER TABLE repairs ADD COLUMN issues TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN checks TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN secretRef TEXT");
            d.execSQL("CREATE TABLE repair_photos(id INTEGER PRIMARY KEY AUTOINCREMENT, repairId INTEGER NOT NULL, photo BLOB NOT NULL)");
        }
        if (o < 6) {
            d.execSQL("ALTER TABLE products ADD COLUMN minQty INTEGER DEFAULT 0");
            d.execSQL("ALTER TABLE products ADD COLUMN supplier TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN dueDate TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN warrantyUntil TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN consentAt TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN consentName TEXT");
            d.execSQL("ALTER TABLE repairs ADD COLUMN secretExpiresAt TEXT");
            d.execSQL("CREATE TABLE repair_events(id INTEGER PRIMARY KEY AUTOINCREMENT, repairId INTEGER NOT NULL, date TEXT NOT NULL, status TEXT NOT NULL, note TEXT)");
            d.execSQL("CREATE TABLE stock_movements(id INTEGER PRIMARY KEY AUTOINCREMENT, productId INTEGER NOT NULL, date TEXT NOT NULL, quantity INTEGER NOT NULL, supplier TEXT, cost REAL DEFAULT 0)");
            d.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, displayName TEXT NOT NULL, role TEXT NOT NULL, salt TEXT NOT NULL, passwordHash TEXT NOT NULL)");
        }
    }
}

package com.fixcare.pos;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Base64;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class LocalUserStore {
    private static final int ITERATIONS = 150_000;
    private static final int KEY_BITS = 256;
    private final SQLiteDatabase db;

    static final class User {
        final int id;
        final String username;
        final String displayName;
        final String role;

        User(int id, String username, String displayName, String role) {
            this.id = id;
            this.username = username;
            this.displayName = displayName;
            this.role = role;
        }
    }

    LocalUserStore(SQLiteDatabase db) {
        this.db = db;
    }

    boolean hasUsers() {
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM users", null);
        boolean has = c.moveToFirst() && c.getInt(0) > 0;
        c.close();
        return has;
    }

    List<User> getUsers() {
        List<User> users = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id,username,displayName,role FROM users ORDER BY displayName", null);
        try {
            while (c.moveToNext()) users.add(new User(c.getInt(0), c.getString(1), c.getString(2), c.getString(3)));
        } finally {
            c.close();
        }
        return users;
    }

    void addUser(String username, String displayName, String role, char[] password) throws Exception {
        try {
            String normalized = username.trim().toLowerCase(java.util.Locale.US);
            if (!normalized.matches("[a-z0-9._-]{3,32}")) {
                throw new Exception("Username must be 3–32 letters, numbers, dot, underscore, or hyphen");
            }
            if (displayName.trim().isEmpty()) throw new Exception("Display name is required");
            if (!"owner".equals(role) && !"technician".equals(role) && !"cashier".equals(role)) {
                throw new Exception("Choose a supported role");
            }
            if (password.length < 8) throw new Exception("Password must be at least 8 characters");
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            byte[] hash = derive(password, salt);
            android.content.ContentValues values = new android.content.ContentValues();
            values.put("username", normalized);
            values.put("displayName", displayName.trim());
            values.put("role", role);
            values.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
            values.put("passwordHash", Base64.encodeToString(hash, Base64.NO_WRAP));
            if (db.insert("users", null, values) == -1) throw new Exception("Could not save user; username may already exist");
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    User authenticate(String username, char[] password) throws Exception {
        try {
            Cursor c = db.rawQuery("SELECT id,username,displayName,role,salt,passwordHash FROM users WHERE username=?",
                    new String[]{username.trim().toLowerCase(java.util.Locale.US)});
            try {
                if (!c.moveToFirst()) return null;
                byte[] salt = Base64.decode(c.getString(4), Base64.NO_WRAP);
                byte[] expected = Base64.decode(c.getString(5), Base64.NO_WRAP);
                byte[] actual = derive(password, salt);
                if (!MessageDigest.isEqual(expected, actual)) return null;
                return new User(c.getInt(0), c.getString(1), c.getString(2), c.getString(3));
            } finally {
                c.close();
            }
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    void updatePassword(int id, char[] password) throws Exception {
        try {
            if (password.length < 8) throw new Exception("Password must be at least 8 characters");
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            android.content.ContentValues values = new android.content.ContentValues();
            values.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
            values.put("passwordHash", Base64.encodeToString(derive(password, salt), Base64.NO_WRAP));
            if (db.update("users", values, "id=?", new String[]{String.valueOf(id)}) != 1) {
                throw new Exception("Could not update password");
            }
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    void deleteUser(int id) throws Exception {
        Cursor c = db.rawQuery("SELECT role FROM users WHERE id=?", new String[]{String.valueOf(id)});
        String role = c.moveToFirst() ? c.getString(0) : null;
        c.close();
        if (role == null) throw new Exception("User no longer exists");
        if ("owner".equals(role)) {
            Cursor owners = db.rawQuery("SELECT COUNT(*) FROM users WHERE role='owner'", null);
            boolean lastOwner = owners.moveToFirst() && owners.getInt(0) <= 1;
            owners.close();
            if (lastOwner) throw new Exception("The last owner account cannot be deleted");
        }
        if (db.delete("users", "id=?", new String[]{String.valueOf(id)}) != 1) {
            throw new Exception("Could not delete user");
        }
    }

    private byte[] derive(char[] password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}

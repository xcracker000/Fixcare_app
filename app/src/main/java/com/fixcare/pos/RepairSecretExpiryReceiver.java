package com.fixcare.pos;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

final class RepairSecretExpiryReceiver extends BroadcastReceiver {
    static final String ACTION_EXPIRE_SECRET = "com.fixcare.pos.EXPIRE_REPAIR_SECRET";
    static final String EXTRA_REPAIR_ID = "repair_id";
    static final String EXTRA_SECRET_REF = "secret_ref";

    static PendingIntent pendingIntent(Context context, int repairId, String secretRef, int flags) {
        Intent intent = new Intent(context, RepairSecretExpiryReceiver.class);
        intent.setAction(ACTION_EXPIRE_SECRET);
        intent.putExtra(EXTRA_REPAIR_ID, repairId);
        intent.putExtra(EXTRA_SECRET_REF, secretRef);
        return PendingIntent.getBroadcast(context, repairId, intent,
                flags | (android.os.Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            reschedulePending(context);
            return;
        }
        if (!ACTION_EXPIRE_SECRET.equals(intent.getAction())) return;
        int repairId = intent.getIntExtra(EXTRA_REPAIR_ID, -1);
        String secretRef = intent.getStringExtra(EXTRA_SECRET_REF);
        if (repairId < 1 || secretRef == null) return;

        RepairSecretStore secrets = new RepairSecretStore(context);
        SQLiteDatabase db = null;
        try {
            db = new DbHelper(context).getWritableDatabase();
            Cursor cursor = db.rawQuery("SELECT status,secretRef,secretExpiresAt FROM repairs WHERE id=?",
                    new String[]{String.valueOf(repairId)});
            boolean expired = false;
            if (cursor.moveToFirst()) {
                String status = cursor.getString(0);
                String currentRef = cursor.getString(1);
                String expiry = cursor.getString(2);
                expired = "Pending".equals(status) && secretRef.equals(currentRef)
                        && expiry != null && expiry.compareTo(new java.text.SimpleDateFormat(
                        "yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date())) <= 0;
            }
            cursor.close();
            if (expired) {
                secrets.delete(secretRef);
                android.content.ContentValues values = new android.content.ContentValues();
                values.putNull("secretRef");
                values.putNull("secretExpiresAt");
                if (db.update("repairs", values, "id=? AND secretRef=?",
                        new String[]{String.valueOf(repairId), secretRef}) == 1) {
                    android.content.ContentValues event = new android.content.ContentValues();
                    event.put("repairId", repairId);
                    event.put("date", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                            .format(new java.util.Date()));
                    event.put("status", "Pending");
                    event.put("note", "Access details expired and erased");
                    db.insert("repair_events", null, event);
                }
            }
        } catch (Exception e) {
            android.util.Log.e("FixCare", "Could not expire repair access details", e);
            try {
                setAlarm(context, repairId, secretRef, System.currentTimeMillis() + 60 * 60 * 1000L);
            } catch (Exception retryError) {
                android.util.Log.e("FixCare", "Could not reschedule repair access expiry", retryError);
            }
        } finally {
            if (db != null) db.close();
        }
    }

    static void schedule(Context context, int repairId, String secretRef, String expiryDate) throws Exception {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        format.setLenient(false);
        Date parsed = format.parse(expiryDate);
        if (parsed == null || !expiryDate.equals(format.format(parsed))) {
            throw new Exception("Invalid repair secret expiry date");
        }
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTime(parsed);
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 23);
        calendar.set(java.util.Calendar.MINUTE, 59);
        calendar.set(java.util.Calendar.SECOND, 59);
        calendar.set(java.util.Calendar.MILLISECOND, 999);
        setAlarm(context, repairId, secretRef, calendar.getTimeInMillis());
    }

    private static void setAlarm(Context context, int repairId, String secretRef, long time) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) throw new IllegalStateException("Alarm service is unavailable");
        PendingIntent operation = pendingIntent(context, repairId, secretRef, PendingIntent.FLAG_UPDATE_CURRENT);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, operation);
        } else {
            manager.setExact(AlarmManager.RTC_WAKEUP, time, operation);
        }
    }

    private static void reschedulePending(Context context) {
        SQLiteDatabase db = null;
        try {
            db = new DbHelper(context).getReadableDatabase();
            Cursor cursor = db.rawQuery(
                    "SELECT id,secretRef,secretExpiresAt FROM repairs WHERE status='Pending' AND secretRef IS NOT NULL",
                    null);
            List<int[]> ids = new ArrayList<>();
            List<String[]> values = new ArrayList<>();
            try {
                while (cursor.moveToNext()) {
                    ids.add(new int[]{cursor.getInt(0)});
                    values.add(new String[]{cursor.getString(1), cursor.getString(2)});
                }
            } finally {
                cursor.close();
            }
            for (int i = 0; i < ids.size(); i++) {
                try {
                    schedule(context, ids.get(i)[0], values.get(i)[0], values.get(i)[1]);
                } catch (Exception e) {
                    android.util.Log.e("FixCare", "Could not restore a repair access expiry alarm", e);
                }
            }
        } catch (Exception e) {
            android.util.Log.e("FixCare", "Could not restore repair access expiry alarms", e);
        } finally {
            if (db != null) db.close();
        }
    }
}

package com.fixcare.pos;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PendingIntent;
import android.app.AlarmManager;
import android.hardware.biometrics.BiometricPrompt;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.MotionEvent;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.graphics.pdf.PdfDocument;
import androidx.core.content.FileProvider;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import org.json.JSONObject;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.os.Handler;
import android.os.Looper;

public class MainActivity extends Activity {

    private SQLiteDatabase db;
    private LinearLayout content;
    private TextView headerSub;
    private final List<TextView[]> navViews = new ArrayList<>(); // [icon,label]
    private final String[] navKeys = {"home", "sale", "repair", "stock", "ledger", "more"};
    private final List<View> navItems = new ArrayList<>();
    private String screen = "home";
    private String saleMode = "list";
    private int editingSaleId = -1;
    private String repairMode = "list";
    private int editingRepairId = -1;
    private String editingRepairStatus = "Pending";

    // theme colors
    private final int PRI = Color.rgb(15, 157, 118);
    private final int PRI_D = Color.rgb(11, 125, 93);
    private final int TXT = Color.rgb(15, 23, 42);
    private final int MUT = Color.rgb(100, 116, 139);
    private final int BG = Color.rgb(238, 242, 246);
    private final int LINE = Color.rgb(226, 232, 240);
    private final int DANGER = Color.rgb(239, 68, 68);
    private final int INFO = Color.rgb(59, 130, 246);
    private final int WARN = Color.rgb(245, 158, 11);
    private final int GREEN = Color.rgb(22, 163, 74);

    // sale rows
    private final List<SaleRow> saleRows = new ArrayList<>();
    private LinearLayout saleBox;

    // report period
    private String reportPeriod = "month";
    private TextView reportView;

    // ledger (കണക്ക് book) filter: all / recv / give
    private String ledgerFilter = "all";

    private static class SaleRow {
        EditText name, imei, cost, price, quantity;
        Spinner stockItem;
        List<Integer> productIds;
        int productId = -1;
    }

    private static class SaleLine {
        int productId;
        int quantity;
        String name;
        String imei;
        double cost;
        double price;
    }

    private void startStockPhotoCamera() {
        try {
            File dir = new File(getCacheDir(), "stock_photos");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create photo directory");
            stockPhotoCaptureFile = new File(dir, "stock_" + System.currentTimeMillis() + ".jpg");
            stockPhotoUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", stockPhotoCaptureFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, stockPhotoUri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQ_STOCK_PHOTO_CAMERA);
        } catch (Exception e) {
            deleteStockPhotoCapture();
            toast("Camera not available on this device");
        }
    }

    private void chooseStockPhoto() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            startActivityForResult(intent, REQ_STOCK_PHOTO_PICK);
        } catch (Exception e) {
            toast("Photo picker not available on this device");
        }
    }

    private void setStockPhoto(Uri uri) {
        try {
            byte[] photo = readStockPhoto(uri);
            if (photo == null) {
                toast("Could not load photo");
                return;
            }
            stockPhoto = photo;
            if (stockPhotoPreview != null) {
                stockPhotoPreview.setImageBitmap(BitmapFactory.decodeByteArray(photo, 0, photo.length));
                stockPhotoPreview.setVisibility(View.VISIBLE);
            }
        } catch (Exception e) {
            toast("Could not load photo");
        }
    }

    private byte[] readStockPhoto(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream boundsStream = getContentResolver().openInputStream(uri)) {
            if (boundsStream == null) throw new Exception("Cannot open photo");
            BitmapFactory.decodeStream(boundsStream, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new Exception("Invalid photo");

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (bounds.outWidth / options.inSampleSize > 1024 || bounds.outHeight / options.inSampleSize > 1024) {
            options.inSampleSize *= 2;
        }
        Bitmap bitmap;
        try (InputStream imageStream = getContentResolver().openInputStream(uri)) {
            if (imageStream == null) throw new Exception("Cannot open photo");
            bitmap = BitmapFactory.decodeStream(imageStream, null, options);
        }
        if (bitmap == null) throw new Exception("Invalid photo");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output);
        bitmap.recycle();
        return output.toByteArray();
    }

    private Bitmap decodeThumbnail(byte[] photo) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 8;
        return BitmapFactory.decodeByteArray(photo, 0, photo.length, options);
    }

    private void deleteStockPhotoCapture() {
        if (stockPhotoCaptureFile != null && stockPhotoCaptureFile.exists()) {
            stockPhotoCaptureFile.delete();
        }
        stockPhotoCaptureFile = null;
        stockPhotoUri = null;
    }

    // backup / scan request state
    private static final int REQ_BACKUP_OUT = 11;
    private static final int REQ_BACKUP_IN = 12;
    private static final int REQ_SCAN = 13;
    private static final int REQ_STOCK_PHOTO_CAMERA = 14;
    private static final int REQ_STOCK_PHOTO_PICK = 15;
    private static final int REQ_REPAIR_PHOTO_CAMERA = 16;
    private static final int REQ_REPAIR_PHOTO_PICK = 17;
    private static final int REQ_AI_VOICE = 18;
    private Uri scanPhotoUri;
    private EditText scanTarget;
    private Uri stockPhotoUri;
    private File stockPhotoCaptureFile;
    private Uri repairPhotoUri;
    private File repairPhotoCaptureFile;
    private byte[] stockPhoto;
    private ImageView stockPhotoPreview;
    private AiProviderStore aiProviderStore;
    private RepairSecretStore repairSecretStore;
    private LocalUserStore localUserStore;
    private LocalUserStore.User currentUser;
    private LocalUserStore.User biometricUser;
    private TextToSpeech textToSpeech;
    private boolean ttsReady;
    private long backgroundAt;
    private char[] pendingBackupPassword;
    private static final int REQ_CSV_EXPORT = 19;
    private String pendingCsvType;
    private static final int LOCK_TIMEOUT_MS = 30_000;
    private final List<AiMessage> aiChat = new ArrayList<>();
    private final ExecutorService aiExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String aiSelectedProviderId;
    private boolean aiRequestInProgress;
    private LinearLayout aiMessagesView;
    private TextView aiStatusView;
    private TextView aiFab;
    private Dialog aiPopup;
    private EditText aiVoiceTarget;
    private final List<RepairPhoto> repairPhotos = new ArrayList<>();
    private LinearLayout repairPhotoList;

    private static final class RepairPhoto {
        final byte[] data;

        RepairPhoto(byte[] data) {
            this.data = data;
        }
    }

    private static final String[] REPAIR_ISSUES = {
            "Screen / display", "Touch", "Battery", "Charging", "Network / SIM",
            "Software", "Water damage", "Physical damage"
    };

    private static final String[] REPAIR_CHECKS = {
            "Microphone", "Earpiece", "Speaker", "Front camera", "Rear camera",
            "Charging port", "Touchscreen", "Display", "Buttons", "Wi-Fi"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new DbHelper(this).getWritableDatabase();
        aiProviderStore = new AiProviderStore(this);
        repairSecretStore = new RepairSecretStore(this);
        localUserStore = new LocalUserStore(db);
        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int languageStatus = textToSpeech.setLanguage(Locale.getDefault());
                ttsReady = languageStatus != TextToSpeech.LANG_MISSING_DATA
                        && languageStatus != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        // header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(PRI_D);
        header.setPadding(dp(16), dp(14), dp(12), dp(14));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("FixCare");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
        headerSub = new TextView(this);
        headerSub.setTextColor(Color.parseColor("#c9f0e4"));
        headerSub.setTextSize(11);
        titles.addView(title);
        titles.addView(headerSub);
        header.addView(titles, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView gear = new TextView(this);
        gear.setText("\u2699");
        gear.setTextColor(Color.WHITE);
        gear.setTextSize(22);
        gear.setPadding(dp(12), 0, dp(4), 0);
        gear.setOnClickListener(v -> showScreen("more"));
        header.addView(gear);
        TextView lock = new TextView(this);
        lock.setText("\uD83D\uDD12");
        lock.setTextColor(Color.WHITE);
        lock.setTextSize(20);
        lock.setPadding(dp(12), 0, dp(4), 0);
        lock.setContentDescription("Lock FixCare");
        lock.setOnClickListener(v -> {
            currentUser = null;
            updateRoleUi();
            showLogin();
        });
        header.addView(lock);
        root.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // scroll content
        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(14));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // bottom nav
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Color.WHITE);
        nav.setPadding(dp(4), dp(6), dp(4), dp(6));
        String[] icons = {"\uD83C\uDFE0", "\uD83D\uDED2", "\uD83D\uDD27", "\uD83D\uDCE6", "\uD83D\uDCD2", "\u22EF"};
        String[] labels = {"Home", "Sale", "Repair", "Stock", "Book", "More"};
        for (int i = 0; i < navKeys.length; i++) {
            final String key = navKeys[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(4), dp(6), dp(4), dp(6));
            TextView ic = new TextView(this);
            ic.setText(icons[i]);
            ic.setTextSize(20);
            ic.setGravity(Gravity.CENTER);
            TextView lb = new TextView(this);
            lb.setText(labels[i]);
            lb.setTextSize(10);
            lb.setGravity(Gravity.CENTER);
            item.addView(ic);
            item.addView(lb);
            item.setOnClickListener(v -> showScreen(key));
            nav.addView(item, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            navViews.add(new TextView[]{ic, lb});
            navItems.add(item);
        }
        root.addView(nav, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout appFrame = new FrameLayout(this);
        appFrame.addView(root, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        aiFab = new TextView(this);
        aiFab.setText("\u2728");
        aiFab.setTextSize(24);
        aiFab.setTextColor(Color.WHITE);
        aiFab.setGravity(Gravity.CENTER);
        aiFab.setElevation(dp(8));
        aiFab.setBackground(rounded(PRI, 28));
        aiFab.setContentDescription("Open AI chat; drag to move");
        FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        fabParams.setMargins(0, 0, dp(18), dp(82));
        appFrame.addView(aiFab, fabParams);
        aiFab.setOnClickListener(v -> openAiPopup());
        aiFab.setOnTouchListener((view, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    view.setTag(new float[]{event.getRawX(), event.getRawY(), view.getX(), view.getY(), 0f});
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float[] start = (float[]) view.getTag();
                    float dx = event.getRawX() - start[0];
                    float dy = event.getRawY() - start[1];
                    start[4] = Math.max(start[4], Math.abs(dx) + Math.abs(dy));
                    float maxX = Math.max(0, appFrame.getWidth() - view.getWidth());
                    float maxY = Math.max(0, appFrame.getHeight() - view.getHeight());
                    view.setX(Math.max(0, Math.min(maxX, start[2] + dx)));
                    view.setY(Math.max(0, Math.min(maxY, start[3] + dy)));
                    return true;
                case MotionEvent.ACTION_UP:
                    float[] touch = (float[]) view.getTag();
                    if (touch[4] < dp(12)) view.performClick();
                    return true;
                default:
                    return true;
            }
        });
        setContentView(appFrame);
        loadSettingsHeader();
        showScreen("home");
        if (!localUserStore.hasUsers()) showOwnerSetup();
        else showLogin();
    }

    // ---------- helpers ----------
    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private boolean isValidDate(String value) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setLenient(false);
            Date parsed = format.parse(value);
            return parsed != null && value.equals(format.format(parsed));
        } catch (Exception e) {
            return false;
        }
    }

    private String money(double v) {
        String s = (v == Math.floor(v)) ? String.format(Locale.US, "%,.0f", v) : String.format(Locale.US, "%,.2f", v);
        return "\u20b9" + s;
    }

    private double pd(EditText e) {
        String s = e.getText().toString().trim();
        if (s.isEmpty()) return 0;
        try {
            double value = Double.parseDouble(s);
            return Double.isNaN(value) || Double.isInfinite(value) || value < 0 ? Double.NaN : value;
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private int quantity(EditText e) {
        try {
            int value = Integer.parseInt(e.getText().toString().trim());
            return value > 0 ? value : 0;
        } catch (NumberFormatException e1) {
            return 0;
        }
    }

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_SHORT).show();
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(Color.WHITE, 16));
        c.setElevation(dp(1));
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(14);
        c.setLayoutParams(p);
        return c;
    }

    private TextView h(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setTextColor(TXT);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, 0, 0, dp(10));
        return t;
    }

    private TextView lbl(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(MUT);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private EditText in(String hint, boolean numeric) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(15);
        e.setHintTextColor(Color.rgb(148, 163, 184));
        e.setBackground(rounded(Color.rgb(248, 250, 252), 10));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (numeric) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(8);
        e.setLayoutParams(p);
        return e;
    }

    private TextView btn(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(color, 12));
        t.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(4);
        p.bottomMargin = dp(4);
        t.setLayoutParams(p);
        t.setClickable(true);
        return t;
    }

    private double sum(String sql, String... args) {
        Cursor c = db.rawQuery(sql, args);
        double v = 0;
        if (c.moveToFirst()) v = c.getDouble(0);
        c.close();
        return v;
    }

    private void loadSettingsHeader() {
        String phone = getSetting("phone", "");
        headerSub.setText(phone.isEmpty() ? "Mobile Sales & Service POS" : phone);
    }

    private String getSetting(String k, String def) {
        Cursor c = db.rawQuery("SELECT value FROM settings WHERE key=?", new String[]{k});
        String v = def;
        if (c.moveToFirst()) v = c.getString(0);
        c.close();
        return v;
    }

    private void setSetting(String k, String v) {
        ContentValues cv = new ContentValues();
        cv.put("key", k);
        cv.put("value", v);
        db.insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private void reopenDatabase() {
        db = new DbHelper(this).getWritableDatabase();
        localUserStore = new LocalUserStore(db);
    }

    private void addItem(LinearLayout box, String title, String sub, String amt, int amtColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14);
        t.setTextColor(TXT);
        t.setTypeface(null, Typeface.BOLD);
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextSize(12);
        s.setTextColor(MUT);
        tx.addView(t);
        tx.addView(s);
        row.addView(tx, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        if (amt != null) {
            TextView a = new TextView(this);
            a.setText(amt);
            a.setTextSize(14);
            a.setTypeface(null, Typeface.BOLD);
            a.setTextColor(amtColor);
            a.setGravity(Gravity.END);
            row.addView(a);
        }
        box.addView(row);
    }

    private void showScreen(String s) {
        if (currentUser != null && !canOpenScreen(s)) {
            toast("Your " + currentUser.role + " role cannot open this section");
            s = firstAllowedScreen();
        }
        screen = s;
        content.removeAllViews();
        // nav highlight
        for (int i = 0; i < navKeys.length; i++) {
            navItems.get(i).setVisibility(currentUser == null || canOpenScreen(navKeys[i]) ? View.VISIBLE : View.GONE);
            boolean on = navKeys[i].equals("ai".equals(s) ? "more" : s);
            int col = on ? PRI : MUT;
            navViews.get(i)[0].setTextColor(col);
            navViews.get(i)[1].setTextColor(col);
        }
        switch (s) {
            case "home": buildHome(); break;
            case "sale": buildSale(); break;
            case "repair": buildRepair(); break;
            case "stock": buildStock(); break;
            case "ledger": buildLedger(); break;
            case "ai": buildAi(); break;
            default: buildMore(); break;
        }
        // scroll to top
        View parent = (View) content.getParent();
        if (parent instanceof ScrollView) ((ScrollView) parent).scrollTo(0, 0);
    }

    private boolean canOpenScreen(String target) {
        if (currentUser == null || "owner".equals(currentUser.role)) return true;
        if ("technician".equals(currentUser.role)) return "repair".equals(target);
        if ("cashier".equals(currentUser.role)) return "sale".equals(target) || "stock".equals(target);
        return false;
    }

    private String firstAllowedScreen() {
        if (currentUser == null || "owner".equals(currentUser.role)) return "home";
        return "technician".equals(currentUser.role) ? "repair" : "sale";
    }

    private void showOwnerSetup() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        EditText display = in("Owner name", false);
        EditText username = in("Username (3+ characters)", false);
        EditText password = in("Password (8+ characters)", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        EditText confirmPassword = in("Confirm password", false);
        confirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirmPassword.setSaveEnabled(false);
        form.addView(display);
        form.addView(username);
        form.addView(password);
        form.addView(confirmPassword);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Create FixCare owner account")
                .setMessage("Accounts and roles are stored on this device only. Cloud sync is not enabled.")
                .setView(form).setCancelable(false)
                .setPositiveButton("Create Owner", null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = display.getText().toString().trim();
            String user = username.getText().toString().trim();
            String pass = password.getText().toString();
            if (name.isEmpty() || !pass.equals(confirmPassword.getText().toString())) {
                toast("Enter a name and matching passwords");
                return;
            }
            try {
                localUserStore.addUser(user, name, "owner", pass.toCharArray());
                dialog.dismiss();
                showLogin();
            } catch (Exception e) {
                toast(e.getMessage());
            }
        }));
        dialog.show();
    }

    private void showLogin() {
        List<LocalUserStore.User> users = localUserStore.getUsers();
        if (users.isEmpty()) {
            showOwnerSetup();
            return;
        }
        String[] names = new String[users.size()];
        for (int i = 0; i < users.size(); i++) names[i] = users.get(i).displayName + " (" + users.get(i).role + ")";
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        Spinner chooser = spinner(names);
        EditText password = in("Password", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        form.addView(chooser);
        form.addView(password);
        TextView biometric = null;
        if (getSetting("biometricUnlock", "false").equals("true") && biometricUser != null) {
            biometric = btn("Unlock with biometrics", INFO);
            form.addView(biometric);
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Unlock FixCare")
                .setView(form).setCancelable(false).setPositiveButton("Sign in", null).create();
        if (biometric != null) {
            final AlertDialog loginDialog = dialog;
            biometric.setOnClickListener(v -> authenticateBiometric(loginDialog));
        }
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                LocalUserStore.User user = localUserStore.authenticate(
                        users.get(chooser.getSelectedItemPosition()).username,
                        password.getText().toString().toCharArray());
                if (user == null) {
                    password.setText("");
                    toast("Incorrect password");
                    return;
                }
                currentUser = user;
                biometricUser = user;
                dialog.dismiss();
                updateRoleUi();
                showScreen(firstAllowedScreen());
                expireRepairSecrets();
            } catch (Exception e) {
                toast("Sign in failed: " + e.getMessage());
            }
        }));
        dialog.show();
    }

    private void authenticateBiometric(AlertDialog dialog) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            toast("Biometric unlock requires Android 9 or later; use your password");
            return;
        }
        BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("Unlock FixCare")
                .setSubtitle("Verify your identity")
                .setNegativeButton("Use password", getMainExecutor(), (d, which) -> { })
                .build();
        prompt.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                if (biometricUser == null) return;
                currentUser = biometricUser;
                dialog.dismiss();
                updateRoleUi();
                showScreen(firstAllowedScreen());
                expireRepairSecrets();
            }

            @Override
            public void onAuthenticationFailed() {
                toast("Biometric not recognized");
            }

            @Override
            public void onAuthenticationError(int errorCode, CharSequence errString) {
                if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                    toast("Biometric unlock failed: " + errString);
                }
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (currentUser != null && backgroundAt > 0
                && SystemClock.elapsedRealtime() - backgroundAt >= LOCK_TIMEOUT_MS) {
            currentUser = null;
            updateRoleUi();
            showLogin();
        }
        backgroundAt = 0;
    }

    @Override
    protected void onStop() {
        if (currentUser != null) backgroundAt = SystemClock.elapsedRealtime();
        super.onStop();
    }

    private void updateRoleUi() {
        for (int i = 0; i < navKeys.length; i++) {
            navItems.get(i).setVisibility(currentUser == null || canOpenScreen(navKeys[i]) ? View.VISIBLE : View.GONE);
        }
        if (aiFab != null) aiFab.setVisibility(currentUser == null || "owner".equals(currentUser.role) ? View.VISIBLE : View.GONE);
    }

    private void showUserManager() {
        if (currentUser == null || !"owner".equals(currentUser.role)) return;
        List<LocalUserStore.User> users = localUserStore.getUsers();
        String[] labels = new String[users.size()];
        for (int i = 0; i < users.size(); i++) {
            LocalUserStore.User user = users.get(i);
            labels[i] = user.displayName + " · " + user.role;
        }
        new AlertDialog.Builder(this).setTitle("Local users and roles")
                .setItems(labels, (dialog, which) -> {
                    LocalUserStore.User selected = users.get(which);
                    new AlertDialog.Builder(this).setTitle(selected.displayName)
                            .setItems(new String[]{"Change password", "Delete user"}, (d, action) -> {
                                if (action == 0) showChangeUserPassword(selected);
                                else confirm("Delete user " + selected.displayName + "?", () -> {
                                    try {
                                        if (selected.id == currentUser.id) throw new Exception("Sign out before deleting the active owner");
                                        localUserStore.deleteUser(selected.id);
                                        showUserManager();
                                    } catch (Exception e) {
                                        toast(e.getMessage());
                                    }
                                });
                            }).show();
                }).setPositiveButton("Add User", (dialog, which) -> showAddUser())
                .setNegativeButton("Close", null).show();
    }

    private void showChangeUserPassword(LocalUserStore.User user) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        EditText password = in("New password (8+ characters)", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        EditText confirmPassword = in("Confirm new password", false);
        confirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirmPassword.setSaveEnabled(false);
        form.addView(password);
        form.addView(confirmPassword);
        new AlertDialog.Builder(this).setTitle("Change password for " + user.displayName).setView(form)
                .setPositiveButton("Save", (dialog, which) -> {
                    if (!password.getText().toString().equals(confirmPassword.getText().toString())) {
                        toast("Passwords do not match");
                        return;
                    }
                    try {
                        localUserStore.updatePassword(user.id, password.getText().toString().toCharArray());
                        toast("Password changed");
                    } catch (Exception e) {
                        toast(e.getMessage());
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void showAddUser() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        EditText display = in("Display name", false);
        EditText username = in("Username", false);
        Spinner role = spinner(new String[]{"technician", "cashier", "owner"});
        EditText password = in("Password (8+ characters)", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        form.addView(display);
        form.addView(username);
        form.addView(role);
        form.addView(password);
        new AlertDialog.Builder(this).setTitle("Add local user").setView(form)
                .setPositiveButton("Save", (dialog, which) -> {
                    try {
                        localUserStore.addUser(username.getText().toString(), display.getText().toString(),
                                role.getSelectedItem().toString(), password.getText().toString().toCharArray());
                        showUserManager();
                    } catch (Exception e) {
                        toast(e.getMessage());
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    // ---------- HOME ----------
    private void buildHome() {
        String t = today();
        double salesAmt = sum("SELECT IFNULL(SUM(total),0) FROM sales WHERE date=?", t);
        double salesProfit = sum("SELECT IFNULL(SUM(profit),0) FROM sales WHERE date=?", t);
        double repAmt = sum("SELECT IFNULL(SUM(charge),0) FROM repairs WHERE date=?", t);
        double repProfit = sum("SELECT IFNULL(SUM(charge-partsCost),0) FROM repairs WHERE date=?", t);
        double expAmt = sum("SELECT IFNULL(SUM(amount),0) FROM expenses WHERE date=?", t);
        double net = salesProfit + repProfit - expAmt;

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(statCard("Today Sales", money(salesAmt), PRI), weightLp());
        row1.addView(statCard("Today Repairs", money(repAmt), INFO), weightLp());
        row2.addView(statCard("Today Expense", money(expAmt), WARN), weightLp());
        row2.addView(statCard("Today Profit", money(net), net < 0 ? DANGER : GREEN), weightLp());
        content.addView(row1);
        content.addView(row2);

        LinearLayout lowStock = card();
        lowStock.addView(h("⚠ Low-stock alerts"));
        Cursor low = db.rawQuery("SELECT name,qty,minQty FROM products WHERE minQty>0 AND qty<=minQty ORDER BY qty ASC LIMIT 8", null);
        int lowCount = 0;
        while (low.moveToNext()) {
            lowCount++;
            lowStock.addView(muted(low.getString(0) + ": " + low.getInt(1) + " left (minimum " + low.getInt(2) + ")"));
        }
        low.close();
        if (lowCount > 0) {
            content.addView(lowStock, 0);
        }

        LinearLayout qc = card();
        qc.addView(h("\u26A1 Quick Actions"));
        LinearLayout q1 = new LinearLayout(this);
        q1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout q2 = new LinearLayout(this);
        q2.setOrientation(LinearLayout.HORIZONTAL);
        q1.addView(quickBtn("\uD83D\uDED2", "New Sale", () -> {
            saleMode = "add";
            editingSaleId = -1;
            showScreen("sale");
        }), weightLp());
        q1.addView(quickBtn("\uD83D\uDD27", "New Repair", () -> {
            repairMode = "add";
            editingRepairId = -1;
            showScreen("repair");
        }), weightLp());
        q2.addView(quickBtn("\uD83D\uDCE6", "Add Stock", () -> showScreen("stock")), weightLp());
        q2.addView(quickBtn("\uD83D\uDCB8", "Expense", () -> showScreen("more")), weightLp());
        qc.addView(q1);
        qc.addView(q2);
        content.addView(qc);

        // pending repairs
        LinearLayout pr = card();
        pr.addView(h("\uD83D\uDD27 Pending Repairs"));
        Cursor c = db.rawQuery("SELECT id,device,customer,charge FROM repairs WHERE status!='Delivered' ORDER BY id DESC LIMIT 5", null);
        int n = 0;
        while (c.moveToNext()) {
            n++;
            String dev = c.getString(1);
            if (dev == null || dev.isEmpty()) dev = "Device";
            addItem(pr, dev + " \u00b7 " + money(c.getDouble(3)), nz(c.getString(2), "Walk-in"), null, TXT);
        }
        c.close();
        if (n == 0) pr.addView(muted("No pending repairs \uD83D\uDE0A"));
        content.addView(pr);
    }

    private LinearLayout.LayoutParams weightLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        p.rightMargin = dp(6);
        p.bottomMargin = dp(8);
        return p;
    }

    private View statCard(String label, String value, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(Color.WHITE, 14));
        c.setElevation(dp(1));
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(12);
        l.setTextColor(MUT);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(18);
        v.setTypeface(null, Typeface.BOLD);
        v.setTextColor(color);
        c.addView(l);
        c.addView(v);
        return c;
    }

    private View quickBtn(String icon, String text, Runnable onClick) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rounded(Color.parseColor("#e6f7f1"), 12));
        b.setPadding(dp(8), dp(14), dp(8), dp(14));
        TextView i = new TextView(this);
        i.setText(icon);
        i.setTextSize(22);
        i.setGravity(Gravity.CENTER);
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(PRI_D);
        t.setGravity(Gravity.CENTER);
        b.addView(i);
        b.addView(t);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private TextView muted(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(MUT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(16), 0, dp(16));
        return t;
    }

    private String nz(String s, String def) {
        return (s == null || s.isEmpty()) ? def : s;
    }

    // ---------- SALE ----------
    private void buildSale() {
        addSectionTabs("New Sale", "Sales List", saleMode,
                this::startNewSale, this::openSalesList);
        if ("list".equals(saleMode)) {
            buildSalesList();
            return;
        }

        buildSaleForm();
    }

    private void addSectionTabs(String firstTitle, String secondTitle, String selected,
                                Runnable firstAction, Runnable secondAction) {
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        TextView first = btn(firstTitle, "add".equals(selected) ? PRI : Color.parseColor("#e2e8f0"));
        TextView second = btn(secondTitle, "list".equals(selected) ? PRI : Color.parseColor("#e2e8f0"));
        first.setTextColor("add".equals(selected) ? Color.WHITE : TXT);
        second.setTextColor("list".equals(selected) ? Color.WHITE : TXT);
        LinearLayout.LayoutParams firstParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        firstParams.rightMargin = dp(6);
        LinearLayout.LayoutParams secondParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        secondParams.leftMargin = dp(6);
        tabs.addView(first, firstParams);
        tabs.addView(second, secondParams);
        first.setOnClickListener(v -> firstAction.run());
        second.setOnClickListener(v -> secondAction.run());
        content.addView(tabs);
    }

    private void startNewSale() {
        if ("add".equals(saleMode)) return;
        editingSaleId = -1;
        saleMode = "add";
        showScreen("sale");
    }

    private void openSalesList() {
        Runnable open = () -> {
            editingSaleId = -1;
            saleMode = "list";
            showScreen("sale");
        };
        if ("add".equals(saleMode)) confirm("Discard this sale form and show the sales list?", open);
        else open.run();
    }

    private void buildSaleForm() {
        boolean editing = editingSaleId > 0;
        Cursor existing = null;
        if (editing) {
            existing = db.rawQuery("SELECT customer,phone,date,pay FROM sales WHERE id=?",
                    new String[]{String.valueOf(editingSaleId)});
            if (!existing.moveToFirst()) {
                existing.close();
                editingSaleId = -1;
                saleMode = "list";
                toast("Sale no longer exists");
                showScreen("sale");
                return;
            }
        }
        LinearLayout c = card();
        c.addView(h(editing ? "Edit Sale" : "\uD83D\uDED2 New Sale"));
        final EditText cust = in("Customer name", false);
        final EditText phone = in("Phone", false);
        final EditText date = in("Date (yyyy-mm-dd)", false);
        date.setText(today());
        final EditText pay = in("Payment (Cash/UPI/Card)", false);
        pay.setText("Cash");
        if (editing) {
            cust.setText(nz(existing.getString(0), ""));
            phone.setText(nz(existing.getString(1), ""));
            date.setText(nz(existing.getString(2), today()));
            pay.setText(nz(existing.getString(3), "Cash"));
            existing.close();
        }
        c.addView(lbl("Customer")); c.addView(cust);
        c.addView(lbl("Phone")); c.addView(phone);
        c.addView(lbl("Date")); c.addView(date);
        c.addView(lbl("Payment")); c.addView(pay);
        c.addView(lbl("Items"));

        saleRows.clear();
        saleBox = new LinearLayout(this);
        saleBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(saleBox);

        TextView addBtn = btn("+ Add Item", Color.parseColor("#e2e8f0"));
        addBtn.setTextColor(TXT);
        addBtn.setOnClickListener(v -> addSaleRow(-1));
        c.addView(addBtn);

        TextView save = btn(editing ? "Save Changes" : "Save Sale", PRI);
        save.setOnClickListener(v -> saveSale(cust, phone, date, pay));
        c.addView(save);
        content.addView(c);

        if (editing) {
            Cursor items = db.rawQuery(
                    "SELECT productId,name,imei,cost,price,quantity FROM sale_items WHERE saleId=? ORDER BY id",
                    new String[]{String.valueOf(editingSaleId)});
            while (items.moveToNext()) {
                int productId = items.isNull(0) ? -1 : items.getInt(0);
                SaleRow row = addSaleRow(productId);
                row.name.setText(nz(items.getString(1), ""));
                row.imei.setText(nz(items.getString(2), ""));
                row.cost.setText(String.valueOf(items.getDouble(3)));
                row.price.setText(String.valueOf(items.getDouble(4)));
                row.quantity.setText(String.valueOf(items.getInt(5)));
            }
            items.close();
        } else {
            addSaleRow(-1);
        }
        if (saleRows.isEmpty()) addSaleRow(-1);
    }

    private void buildSalesList() {
        LinearLayout list = card();
        list.addView(h("Sales List"));
        Cursor cur = db.rawQuery("SELECT id,customer,total,pay,date FROM sales ORDER BY id DESC", null);
        int n = 0;
        while (cur.moveToNext()) {
            n++;
            int id = cur.getInt(0);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(this);
            title.setText(nz(cur.getString(1), "Walk-in") + " \u2022 " + money(cur.getDouble(2)));
            title.setTextSize(14);
            title.setTypeface(null, Typeface.BOLD);
            title.setTextColor(TXT);
            TextView subtitle = new TextView(this);
            subtitle.setText(nz(cur.getString(4), "") + " \u2022 " + nz(cur.getString(3), "Cash"));
            subtitle.setTextSize(12);
            subtitle.setTextColor(MUT);
            details.addView(title);
            details.addView(subtitle);
            row.addView(details, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            TextView edit = btn("Edit", INFO);
            edit.setOnClickListener(v -> {
                editingSaleId = id;
                saleMode = "add";
                showScreen("sale");
            });
            row.addView(edit, new LinearLayout.LayoutParams(dp(82), LayoutParams.WRAP_CONTENT));
            TextView receipt = btn("Receipt", PRI);
            receipt.setOnClickListener(v -> shareSaleReceipt(id));
            row.addView(receipt);
            list.addView(row);
        }
        cur.close();
        if (n == 0) list.addView(muted("No sales yet"));
        content.addView(list);
    }

    private SaleRow addSaleRow(int existingProductId) {
        SaleRow r = new SaleRow();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(4), 0, dp(8));

        List<Integer> productIds = new ArrayList<>();
        r.productIds = productIds;
        List<String> productLabels = new ArrayList<>();
        productIds.add(-1);
        productLabels.add("Manual item (not linked to stock)");
        Cursor products;
        if (existingProductId > 0) {
            products = db.rawQuery("SELECT id,name,qty,price FROM products WHERE qty>0 OR id=? ORDER BY name",
                    new String[]{String.valueOf(existingProductId)});
        } else {
            products = db.rawQuery("SELECT id,name,qty,price FROM products WHERE qty>0 ORDER BY name", null);
        }
        while (products.moveToNext()) {
            productIds.add(products.getInt(0));
            productLabels.add(products.getString(1) + " \u2022 Qty " + products.getInt(2)
                    + " \u2022 " + money(products.getDouble(3)));
        }
        products.close();
        Spinner stockItem = new Spinner(this);
        r.stockItem = stockItem;
        ArrayAdapter<String> stockAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, productLabels);
        stockAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        stockItem.setAdapter(stockAdapter);
        row.addView(stockItem);
        r.name = in("Item name", false);
        row.addView(r.name);
        r.imei = in("IMEI (optional)", false);
        row.addView(r.imei);
        row.addView(scanBtn(r.imei));
        LinearLayout amounts = new LinearLayout(this);
        amounts.setOrientation(LinearLayout.HORIZONTAL);
        r.cost = in("Cost", true);
        r.cost.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        r.price = in("Price", true);
        r.price.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        r.quantity = in("Qty", true);
        r.quantity.setText("1");
        r.quantity.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        stockItem.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                r.productId = productIds.get(position);
                if (r.productId > 0) {
                    Cursor selected = db.rawQuery("SELECT name,cost,price,imei FROM products WHERE id=?",
                            new String[]{String.valueOf(r.productId)});
                    if (selected.moveToFirst()) {
                        r.name.setText(selected.getString(0));
                        r.cost.setText(String.valueOf(selected.getDouble(1)));
                        r.price.setText(String.valueOf(selected.getDouble(2)));
                        r.imei.setText(nz(selected.getString(3), ""));
                        r.quantity.setText("1");
                    }
                    selected.close();
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        if (existingProductId > 0) {
            int selected = productIds.indexOf(existingProductId);
            if (selected > 0) stockItem.setSelection(selected);
        }
        amounts.addView(r.cost);
        amounts.addView(r.price);
        amounts.addView(r.quantity);
        row.addView(amounts);
        TextView remove = muted("Remove item");
        remove.setTextColor(DANGER);
        remove.setGravity(Gravity.END);
        remove.setPadding(0, dp(2), 0, dp(4));
        remove.setOnClickListener(v -> {
            if (saleRows.size() <= 1) {
                r.name.setText("");
                r.imei.setText("");
                r.cost.setText("");
                r.price.setText("");
                r.quantity.setText("1");
                stockItem.setSelection(0);
                r.productId = -1;
            } else {
                saleRows.remove(r);
                saleBox.removeView(row);
            }
        });
        row.addView(remove);
        saleBox.addView(row);
        saleRows.add(r);
        return r;
    }

    private void saveSale(EditText cust, EditText phone, EditText date, EditText pay) {
        double total = 0, cost = 0;
        List<SaleLine> items = new ArrayList<>();
        for (SaleRow r : saleRows) {
            String name = r.name.getText().toString().trim();
            double c = pd(r.cost), p = pd(r.price);
            if (name.isEmpty()) continue;
            int qty = quantity(r.quantity);
            if (Double.isNaN(c) || Double.isNaN(p) || p <= 0 || qty == 0) {
                toast("Enter valid cost, selling price, and quantity for each item");
                return;
            }
            SaleLine item = new SaleLine();
            item.productId = r.productId;
            item.quantity = qty;
            item.name = name;
            item.imei = r.imei.getText().toString().trim();
            item.cost = c;
            item.price = p;
            items.add(item);
            total += p * qty;
            cost += c * qty;
        }
        if (items.isEmpty()) { toast("Add at least one item"); return; }
        String d = date.getText().toString().trim();
        if (!isValidDate(d)) { toast("Enter date as YYYY-MM-DD"); return; }
        ContentValues cv = new ContentValues();
        cv.put("date", d);
        cv.put("customer", cust.getText().toString().trim());
        cv.put("phone", phone.getText().toString().trim());
        cv.put("pay", nz(pay.getText().toString().trim(), "Cash"));
        cv.put("total", total);
        cv.put("cost", cost);
        cv.put("profit", total - cost);
        String failure = null;
        int saleBeingEdited = editingSaleId;
        db.beginTransaction();
        try {
            long saleId;
            if (saleBeingEdited > 0) {
                Cursor previousItems = db.rawQuery(
                        "SELECT productId,quantity FROM sale_items WHERE saleId=?",
                        new String[]{String.valueOf(saleBeingEdited)});
                try {
                    while (previousItems.moveToNext()) {
                        if (!previousItems.isNull(0)) {
                            android.database.sqlite.SQLiteStatement restore = db.compileStatement(
                                    "UPDATE products SET qty=qty+? WHERE id=?");
                            restore.bindLong(1, previousItems.getInt(1));
                            restore.bindLong(2, previousItems.getInt(0));
                            restore.executeUpdateDelete();
                            restore.close();
                        }
                    }
                } finally {
                    previousItems.close();
                }
                if (db.update("sales", cv, "id=?", new String[]{String.valueOf(saleBeingEdited)}) != 1) {
                    throw new IllegalStateException("Sale no longer exists");
                }
                db.delete("sale_items", "saleId=?", new String[]{String.valueOf(saleBeingEdited)});
                saleId = saleBeingEdited;
            } else {
                saleId = db.insert("sales", null, cv);
                if (saleId == -1) throw new IllegalStateException("Could not save sale");
            }
            for (SaleLine item : items) {
                ContentValues icv = new ContentValues();
                icv.put("saleId", saleId);
                icv.put("name", item.name);
                icv.put("imei", item.imei);
                icv.put("cost", item.cost);
                icv.put("price", item.price);
                icv.put("quantity", item.quantity);
                if (item.productId > 0) {
                    icv.put("productId", item.productId);
                    android.database.sqlite.SQLiteStatement update = db.compileStatement(
                            "UPDATE products SET qty=qty-? WHERE id=? AND qty>=?");
                    update.bindLong(1, item.quantity);
                    update.bindLong(2, item.productId);
                    update.bindLong(3, item.quantity);
                    int changed = update.executeUpdateDelete();
                    update.close();
                    if (changed != 1) throw new IllegalStateException("Not enough stock for " + item.name);
                } else {
                    icv.putNull("productId");
                }
                if (db.insert("sale_items", null, icv) == -1) {
                    throw new IllegalStateException("Could not save sale item");
                }
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            failure = e.getMessage();
        } finally {
            db.endTransaction();
        }
        if (failure != null) {
            toast(failure);
            return;
        }
        editingSaleId = -1;
        saleMode = "list";
        toast("Sale saved \u2713");
        showScreen("sale");
    }

    // ---------- REPAIR ----------
    private void buildRepair() {
        addSectionTabs("New Repair", "Repair List", repairMode,
                this::startNewRepair, this::openRepairsList);
        if ("list".equals(repairMode)) {
            buildRepairsList();
            return;
        }

        buildRepairForm();
    }

    private void startNewRepair() {
        if ("add".equals(repairMode)) return;
        editingRepairId = -1;
        editingRepairStatus = "Pending";
        repairPhotos.clear();
        repairMode = "add";
        showScreen("repair");
    }

    private void openRepairsList() {
        Runnable open = () -> {
            editingRepairId = -1;
            repairPhotos.clear();
            repairMode = "list";
            showScreen("repair");
        };
        if ("add".equals(repairMode)) confirm("Discard this repair form and show the repair list?", open);
        else open.run();
    }

    private void buildRepairForm() {
        boolean editing = editingRepairId > 0;
        Cursor existing = null;
        String oldSecretRef = null;
        String savedIssues = null;
        String savedChecks = null;
        String savedExpiry = null;
        String savedDueDate = null;
        String savedWarranty = null;
        String savedConsentName = null;
        String savedConsentAt = null;
        JSONObject savedSecrets = null;
        if (editing) {
            existing = db.rawQuery(
                    "SELECT date,customer,phone,device,imei,issue,partsCost,charge,status,issues,checks,secretRef,secretExpiresAt,dueDate,warrantyUntil,consentName,consentAt FROM repairs WHERE id=?",
                    new String[]{String.valueOf(editingRepairId)});
            if (!existing.moveToFirst()) {
                existing.close();
                editingRepairId = -1;
                repairMode = "list";
                toast("Repair job no longer exists");
                showScreen("repair");
                return;
            }
            oldSecretRef = existing.getString(11);
            savedIssues = existing.getString(9);
            savedChecks = existing.getString(10);
            savedExpiry = existing.getString(12);
            savedDueDate = existing.getString(13);
            savedWarranty = existing.getString(14);
            savedConsentName = existing.getString(15);
            savedConsentAt = existing.getString(16);
            repairPhotos.clear();
            Cursor photos = db.rawQuery("SELECT photo FROM repair_photos WHERE repairId=? ORDER BY id",
                    new String[]{String.valueOf(editingRepairId)});
            while (photos.moveToNext()) {
                byte[] data = photos.getBlob(0);
                if (data != null) repairPhotos.add(new RepairPhoto(data));
            }
            photos.close();
            if (oldSecretRef != null) {
                try {
                    savedSecrets = repairSecretStore.load(oldSecretRef);
                } catch (Exception e) {
                    toast("Could not read saved repair access details: " + e.getMessage());
                }
            }
        }
        LinearLayout c = card();
        c.addView(h(editing ? "Edit Repair Job" : "\uD83D\uDD27 New Repair Job"));
        final EditText cust = in("Customer name", false);
        final EditText phone = in("Phone", false);
        final EditText device = in("Device model", false);
        final EditText imei = in("IMEI (optional)", false);
        final EditText issue = in("Issue / complaint", false);
        final EditText parts = in("Parts cost", true);
        final EditText charge = in("Service charge", true);
        final EditText date = in("Date", false);
        final EditText dueDate = in("Expected completion (YYYY-MM-DD)", false);
        final EditText warrantyUntil = in("Warranty valid until (YYYY-MM-DD, optional)", false);
        final EditText secretExpiry = in("Erase access details on (YYYY-MM-DD)", false);
        final EditText consentName = in("Customer name/signature for consent", false);
        final Spinner status = spinner(new String[]{"Pending", "Delivered", "Cancelled"});
        final Spinner lockType = spinner(new String[]{"None", "PIN code", "Pattern"});
        final EditText lockValue = in("PIN or pattern sequence (stored encrypted)", false);
        lockValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        lockValue.setSaveEnabled(false);
        final EditText cloudId = in("iCloud / Apple ID (ID only; never enter a password)", false);
        cloudId.setSaveEnabled(false);
        final CheckBox consent = new CheckBox(this);
        consent.setText("Customer consents to securely storing access details until delivered, cancelled, or the expiry date");
        consent.setTextColor(TXT);
        consent.setTextSize(13);
        date.setText(today());
        ArrayList<CheckBox> issueOptions = new ArrayList<>();
        JSONObject oldIssues = parseJsonObject(savedIssues);
        LinearLayout issuesBox = new LinearLayout(this);
        issuesBox.setOrientation(LinearLayout.VERTICAL);
        for (String option : REPAIR_ISSUES) {
            CheckBox check = new CheckBox(this);
            check.setText(option);
            check.setTextColor(TXT);
            check.setChecked(oldIssues.optBoolean(option, false));
            issueOptions.add(check);
            issuesBox.addView(check);
        }
        JSONObject oldChecks = parseJsonObject(savedChecks);
        ArrayList<Spinner> checkControls = new ArrayList<>();
        LinearLayout checksBox = new LinearLayout(this);
        checksBox.setOrientation(LinearLayout.VERTICAL);
        for (String name : REPAIR_CHECKS) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = lbl(name);
            row.addView(label, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            Spinner test = spinner(new String[]{"Not checked", "Working", "Not working"});
            String previous = oldChecks.optString(name, "Not checked");
            if ("Working".equals(previous)) test.setSelection(1);
            else if ("Not working".equals(previous)) test.setSelection(2);
            row.addView(test, new LinearLayout.LayoutParams(dp(145), LayoutParams.WRAP_CONTENT));
            checksBox.addView(row);
            checkControls.add(test);
        }
        repairPhotoList = new LinearLayout(this);
        repairPhotoList.setOrientation(LinearLayout.VERTICAL);
        if (editing) {
            date.setText(nz(existing.getString(0), today()));
            dueDate.setText(nz(savedDueDate, ""));
            warrantyUntil.setText(nz(savedWarranty, ""));
            secretExpiry.setText(nz(savedExpiry, ""));
            consentName.setText(nz(savedConsentName, ""));
            cust.setText(nz(existing.getString(1), ""));
            phone.setText(nz(existing.getString(2), ""));
            device.setText(nz(existing.getString(3), ""));
            imei.setText(nz(existing.getString(4), ""));
            issue.setText(nz(existing.getString(5), ""));
            parts.setText(String.valueOf(existing.getDouble(6)));
            charge.setText(String.valueOf(existing.getDouble(7)));
            editingRepairStatus = nz(existing.getString(8), "Pending");
            if ("Delivered".equals(editingRepairStatus)) status.setSelection(1);
            else if ("Cancelled".equals(editingRepairStatus)) status.setSelection(2);
            existing.close();
        }
        if (savedSecrets != null) {
            lockType.setSelection("PIN code".equals(savedSecrets.optString("lockType")) ? 1
                    : ("Pattern".equals(savedSecrets.optString("lockType")) ? 2 : 0));
            lockValue.setText(savedSecrets.optString("lockValue", ""));
            cloudId.setText(savedSecrets.optString("cloudId", ""));
        }
        consent.setChecked(savedConsentAt != null);
        final String originalConsentAt = savedConsentAt;
        final String originalConsentName = savedConsentName;
        final boolean[] consentReaffirmed = {false};
        consent.setOnCheckedChangeListener((button, checked) -> consentReaffirmed[0] = true);
        c.addView(lbl("Customer")); c.addView(cust);
        c.addView(lbl("Phone")); c.addView(phone);
        c.addView(lbl("Device")); c.addView(device);
        c.addView(lbl("IMEI")); c.addView(imei);
        c.addView(scanBtn(imei));
        c.addView(lbl("Common issues (select all that apply)"));
        c.addView(issuesBox);
        c.addView(lbl("Issue / additional notes")); c.addView(issue);
        c.addView(lbl("Device checks"));
        c.addView(muted("Choose Working, Not working, or Not checked for each component."));
        c.addView(checksBox);
        c.addView(lbl("Phone photos (condition / complaint)"));
        TextView takePhoto = btn("\uD83D\uDCF7 Take Photo", INFO);
        takePhoto.setOnClickListener(v -> startRepairPhotoCamera());
        TextView choosePhoto = btn("\uD83D\uDDBC Choose Photo", INFO);
        choosePhoto.setOnClickListener(v -> chooseRepairPhoto());
        c.addView(takePhoto);
        c.addView(choosePhoto);
        c.addView(repairPhotoList);
        renderRepairPhotos();
        c.addView(lbl("Phone lock (optional)"));
        c.addView(lockType);
        c.addView(lockValue);
        c.addView(lbl("Apple / iCloud account"));
        c.addView(cloudId);
        c.addView(lbl("Access-detail expiry"));
        c.addView(secretExpiry);
        c.addView(lbl("Customer consent record"));
        c.addView(consentName);
        c.addView(muted("Ask the customer first. Only the account ID is accepted, never an Apple ID password. Details are encrypted on this device, excluded from backup and AI, and erased when delivered, cancelled, or on the chosen expiry date."));
        c.addView(consent);
        c.addView(lbl("Parts Cost")); c.addView(parts);
        c.addView(lbl("Service Charge")); c.addView(charge);
        c.addView(lbl("Date")); c.addView(date);
        c.addView(lbl("Expected Completion")); c.addView(dueDate);
        c.addView(lbl("Warranty Until")); c.addView(warrantyUntil);
        c.addView(lbl("Status")); c.addView(status);

        final String priorSecretRef = oldSecretRef;
        TextView save = btn(editing ? "Save Changes" : "Save Repair", PRI);
        save.setOnClickListener(v -> {
            String dev = device.getText().toString().trim();
            String cu = cust.getText().toString().trim();
            if (dev.isEmpty() && cu.isEmpty()) { toast("Enter device or customer"); return; }
            double partsValue = pd(parts), chargeValue = pd(charge);
            String repairDate = date.getText().toString().trim();
            if (Double.isNaN(partsValue) || Double.isNaN(chargeValue)) {
                toast("Enter valid non-negative repair amounts");
                return;
            }
            if (!isValidDate(repairDate)) { toast("Enter date as YYYY-MM-DD"); return; }
            String selectedStatus = status.getSelectedItem().toString();
            String selectedLockType = lockType.getSelectedItem().toString();
            String lockSecret = lockValue.getText().toString().trim();
            String accountId = cloudId.getText().toString().trim();
            String expiryDate = secretExpiry.getText().toString().trim();
            String signedBy = consentName.getText().toString().trim();
            String due = dueDate.getText().toString().trim();
            String warranty = warrantyUntil.getText().toString().trim();
            boolean hasSecret = !lockSecret.isEmpty() || !accountId.isEmpty();
            if (hasSecret && !consent.isChecked()) {
                toast("Get customer consent before storing access details");
                return;
            }
            if (!lockSecret.isEmpty() && "None".equals(selectedLockType)) {
                toast("Choose PIN code or Pattern for the phone lock");
                return;
            }
            if (hasSecret && (!isValidDate(expiryDate) || expiryDate.compareTo(today()) < 0)) {
                toast("Choose an access-detail expiry date today or later");
                return;
            }
            if (consent.isChecked() && signedBy.isEmpty()) {
                toast("Record the consenting customer's name");
                return;
            }
            if (!due.isEmpty() && !isValidDate(due)) { toast("Enter expected completion as YYYY-MM-DD"); return; }
            if (!warranty.isEmpty() && !isValidDate(warranty)) { toast("Enter warranty date as YYYY-MM-DD"); return; }
            String secretRef = "Pending".equals(selectedStatus) && hasSecret && consent.isChecked()
                    ? (priorSecretRef == null ? UUID.randomUUID().toString() : priorSecretRef) : null;
            String savedSecretExpiry = secretRef == null ? null : expiryDate;
            if (priorSecretRef != null && !priorSecretRef.equals(secretRef)) {
                try {
                    repairSecretStore.delete(priorSecretRef);
                } catch (Exception e) {
                    toast("Could not erase old access details: " + e.getMessage());
                    return;
                }
            }
            ContentValues cv = new ContentValues();
            cv.put("date", repairDate);
            cv.put("customer", cu);
            cv.put("phone", phone.getText().toString().trim());
            cv.put("device", dev);
            cv.put("imei", imei.getText().toString().trim());
            cv.put("issue", issue.getText().toString().trim());
            cv.put("issues", buildIssueJson(issueOptions).toString());
            JSONObject checks = new JSONObject();
            try {
                for (int i = 0; i < REPAIR_CHECKS.length; i++) {
                    checks.put(REPAIR_CHECKS[i], checkControls.get(i).getSelectedItem().toString());
                }
            } catch (Exception e) {
                toast("Could not save device check results");
                return;
            }
            cv.put("checks", checks.toString());
            cv.put("partsCost", partsValue);
            cv.put("charge", chargeValue);
            cv.put("status", selectedStatus);
            if (due.isEmpty()) cv.putNull("dueDate"); else cv.put("dueDate", due);
            if (warranty.isEmpty()) cv.putNull("warrantyUntil"); else cv.put("warrantyUntil", warranty);
            if (signedBy.isEmpty() || !consent.isChecked()) {
                cv.putNull("consentAt");
                cv.putNull("consentName");
            } else {
                String consentTime = originalConsentAt != null
                        && signedBy.equals(originalConsentName) && !consentReaffirmed[0]
                        ? originalConsentAt
                        : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
                cv.put("consentAt", consentTime);
                cv.put("consentName", signedBy);
            }
            if (savedSecretExpiry == null) cv.putNull("secretExpiresAt"); else cv.put("secretExpiresAt", savedSecretExpiry);
            if (secretRef == null) cv.putNull("secretRef"); else cv.put("secretRef", secretRef);
            int repairId = editingRepairId;
            db.beginTransaction();
            try {
                if (editing) {
                    if (db.update("repairs", cv, "id=?", new String[]{String.valueOf(repairId)}) != 1) {
                        throw new Exception("Could not update repair job");
                    }
                } else {
                    long inserted = db.insert("repairs", null, cv);
                    if (inserted == -1) throw new Exception("Could not save repair job");
                    repairId = (int) inserted;
                }
                if (!editing) addRepairEvent(repairId, selectedStatus, "Repair job created");
                else if (!selectedStatus.equals(editingRepairStatus)) addRepairEvent(repairId, selectedStatus, "Status changed");
                db.delete("repair_photos", "repairId=?", new String[]{String.valueOf(repairId)});
                for (RepairPhoto photo : repairPhotos) {
                    ContentValues photoValues = new ContentValues();
                    photoValues.put("repairId", repairId);
                    photoValues.put("photo", photo.data);
                    if (db.insert("repair_photos", null, photoValues) == -1) {
                        throw new Exception("Could not save repair photo");
                    }
                }
                db.setTransactionSuccessful();
            } catch (Exception e) {
                toast(e.getMessage());
                return;
            } finally {
                db.endTransaction();
            }
            String secretWarning = null;
            if (secretRef != null) {
                JSONObject secrets = new JSONObject();
                try {
                    secrets.put("lockType", lockSecret.isEmpty() ? "" : selectedLockType);
                    secrets.put("lockValue", lockSecret);
                    secrets.put("cloudId", accountId);
                    repairSecretStore.save(secretRef, secrets);
                } catch (Exception e) {
                    try {
                        repairSecretStore.delete(secretRef);
                        ContentValues clearSecret = new ContentValues();
                        clearSecret.putNull("secretRef");
                        if (db.update("repairs", clearSecret, "id=?", new String[]{String.valueOf(repairId)}) != 1) {
                            throw new Exception("Could not clear the repair reference");
                        }
                        secretWarning = "Secure access details could not be stored and were cleared";
                    } catch (Exception clearError) {
                        secretWarning = "Secure detail cleanup failed: " + clearError.getMessage();
                    }
                }
                if (secretWarning == null) scheduleRepairSecretExpiry(repairId, secretRef, savedSecretExpiry);
                else cancelRepairSecretExpiry(repairId, secretRef);
            } else if (priorSecretRef != null) {
                cancelRepairSecretExpiry(editingRepairId > 0 ? editingRepairId : -1, priorSecretRef);
            }
            editingRepairId = -1;
            repairPhotos.clear();
            repairMode = "list";
            toast(secretWarning == null ? "Repair job saved \u2713" : "Repair saved. " + secretWarning);
            showScreen("repair");
        });
        c.addView(save);
        content.addView(c);
    }

    private Spinner spinner(String[] options) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    private JSONObject parseJsonObject(String value) {
        if (value == null || value.trim().isEmpty()) return new JSONObject();
        try {
            return new JSONObject(value);
        } catch (Exception e) {
            toast("Saved repair checklist was invalid and has been reset");
            return new JSONObject();
        }
    }

    private JSONObject buildIssueJson(List<CheckBox> options) {
        JSONObject selected = new JSONObject();
        try {
            for (CheckBox option : options) selected.put(option.getText().toString(), option.isChecked());
        } catch (Exception e) {
            toast("Could not read selected repair issues");
        }
        return selected;
    }

    private void startRepairPhotoCamera() {
        try {
            File dir = new File(getCacheDir(), "repair_photos");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create photo directory");
            repairPhotoCaptureFile = new File(dir, "repair_" + System.currentTimeMillis() + ".jpg");
            repairPhotoUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", repairPhotoCaptureFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, repairPhotoUri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQ_REPAIR_PHOTO_CAMERA);
        } catch (Exception e) {
            deleteRepairPhotoCapture();
            toast("Camera not available on this device");
        }
    }

    private void chooseRepairPhoto() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            startActivityForResult(intent, REQ_REPAIR_PHOTO_PICK);
        } catch (Exception e) {
            toast("Photo picker not available on this device");
        }
    }

    private void setRepairPhoto(Uri uri) {
        try {
            byte[] photo = readStockPhoto(uri);
            if (photo == null) throw new Exception("Could not load photo");
            repairPhotos.add(new RepairPhoto(photo));
            renderRepairPhotos();
        } catch (Exception e) {
            toast("Could not load repair photo: " + e.getMessage());
        }
    }

    private void renderRepairPhotos() {
        if (repairPhotoList == null) return;
        repairPhotoList.removeAllViews();
        for (int i = 0; i < repairPhotos.size(); i++) {
            final int index = i;
            RepairPhoto photo = repairPhotos.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            ImageView image = new ImageView(this);
            image.setImageBitmap(decodeThumbnail(photo.data));
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(image, new LinearLayout.LayoutParams(dp(76), dp(76)));
            TextView remove = btn("Remove photo", DANGER);
            remove.setOnClickListener(v -> {
                repairPhotos.remove(index);
                renderRepairPhotos();
            });
            row.addView(remove);
            repairPhotoList.addView(row);
        }
        if (repairPhotos.isEmpty()) repairPhotoList.addView(muted("No photos attached"));
    }

    private void deleteRepairPhotoCapture() {
        if (repairPhotoCaptureFile != null && repairPhotoCaptureFile.exists()) repairPhotoCaptureFile.delete();
        repairPhotoCaptureFile = null;
        repairPhotoUri = null;
    }

    private void buildRepairsList() {
        LinearLayout list = card();
        list.addView(h("Repair List"));
        Cursor cur = db.rawQuery("SELECT id,date,device,customer,issue,charge,status FROM repairs ORDER BY id DESC", null);
        int n = 0;
        while (cur.moveToNext()) {
            n++;
            final int id = cur.getInt(0);
            String dev = nz(cur.getString(2), "Device");
            String st = cur.getString(6);
            LinearLayout rowWrap = new LinearLayout(this);
            rowWrap.setOrientation(LinearLayout.VERTICAL);
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(dev + " \u00b7 " + money(cur.getDouble(5)));
            t.setTextSize(14); t.setTypeface(null, Typeface.BOLD); t.setTextColor(TXT);
            TextView s = new TextView(this);
            s.setText(nz(cur.getString(3), "Walk-in") + " \u2022 " + nz(cur.getString(4), "")
                    + " \u2022 " + nz(cur.getString(1), "") + " \u2022 " + st);
            s.setTextSize(12);
            s.setTextColor("Delivered".equals(st) ? GREEN : WARN);
            tx.addView(t); tx.addView(s);
            rowWrap.addView(tx);
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            TextView edit = btn("Edit", INFO);
            edit.setOnClickListener(v -> {
                editingRepairId = id;
                editingRepairStatus = nz(st, "Pending");
                repairMode = "add";
                showScreen("repair");
            });
            actions.addView(edit, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            TextView history = btn("History", Color.parseColor("#e2e8f0"));
            history.setTextColor(TXT);
            history.setOnClickListener(v -> showRepairHistory(id));
            actions.addView(history, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            TextView updateCustomer = btn("Notify", INFO);
            updateCustomer.setOnClickListener(v -> shareRepairStatus(id));
            actions.addView(updateCustomer, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            TextView receipt = btn("Receipt", PRI);
            receipt.setOnClickListener(v -> shareRepairReceipt(id));
            actions.addView(receipt, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            if (!"Cancelled".equals(st)) {
                TextView tog = new TextView(this);
                tog.setText("Delivered".equals(st) ? "\u21BA" : "\u2713");
                tog.setBackground(rounded(Color.parseColor("#e2e8f0"), 8));
                tog.setPadding(dp(12), dp(6), dp(12), dp(6));
                tog.setTextSize(16);
                tog.setOnClickListener(v -> {
                    String next = "Delivered".equals(st) ? "Pending" : "Delivered";
                    setRepairStatus(id, next);
                });
                actions.addView(tog, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            }
            if ("Pending".equals(st)) {
                TextView cancel = btn("Cancel", DANGER);
                cancel.setOnClickListener(v -> confirm("Cancel this repair and erase its stored access details?", () -> {
                    setRepairStatus(id, "Cancelled");
                }));
                actions.addView(cancel, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            }
            TextView del = new TextView(this);
            del.setText("\uD83D\uDDD1");
            del.setBackground(rounded(Color.parseColor("#fee2e2"), 8));
            del.setPadding(dp(9), dp(6), dp(9), dp(6));
            del.setOnClickListener(v -> confirm("Delete this repair job?", () -> {
                deleteRepair(id);
            }));
            actions.addView(del, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            rowWrap.addView(actions);
            list.addView(rowWrap);
        }
        cur.close();
        if (n == 0) list.addView(muted("No repair jobs yet"));
        content.addView(list);
    }

    private boolean setRepairStatus(int id, String status) {
        Cursor cursor = db.rawQuery("SELECT secretRef,status FROM repairs WHERE id=?",
                new String[]{String.valueOf(id)});
        if (!cursor.moveToFirst()) {
            cursor.close();
            toast("Repair job no longer exists");
            return false;
        }
        String secretRef = cursor.getString(0);
        String oldStatus = cursor.getString(1);
        cursor.close();
        if ("Delivered".equals(status) || "Cancelled".equals(status)) {
            if (secretRef != null) {
                try {
                    repairSecretStore.delete(secretRef);
                } catch (Exception e) {
                    toast("Could not erase repair access details: " + e.getMessage());
                    return false;
                }
            }
            ContentValues values = new ContentValues();
            values.putNull("secretRef");
            values.putNull("secretExpiresAt");
            values.put("status", status);
            if (db.update("repairs", values, "id=?", new String[]{String.valueOf(id)}) != 1) {
                toast("Could not update repair status");
                return false;
            }
        } else {
            ContentValues values = new ContentValues();
            values.put("status", status);
            if (db.update("repairs", values, "id=?", new String[]{String.valueOf(id)}) != 1) {
                toast("Could not update repair status");
                return false;
            }
        }
        cancelRepairSecretExpiry(id, secretRef);
        if (!status.equals(oldStatus)) {
            try {
                addRepairEvent(id, status, "Status changed");
            } catch (Exception e) {
                toast("Status updated, but repair history could not be saved: " + e.getMessage());
            }
        }
        showScreen("repair");
        return true;
    }

    private void deleteRepair(int id) {
        Cursor cursor = db.rawQuery("SELECT secretRef FROM repairs WHERE id=?",
                new String[]{String.valueOf(id)});
        String secretRef = cursor.moveToFirst() ? cursor.getString(0) : null;
        cursor.close();
        if (secretRef != null) {
            try {
                repairSecretStore.delete(secretRef);
            } catch (Exception e) {
                toast("Could not erase repair access details: " + e.getMessage());
                return;
            }
        }
        boolean deleted = false;
        db.beginTransaction();
        try {
            db.delete("repair_photos", "repairId=?", new String[]{String.valueOf(id)});
            db.delete("repair_events", "repairId=?", new String[]{String.valueOf(id)});
            if (db.delete("repairs", "id=?", new String[]{String.valueOf(id)}) != 1) {
                throw new Exception("Repair job no longer exists");
            }
            db.setTransactionSuccessful();
            deleted = true;
        } catch (Exception e) {
            toast("Could not delete repair job: " + e.getMessage());
        } finally {
            db.endTransaction();
        }
        if (deleted) showScreen("repair");
    }

    private void addRepairEvent(int repairId, String status, String note) {
        ContentValues event = new ContentValues();
        event.put("repairId", repairId);
        event.put("date", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
        event.put("status", status);
        event.put("note", note);
        if (db.insert("repair_events", null, event) == -1) {
            throw new IllegalStateException("Could not save repair history");
        }
    }

    private void scheduleRepairSecretExpiry(int repairId, String secretRef, String expiryDate) {
        try {
            RepairSecretExpiryReceiver.schedule(this, repairId, secretRef, expiryDate);
        } catch (Exception e) {
            toast("Access details saved, but expiry reminder could not be scheduled: " + e.getMessage());
        }
    }

    private void cancelRepairSecretExpiry(int repairId, String secretRef) {
        if (repairId < 1) return;
        AlarmManager manager = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (manager != null) {
            PendingIntent alarm = RepairSecretExpiryReceiver.pendingIntent(this, repairId, secretRef,
                    PendingIntent.FLAG_NO_CREATE);
            if (alarm != null) {
                manager.cancel(alarm);
                alarm.cancel();
            }
        }
    }

    private void expireRepairSecrets() {
        Cursor cursor = db.rawQuery("SELECT id,secretRef,secretExpiresAt FROM repairs WHERE status='Pending' AND secretRef IS NOT NULL", null);
        List<int[]> ids = new ArrayList<>();
        List<String[]> values = new ArrayList<>();
        while (cursor.moveToNext()) {
            ids.add(new int[]{cursor.getInt(0)});
            values.add(new String[]{cursor.getString(1), cursor.getString(2)});
        }
        cursor.close();
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.get(i)[0];
            String ref = values.get(i)[0];
            String expiry = values.get(i)[1];
            if (expiry == null || !isValidDate(expiry)) {
                toast("Repair " + id + " has an invalid access-detail expiry date");
                continue;
            }
            if (expiry.compareTo(today()) <= 0) {
                try {
                    repairSecretStore.delete(ref);
                    ContentValues clear = new ContentValues();
                    clear.putNull("secretRef");
                    clear.putNull("secretExpiresAt");
                    if (db.update("repairs", clear, "id=? AND secretRef=?",
                            new String[]{String.valueOf(id), ref}) != 1) throw new Exception("Repair reference changed");
                    cancelRepairSecretExpiry(id, ref);
                    addRepairEvent(id, "Pending", "Access details expired and erased");
                } catch (Exception e) {
                    toast("Could not erase expired repair access details: " + e.getMessage());
                }
            } else {
                scheduleRepairSecretExpiry(id, ref, expiry);
            }
        }
    }

    private void showRepairHistory(int repairId) {
        Cursor cursor = db.rawQuery("SELECT date,status,note FROM repair_events WHERE repairId=? ORDER BY id DESC",
                new String[]{String.valueOf(repairId)});
        StringBuilder history = new StringBuilder();
        while (cursor.moveToNext()) {
            if (history.length() > 0) history.append("\n\n");
            history.append(cursor.getString(0)).append(" · ").append(cursor.getString(1));
            if (cursor.getString(2) != null) history.append("\n").append(cursor.getString(2));
        }
        cursor.close();
        if (history.length() == 0) history.append("No repair events recorded yet.");
        new AlertDialog.Builder(this).setTitle("Repair history").setMessage(history.toString())
                .setPositiveButton("Close", null).show();
    }

    private void shareRepairStatus(int repairId) {
        Cursor cursor = db.rawQuery("SELECT customer,phone,device,status,dueDate FROM repairs WHERE id=?",
                new String[]{String.valueOf(repairId)});
        if (!cursor.moveToFirst()) {
            cursor.close();
            toast("Repair job no longer exists");
            return;
        }
        String customer = nz(cursor.getString(0), "Customer");
        String phone = nz(cursor.getString(1), "");
        String device = nz(cursor.getString(2), "device");
        String status = nz(cursor.getString(3), "Pending");
        String due = cursor.getString(4);
        cursor.close();
        String message = "Hello " + customer + ", your " + device + " repair is currently " + status
                + (due == null || due.isEmpty() ? "." : ". Expected completion: " + due + ".");
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, message);
        if (!phone.isEmpty()) share.putExtra("address", phone);
        startActivity(Intent.createChooser(share, "Preview and share customer update"));
    }

    private void shareSaleReceipt(int saleId) {
        Cursor sale = db.rawQuery("SELECT date,customer,phone,pay,total FROM sales WHERE id=?",
                new String[]{String.valueOf(saleId)});
        if (!sale.moveToFirst()) {
            sale.close();
            toast("Sale no longer exists");
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("Sale receipt");
        lines.add("Date: " + nz(sale.getString(0), ""));
        lines.add("Customer: " + nz(sale.getString(1), "Walk-in"));
        lines.add("Phone: " + nz(sale.getString(2), ""));
        lines.add("Payment: " + nz(sale.getString(3), "Cash"));
        lines.add("");
        Cursor items = db.rawQuery("SELECT name,imei,quantity,price FROM sale_items WHERE saleId=? ORDER BY id",
                new String[]{String.valueOf(saleId)});
        while (items.moveToNext()) {
            lines.add(items.getString(0) + " × " + items.getInt(2) + "  " + money(items.getDouble(3)));
            if (!nz(items.getString(1), "").isEmpty()) lines.add("IMEI: " + items.getString(1));
        }
        items.close();
        lines.add("");
        lines.add("Total: " + money(sale.getDouble(4)));
        sale.close();
        sharePdf("FixCare-sale-" + saleId, lines);
    }

    private void shareRepairReceipt(int repairId) {
        Cursor repair = db.rawQuery("SELECT date,customer,phone,device,imei,issue,charge,status,dueDate,warrantyUntil,issues,checks FROM repairs WHERE id=?",
                new String[]{String.valueOf(repairId)});
        if (!repair.moveToFirst()) {
            repair.close();
            toast("Repair job no longer exists");
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("Repair intake / receipt");
        lines.add("Date: " + nz(repair.getString(0), ""));
        lines.add("Customer: " + nz(repair.getString(1), "Walk-in"));
        lines.add("Phone: " + nz(repair.getString(2), ""));
        lines.add("Device: " + nz(repair.getString(3), "Device"));
        lines.add("IMEI: " + nz(repair.getString(4), ""));
        lines.add("Complaint: " + nz(repair.getString(5), ""));
        lines.add("Status: " + nz(repair.getString(7), "Pending"));
        lines.add("Service charge: " + money(repair.getDouble(6)));
        if (!nz(repair.getString(8), "").isEmpty()) lines.add("Expected completion: " + repair.getString(8));
        if (!nz(repair.getString(9), "").isEmpty()) lines.add("Warranty until: " + repair.getString(9));
        JSONObject issues = parseJsonObject(repair.getString(10));
        java.util.Iterator<String> issueKeys = issues.keys();
        while (issueKeys.hasNext()) {
            String key = issueKeys.next();
            if (issues.optBoolean(key)) lines.add("Issue: " + key);
        }
        JSONObject checks = parseJsonObject(repair.getString(11));
        java.util.Iterator<String> checkKeys = checks.keys();
        while (checkKeys.hasNext()) {
            String key = checkKeys.next();
            String result = checks.optString(key, "Not checked");
            if (!"Not checked".equals(result)) lines.add(key + ": " + result);
        }
        repair.close();
        lines.add("");
        lines.add("Device access codes are not included on receipts.");
        sharePdf("FixCare-repair-" + repairId, lines);
    }

    private void sharePdf(String filename, List<String> lines) {
        try {
            File dir = new File(getCacheDir(), "receipts");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create receipt folder");
            File file = new File(dir, filename + ".pdf");
            PdfDocument document = new PdfDocument();
            int pageNumber = 1;
            int index = 0;
            android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(12);
            while (index < lines.size()) {
                PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(595, 842, pageNumber++).create();
                PdfDocument.Page page = document.startPage(pageInfo);
                android.graphics.Canvas canvas = page.getCanvas();
                paint.setColor(Color.BLACK);
                int y = 52;
                canvas.drawText(getSetting("shopName", "FixCare"), 40, y, paint);
                y += 26;
                int lineCount = 0;
                while (index < lines.size() && lineCount < 50) {
                    String line = lines.get(index++);
                    for (int offset = 0; offset < line.length(); offset += 78) {
                        if (lineCount >= 50) break;
                        canvas.drawText(line.substring(offset, Math.min(line.length(), offset + 78)), 40, y, paint);
                        y += 15;
                        lineCount++;
                    }
                }
                document.finishPage(page);
            }
            try (FileOutputStream output = new FileOutputStream(file)) {
                document.writeTo(output);
            } finally {
                document.close();
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/pdf");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Preview and share receipt"));
        } catch (Exception e) {
            toast("Could not create receipt PDF: " + e.getMessage());
        }
    }

    private void showStockHistory(int productId) {
        Cursor cursor = db.rawQuery("SELECT date,quantity,supplier,cost FROM stock_movements WHERE productId=? ORDER BY id DESC",
                new String[]{String.valueOf(productId)});
        StringBuilder text = new StringBuilder();
        while (cursor.moveToNext()) {
            if (text.length() > 0) text.append("\n");
            text.append(cursor.getString(0)).append(" · +").append(cursor.getInt(1))
                    .append(" · ").append(nz(cursor.getString(2), "Supplier not recorded"))
                    .append(" · ").append(money(cursor.getDouble(3)));
        }
        cursor.close();
        new AlertDialog.Builder(this).setTitle("Stock purchase history")
                .setMessage(text.length() == 0 ? "No purchases recorded." : text.toString())
                .setPositiveButton("Close", null).show();
    }

    private void startCsvExport(String type) {
        pendingCsvType = type;
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/csv");
            intent.putExtra(Intent.EXTRA_TITLE, "FixCare-" + type + "-" + today() + ".csv");
            startActivityForResult(intent, REQ_CSV_EXPORT);
        } catch (Exception e) {
            pendingCsvType = null;
            toast("CSV export is not available");
        }
    }

    private void exportCsv(Uri uri, String type) {
        String query;
        switch (type) {
            case "sales":
                query = "SELECT id,date,customer,phone,pay,total,cost,profit FROM sales ORDER BY id";
                break;
            case "stock":
                query = "SELECT id,name,type,cost,price,qty,minQty,supplier,imei,addedAt FROM products ORDER BY id";
                break;
            case "repairs":
                query = "SELECT id,date,customer,phone,device,imei,issue,partsCost,charge,status,dueDate,warrantyUntil,consentAt FROM repairs ORDER BY id";
                break;
            case "expenses":
                query = "SELECT id,date,desc,amount FROM expenses ORDER BY id";
                break;
            default:
                toast("Unknown CSV export type");
                return;
        }
        try (OutputStream output = getContentResolver().openOutputStream(uri);
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8))) {
            if (output == null) throw new Exception("Cannot open export file");
            Cursor cursor = db.rawQuery(query, null);
            try {
                for (int col = 0; col < cursor.getColumnCount(); col++) {
                    if (col > 0) writer.write(",");
                    writer.write(csvCell(cursor.getColumnName(col)));
                }
                writer.newLine();
                while (cursor.moveToNext()) {
                    for (int col = 0; col < cursor.getColumnCount(); col++) {
                        if (col > 0) writer.write(",");
                        writer.write(csvCell(cursor.isNull(col) ? "" : cursor.getString(col)));
                    }
                    writer.newLine();
                }
            } finally {
                cursor.close();
            }
            writer.flush();
            toast("CSV exported");
        } catch (Exception e) {
            toast("CSV export failed: " + e.getMessage());
        }
    }

    private String csvCell(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    // ---------- STOCK ----------
    private void buildStock() {
        LinearLayout c = card();
        c.addView(h("\uD83D\uDCE6 Add Stock Item"));
        final EditText name = in("Item name", false);
        final EditText type = in("Type (mobile/accessory/part)", false);
        type.setText("mobile");
        final EditText cost = in("Cost price", true);
        final EditText price = in("Selling price", true);
        final EditText qty = in("Quantity", true);
        final EditText minQty = in("Alert when quantity reaches (0 disables)", true);
        qty.setText("1");
        minQty.setText("0");
        final EditText supplier = in("Supplier (optional)", false);
        final EditText imei = in("IMEI (optional)", false);
        c.addView(lbl("Name")); c.addView(name);
        c.addView(lbl("Type")); c.addView(type);
        c.addView(lbl("Cost Price")); c.addView(cost);
        c.addView(lbl("Selling Price")); c.addView(price);
        c.addView(lbl("Quantity")); c.addView(qty);
        c.addView(lbl("Low-stock threshold")); c.addView(minQty);
        c.addView(lbl("Supplier")); c.addView(supplier);
        c.addView(lbl("IMEI")); c.addView(imei);
        c.addView(scanBtn(imei));
        c.addView(lbl("Phone Photo"));
        LinearLayout photoActions = new LinearLayout(this);
        photoActions.setOrientation(LinearLayout.HORIZONTAL);
        TextView takePhoto = btn("\uD83D\uDCF7 Take Photo", INFO);
        TextView choosePhoto = btn("\uD83D\uDDBC Choose Photo", INFO);
        LinearLayout.LayoutParams photoActionParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        photoActionParams.rightMargin = dp(6);
        photoActions.addView(takePhoto, photoActionParams);
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        chooseParams.leftMargin = dp(6);
        photoActions.addView(choosePhoto, chooseParams);
        c.addView(photoActions);
        stockPhotoPreview = new ImageView(this);
        stockPhotoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stockPhotoPreview.setBackground(rounded(LINE, 8));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(104), dp(104));
        previewParams.topMargin = dp(8);
        if (stockPhoto != null) {
            stockPhotoPreview.setImageBitmap(BitmapFactory.decodeByteArray(stockPhoto, 0, stockPhoto.length));
        }
        c.addView(stockPhotoPreview, previewParams);
        stockPhotoPreview.setVisibility(stockPhoto == null ? View.GONE : View.VISIBLE);
        takePhoto.setOnClickListener(v -> startStockPhotoCamera());
        choosePhoto.setOnClickListener(v -> chooseStockPhoto());
        TextView save = btn("Add to Stock", PRI);
        save.setOnClickListener(v -> {
            String nm = name.getText().toString().trim();
            if (nm.isEmpty()) { toast("Enter item name"); return; }
            double costValue = pd(cost), priceValue = pd(price);
            int quantityValue = quantity(qty);
            int minimumValue = quantity(minQty);
            if (Double.isNaN(costValue) || Double.isNaN(priceValue) || quantityValue == 0 || minimumValue < 0) {
                toast("Enter valid non-negative prices and a positive whole-number quantity");
                return;
            }
            ContentValues cv = new ContentValues();
            cv.put("name", nm);
            cv.put("type", nz(type.getText().toString().trim(), "mobile"));
            cv.put("cost", costValue);
            cv.put("price", priceValue);
            cv.put("qty", quantityValue);
            cv.put("minQty", minimumValue);
            cv.put("supplier", supplier.getText().toString().trim());
            cv.put("imei", imei.getText().toString().trim());
            cv.put("addedAt", today());
            if (stockPhoto != null) cv.put("photo", stockPhoto);
            db.beginTransaction();
            long productId;
            try {
                productId = db.insert("products", null, cv);
                if (productId == -1) throw new Exception("Could not add stock item");
                ContentValues movement = new ContentValues();
                movement.put("productId", productId);
                movement.put("date", today());
                movement.put("quantity", quantityValue);
                movement.put("supplier", supplier.getText().toString().trim());
                movement.put("cost", costValue);
                if (db.insert("stock_movements", null, movement) == -1) throw new Exception("Could not save purchase history");
                db.setTransactionSuccessful();
            } catch (Exception e) {
                toast(e.getMessage());
                return;
            } finally {
                db.endTransaction();
            }
            stockPhoto = null;
            stockPhotoPreview = null;
            toast("Stock added \u2713");
            showScreen("stock");
        });
        c.addView(save);
        content.addView(c);

        LinearLayout list = card();
        double invVal = sum("SELECT IFNULL(SUM(cost*qty),0) FROM products");
        list.addView(h("Stock  (" + money(invVal) + ")"));
        Cursor low = db.rawQuery("SELECT name,qty,minQty FROM products WHERE minQty>0 AND qty<=minQty ORDER BY qty ASC", null);
        if (low.moveToFirst()) {
            LinearLayout warning = card();
            warning.addView(h("⚠ Low-stock alert"));
            do {
                warning.addView(muted(low.getString(0) + ": " + low.getInt(1) + " left (minimum " + low.getInt(2) + ")"));
            } while (low.moveToNext());
            content.addView(warning);
        }
        low.close();
        Cursor cur = db.rawQuery("SELECT id,name,cost,price,qty,photo,minQty,supplier FROM products ORDER BY id DESC", null);
        int n = 0;
        while (cur.moveToNext()) {
            n++;
            final int id = cur.getInt(0);
            final String productName = cur.getString(1);
            final String productSupplier = nz(cur.getString(7), "");
            LinearLayout rowWrap = new LinearLayout(this);
            rowWrap.setOrientation(LinearLayout.HORIZONTAL);
            rowWrap.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(cur.getString(1));
            t.setTextSize(14); t.setTypeface(null, Typeface.BOLD); t.setTextColor(TXT);
            TextView s = new TextView(this);
            int currentQty = cur.getInt(4);
            int threshold = cur.getInt(6);
            s.setText(money(cur.getDouble(2)) + " \u2192 " + money(cur.getDouble(3)) + " \u2022 Qty " + currentQty
                    + (threshold > 0 && currentQty <= threshold ? " · LOW STOCK" : ""));
            s.setTextSize(12); s.setTextColor(threshold > 0 && currentQty <= threshold ? DANGER : MUT);
            tx.addView(t); tx.addView(s);
            byte[] photo = cur.getBlob(5);
            if (photo != null && photo.length > 0) {
                ImageView thumbnail = new ImageView(this);
                thumbnail.setImageBitmap(decodeThumbnail(photo));
                thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumbnail.setBackground(rounded(LINE, 8));
                LinearLayout.LayoutParams thumbnailParams = new LinearLayout.LayoutParams(dp(52), dp(52));
                thumbnailParams.rightMargin = dp(10);
                rowWrap.addView(thumbnail, 0, thumbnailParams);
            }
            rowWrap.addView(tx, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            TextView restock = btn("+", PRI);
            restock.setContentDescription("Restock " + productName);
            restock.setOnClickListener(v -> showRestockDialog(id, productName, productSupplier));
            rowWrap.addView(restock);
            TextView purchaseHistory = btn("Purchases", Color.parseColor("#e2e8f0"));
            purchaseHistory.setTextColor(TXT);
            purchaseHistory.setOnClickListener(v -> showStockHistory(id));
            rowWrap.addView(purchaseHistory);
            TextView del = new TextView(this);
            del.setText("\uD83D\uDDD1");
            del.setBackground(rounded(Color.parseColor("#fee2e2"), 8));
            del.setPadding(dp(10), dp(6), dp(10), dp(6));
            del.setOnClickListener(v -> confirm("Delete this item?", () -> {
                db.delete("stock_movements", "productId=?", new String[]{String.valueOf(id)});
                db.delete("products", "id=?", new String[]{String.valueOf(id)});
                showScreen("stock");
            }));
            rowWrap.addView(del);
            list.addView(rowWrap);
        }
        cur.close();
        if (n == 0) list.addView(muted("No items in stock"));
        content.addView(list);
    }

    private void showRestockDialog(int productId, String name, String savedSupplier) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        EditText quantity = in("Quantity received", true);
        EditText cost = in("Purchase cost per item", true);
        EditText supplier = in("Supplier", false);
        supplier.setText(nz(savedSupplier, ""));
        form.addView(quantity);
        form.addView(cost);
        form.addView(supplier);
        new AlertDialog.Builder(this).setTitle("Restock " + name).setView(form)
                .setPositiveButton("Save purchase", (dialog, which) -> {
                    int count = quantity(quantity);
                    double unitCost = pd(cost);
                    if (count < 1 || Double.isNaN(unitCost)) {
                        toast("Enter a positive quantity and valid purchase cost");
                        return;
                    }
                    db.beginTransaction();
                    try {
                        android.database.sqlite.SQLiteStatement update = db.compileStatement(
                                "UPDATE products SET qty=qty+?,cost=?,supplier=? WHERE id=?");
                        update.bindLong(1, count);
                        update.bindDouble(2, unitCost);
                        update.bindString(3, supplier.getText().toString().trim());
                        update.bindLong(4, productId);
                        int changed = update.executeUpdateDelete();
                        update.close();
                        if (changed != 1) throw new Exception("Stock item no longer exists");
                        ContentValues movement = new ContentValues();
                        movement.put("productId", productId);
                        movement.put("date", today());
                        movement.put("quantity", count);
                        movement.put("supplier", supplier.getText().toString().trim());
                        movement.put("cost", unitCost);
                        if (db.insert("stock_movements", null, movement) == -1) throw new Exception("Could not save purchase history");
                        db.setTransactionSuccessful();
                    } catch (Exception e) {
                        toast("Restock failed: " + e.getMessage());
                        return;
                    } finally {
                        db.endTransaction();
                    }
                    toast("Stock quantity updated");
                    showScreen("stock");
                }).setNegativeButton("Cancel", null).show();
    }

    // ---------- MORE ----------
    private void buildMore() {
        // Expense
        LinearLayout ec = card();
        ec.addView(h("\uD83D\uDCB8 Add Expense"));
        final EditText edesc = in("Description (Rent, Electricity...)", false);
        final EditText eamt = in("Amount", true);
        final EditText edate = in("Date", false);
        edate.setText(today());
        ec.addView(lbl("Description")); ec.addView(edesc);
        ec.addView(lbl("Amount")); ec.addView(eamt);
        ec.addView(lbl("Date")); ec.addView(edate);
        TextView esave = btn("Save Expense", PRI);
        esave.setOnClickListener(v -> {
            String ds = edesc.getText().toString().trim();
            double amt = pd(eamt);
            String expenseDate = edate.getText().toString().trim();
            if (ds.isEmpty() || Double.isNaN(amt) || amt <= 0) {
                toast("Enter a description and a valid positive amount");
                return;
            }
            if (!isValidDate(expenseDate)) { toast("Enter date as YYYY-MM-DD"); return; }
            ContentValues cv = new ContentValues();
            cv.put("date", expenseDate);
            cv.put("desc", ds);
            cv.put("amount", amt);
            if (db.insert("expenses", null, cv) == -1) {
                toast("Could not save expense");
                return;
            }
            toast("Expense saved \u2713");
            showScreen("more");
        });
        ec.addView(esave);
        // expense list
        Cursor xc = db.rawQuery("SELECT id,desc,amount,date FROM expenses ORDER BY id DESC LIMIT 30", null);
        int en = 0;
        while (xc.moveToNext()) {
            en++;
            final int id = xc.getInt(0);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(this);
            title.setText(xc.getString(1));
            title.setTextSize(14);
            title.setTypeface(null, Typeface.BOLD);
            title.setTextColor(TXT);
            TextView sub = new TextView(this);
            sub.setText(xc.getString(3));
            sub.setTextSize(12);
            sub.setTextColor(MUT);
            tx.addView(title);
            tx.addView(sub);
            row.addView(tx, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            TextView amount = new TextView(this);
            amount.setText("-" + money(xc.getDouble(2)));
            amount.setTextColor(DANGER);
            amount.setTypeface(null, Typeface.BOLD);
            row.addView(amount);
            TextView delete = new TextView(this);
            delete.setText("\uD83D\uDDD1");
            delete.setBackground(rounded(Color.parseColor("#fee2e2"), 8));
            delete.setPadding(dp(9), dp(6), dp(9), dp(6));
            delete.setOnClickListener(v -> confirm("Delete this expense?", () -> {
                db.delete("expenses", "id=?", new String[]{String.valueOf(id)});
                showScreen("more");
            }));
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            deleteParams.leftMargin = dp(8);
            row.addView(delete, deleteParams);
            ec.addView(row);
        }
        xc.close();
        if (en == 0) ec.addView(muted("No expenses"));
        content.addView(ec);

        LinearLayout accountCard = card();
        accountCard.addView(h("Local accounts & app lock"));
        accountCard.addView(muted("User accounts stay on this device. Owner can add/remove accounts and reset passwords; technicians can access Repairs, cashiers can access Sale and Stock. The app asks you to sign in again after 30 seconds in the background."));
        TextView usersButton = btn("Manage users and roles", INFO);
        usersButton.setOnClickListener(v -> showUserManager());
        accountCard.addView(usersButton);
        CheckBox biometric = new CheckBox(this);
        biometric.setText("Offer biometric unlock (Android 9+; password remains available)");
        biometric.setChecked(getSetting("biometricUnlock", "false").equals("true"));
        biometric.setOnCheckedChangeListener((button, checked) ->
                setSetting("biometricUnlock", String.valueOf(checked)));
        accountCard.addView(biometric);
        accountCard.addView(muted("Multiple-device cloud sync is intentionally not enabled; it requires selecting and configuring a secure backend."));
        content.addView(accountCard);

        LinearLayout exportCard = card();
        exportCard.addView(h("CSV exports"));
        Spinner exportType = spinner(new String[]{"sales", "stock", "repairs", "expenses"});
        exportCard.addView(exportType);
        TextView export = btn("Export selected CSV", INFO);
        export.setOnClickListener(v -> startCsvExport(exportType.getSelectedItem().toString()));
        exportCard.addView(export);
        content.addView(exportCard);

        LinearLayout aiCard = card();
        aiCard.addView(h("\u2728 AI Business Assistant"));
        aiCard.addView(muted("Connect OpenAI or any OpenAI-compatible provider to ask questions about your POS records."));
        TextView aiButton = btn("Open AI Assistant", PRI);
        aiButton.setOnClickListener(v -> showScreen("ai"));
        aiCard.addView(aiButton);
        content.addView(aiCard);

        // Reports
        LinearLayout rc = card();
        rc.addView(h("\uD83D\uDCC8 Reports"));
        LinearLayout pr = new LinearLayout(this);
        pr.setOrientation(LinearLayout.HORIZONTAL);
        String[] pk = {"today", "week", "month", "all"};
        String[] pl = {"Today", "Week", "Month", "All"};
        for (int i = 0; i < pk.length; i++) {
            final String p = pk[i];
            TextView b = new TextView(this);
            b.setText(pl[i]);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(6), dp(8), dp(6), dp(8));
            b.setTextSize(13);
            b.setBackground(rounded(p.equals(reportPeriod) ? PRI : Color.parseColor("#e2e8f0"), 10));
            b.setTextColor(p.equals(reportPeriod) ? Color.WHITE : TXT);
            b.setOnClickListener(v -> { reportPeriod = p; showScreen("more"); });
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            bp.rightMargin = dp(6);
            pr.addView(b, bp);
        }
        rc.addView(pr);
        reportView = new TextView(this);
        reportView.setTextSize(14);
        reportView.setTextColor(TXT);
        reportView.setPadding(0, dp(12), 0, 0);
        rc.addView(reportView);
        content.addView(rc);
        updateReport();

        // Backup & Restore (phone-to-phone data transfer)
        LinearLayout bc = card();
        bc.addView(h("\uD83D\uDCBE Backup & Restore"));
        TextView bInfo = muted("ഫോൺ മാറ്റുമ്പോൾ ഡാറ്റ കൈമാറാൻ: Backup എടുത്ത് Google Drive / WhatsApp വഴി പുതിയ ഫോണിലേക്ക് അയക്കുക, എന്നിട്ട് അവിടെ Restore ചെയ്യുക.");
        bInfo.setGravity(Gravity.START);
        bc.addView(bInfo);
        TextView bBtn = btn("\u2B07  Backup (Export)", PRI);
        bBtn.setOnClickListener(v -> startBackup());
        bc.addView(bBtn);
        TextView rBtn = btn("\u2B06  Restore (Import)", INFO);
        rBtn.setOnClickListener(v -> startRestore());
        bc.addView(rBtn);
        content.addView(bc);

        // Google Lens & product scan
        LinearLayout lc = card();
        lc.addView(h("\uD83D\uDD0D Google Lens & Product Scan"));
        TextView lInfo = muted("Google Lens വേറെ ആപ്പ് ആണ് \u2014 Google അത് നമ്മുടെ ആപ്പിനുള്ളിൽ ഒട്ടിക്കാൻ API നൽകുന്നില്ല. എന്നാൽ Sale / Stock / Repair ഫോമിലെ \uD83D\uDCF7 Scan ബട്ടൺ ഉപയോഗിച്ച് barcode / IMEI നേരിട്ട് scan ചെയ്ത് ഫീൽഡിലേക്ക് ചേർക്കാം.");
        lInfo.setGravity(Gravity.START);
        lc.addView(lInfo);
        TextView lBtn = btn("Open Google Lens", INFO);
        lBtn.setOnClickListener(v -> openLens());
        lc.addView(lBtn);
        content.addView(lc);

        // Settings
        LinearLayout sc = card();
        sc.addView(h("\u2699 Shop Settings"));
        final EditText sname = in("Shop name", false);
        sname.setText(getSetting("shopName", "FixCare"));
        final EditText sphone = in("Phone", false);
        sphone.setText(getSetting("phone", ""));
        final EditText saddr = in("Address", false);
        saddr.setText(getSetting("address", ""));
        sc.addView(lbl("Shop Name")); sc.addView(sname);
        sc.addView(lbl("Phone")); sc.addView(sphone);
        sc.addView(lbl("Address")); sc.addView(saddr);
        TextView ssave = btn("Save Settings", PRI);
        ssave.setOnClickListener(v -> {
            setSetting("shopName", nz(sname.getText().toString().trim(), "FixCare"));
            setSetting("phone", sphone.getText().toString().trim());
            setSetting("address", saddr.getText().toString().trim());
            loadSettingsHeader();
            toast("Settings saved \u2713");
            showScreen("more");
        });
        sc.addView(ssave);
        TextView clear = btn("Clear All Data", Color.parseColor("#fee2e2"));
        clear.setTextColor(DANGER);
        clear.setOnClickListener(v -> confirm("Delete ALL data? Cannot be undone.", () -> {
            try {
                repairSecretStore.clearAll();
            } catch (Exception e) {
                toast("Could not erase repair access details: " + e.getMessage());
                return;
            }
            db.execSQL("DELETE FROM sales");
            db.execSQL("DELETE FROM sale_items");
            db.execSQL("DELETE FROM repair_photos");
            db.execSQL("DELETE FROM repair_events");
            db.execSQL("DELETE FROM repairs");
            db.execSQL("DELETE FROM expenses");
            db.execSQL("DELETE FROM stock_movements");
            db.execSQL("DELETE FROM products");
            db.execSQL("DELETE FROM ledger");
            aiChat.clear();
            toast("All data cleared");
            showScreen("home");
        }));
        sc.addView(clear);
        content.addView(sc);
    }

    // ---------- AI ASSISTANT ----------
    private void openAiPopup() {
        final List<AiProvider> providers = loadAiProviders(new LinearLayout(this));
        Dialog dialog = new Dialog(this);
        aiPopup = dialog;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(12));
        panel.setBackground(rounded(Color.WHITE, 18));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = h("\u2728 FixCare AI");
        titleRow.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView close = btn("Close", Color.parseColor("#e2e8f0"));
        close.setTextColor(TXT);
        titleRow.addView(close);
        panel.addView(titleRow);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(muted("Voice uses your device speech service. AI questions send POS text records to the selected provider after confirmation."));

        final Spinner providerSpinner = new Spinner(this);
        if (providers.isEmpty()) {
            panel.addView(muted("Add an AI provider in More → AI Assistant."));
        } else {
            String[] labels = new String[providers.size()];
            int selected = providerSpinnerIndex(providers);
            for (int i = 0; i < providers.size(); i++) {
                labels[i] = providers.get(i).name + " • " + providers.get(i).model;
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            providerSpinner.setAdapter(adapter);
            providerSpinner.setSelection(selected);
            providerSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    aiSelectedProviderId = providers.get(position).id;
                }

                @Override
                public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            });
            panel.addView(providerSpinner);
        }

        ScrollView messagesScroll = new ScrollView(this);
        LinearLayout messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        for (AiMessage message : aiChat) addAiMessageTo(messages, message);
        if (aiChat.isEmpty()) messages.addView(muted("Ask about sales, stock, repairs, expenses, or the ledger."));
        messagesScroll.addView(messages);
        LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, dp(230));
        messageParams.topMargin = dp(8);
        messageParams.bottomMargin = dp(8);
        panel.addView(messagesScroll, messageParams);
        TextView progress = muted(aiRequestInProgress ? "Connecting to provider..." : "");
        panel.addView(progress);

        EditText prompt = in("Type or speak your question", false);
        prompt.setSingleLine(false);
        prompt.setMaxLines(3);
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView mic = btn("\uD83C\uDFA4", INFO);
        TextView send = btn(aiRequestInProgress ? "Sending..." : "Send", PRI);
        send.setEnabled(!aiRequestInProgress && !providers.isEmpty());
        actions.addView(mic, new LinearLayout.LayoutParams(dp(64), LayoutParams.WRAP_CONTENT));
        actions.addView(send, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(prompt);
        panel.addView(actions);
        mic.setOnClickListener(v -> startAiVoiceInput(prompt));
        send.setOnClickListener(v -> {
            String question = prompt.getText().toString().trim();
            if (question.isEmpty()) {
                toast("Enter or speak a question");
                return;
            }
            if (providers.isEmpty()) {
                toast("Add an AI provider first");
                return;
            }
            AiProvider provider = providers.get(Math.max(0, providerSpinner.getSelectedItemPosition()));
            confirm(aiConsentSummary(provider), () -> {
                send.setEnabled(false);
                progress.setText("Connecting to provider...");
                requestAiQuestion(provider, question, false, () -> {
                    if (dialog.isShowing()) {
                        messages.removeAllViews();
                        for (AiMessage message : aiChat) addAiMessageTo(messages, message);
                        progress.setText(aiRequestInProgress ? "Connecting to provider..." : "");
                        send.setEnabled(!aiRequestInProgress);
                        messagesScroll.post(() -> messagesScroll.fullScroll(View.FOCUS_DOWN));
                    }
                });
            });
        });

        dialog.setContentView(panel);
        dialog.setOnDismissListener(ignored -> {
            if (aiPopup == dialog) aiPopup = null;
            if (aiVoiceTarget == prompt) aiVoiceTarget = null;
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92),
                    LayoutParams.WRAP_CONTENT);
        }
    }

    private void startAiVoiceInput(EditText target) {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your question");
            aiVoiceTarget = target;
            startActivityForResult(intent, REQ_AI_VOICE);
        } catch (Exception e) {
            toast("Speech recognition is not available on this device");
        }
    }

    // ---------- AI ASSISTANT ----------
    private void buildAi() {
        LinearLayout providerCard = card();
        providerCard.addView(h("\u2728 AI Business Assistant"));
        providerCard.addView(muted("Questions send all POS text records, including customer details and IMEIs, to the selected provider. Photos are not sent."));

        final List<AiProvider> providers = loadAiProviders(providerCard);

        if (providers.isEmpty()) {
            providerCard.addView(muted("Add OpenAI or an OpenAI-compatible provider to start."));
        } else {
            String[] providerLabels = new String[providers.size()];
            int selectedIndex = 0;
            for (int i = 0; i < providers.size(); i++) {
                AiProvider provider = providers.get(i);
                providerLabels[i] = provider.name + " \u2022 " + provider.model;
                if (provider.id.equals(aiSelectedProviderId)) selectedIndex = i;
            }
            Spinner providerSpinner = new Spinner(this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, providerLabels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            providerSpinner.setAdapter(adapter);
            providerSpinner.setSelection(selectedIndex);
            providerSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    aiSelectedProviderId = providers.get(position).id;
                }

                @Override
                public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            });
            providerCard.addView(providerSpinner);
        }
        TextView manage = btn("Manage Providers", INFO);
        manage.setOnClickListener(v -> manageAiProviders());
        providerCard.addView(manage);
        content.addView(providerCard);

        LinearLayout privacyCard = card();
        privacyCard.addView(h("AI data controls"));
        privacyCard.addView(muted("Choose which local record categories may be included in the AI context. Customer names, phone numbers, IMEIs, and consent names are redacted by default."));
        addAiPrivacyOption(privacyCard, "stock", "Stock");
        addAiPrivacyOption(privacyCard, "sales", "Sales");
        addAiPrivacyOption(privacyCard, "repairs", "Repairs");
        addAiPrivacyOption(privacyCard, "expenses", "Expenses");
        addAiPrivacyOption(privacyCard, "ledger", "Ledger");
        CheckBox redact = new CheckBox(this);
        redact.setText("Redact customer name, phone, IMEI, consent name");
        redact.setChecked(getSetting("aiRedact", "true").equals("true"));
        redact.setOnCheckedChangeListener((button, checked) -> setSetting("aiRedact", String.valueOf(checked)));
        privacyCard.addView(redact);
        CheckBox spoken = new CheckBox(this);
        spoken.setText("Read AI replies aloud");
        spoken.setChecked(getSetting("aiSpeak", "false").equals("true"));
        spoken.setOnCheckedChangeListener((button, checked) -> setSetting("aiSpeak", String.valueOf(checked)));
        privacyCard.addView(spoken);
        content.addView(privacyCard);

        LinearLayout chatCard = card();
        chatCard.addView(h("Chat"));
        aiMessagesView = new LinearLayout(this);
        aiMessagesView.setOrientation(LinearLayout.VERTICAL);
        if (aiChat.isEmpty()) {
            aiMessagesView.addView(muted("Ask about sales, stock, repairs, expenses, or the ledger."));
        } else {
            for (AiMessage message : aiChat) addAiMessage(message);
        }
        chatCard.addView(aiMessagesView);
        aiStatusView = muted(aiRequestInProgress ? "Connecting to provider..." : "");
        chatCard.addView(aiStatusView);

        EditText prompt = in("Ask a question about your business", false);
        prompt.setSingleLine(false);
        prompt.setMaxLines(4);
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        chatCard.addView(prompt);
        TextView send = btn(aiRequestInProgress ? "Sending..." : "Send to AI", PRI);
        send.setEnabled(!aiRequestInProgress);
        send.setOnClickListener(v -> {
            String question = prompt.getText().toString().trim();
            if (question.isEmpty()) {
                toast("Enter a question");
                return;
            }
            if (providers.isEmpty()) {
                toast("Add an AI provider first");
                return;
            }
            AiProvider provider = providers.get(Math.max(0, providerSpinnerIndex(providers)));
            confirm(aiConsentSummary(provider), () -> sendAiQuestion(provider, question));
        });
        chatCard.addView(send);
        TextView clearChat = btn("Clear Chat", Color.parseColor("#e2e8f0"));
        clearChat.setTextColor(TXT);
        clearChat.setOnClickListener(v -> {
            aiChat.clear();
            showScreen("ai");
        });
        chatCard.addView(clearChat);
        content.addView(chatCard);
    }

    private List<AiProvider> loadAiProviders(LinearLayout providerCard) {
        try {
            return aiProviderStore.getProviders();
        } catch (Exception e) {
            providerCard.addView(muted("Could not read saved providers: " + e.getMessage()));
            return new ArrayList<>();
        }
    }

    private int providerSpinnerIndex(List<AiProvider> providers) {
        if (aiSelectedProviderId == null) return 0;
        for (int i = 0; i < providers.size(); i++) {
            if (aiSelectedProviderId.equals(providers.get(i).id)) return i;
        }
        return 0;
    }

    private void addAiPrivacyOption(LinearLayout card, String key, String label) {
        CheckBox check = new CheckBox(this);
        check.setText(label);
        check.setChecked(getSetting("aiCategory_" + key, "true").equals("true"));
        check.setOnCheckedChangeListener((button, checked) ->
                setSetting("aiCategory_" + key, String.valueOf(checked)));
        card.addView(check);
    }

    private java.util.Set<String> selectedAiCategories() {
        java.util.Set<String> selected = new java.util.HashSet<>();
        for (String category : new String[]{"stock", "sales", "repairs", "expenses", "ledger"}) {
            if (getSetting("aiCategory_" + category, "true").equals("true")) selected.add(category);
        }
        return selected;
    }

    private String aiConsentSummary(AiProvider provider) {
        java.util.Set<String> categories = selectedAiCategories();
        return "Send this question and " + (categories.isEmpty() ? "no POS records" : categories)
                + (getSetting("aiRedact", "true").equals("true") ? " (customer details redacted)" : "")
                + " to " + provider.name + "?";
    }

    private void addAiMessage(AiMessage message) {
        addAiMessageTo(aiMessagesView, message);
    }

    private void addAiMessageTo(LinearLayout target, AiMessage message) {
        if (target == null) return;
        TextView bubble = new TextView(this);
        bubble.setText(("assistant".equals(message.role) ? "AI: " : "You: ") + message.content);
        bubble.setTextSize(14);
        bubble.setTextColor(TXT);
        bubble.setPadding(dp(10), dp(8), dp(10), dp(8));
        bubble.setBackground(rounded("assistant".equals(message.role)
                ? Color.parseColor("#e6f7f1") : Color.parseColor("#eff6ff"), 10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        target.addView(bubble, params);
    }

    private void sendAiQuestion(AiProvider provider, String question) {
        requestAiQuestion(provider, question, true, null);
    }

    private void requestAiQuestion(AiProvider provider, String question, boolean refreshScreen, Runnable onFinished) {
        aiChat.add(new AiMessage("user", question));
        List<AiMessage> history = new ArrayList<>();
        history.add(new AiMessage("user", question));
        java.util.Set<String> categories = new java.util.HashSet<>(selectedAiCategories());
        boolean redact = getSetting("aiRedact", "true").equals("true");
        aiRequestInProgress = true;
        if (refreshScreen) showScreen("ai");
        aiExecutor.execute(() -> {
            try {
                String context = AiContextBuilder.build(db, categories, redact);
                String answer = AiClient.chat(provider, history, context);
                mainHandler.post(() -> {
                    aiChat.add(new AiMessage("assistant", answer));
                    aiRequestInProgress = false;
                    if (getSetting("aiSpeak", "false").equals("true") && ttsReady && textToSpeech != null) {
                        textToSpeech.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "fixcare-ai-reply");
                    }
                    if (refreshScreen) showScreen("ai");
                    if (onFinished != null) onFinished.run();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    aiRequestInProgress = false;
                    if (aiStatusView != null) aiStatusView.setText("AI request failed: " + e.getMessage());
                    toast("AI request failed");
                    aiChat.add(new AiMessage("assistant", "Request failed. Check the provider settings and connection, then try again."));
                    if (refreshScreen) showScreen("ai");
                    if (onFinished != null) onFinished.run();
                });
            }
        });
    }

    private void manageAiProviders() {
        final List<AiProvider> providers;
        try {
            providers = aiProviderStore.getProviders();
        } catch (Exception e) {
            toast("Could not load providers: " + e.getMessage());
            return;
        }
        String[] names = new String[providers.size()];
        for (int i = 0; i < providers.size(); i++) names[i] = providers.get(i).name + " \u2022 " + providers.get(i).model;
        new AlertDialog.Builder(this)
                .setTitle("AI Providers")
                .setItems(names, (dialog, which) -> showAiProviderActions(providers.get(which)))
                .setPositiveButton("Add Provider", (dialog, which) -> showAiProviderEditor(null))
                .setNegativeButton("Close", null)
                .show();
    }

    private void showAiProviderActions(AiProvider provider) {
        String[] actions = {"Test connection", "Edit provider", "Delete provider"};
        new AlertDialog.Builder(this)
                .setTitle(provider.name)
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) testAiProvider(provider);
                    else if (which == 1) showAiProviderEditor(provider);
                    else confirm("Delete provider \"" + provider.name + "\"?", () -> {
                        try {
                            aiProviderStore.delete(provider.id);
                            if (provider.id.equals(aiSelectedProviderId)) aiSelectedProviderId = null;
                            toast("Provider deleted");
                            showScreen("ai");
                        } catch (Exception e) {
                            toast("Could not delete provider: " + e.getMessage());
                        }
                    });
                })
                .show();
    }

    private void showAiProviderEditor(AiProvider existing) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText name = in("Provider name", false);
        name.setText(existing == null ? "OpenAI" : existing.name);
        EditText baseUrl = in("Base URL (HTTPS)", false);
        baseUrl.setText(existing == null ? "https://api.openai.com/v1" : existing.baseUrl);
        EditText apiKey = in(existing == null ? "API key" : "API key (blank keeps saved key)", false);
        apiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText model = in("Model", false);
        model.setText(existing == null ? "gpt-4o-mini" : existing.model);
        form.addView(name);
        form.addView(baseUrl);
        form.addView(apiKey);
        form.addView(model);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add OpenAI-compatible provider" : "Edit provider")
                .setView(scroll)
                .setPositiveButton("Save", (dialog, which) -> {
                    String providerName = name.getText().toString().trim();
                    String endpoint = baseUrl.getText().toString().trim();
                    String modelName = model.getText().toString().trim();
                    String secret = apiKey.getText().toString().trim();
                    if (providerName.isEmpty() || modelName.isEmpty() || !isHttpsUrl(endpoint)) {
                        toast("Enter a name, model, and valid HTTPS base URL");
                        return;
                    }
                    if (secret.isEmpty() && existing != null) secret = existing.apiKey;
                    AiProvider provider = new AiProvider(
                            existing == null ? UUID.randomUUID().toString() : existing.id,
                            providerName, endpoint, modelName, secret);
                    try {
                        aiProviderStore.save(provider);
                        aiSelectedProviderId = provider.id;
                        toast("Provider saved");
                        showScreen("ai");
                    } catch (Exception e) {
                        toast("Could not save provider: " + e.getMessage());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean isHttpsUrl(String value) {
        try {
            java.net.URI uri = java.net.URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void testAiProvider(AiProvider provider) {
        toast("Testing provider...");
        aiExecutor.execute(() -> {
            try {
                AiClient.test(provider);
                mainHandler.post(() -> toast("Provider connection successful"));
            } catch (Exception e) {
                mainHandler.post(() -> toast("Provider test failed: " + e.getMessage()));
            }
        });
    }

    // ---------- LEDGER (കണക്ക് Book) ----------
    private void buildLedger() {
        // summary
        double recv = sum("SELECT IFNULL(SUM(amount),0) FROM ledger WHERE type='recv' AND settled=0");
        double give = sum("SELECT IFNULL(SUM(amount),0) FROM ledger WHERE type='give' AND settled=0");
        double net = recv - give;

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(statCard("കിട്ടാനുള്ളത്", money(recv), GREEN), weightLp());
        row1.addView(statCard("കൊടുക്കാനുള്ളത്", money(give), DANGER), weightLp());
        content.addView(row1);
        View netCard = statCard("Net Balance  (കിട്ടാനുള്ളത് - കൊടുക്കാനുള്ളത്)", money(net), net < 0 ? DANGER : GREEN);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = dp(14);
        content.addView(netCard, nlp);

        // add form
        LinearLayout fc = card();
        fc.addView(h("\u2795 പുതിയ കണക്ക് ചേർക്കുക"));
        final String[] sel = {"recv"};
        final String[] tkeys = {"recv", "give"};
        String[] tlbls = {"കിട്ടാനുള്ളത്", "കൊടുക്കാനുള്ളത്"};
        final TextView[] tbtns = new TextView[2];
        LinearLayout tg = new LinearLayout(this);
        tg.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 2; i++) {
            final String k = tkeys[i];
            final int onCol = k.equals("recv") ? GREEN : DANGER;
            TextView b = new TextView(this);
            b.setText(tlbls[i]);
            b.setGravity(Gravity.CENTER);
            b.setTextSize(13);
            b.setTypeface(null, Typeface.BOLD);
            b.setPadding(dp(6), dp(10), dp(6), dp(10));
            boolean on = k.equals(sel[0]);
            b.setBackground(rounded(on ? onCol : Color.parseColor("#e2e8f0"), 10));
            b.setTextColor(on ? Color.WHITE : TXT);
            b.setOnClickListener(v -> {
                sel[0] = k;
                for (int j = 0; j < 2; j++) {
                    boolean onj = tkeys[j].equals(k);
                    int colj = tkeys[j].equals("recv") ? GREEN : DANGER;
                    tbtns[j].setBackground(rounded(onj ? colj : Color.parseColor("#e2e8f0"), 10));
                    tbtns[j].setTextColor(onj ? Color.WHITE : TXT);
                }
            });
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            bp.rightMargin = dp(6);
            tg.addView(b, bp);
            tbtns[i] = b;
        }
        fc.addView(tg);
        final EditText lname = in("പേര് / വ്യക്തി", false);
        final EditText lphone = in("Phone (optional)", false);
        final EditText lamt = in("തുക", true);
        final EditText lnote = in("കുറിപ്പ് (optional)", false);
        final EditText ldate = in("തീയതി", false);
        ldate.setText(today());
        fc.addView(lbl("പേര്")); fc.addView(lname);
        fc.addView(lbl("Phone")); fc.addView(lphone);
        fc.addView(lbl("തുക")); fc.addView(lamt);
        fc.addView(lbl("കുറിപ്പ്")); fc.addView(lnote);
        fc.addView(lbl("തീയതി")); fc.addView(ldate);
        TextView lsave = btn("Save", PRI);
        lsave.setOnClickListener(v -> {
            String nm = lname.getText().toString().trim();
            double amt = pd(lamt);
            String ledgerDate = ldate.getText().toString().trim();
            if (nm.isEmpty() || Double.isNaN(amt) || amt <= 0) {
                toast("പേരും ശരിയായ തുകയും നൽകുക");
                return;
            }
            if (!isValidDate(ledgerDate)) { toast("തീയതി YYYY-MM-DD രൂപത്തിൽ നൽകുക"); return; }
            ContentValues cv = new ContentValues();
            cv.put("date", ledgerDate);
            cv.put("name", nm);
            cv.put("phone", lphone.getText().toString().trim());
            cv.put("type", sel[0]);
            cv.put("amount", amt);
            cv.put("note", lnote.getText().toString().trim());
            cv.put("settled", 0);
            if (db.insert("ledger", null, cv) == -1) {
                toast("Could not save ledger entry");
                return;
            }
            toast("Saved \u2713");
            showScreen("ledger");
        });
        fc.addView(lsave);
        content.addView(fc);

        // filter + list
        LinearLayout lc = card();
        lc.addView(h("\uD83D\uDCD2 കണക്ക് Book"));
        LinearLayout fr = new LinearLayout(this);
        fr.setOrientation(LinearLayout.HORIZONTAL);
        final String[] fk = {"all", "recv", "give"};
        String[] fl = {"എല്ലാം", "കിട്ടാനുള്ളത്", "കൊടുക്കാനുള്ളത്"};
        for (int i = 0; i < fk.length; i++) {
            final String f = fk[i];
            TextView b = new TextView(this);
            b.setText(fl[i]);
            b.setGravity(Gravity.CENTER);
            b.setTextSize(12);
            b.setTypeface(null, Typeface.BOLD);
            b.setPadding(dp(4), dp(8), dp(4), dp(8));
            b.setBackground(rounded(f.equals(ledgerFilter) ? PRI : Color.parseColor("#e2e8f0"), 10));
            b.setTextColor(f.equals(ledgerFilter) ? Color.WHITE : TXT);
            b.setOnClickListener(v -> { ledgerFilter = f; showScreen("ledger"); });
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            bp.rightMargin = dp(6);
            fr.addView(b, bp);
        }
        lc.addView(fr);

        String where = "";
        if ("recv".equals(ledgerFilter)) where = " WHERE type='recv'";
        else if ("give".equals(ledgerFilter)) where = " WHERE type='give'";
        Cursor cur = db.rawQuery("SELECT id,name,phone,type,amount,note,date,settled FROM ledger" + where + " ORDER BY settled ASC, id DESC", null);
        int n = 0;
        while (cur.moveToNext()) {
            n++;
            final int id = cur.getInt(0);
            String nm = cur.getString(1);
            String ph = nz(cur.getString(2), "");
            boolean recvT = "recv".equals(cur.getString(3));
            double amt = cur.getDouble(4);
            String note = nz(cur.getString(5), "");
            String date = nz(cur.getString(6), "");
            boolean settled = cur.getInt(7) == 1;

            LinearLayout rowWrap = new LinearLayout(this);
            rowWrap.setOrientation(LinearLayout.HORIZONTAL);
            rowWrap.setGravity(Gravity.CENTER_VERTICAL);
            rowWrap.setPadding(0, dp(8), 0, dp(8));

            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(nm + (settled ? "  (paid)" : ""));
            t.setTextSize(14);
            t.setTypeface(null, Typeface.BOLD);
            t.setTextColor(TXT);
            StringBuilder sb = new StringBuilder();
            sb.append(recvT ? "കിട്ടാനുള്ളത്" : "കൊടുക്കാനുള്ളത്");
            if (!date.isEmpty()) sb.append(" \u2022 ").append(date);
            if (!ph.isEmpty()) sb.append(" \u2022 ").append(ph);
            if (!note.isEmpty()) sb.append("\n").append(note);
            TextView s = new TextView(this);
            s.setText(sb.toString());
            s.setTextSize(12);
            s.setTextColor(MUT);
            tx.addView(t);
            tx.addView(s);
            rowWrap.addView(tx, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            TextView a = new TextView(this);
            a.setText((recvT ? "+" : "-") + money(amt));
            a.setTextSize(14);
            a.setTypeface(null, Typeface.BOLD);
            a.setTextColor(recvT ? GREEN : DANGER);
            a.setPadding(dp(6), 0, dp(6), 0);
            if (settled) a.setPaintFlags(a.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            rowWrap.addView(a);

            TextView st = new TextView(this);
            st.setText(settled ? "\u21BA" : "\u2713");
            st.setTextSize(14);
            st.setTextColor(settled ? MUT : GREEN);
            st.setBackground(rounded(settled ? Color.parseColor("#e2e8f0") : Color.parseColor("#dcfce7"), 8));
            st.setPadding(dp(9), dp(5), dp(9), dp(5));
            st.setOnClickListener(v -> {
                ContentValues cv = new ContentValues();
                cv.put("settled", settled ? 0 : 1);
                db.update("ledger", cv, "id=?", new String[]{String.valueOf(id)});
                showScreen("ledger");
            });
            LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            stp.leftMargin = dp(4);
            rowWrap.addView(st, stp);

            TextView del = new TextView(this);
            del.setText("\uD83D\uDDD1");
            del.setBackground(rounded(Color.parseColor("#fee2e2"), 8));
            del.setPadding(dp(8), dp(5), dp(8), dp(5));
            del.setOnClickListener(v -> confirm("Delete this entry?", () -> {
                db.delete("ledger", "id=?", new String[]{String.valueOf(id)});
                showScreen("ledger");
            }));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = dp(4);
            rowWrap.addView(del, dlp);

            lc.addView(rowWrap);
        }
        cur.close();
        if (n == 0) lc.addView(muted("No entries"));
        content.addView(lc);
    }

    private void updateReport() {
        String start = null;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        if ("today".equals(reportPeriod)) {
            start = today();
        } else if ("week".equals(reportPeriod)) {
            cal.set(java.util.Calendar.DAY_OF_WEEK, cal.getFirstDayOfWeek());
            start = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
        } else if ("month".equals(reportPeriod)) {
            cal.set(java.util.Calendar.DAY_OF_MONTH, 1);
            start = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
        }
        double salesAmt, salesProfit, repAmt, repProfit, expAmt;
        if (start == null) {
            salesAmt = sum("SELECT IFNULL(SUM(total),0) FROM sales");
            salesProfit = sum("SELECT IFNULL(SUM(profit),0) FROM sales");
            repAmt = sum("SELECT IFNULL(SUM(charge),0) FROM repairs");
            repProfit = sum("SELECT IFNULL(SUM(charge-partsCost),0) FROM repairs");
            expAmt = sum("SELECT IFNULL(SUM(amount),0) FROM expenses");
        } else {
            String end = today();
            salesAmt = sum("SELECT IFNULL(SUM(total),0) FROM sales WHERE date>=? AND date<=?", start, end);
            salesProfit = sum("SELECT IFNULL(SUM(profit),0) FROM sales WHERE date>=? AND date<=?", start, end);
            repAmt = sum("SELECT IFNULL(SUM(charge),0) FROM repairs WHERE date>=? AND date<=?", start, end);
            repProfit = sum("SELECT IFNULL(SUM(charge-partsCost),0) FROM repairs WHERE date>=? AND date<=?", start, end);
            expAmt = sum("SELECT IFNULL(SUM(amount),0) FROM expenses WHERE date>=? AND date<=?", start, end);
        }
        double net = salesProfit + repProfit - expAmt;
        String txt = "Sales: " + money(salesAmt) + "  (profit " + money(salesProfit) + ")\n"
                + "Repairs: " + money(repAmt) + "  (profit " + money(repProfit) + ")\n"
                + "Expenses: -" + money(expAmt) + "\n"
                + "NET PROFIT: " + money(net);
        if (reportView != null) reportView.setText(txt);
    }

    private void confirm(String msg, Runnable onOk) {
        new AlertDialog.Builder(this)
                .setMessage(msg)
                .setPositiveButton("Yes", (d, w) -> onOk.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- SCAN (Google ML Kit barcode) ----------
    private TextView scanBtn(EditText target) {
        TextView t = new TextView(this);
        t.setText("\uD83D\uDCF7 Scan Barcode / IMEI");
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(INFO, 10));
        t.setPadding(dp(12), dp(9), dp(12), dp(9));
        t.setClickable(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(8);
        t.setLayoutParams(p);
        t.setOnClickListener(v -> startScan(target));
        return t;
    }

    private void startScan(EditText target) {
        scanTarget = target;
        try {
            File dir = new File(getCacheDir(), "scan");
            if (!dir.exists()) dir.mkdirs();
            File photo = new File(dir, "scan_" + System.currentTimeMillis() + ".jpg");
            scanPhotoUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photo);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, scanPhotoUri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_SCAN);
        } catch (Exception e) {
            toast("Camera not available on this device");
        }
    }

    private void handleScanResult() {
        if (scanPhotoUri == null) return;
        try {
            InputImage image = InputImage.fromFilePath(this, scanPhotoUri);
            BarcodeScanner scanner = BarcodeScanning.getClient();
            scanner.process(image)
                    .addOnSuccessListener(barcodes -> {
                        String val = null;
                        for (Barcode b : barcodes) {
                            String rv = b.getRawValue();
                            if (rv != null && !rv.trim().isEmpty()) { val = rv; break; }
                        }
                        if (val != null && scanTarget != null) {
                            scanTarget.setText(val);
                            toast("Scanned \u2713");
                        } else {
                            toast("No barcode found \u2014 try a closer photo");
                        }
                    })
                    .addOnFailureListener(e -> toast("Scan failed"));
        } catch (Exception e) {
            toast("Could not read photo");
        }
    }

    // ---------- BACKUP / RESTORE (phone-to-phone) ----------
    private void startBackup() {
        requestBackupPassword();
    }

    private void requestBackupPassword() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText password = in("Backup password (8+ characters)", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        EditText confirmPassword = in("Confirm backup password", false);
        confirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirmPassword.setSaveEnabled(false);
        form.addView(password);
        form.addView(confirmPassword);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Create encrypted backup")
                .setMessage("Remember this password. It cannot be recovered if lost.")
                .setView(form).setPositiveButton("Continue", null).setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = password.getText().toString();
            if (value.length() < 8 || !value.equals(confirmPassword.getText().toString())) {
                toast("Use matching passwords with at least 8 characters");
                return;
            }
            pendingBackupPassword = value.toCharArray();
            dialog.dismiss();
            createBackupDocument();
        }));
        dialog.show();
    }

    private void createBackupDocument() {
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/octet-stream");
            i.putExtra(Intent.EXTRA_TITLE, "FixCare-backup-" + today() + ".fcbk");
            startActivityForResult(i, REQ_BACKUP_OUT);
        } catch (Exception e) {
            clearPendingBackupPassword();
            toast("Backup not supported on this device");
        }
    }

    private void startRestore() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_BACKUP_IN);
        } catch (Exception e) {
            toast("Restore not supported on this device");
        }
    }

    private void doExport(Uri out) {
        char[] password = pendingBackupPassword;
        pendingBackupPassword = null;
        if (password == null || password.length < 8) {
            toast("Backup password is missing");
            return;
        }
        try {
            Cursor checkpoint = db.rawQuery("PRAGMA wal_checkpoint(FULL)", null);
            checkpoint.close();
            db.close();
            File dbFile = getDatabasePath("fixcare.db");
            try (InputStream in = new FileInputStream(dbFile);
                 OutputStream os = getContentResolver().openOutputStream(out)) {
                if (os == null) throw new Exception("Cannot open output");
                EncryptedBackup.encrypt(in, os, password);
            }
            reopenDatabase();
            toast("Encrypted backup saved \u2713");
        } catch (Exception e) {
            reopenDatabase();
            toast("Backup failed: " + e.getMessage());
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    private void requestRestorePassword(Uri src) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText password = in("Backup password (leave blank for older unencrypted backups)", false);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        form.addView(password);
        new AlertDialog.Builder(this).setTitle("Restore backup")
                .setMessage("Encrypted backups require the password used during export.")
                .setView(form).setPositiveButton("Continue", (dialog, which) -> {
                    final char[] enteredPassword = password.getText().toString().toCharArray();
                    AlertDialog confirmation = new AlertDialog.Builder(this)
                            .setMessage("Restore this backup? Current data will be replaced.")
                            .setPositiveButton("Restore", (d, w) -> doImport(src, enteredPassword))
                            .setNegativeButton("Cancel", null).create();
                    confirmation.setOnDismissListener(ignored -> java.util.Arrays.fill(enteredPassword, '\0'));
                    confirmation.show();
                }).setNegativeButton("Cancel", null).show();
    }

    private void doImport(Uri src, char[] password) {
        File dbFile = getDatabasePath("fixcare.db");
        File tempFile = new File(dbFile.getPath() + ".restore.tmp");
        File previousFile = new File(dbFile.getPath() + ".restore.previous");
        try {
            if (tempFile.exists() && !tempFile.delete()) throw new Exception("Could not prepare restore");
            try (InputStream in = getContentResolver().openInputStream(src);
                 FileOutputStream out = new FileOutputStream(tempFile)) {
                if (in == null) throw new Exception("Cannot open backup file");
                EncryptedBackup.decryptOrCopy(in, out, password == null ? new char[0] : password);
                out.getFD().sync();
            }
            validateBackup(tempFile);

            db.close();
            db = null;
            deleteDatabaseSidecars(dbFile);
            if (previousFile.exists() && !previousFile.delete()) throw new Exception("Could not prepare current database");
            if (dbFile.exists() && !dbFile.renameTo(previousFile)) throw new Exception("Could not preserve current database");
            if (!tempFile.renameTo(dbFile)) {
                if (previousFile.exists() && !previousFile.renameTo(dbFile)) {
                    throw new Exception("Restore failed and the previous database could not be put back");
                }
                throw new Exception("Could not install restored database");
            }
            try {
                reopenDatabase();
            } catch (Exception upgradeError) {
                if (db != null) {
                    db.close();
                    db = null;
                }
                deleteDatabaseSidecars(dbFile);
                dbFile.delete();
                if (previousFile.exists() && !previousFile.renameTo(dbFile)) {
                    throw new Exception("Backup migration failed and the previous database could not be restored", upgradeError);
                }
                reopenDatabase();
                throw upgradeError;
            }
            if (previousFile.exists() && !previousFile.delete()) {
                toast("Restore completed, but temporary old database cleanup failed");
            }
            loadSettingsHeader();
            try {
                ContentValues clearSecrets = new ContentValues();
                clearSecrets.putNull("secretRef");
                clearSecrets.putNull("secretExpiresAt");
                db.update("repairs", clearSecrets, null, null);
                repairSecretStore.clearAll();
                toast("Restore complete \u2713. Repair access details are not included in backups.");
            } catch (Exception e) {
                toast("Restore complete, but stored repair access details could not be erased: " + e.getMessage());
            }
            currentUser = null;
            biometricUser = null;
            updateRoleUi();
            showScreen("home");
            showLogin();
        } catch (Exception e) {
            if (db == null) {
                if (!dbFile.exists() && previousFile.exists() && !previousFile.renameTo(dbFile)) {
                    toast("Restore failed and the previous database could not be restored");
                    return;
                }
                if (dbFile.exists()) reopenDatabase();
            }
            if (db == null) {
                toast("Restore failed; database file is unavailable");
                return;
            }
            toast("Restore failed: " + e.getMessage());
        } finally {
            if (tempFile.exists()) tempFile.delete();
        }
    }

    private void clearPendingBackupPassword() {
        if (pendingBackupPassword != null) java.util.Arrays.fill(pendingBackupPassword, '\0');
        pendingBackupPassword = null;
    }

    private void validateBackup(File backup) throws Exception {
        SQLiteDatabase candidate = SQLiteDatabase.openDatabase(
                backup.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            String[] required = {"products", "sales", "sale_items", "repairs", "expenses", "settings"};
            for (String table : required) {
                Cursor check = candidate.rawQuery(
                        "SELECT name FROM sqlite_master WHERE type='table' AND name=?", new String[]{table});
                boolean exists = check.moveToFirst();
                check.close();
                if (!exists) throw new Exception("This file is not a valid FixCare backup");
            }
        } finally {
            candidate.close();
        }
    }

    private void deleteDatabaseSidecars(File dbFile) throws Exception {
        String[] suffixes = {"-wal", "-shm", "-journal"};
        for (String suffix : suffixes) {
            File sidecar = new File(dbFile.getPath() + suffix);
            if (sidecar.exists() && !sidecar.delete()) {
                throw new Exception("Could not clear database restore files");
            }
        }
    }

    private void openLens() {
        try {
            Intent g = getPackageManager().getLaunchIntentForPackage("com.google.android.googlequicksearchbox");
            if (g != null) { startActivity(g); return; }
        } catch (Exception ignored) { }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://lens.google.com")));
        } catch (Exception e) {
            toast("Google Lens / browser not found");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SCAN) {
            if (resultCode == RESULT_OK) handleScanResult();
            return;
        }
        if (requestCode == REQ_STOCK_PHOTO_CAMERA) {
            if (resultCode == RESULT_OK && stockPhotoUri != null) {
                setStockPhoto(stockPhotoUri);
            }
            deleteStockPhotoCapture();
            return;
        }
        if (requestCode == REQ_STOCK_PHOTO_PICK) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                setStockPhoto(data.getData());
            }
            return;
        }
        if (requestCode == REQ_REPAIR_PHOTO_CAMERA) {
            if (resultCode == RESULT_OK && repairPhotoUri != null) setRepairPhoto(repairPhotoUri);
            deleteRepairPhotoCapture();
            return;
        }
        if (requestCode == REQ_REPAIR_PHOTO_PICK) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) setRepairPhoto(data.getData());
            return;
        }
        if (requestCode == REQ_AI_VOICE) {
            if (resultCode == RESULT_OK && data != null && aiVoiceTarget != null) {
                ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty()) {
                    String current = aiVoiceTarget.getText().toString().trim();
                    String recognized = results.get(0);
                    aiVoiceTarget.setText(current.isEmpty() ? recognized : current + " " + recognized);
                    aiVoiceTarget.setSelection(aiVoiceTarget.getText().length());
                }
            }
            return;
        }
        if (requestCode == REQ_BACKUP_OUT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) doExport(data.getData());
            else clearPendingBackupPassword();
            return;
        }
        if (requestCode == REQ_BACKUP_IN) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                requestRestorePassword(data.getData());
            }
            return;
        }
        if (requestCode == REQ_CSV_EXPORT) {
            String type = pendingCsvType;
            pendingCsvType = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && type != null) {
                exportCsv(data.getData(), type);
            }
            return;
        }
    }

    @Override
    public void onBackPressed() {
        if (!"home".equals(screen)) {
            if (canOpenScreen("home")) showScreen("home");
            else super.onBackPressed();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        aiExecutor.shutdownNow();
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
        super.onDestroy();
    }
}

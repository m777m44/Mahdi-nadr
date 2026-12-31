package com.apklive.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** عارض صور داخلي: تكبير، سحب، تدوير، حفظ ومشاركة — كله جوه التطبيق. */
public class ImageViewerActivity extends Activity {

    private File file;
    private String name = "صورة";
    private ImageView view;
    private TextView stat, msg, subtitle, zoomLabel;
    private Bitmap bmp;
    private final Matrix mtx = new Matrix();
    private float baseScale = 1f;
    private float curScale = 1f;
    private int rotation = 0;
    private float lastX, lastY;
    private boolean dragging = false;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tr.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiKit.applyTheme(this);
        setContentView(R.layout.activity_image_viewer);

        view = (ImageView) findViewById(R.id.ivImage);
        stat = (TextView) findViewById(R.id.ivStat);
        msg = (TextView) findViewById(R.id.ivMsg);
        subtitle = (TextView) findViewById(R.id.ivSubtitle);
        zoomLabel = (TextView) findViewById(R.id.ivZoomLabel);

        String p = getIntent().getStringExtra("path");
        String n = getIntent().getStringExtra("name");
        if (n != null && !n.isEmpty()) name = n;
        file = (p != null && !p.isEmpty()) ? new File(p) : null;

        TextView title = (TextView) findViewById(R.id.ivTitle);
        if (title != null) title.setText(name);

        View back = findViewById(R.id.ivBack);
        if (back != null) back.setOnClickListener(v -> finish());
        View zin = findViewById(R.id.ivZoomIn);
        if (zin != null) zin.setOnClickListener(v -> zoomBy(1.25f));
        View zout = findViewById(R.id.ivZoomOut);
        if (zout != null) zout.setOnClickListener(v -> zoomBy(0.8f));
        View rot = findViewById(R.id.ivRotate);
        if (rot != null) rot.setOnClickListener(v -> rotate());
        View share = findViewById(R.id.ivShare);
        if (share != null) share.setOnClickListener(v -> share());
        View save = findViewById(R.id.ivSave);
        if (save != null) save.setOnClickListener(v -> save());
        View zlabel = findViewById(R.id.ivZoomLabel);
        if (zlabel != null) zlabel.setOnClickListener(v -> { fit(); updateStat(); });
        setupGestures();

        if (file == null || !file.exists()) {
            showMsg("الصورة مش موجودة");
            return;
        }
        load();
    }

    private void load() {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), o);
            int w = o.outWidth, h = o.outHeight;
            int max = Math.max(w, h);
            int sample = 1;
            while (max / sample > 1600) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            bmp = BitmapFactory.decodeFile(file.getAbsolutePath(), o2);
            if (bmp == null) { showMsg("مش قادر يقرأ الصورة"); return; }
            if (view != null) {
                view.setImageBitmap(bmp);
                view.setImageMatrix(mtx);
            }
            fit();
            updateStat();
            updateSubtitle();
        } catch (Throwable t) {
            showMsg("مش قادر يفتح الصورة");
        }
    }

    /** سحب + قرص إصبعين + دبل-تاب — كله على المصفوفة نفسها. */
    private void setupGestures() {
        if (view == null) return;
        final GestureDetector gd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(MotionEvent e) { return true; }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        if (bmp == null) return false;
                        // دبل-تاب: تكبير ×2.5 أو رجوع لملء الشاشة
                        float target = (curScale <= baseScale * 1.05f)
                                ? baseScale * 2.5f : baseScale;
                        zoomTo(target, e.getX(), e.getY());
                        return true;
                    }
                });
        final ScaleGestureDetector sgd = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        zoomBy(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                        return true;
                    }
                });
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                sgd.onTouchEvent(e);
                gd.onTouchEvent(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lastX = e.getX();
                        lastY = e.getY();
                        dragging = true;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (dragging && !sgd.isInProgress() && e.getPointerCount() == 1) {
                            float dx = e.getX() - lastX;
                            float dy = e.getY() - lastY;
                            if (dx != 0f || dy != 0f) {
                                mtx.postTranslate(dx, dy);
                                view.setImageMatrix(mtx);
                                lastX = e.getX();
                                lastY = e.getY();
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_POINTER_UP:
                        // بعد نهاية القرص: أعِد ضبط نقطة السحب على الإصبع الباقي
                        // عشان الصورة ما تقفزشش فجأة.
                        if (e.getPointerCount() == 2) {
                            int up = e.getActionIndex();
                            int other = (up == 0) ? 1 : 0;
                            lastX = e.getX(other);
                            lastY = e.getY(other);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        dragging = false;
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private void fit() {
        if (bmp == null || view == null) return;
        try {
            int vw = view.getWidth(), vh = view.getHeight();
            if (vw <= 0 || vh <= 0) return;
            baseScale = Math.min(vw / (float) bmp.getWidth(), vh / (float) bmp.getHeight());
            curScale = baseScale;
            mtx.reset();
            mtx.postScale(curScale, curScale);
            mtx.postTranslate((vw - bmp.getWidth() * curScale) / 2f,
                    (vh - bmp.getHeight() * curScale) / 2f);
            view.setImageMatrix(mtx);
            view.invalidate();
        } catch (Throwable ignored) {}
    }

    private void zoomBy(float f) {
        if (view == null) return;
        zoomBy(f, view.getWidth() / 2f, view.getHeight() / 2f);
    }

    /** تكبير حول نقطة معيّنة (نقطة القرص الإصبعين). */
    private void zoomBy(float f, float fx, float fy) {
        if (bmp == null || view == null) return;
        try {
            float s = Math.max(baseScale * 0.5f, Math.min(baseScale * 6f, curScale * f));
            float k = s / (curScale == 0f ? 1f : curScale);
            mtx.postScale(k, k, fx, fy);
            curScale = s;
            view.setImageMatrix(mtx);
            view.invalidate();
            updateStat();
        } catch (Throwable ignored) {}
    }

    /** الانتقال إلى تكبير محدد. */
    private void zoomTo(float target, float fx, float fy) {
        if (curScale <= 0f) curScale = 1f;
        zoomBy(target / curScale, fx, fy);
    }

    private void rotate() {
        if (bmp == null) return;
        try {
            Matrix r = new Matrix();
            r.postRotate(90);
            Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), r, true);
            bmp = out;
            if (view != null) view.setImageBitmap(bmp);
            rotation = (rotation + 90) % 360;
            fit();
            updateStat();
        } catch (Throwable ignored) {}
    }

    private void updateStat() {
        int pct = zoomPct();
        if (stat != null) {
            String dim = bmp == null ? "—" : (bmp.getWidth() + "×" + bmp.getHeight());
            stat.setText(dim + "  ·  " + FileTools.human(file != null && file.exists() ? file.length() : 0)
                    + "  ·  " + pct + "%");
        }
        if (zoomLabel != null) zoomLabel.setText(pct + "%");
    }

    /** نسبة التكبير نسبةً لملء الشاشة (100% = الصورة ظاهرة بالكامل). */
    private int zoomPct() {
        if (baseScale <= 0f) return 100;
        return Math.max(10, Math.min(600, Math.round(curScale / baseScale * 100f)));
    }

    /** سطر وصف تحت العنوان: مكان الملف وحجمه. */
    private void updateSubtitle() {
        if (subtitle == null) return;
        if (file == null) { subtitle.setText("—"); return; }
        String dir = file.getParent();
        subtitle.setText((dir == null ? "" : dir + "/") + file.getName()
                + "  ·  " + FileTools.human(file.exists() ? file.length() : 0));
    }

    private void showMsg(String s) {
        if (msg == null) return;
        msg.setText(s);
        msg.setVisibility(View.VISIBLE);
    }

    private void share() {
        try {
            Uri uri = FileTools.serve(this, file);
            if (uri == null) { toast("مش قادر يجهّز الصورة"); return; }
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(FileTools.mime(name));
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "مشاركة الصورة"));
        } catch (Throwable t) {
            toast("مش قادر أشارك الصورة");
        }
    }

    private void save() {
        if (bmp == null) { toast("مفيش صورة"); return; }
        try {
            String nm = name;
            if (!nm.toLowerCase().endsWith(".png")) nm = nm + ".png";
            boolean ok = false;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, nm);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u != null) {
                    OutputStream os = getContentResolver().openOutputStream(u);
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, os);
                    os.close();
                    ok = true;
                }
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && (dir.exists() || dir.mkdirs())) {
                    FileOutputStream fo = new FileOutputStream(new File(dir, nm));
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, fo);
                    fo.close();
                    ok = true;
                }
            }
            toast(ok ? "اتحفظت في الموبايل ✓" : "مش قادر يحفظ");
        } catch (Throwable t) {
            toast("فشل الحفظ");
        }
    }

    private void toast(String s) {
        try {
            android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}

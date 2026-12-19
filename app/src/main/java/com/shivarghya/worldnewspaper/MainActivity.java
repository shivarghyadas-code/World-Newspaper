package com.shivarghya.worldnewspaper;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {

    // Colours of the current look (light or dark); set by applyTheme()
    private int BG, CARD, INK, SUB, LINE, PRIMARY, BAR, SOFT, TEAL, FIELD, VIOLET, GK_BG, GK_HEAD, GK_TEXT,
            W_BG, W_LINE, BTN_LINE, SUB2, MEANING, RED;
    private boolean dark;
    /** Dark text on the yellow highlights, in both looks */
    private static final int ON_YELLOW = 0xFF1F2937;
    private static final int REQ_EXPORT = 7;
    private static final int REQ_EXPORT_PDF = 8;
    private static final int REQ_VOICE = 9;
    private int pdfMode = PdfExport.EVERYTHING;
    private String pdfFrom, pdfTo;          // the days of the news in the PDF (null = all)
    private boolean pdfPics = true;         // print the article pictures

    private Prefs pr;
    private Db db;
    private FrameLayout root;
    private int screen;          // 0 home, 1 article, 2 settings, 3 full-screen reading, 6 newspaper pages

    private TextView statusView, setStatusView;
    private View refreshIcon;
    private LoaderView loader;

    /** ↻ turns into the loading animation (it shrinks away, the loader grows in its place). */
    private void showLoader(int pct, boolean waiting) {
        if (loader == null || refreshIcon == null) return;
        if (loader.getVisibility() != View.VISIBLE) {
            loader.reset();
            refreshIcon.animate().scaleX(0f).scaleY(0f).alpha(0f).setDuration(Motion.ms(180)).start();
            loader.setVisibility(View.VISIBLE);
            loader.setScaleX(0.3f);
            loader.setScaleY(0.3f);
            loader.setAlpha(0f);
            loader.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Motion.ms(320))
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
        }
        loader.setProgress(pct, waiting);
    }

    /** 100%: a sparkle, then the loader shrinks, ↻ comes back and the new news springs in. */
    private void finishLoader() {
        if (loader == null || loader.getVisibility() != View.VISIBLE) {
            if (screen == 0) reload();
            return;
        }
        LoaderView l = loader;
        View icon = refreshIcon;
        l.finish(() -> l.animate().scaleX(0.2f).scaleY(0.2f).alpha(0f).setDuration(Motion.ms(220)).withEndAction(() -> {
            l.setVisibility(View.GONE);
            icon.setScaleX(0f);
            icon.setScaleY(0f);
            icon.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Motion.ms(300))
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
            if (screen == 0) {
                reload();
                springIn(list);
            }
        }).start());
    }
    private EditText search;
    private LinearLayout chips;
    private ListView list;
    private TextView empty;
    private View binBar;          // 🗑️ Deleted page only: "Delete all forever"
    private TextView binCount, binAll, binCancel;
    // 🗑️ Deleted page: hold a story to select it, tap more to add them, then "Delete forever"
    private final java.util.Set<Long> binSel = new java.util.HashSet<>();
    private boolean binSelecting;
    private String selPage = "";     // which page the selection belongs to (a hold selects on every page, only for deleting)
    private String topicFilter;  // null = all
    private boolean starredOnly;
    private final List<Row> rows = new ArrayList<>();
    private RowAdapter adapter;
    private int homeScrollPos, homeScrollTop;

    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean wasBusy;

    // ================================================================== light / dark look

    private boolean wantDark() {
        String t = pr.theme();
        if (t.equals("dark")) return true;
        if (t.equals("light")) return false;
        int night = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private void applyTheme() {
        dark = wantDark();
        // Glass look: a soft gradient behind everything, see-through frosted cards with a light edge.
        if (!dark) {
            GRAD = new int[]{0xFFDDE7F6, 0xFFE7E3F3, 0xFFF3E5EC};
            BG = 0xFFE7E3F3; CARD = 0x8CFFFFFF; INK = 0xFF0F172A; SUB = 0xFF5B6B82; LINE = 0xCCFFFFFF;
            PRIMARY = 0xFF1E3A8A; BAR = 0xE61E3A8A; SOFT = 0x66FFFFFF; TEAL = 0xFF0F766E; FIELD = 0x73FFFFFF;
            VIOLET = 0xFF6D28D9; GK_BG = 0xB3FEF3C7; GK_HEAD = 0xFF92400E; GK_TEXT = 0xFF78350F; W_BG = 0x99F0FDFA;
            W_LINE = 0xCC99F6E4; BTN_LINE = 0xCCFFFFFF; SUB2 = 0xFF475569; MEANING = 0xFF134E4A; RED = 0xFFDC2626;
            PANEL = 0xE6F8FAFF; BAR_INK = 0xFF1E293B;
        } else {
            GRAD = new int[]{0xFF0E1A33, 0xFF24304D, 0xFF46384F};
            BG = 0xFF1A2540; CARD = 0x14FFFFFF; INK = 0xFFF1F5F9; SUB = 0xFFA9B4C6; LINE = 0x2EFFFFFF;
            PRIMARY = 0xFFA5B4FC; BAR = 0xD94F6BD8; SOFT = 0x14FFFFFF; TEAL = 0xFF5EEAD4; FIELD = 0x10FFFFFF;
            VIOLET = 0xFFC4B5FD; GK_BG = 0x24FCD34D; GK_HEAD = 0xFFFCD34D; GK_TEXT = 0xFFFDE68A; W_BG = 0x1A14B8A6;
            W_LINE = 0x5514B8A6; BTN_LINE = 0x2EFFFFFF; SUB2 = 0xFFC3CCDA; MEANING = 0xFF99F6E4; RED = 0xFFF87171;
            PANEL = 0xE61A2238; BAR_INK = 0xFFF8FAFC;
        }
        getWindow().setStatusBarColor(GRAD[0]);
        getWindow().setNavigationBarColor(GRAD[2]);
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (dark) flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        decor.setSystemUiVisibility(flags);
        if (root != null) root.setBackground(background());
    }

    private int[] GRAD = {0xFFDDE7F6, 0xFFE7E3F3, 0xFFF3E5EC};
    private int PANEL, BAR_INK;

    /** The soft gradient everything floats on. */
    private Drawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, GRAD);
    }

    /** Pop-ups in glass: a frosted panel, and (where the phone supports it) the screen behind is blurred. */
    private void glass(android.app.Dialog d) {
        android.view.Window w = d.getWindow();
        if (w == null) return;
        boolean blur = false;
        if (Build.VERSION.SDK_INT >= 31) {
            android.view.WindowManager wm = getSystemService(android.view.WindowManager.class);
            blur = wm != null && wm.isCrossWindowBlurEnabled();
        }
        int fill = blur ? ((PANEL & 0x00FFFFFF) | (dark ? 0xB3000000 : 0xA6000000)) : PANEL;
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{lighter(fill), fill});
        g.setCornerRadius(dp(26));
        g.setStroke(dp(1), dark ? 0x33FFFFFF : 0xE6FFFFFF);
        android.graphics.drawable.InsetDrawable inset = new android.graphics.drawable.InsetDrawable(g, dp(14));
        w.setBackgroundDrawable(inset);
        w.setWindowAnimations(R.style.GlassPop);       // grows in, shrinks out
        if (blur) {
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            android.view.WindowManager.LayoutParams a = w.getAttributes();
            a.setBlurBehindRadius(dp(18));          // the screen behind the pop-up goes soft
            w.setAttributes(a);
            w.setBackgroundBlurRadius(dp(36));      // and the panel itself is frosted glass
            w.setDimAmount(dark ? 0.35f : 0.18f);
        } else {
            w.setDimAmount(dark ? 0.55f : 0.35f);
        }
    }

    /** A new screen glides in: a quick fade with a short slide up. */
    // ---- screens grow out of what you tapped (a story from its card, Settings from the gear …) and shrink back into it

    private final List<View> leaving = new ArrayList<>();
    private final java.util.ArrayDeque<float[]> openPoints = new java.util.ArrayDeque<>();
    private boolean goingBack, instant;

    /** The old screen stays underneath until the new one has grown over it. */
    private void beginScreen() {
        hideKeyboard();                                // a new page never keeps the old page's keyboard
        leaving.clear();
        for (int i = 0; i < root.getChildCount(); i++) leaving.add(root.getChildAt(i));
    }

    private void enter(View v) {
        v.setBackground(background());                 // an opaque page while it grows or shrinks
        List<View> old = new ArrayList<>(leaving);
        leaving.clear();
        boolean back = goingBack, now = instant || old.isEmpty();
        goingBack = false;
        instant = false;
        Runnable clear = () -> { for (View o : old) if (o != v) root.removeView(o); };
        if (now) {
            clear.run();
            return;
        }
        if (back) {
            // the page you leave shrinks back into the place it came from
            float[] pt = openPoints.isEmpty() ? new float[]{root.getWidth() / 2f, root.getHeight() / 2f} : openPoints.pop();
            for (View o : old) {
                if (o == v || o == drawer) continue;
                o.bringToFront();
                Genie.close(root, o, pt[0], pt[1], () -> root.removeView(o));      // pours back into its button
            }
            for (View o : old) if (o == drawer) root.removeView(o);
            return;
        }
        // the new page grows out of the spot you tapped
        int[] r = new int[2];
        root.getLocationOnScreen(r);
        float px = touchX < 0 ? root.getWidth() / 2f : touchX - r[0];
        float py = touchY < 0 ? root.getHeight() / 2f : touchY - r[1];
        openPoints.push(new float[]{px, py});
        Genie.open(root, v, px, py, clear);           // pours out of the button you tapped
    }

    /** Grows out of the spot you just touched. */
    private void growFromTouch(View v) {
        if (v == null) return;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        v.setPivotX(touchX < 0 ? v.getWidth() / 2f : touchX - loc[0]);
        v.setPivotY(touchY < 0 ? 0 : touchY - loc[1]);
        v.setScaleX(0.05f);
        v.setScaleY(0.05f);
        v.setAlpha(0.2f);
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Motion.ms(440))
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.7f)).start();
    }

    /** Comes forward to the front with a soft bounce (like iPhone animations). */
    private void springIn(View v) {
        if (v == null) return;
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(0);
        v.setAlpha(0f);
        v.setScaleX(0.9f);
        v.setScaleY(0.9f);
        v.setTranslationY(dp(18));
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0).setDuration(Motion.ms(480))
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
    }

    /** Buttons and chips sink a little while pressed, then spring back. */
    private void press(View v) {
        v.setOnTouchListener((x, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                x.animate().scaleX(0.94f).scaleY(0.94f).setDuration(Motion.ms(90)).start();
            } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                x.animate().scaleX(1f).scaleY(1f).setDuration(Motion.ms(160))
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
            }
            return false;          // the normal click still happens
        });
    }

    // ================================================================== glass pop-ups that grow from your finger

    private float touchX = -1, touchY = -1;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            touchX = ev.getRawX();
            touchY = ev.getRawY();
            Pics.fromX = touchX;
            Pics.fromY = touchY;
        }
        return super.dispatchTouchEvent(ev);
    }

    private final List<Sheet> sheets = new ArrayList<>();

    /**
     * A glass pop-up drawn by the app itself, so it can grow out of the spot you touched (like an iPhone app from its
     * icon) and shrink back into it when it closes.
     */
    private final class Sheet implements DialogInterface {
        FrameLayout layer;
        View shade, card;
        boolean closing;
        float px, py;

        @Override
        public void dismiss() {
            close(null);
        }

        @Override
        public void cancel() {
            close(null);
        }

        void close(Runnable then) {
            if (closing) {
                return;
            }
            closing = true;
            sheets.remove(this);
            android.view.inputmethod.InputMethodManager im = getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (im != null) im.hideSoftInputFromWindow(card.getWindowToken(), 0);
            shade.animate().alpha(0f).setDuration(Motion.ms(Genie.CLOSE_MS)).start();
            Genie.close(layer, card, px, py, () -> {           // pours back into where it came from
                ViewGroup parent = (ViewGroup) layer.getParent();
                if (parent != null) parent.removeView(layer);
                if (then != null) then.run();
            });
        }
    }

    /** Same calls as Android's AlertDialog.Builder, but shows a growing glass Sheet. */
    private final class GlassBuilder {
        private CharSequence title, message, pos, neg, neu;
        private View view;
        private CharSequence[] items;
        private int checked = -1;
        private DialogInterface.OnClickListener itemsL, posL, negL, neuL;

        GlassBuilder setTitle(CharSequence t) { title = t; return this; }
        GlassBuilder setMessage(CharSequence m) { message = m; return this; }
        GlassBuilder setView(View v) { view = v; return this; }
        GlassBuilder setItems(CharSequence[] it, DialogInterface.OnClickListener l) { items = it; itemsL = l; checked = -1; return this; }
        GlassBuilder setSingleChoiceItems(CharSequence[] it, int sel, DialogInterface.OnClickListener l) { items = it; itemsL = l; checked = sel; return this; }
        GlassBuilder setPositiveButton(CharSequence t, DialogInterface.OnClickListener l) { pos = t; posL = l; return this; }
        GlassBuilder setNegativeButton(CharSequence t, DialogInterface.OnClickListener l) { neg = t; negL = l; return this; }
        GlassBuilder setNeutralButton(CharSequence t, DialogInterface.OnClickListener l) { neu = t; neuL = l; return this; }

        Sheet show() {
            Sheet sh = new Sheet();
            FrameLayout content = findViewById(android.R.id.content);
            sh.layer = new FrameLayout(MainActivity.this);
            sh.shade = new View(MainActivity.this);
            sh.shade.setBackgroundColor(dark ? 0x99000000 : 0x66000000);
            sh.shade.setAlpha(0f);
            sh.shade.setOnClickListener(v -> sh.cancel());
            sh.layer.addView(sh.shade, new FrameLayout.LayoutParams(-1, -1));

            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{lighter(PANEL), PANEL});
            g.setCornerRadius(dp(26));
            g.setStroke(dp(1), dark ? 0x33FFFFFF : 0xE6FFFFFF);
            card.setBackground(g);
            card.setElevation(dp(18));
            card.setClickable(true);                       // taps on the card don't close it
            card.setPadding(dp(20), dp(18), dp(20), dp(14));
            sh.card = card;

            int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.72f);
            ScrollView body = new ScrollView(MainActivity.this) {
                @Override
                protected void onMeasure(int w, int h) {
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
                }
            };
            LinearLayout inner = new LinearLayout(MainActivity.this);
            inner.setOrientation(LinearLayout.VERTICAL);
            body.addView(inner);
            if (title != null) {
                TextView t = text(title.toString(), 20, INK, true);
                t.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
                t.setPadding(dp(2), 0, 0, dp(8));
                card.addView(t);
            }
            if (message != null) {
                TextView m = text(message.toString(), 15, SUB2, false);
                m.setLineSpacing(0, 1.25f);
                m.setPadding(dp(2), 0, 0, dp(8));
                inner.addView(m);
            }
            if (items != null) {
                for (int i = 0; i < items.length; i++) {
                    int which = i;
                    boolean on = i == checked;
                    String label = (checked >= 0 ? (on ? "\u25C9  " : "\u25CB  ") : "") + items[i];
                    TextView row = text(label, 16, on ? PRIMARY : INK, on);
                    row.setPadding(dp(14), dp(12), dp(14), dp(12));
                    row.setBackground(ripple(round(CARD, 14, LINE)));
                    row.setOnClickListener(v -> sh.close(() -> { if (itemsL != null) itemsL.onClick(sh, which); }));
                    press(row);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.setMargins(0, dp(3), 0, dp(3));
                    inner.addView(row, lp);
                }
            }
            if (view != null) {
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                inner.addView(view);
            }
            card.addView(body, new LinearLayout.LayoutParams(-1, -2));
            if (pos != null || neg != null || neu != null) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                row.setPadding(0, dp(10), 0, 0);
                if (neu != null) {
                    Button b = button(neu.toString(), false);
                    b.setTextColor(RED);
                    b.setOnClickListener(v -> sh.close(() -> { if (neuL != null) neuL.onClick(sh, DialogInterface.BUTTON_NEUTRAL); }));
                    row.addView(b, new LinearLayout.LayoutParams(-2, dp(44)));
                    View sp = new View(MainActivity.this);
                    row.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
                }
                if (neg != null) {
                    Button b = button(neg.toString(), false);
                    b.setOnClickListener(v -> sh.close(() -> { if (negL != null) negL.onClick(sh, DialogInterface.BUTTON_NEGATIVE); }));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(44));
                    lp.setMargins(dp(8), 0, 0, 0);
                    row.addView(b, lp);
                }
                if (pos != null) {
                    Button b = button(pos.toString(), true);
                    b.setOnClickListener(v -> sh.close(() -> { if (posL != null) posL.onClick(sh, DialogInterface.BUTTON_POSITIVE); }));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(44));
                    lp.setMargins(dp(8), 0, 0, 0);
                    row.addView(b, lp);
                }
                card.addView(row);
            }
            int w = Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(460));
            sh.layer.addView(card, new FrameLayout.LayoutParams(w, -2, Gravity.CENTER));
            content.addView(sh.layer, new FrameLayout.LayoutParams(-1, -1));
            sheets.add(sh);

            // grow out of the spot you touched
            card.setVisibility(View.INVISIBLE);
            card.post(() -> {
                int[] loc = new int[2], lay = new int[2];
                card.getLocationOnScreen(loc);
                sh.layer.getLocationOnScreen(lay);
                float fx = touchX < 0 ? loc[0] + card.getWidth() / 2f : touchX;
                float fy = touchY < 0 ? loc[1] + card.getHeight() / 2f : touchY;
                sh.px = fx - lay[0];
                sh.py = fy - lay[1];
                Genie.open(sh.layer, card, sh.px, sh.py, null);       // pours out of the spot you touched
                sh.shade.animate().alpha(1f).setDuration(Motion.ms(260)).start();
            });
            return sh;
        }
    }

    /** A glass colour a little brighter at the top, like light on a pane of glass. */
    private static int lighter(int c) {
        int a = Math.min(255, (c >>> 24) + 0x14);
        int r = Math.min(255, ((c >> 16) & 0xFF) + 14), gg = Math.min(255, ((c >> 8) & 0xFF) + 14), b = Math.min(255, (c & 0xFF) + 14);
        return (a << 24) | (r << 16) | (gg << 8) | b;
    }

    private int dialogTheme() {
        return dark ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert;
    }

    private long currentArticle;

    /** Draws the screen that is open again, in the new colours. */
    private void redraw() {
        applyTheme();
        instant = true;
        if (screen == 2) showSettings();
        else if (screen == 3 && currentArticle != 0) showReader(currentArticle);
        else if (screen == 4) showResearch();
        else if (screen == 6 && !pagesPaper.isEmpty()) openPaper(pagesPaper, pagesDay, -1);
        else if (screen == 5 && !finderDay.isEmpty()) showDayFinder(finderDay);
        else if (screen == 1 && currentArticle != 0) showArticle(currentArticle);
        else showHome();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        fitTablet();
        if (screen == 6 && pagesView != null) pagesView.refit();
        if (pr != null && pr.theme().equals("system") && wantDark() != dark) redraw();
    }

    // ================================================================== 📰 read as newspaper (pages that turn)

    private PaperPages pagesView;
    private String pagesPaper = "", pagesDay = "";
    private long pagesFromArticle = 0;

    /** One day of one newspaper as pages: the front page first, then a page per article; tap ▶ to turn. */
    private void openPaper(String paperId, String day, long articleId) {
        Papers.Paper p = Papers.get(paperId);
        if (p == null) return;
        List<Db.News> dayItems = new ArrayList<>();
        for (Db.News n : db.list(paperId, null, false, 3000)) if (n.day.equals(day)) dayItems.add(n);
        dayItems = PaperPages.arrange(p, dayItems);
        int start = -1;
        for (int i = 0; i < dayItems.size(); i++) if (dayItems.get(i).id == articleId) start = i;
        if (screen == 1 && articleId > 0) pagesFromArticle = currentArticle;
        else if (screen != 6) pagesFromArticle = 0;
        screen = 6;
        pagesPaper = paperId;
        pagesDay = day;
        beginScreen();
        pagesView = new PaperPages(this, new PaperPages.Host() {
            @Override public void close() { leavePages(); }
            @Override public void openArticle(long id) {
                pagesFromArticle = 0;
                showArticle(id);
            }
        }, p, day, dayItems, start, dark);
        root.addView(pagesView, new FrameLayout.LayoutParams(-1, -1));
        enter(pagesView);
    }

    private void leavePages() {
        goingBack = true;
        pagesView = null;
        long back = pagesFromArticle;
        pagesFromArticle = 0;
        if (back > 0) showArticle(back);
        else showHome();
    }

    /** ☰ or the chip: the chosen paper's latest day, or a list of the papers to choose from. */
    private void readAsNewspaper() {
        if (topicFilter != null && Topics.isPaper(topicFilter)) {
            List<Db.News> l = db.list(topicFilter, null, false, 1);
            if (l.isEmpty()) toast("No articles of " + Topics.name(topicFilter) + " saved yet.");
            else openPaper(topicFilter, l.get(0).day, -1);
            return;
        }
        List<String> ids = new ArrayList<>(), days = new ArrayList<>();
        List<CharSequence> names = new ArrayList<>();
        for (Papers.Paper p : Papers.ALL) {
            List<Db.News> l = db.list(p.id, null, false, 1);
            if (l.isEmpty()) continue;
            ids.add(p.id);
            days.add(l.get(0).day);
            names.add(Papers.flag(p.country) + "  " + p.name + "   \u2022 " + Db.prettyDay(l.get(0).day));
        }
        if (ids.isEmpty()) {
            toast("No newspaper saved yet. Tap \u21BB to bring in today's papers.");
            return;
        }
        new GlassBuilder().setTitle("\uD83D\uDCF0 Read as newspaper")
                .setSingleChoiceItems(names.toArray(new CharSequence[0]), -1, (d, w) -> {
                    d.dismiss();
                    openPaper(ids.get(w), days.get(w), -1);
                }).show();
    }

    /**
     * Samsung Tab (or any wide screen): the pages stay a comfortable reading width in the middle of the screen,
     * in portrait and in landscape, instead of stretching across the whole tablet.
     */
    private void fitTablet() {
        if (root == null) return;
        int w = getResources().getConfiguration().screenWidthDp;
        int max = 860;
        int side = w > max + 40 ? (w - max) / 2 : (w >= 600 ? 20 : 0);
        root.setPadding(dp(side), 0, dp(side), 0);
    }

    // ================================================================== life cycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Motion.init(this);                 // tablets only: slower, smoother animations
        pr = new Prefs(this);
        db = Db.get(this);
        applyTheme();
        root = new FrameLayout(this);
        root.setBackground(background());
        setContentView(root);
        fitTablet();
        Fetcher.makeChannel(this);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Schedule.all(this);
        showHome();
        if (db.countAll() == 0 || Fetcher.dueToday(pr)) startFetch();
    }

    /** Finds the meanings of words saved before their meaning came, in the background, and shows them when found. */
    private void fillPendingWords() {
        Meanings.fillPending(getApplicationContext(), word -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            changed();
            toast("Meaning found for \u201C" + word + "\u201D");
        }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Motion.init(this);
        if (screen == 0) reload();
        fillPendingWords();        // words saved before their meaning came
        lastSyncAt = 0;      // sync right away when the app is opened
        h.removeCallbacks(ticker);
        h.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(ticker);
    }

    /** Puts the keyboard away and takes the cursor out of the box that had it. */
    private void hideKeyboard() {
        View f = getCurrentFocus();
        android.view.inputmethod.InputMethodManager im = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow((f != null ? f : root).getWindowToken(), 0);
        if (f != null) f.clearFocus();
    }

    @Override
    public void onBackPressed() {
        hideKeyboard();
        if (!sheets.isEmpty()) {
            sheets.get(sheets.size() - 1).cancel();
            return;
        }
        if (screen == 0 && binSelecting) {          // Back ends the selection (any page)
            endBinSelect();
            return;
        }
        if (drawer != null) {
            closeDrawer();
            return;
        }
        if (screen == 3) {
            exitReader();
            return;
        }
        if (screen == 6) {
            leavePages();
            return;
        }
        if (screen == 4) {
            goingBack = true;
            showHome();
            return;
        }
        if (screen == 5) {
            leaveDayFinder();
            return;
        }
        if (screen == 2) saveSettingsText();
        if (screen != 0) {
            goingBack = true;
            showHome();
        } else super.onBackPressed();
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            boolean busy = Fetcher.running;
            boolean waiting = !busy && Schedule.waiting(MainActivity.this);
            if (statusView != null) {
                // the main screen shows the status only while news is being collected; the rest is in Settings
                if (busy) statusView.setText("⏳ " + (Fetcher.status.isEmpty() ? "Collecting today's news…" : Fetcher.status));
                else if (waiting) statusView.setText("⏳ Waiting for internet… (it starts by itself when you are online)");
                else statusView.setText(summary());
                statusView.setVisibility(View.GONE);        // everything shows inside the ↻ icon instead
            }
            if (busy || waiting) showLoader(Fetcher.progress, waiting);
            if (setStatusView != null && screen == 2) {
                setStatusView.setText(busy ? "⏳ " + (Fetcher.status.isEmpty() ? "Collecting today's news…" : Fetcher.status) : summary());
            }
            if (wasBusy && !busy && !waiting) finishLoader();
            // while the app is open, pick up the other device's changes every 2 minutes (a tiny check if nothing changed)
            if (!busy && Sync.configured(pr) && System.currentTimeMillis() - lastSyncAt > 120_000 && online()) syncNow(false);
            wasBusy = busy || waiting;
            h.postDelayed(this, busy || waiting ? 1000 : 15000);
        }
    };

    // ================================================================== phone <-> PC sync

    private long lastSyncAt;
    private final Runnable syncSoon = () -> syncNow(false);

    /** Sync in the background; refresh the list if the other device sent anything. */
    private void syncNow(boolean showResult) {
        if (!Sync.configured(pr)) {
            if (showResult) toast("Fill in the repository and token first");
            return;
        }
        if (Sync.running) return;
        lastSyncAt = System.currentTimeMillis();
        new Thread(() -> {
            int n = Sync.run(getApplicationContext());
            runOnUiThread(() -> {
                if (n > 0 && screen == 0) reload();
                if (statusView != null && !Fetcher.running) statusView.setText(summary());
                if (showResult) {
                    String note = pr.syncNote();
                    toast(n < 0 ? note : n == 0 ? "Synced \u2014 already the same as the other device"
                            : "Synced \u2014 " + n + (n == 1 ? " change" : " changes") + " from the other device");
                }
                if (screen == 2 && syncStatus != null) syncStatus.setText(syncText());
            });
        }).start();
    }

    private boolean online() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        return cm != null && cm.getActiveNetwork() != null;
    }

    /** Something changed on this phone: send it to the PC in a few seconds. */
    private void changed() {
        h.removeCallbacks(syncSoon);
        h.postDelayed(syncSoon, 5000);        // several quick changes go in one sync
    }

    private String syncText() {
        if (!Sync.configured(pr)) return "Not set up yet.";
        String note = pr.syncNote();
        if (!note.isEmpty()) return note;
        long t = pr.lastSync();
        return t == 0 ? "Not synced yet." : "Last synced " + when(t) + ".";
    }

    private void startFetch() {
        Schedule.now(this, true);
        if (!Fetcher.running) Fetcher.progress = 1;
        showLoader(1, false);
        wasBusy = true;
        h.removeCallbacks(ticker);
        h.postDelayed(ticker, 400);
    }

    private String summary() {
        long t = pr.lastTime();
        String next = "Next: " + clock(pr.hour(), pr.minute()) + " daily";
        if (t == 0) return "Not collected yet • " + next;
        String s = "Updated " + when(t) + " \u2022 " + pr.lastCount() + " new \u2022 " + next
                + (Sync.configured(pr) && pr.lastSync() > 0 && pr.syncNote().isEmpty() ? " \u2022 \uD83D\uDD04 synced" : "");
        String note = pr.lastNote();
        return note.isEmpty() ? s : s + "\n" + note;
    }

    // ================================================================== home

    private static final class Row {
        final String header;     // day, for header rows
        final int count;
        final Db.News news;      // for news rows
        final Db.Word word;      // for rows of the word notebook
        Row(String header, int count, Db.News news) {
            this.header = header;
            this.count = count;
            this.news = news;
            this.word = null;
        }
        Row(Db.Word word) {
            this.header = null;
            this.count = 0;
            this.news = null;
            this.word = word;
        }
    }

    private boolean wordsMode;
    private boolean binMode;      // 🗑️ Deleted: news you deleted, which can be restored

    private void showHome() {
        screen = 0;
        beginScreen();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(round(CARD, 22, LINE));
        bar.setElevation(dp(dark ? 0 : 3));
        bar.setPadding(dp(2), dp(6), dp(2), dp(6));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView t = text("World Newspaper", 19, BAR_INK, true);
        t.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setLetterSpacing(0.02f);
        TextView d = text(new SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(new Date()), 12.5f, SUB, false);
        titles.addView(t);
        titles.addView(d);
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        menuBtn = iconButton("\u2630", v -> openDrawer());
        bar.addView(menuBtn, 0);
        wordsBtn = imgButton(R.drawable.ic_btn_words, "My words", v -> {
            if (wordsMode) {
                wordsMode = false;
            } else {
                wordsMode = true;
                binMode = false;
                starredOnly = false;
                topicFilter = null;
            }
            buildChips();
            reload();
            growFromTouch(list);           // the list grows out of the 📖 button
        });
        bar.addView(wordsBtn);
        bar.addView(imgButton(R.drawable.ic_btn_calendar, "Calendar", v -> pickDate()));
        // ↻ — while news is collected, the icon itself becomes the loading animation with the percentage
        FrameLayout refresh = new FrameLayout(this);
        refreshIcon = imgButton(R.drawable.ic_btn_refresh, "Collect news now", v -> startFetch());
        refresh.addView(refreshIcon, new FrameLayout.LayoutParams(-1, -1));
        loader = new LoaderView(this);
        loader.palette(dark);
        loader.setVisibility(View.GONE);
        loader.setOnClickListener(v -> toast(Fetcher.running ? (Fetcher.status.isEmpty() ? "Collecting today's news\u2026" : Fetcher.status)
                : "Waiting for internet \u2014 it starts by itself when you are online"));
        refresh.addView(loader, new FrameLayout.LayoutParams(-1, -1));
        bar.addView(refresh, new LinearLayout.LayoutParams(dp(44), dp(44)));
        if (Fetcher.running || Schedule.waiting(this)) showLoader(Fetcher.progress, !Fetcher.running);
        bar.addView(imgButton(R.drawable.ic_btn_settings, "Settings", v -> showSettings()));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, -2);
        barLp.setMargins(dp(10), dp(8), dp(10), dp(2));
        col.addView(bar, barLp);

        statusView = text(summary(), 12.5f, PRIMARY, false);
        statusView.setBackground(round(SOFT, 14, LINE));
        statusView.setPadding(dp(14), dp(6), dp(14), dp(6));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, -2);
        stLp.setMargins(dp(10), dp(6), dp(10), 0);
        col.addView(statusView, stLp);
        statusView.setVisibility(View.GONE);

        search = new EditText(this);
        search.setHint("🔍  Search saved news…");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(INK);
        search.setHintTextColor(SUB);
        search.setBackground(round(CARD, 22, LINE));
        search.setPadding(dp(16), dp(9), dp(44), dp(9));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(12), dp(10), dp(12), dp(4));
        col.addView(withClear(search, null), slp);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { reload(); }
        });

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(8), dp(4), dp(8), dp(6));
        hs.addView(chips);
        col.addView(hs);
        chipsBox = hs;
        buildChips();

        FrameLayout listBox = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new GradientDrawable());
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(24));
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            Row r = rows.get(pos);
            if (wordsMode || r.news == null) return false;     // hold = select for deleting, on every news page
            binSelecting = true;
            binSel.add(r.news.id);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            showBinBar();
            adapter.notifyDataSetChanged();
            return true;
        });
        list.setOnItemClickListener((p, v, pos, id) -> {
            Row r = rows.get(pos);
            if (binSelecting && r.news != null) {
                // selecting: a tap adds the story to the selection or takes it out
                if (!binSel.remove(r.news.id)) binSel.add(r.news.id);
                if (binSel.isEmpty()) binSelecting = false;
                showBinBar();
                adapter.notifyDataSetChanged();
                return;
            }
            if (r.word != null) {
                openWord(r.word);
            } else if (r.news != null) {
                homeScrollPos = list.getFirstVisiblePosition();
                View top = list.getChildAt(0);
                homeScrollTop = top == null ? 0 : top.getTop();
                showArticle(r.news.id);
            }
        });
        empty = text("", 15, SUB, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(32), dp(32), dp(32), dp(32));
        // the Deleted page's own bar: how many, and one button to delete them all for good (separate from the rest)
        LinearLayout bb = new LinearLayout(this);
        bb.setGravity(Gravity.CENTER_VERTICAL);
        bb.setPadding(dp(14), dp(8), dp(8), dp(8));
        bb.setBackground(round(CARD, 18, 0x55EF4444));
        binCount = text("", 14, SUB, false);
        bb.addView(binCount, new LinearLayout.LayoutParams(0, -2, 1));
        binCancel = text("\u2715", 18, SUB, true);
        binCancel.setPadding(dp(12), dp(6), dp(12), dp(6));
        binCancel.setOnClickListener(v -> endBinSelect());
        bb.addView(binCancel);
        TextView all = text("\uD83D\uDDD1\uFE0F  Delete all forever", 14, 0xFFFFFFFF, true);
        all.setPadding(dp(14), dp(9), dp(14), dp(9));
        all.setBackground(ripple(round(0xFFDC2626, 14, 0xFFDC2626)));
        all.setOnClickListener(v -> {
            if (binSelecting) askDeleteSelected();
            else askEmptyBin();
        });
        binAll = all;
        bb.addView(all);
        LinearLayout.LayoutParams bbl = new LinearLayout.LayoutParams(-1, -2);
        bbl.setMargins(dp(12), dp(6), dp(12), dp(4));
        bb.setVisibility(View.GONE);
        binBar = bb;
        col.addView(bb, bbl);
        listBox.addView(list, new FrameLayout.LayoutParams(-1, -1));
        listBox.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        col.addView(listBox, new LinearLayout.LayoutParams(-1, 0, 1));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        enter(col);
        reload();
        if (homeScrollPos > 0) list.setSelectionFromTop(homeScrollPos, homeScrollTop);
        h.removeCallbacks(ticker);
        h.post(ticker);
    }

    private void buildChips() {
        chips.removeAllViews();
        filterItems.clear();
        addFilter("All", topicFilter == null && !starredOnly && !wordsMode && !binMode, BAR, v -> {
            topicFilter = null;
            starredOnly = false;
            wordsMode = false;
            binMode = false;
            buildChips();
            reload();
        });
        // the menu shows the topics switched on in Settings (also films, business, crime, Kolkata)
        for (String id : Topics.COLLECT) {
            if (!pr.topicOn(id) && !id.equals(topicFilter)) continue;
            addFilter(Topics.emoji(id) + " " + Topics.shortName(id), id.equals(topicFilter) && !starredOnly && !wordsMode && !binMode,
                    Topics.color(id), v -> {
                        topicFilter = id;
                        starredOnly = false;
                        wordsMode = false;
                        binMode = false;
                        buildChips();
                        reload();
                    });
        }
        addFilter("★ Starred", starredOnly && !wordsMode && !binMode, 0xFFD97706, v -> {
            starredOnly = true;
            topicFilter = null;
            wordsMode = false;
            binMode = false;
            buildChips();
            reload();
        });
        addFilter("\uD83D\uDD0E My research", Topics.RESEARCH.equals(topicFilter) && !starredOnly && !wordsMode && !binMode,
                Topics.color(Topics.RESEARCH), v -> {
                    topicFilter = Topics.RESEARCH;
                    starredOnly = false;
                    wordsMode = false;
                    binMode = false;
                    buildChips();
                    reload();
                });
        addFilter("\uD83D\uDCD6 My words", wordsMode, TEAL, v -> {
            wordsMode = true;
            binMode = false;
            starredOnly = false;
            topicFilter = null;
            buildChips();
            reload();
        });
        addFilter("\uD83D\uDDD1\uFE0F Deleted", binMode, 0xFF64748B, v -> {
            binMode = true;
            wordsMode = false;
            starredOnly = false;
            topicFilter = null;
            buildChips();
            reload();
        });
        if (!wordsMode && !binMode) {
            // 📰 the newspaper itself, as pages that turn
            chips.addView(chip("\uD83D\uDCF0 Read as newspaper", false, BAR, v -> readAsNewspaper()));
        }
            // above the list only a small tag shows what is being shown ("🚀 Space ✕"); the rest is in the ☰ menu
        for (Object[] f : filterItems) {
            if (!(Boolean) f[1] || "All".equals(f[0])) continue;
            chips.addView(chip(f[0] + "   \u2715", true, (Integer) f[2], v -> {
                topicFilter = null;
                starredOnly = false;
                wordsMode = false;
                binMode = false;
                buildChips();
                reload();
            }));
        }
        if (wordsMode) {
            // bigger / smaller meanings, right beside "My words"
            View zb = wordZoomBar(() -> adapter.notifyDataSetChanged());
            LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(-2, -2);
            zlp.setMargins(dp(2), 0, dp(8), 0);
            zlp.gravity = Gravity.CENTER_VERTICAL;
            chips.addView(zb, zlp);
        }
        if (chipsBox != null) chipsBox.setVisibility(chips.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        if (wordsBtn != null) wordsBtn.setBackground(wordsMode ? round((TEAL & 0x00FFFFFF) | 0x40000000, 14, TEAL) : new RippleDrawable(ColorStateList.valueOf(0x33808080), null, null));
    }

    // ================================================================== 🔎 research a topic

    private EditText researchBox;
    private static volatile boolean researching;

    /**
     * Write (or say) any news topic, headline or question: the app finds the newspapers' reports, joins them into one
     * story with real photos, and saves it under 🔎 My research.
     */
    private void showResearch() {
        screen = 4;
        beginScreen();
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(8), dp(16), dp(32));
        sv.addView(col);
        col.addView(backRow(this::showHome));
        TextView h = text("\uD83D\uDD0E  Research", 26, INK, true);
        h.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        col.addView(h);
        TextView ex = small("Write a news topic, a headline or a question, or tap \uD83C\uDFA4, say it and tap again. The app reads several "
                + "newspapers' reports, joins them into one complete story with the articles' real photos, and saves it "
                + "under \uD83D\uDD0E My research (it also syncs to the PC).");
        ex.setPadding(dp(2), dp(4), 0, dp(12));
        col.addView(ex);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 22, LINE));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        researchBox = edit("", "e.g. Chandrayaan-3 landing, Gaganyaan crew module test, Kolkata bridge collapse", false);
        researchBox.setSingleLine(false);
        researchBox.setMinLines(3);
        researchBox.setGravity(Gravity.TOP | Gravity.START);
        researchBox.setTextSize(17);
        researchBox.setPadding(researchBox.getPaddingLeft(), researchBox.getPaddingTop(), dp(44), researchBox.getPaddingBottom());
        card.addView(withClear(researchBox, null));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Button mic = button("\uD83C\uDFA4 Speak", false);
        mic.setOnClickListener(v -> voiceType(mic));
        Button go = button("\uD83D\uDD0E Research", true);
        row.addView(mic, weighted(0));
        row.addView(go, weighted(10));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.setMargins(0, dp(10), 0, 0);
        card.addView(row, rl);
        TextView status = text("", 14, PRIMARY, false);
        status.setPadding(dp(4), dp(12), dp(4), 0);
        card.addView(status);
        col.addView(card);

        go.setOnClickListener(v -> {
            String q = researchBox.getText().toString().trim();
            if (q.length() < 3) {
                toast("Write (or say) what to research");
                return;
            }
            if (researching) {
                toast("Already researching \u2014 please wait");
                return;
            }
            if (!online()) {
                status.setText("No internet. Connect and try again.");
                return;
            }
            researching = true;
            go.setEnabled(false);
            go.setAlpha(0.6f);
            status.setText("\u23F3 Starting\u2026");
            new Thread(() -> {
                String err = null;
                long id = 0;
                try {
                    id = Fetcher.research(getApplicationContext(), q, s -> runOnUiThread(() -> status.setText("\u23F3 " + s)));
                } catch (IOException | RuntimeException e) {
                    err = e.getMessage() == null ? "Research failed. Try again." : e.getMessage();
                }
                researching = false;
                String e2 = err;
                long id2 = id;
                runOnUiThread(() -> {
                    go.setEnabled(true);
                    go.setAlpha(1f);
                    if (e2 != null) {
                        status.setText("\u26A0\uFE0F " + e2);
                        return;
                    }
                    changed();
                    if (screen == 4) showArticle(id2);       // open the finished story
                    else toast("Research ready: see \uD83D\uDD0E My research");
                });
            }, "research").start();
        });

        // earlier research
        List<Db.News> old = db.list(Topics.RESEARCH, null, false, 8);
        if (!old.isEmpty()) {
            TextView eh = text("Earlier research", 15, TEAL, true);
            eh.setPadding(dp(4), dp(22), 0, dp(6));
            col.addView(eh);
            for (Db.News n : old) {
                LinearLayout c = new LinearLayout(this);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setBackground(ripple(round(CARD, 18, LINE)));
                c.setPadding(dp(14), dp(10), dp(14), dp(10));
                c.addView(text(n.title, 15, INK, true));
                TextView m = text(n.checked.replace("\uD83D\uDD0E Research: ", "\u201C") + "\u201D \u2022 " + Db.prettyDay(n.day), 12, SUB, false);
                m.setPadding(0, dp(3), 0, 0);
                c.addView(m);
                long id = n.id;
                c.setOnClickListener(v -> showArticle(id));
                press(c);
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
                cl.setMargins(0, dp(5), 0, dp(5));
                col.addView(c, cl);
            }
        }
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        enter(sv);
    }

    /** Android's voice typing (Google), in Indian English. */
    // ---- the app's own voice typing (no Google pop-up): the 🎤 button pulses while it listens

    private Voice voice;
    private Button micBtn;
    private android.animation.ObjectAnimator micPulse;

    private void voiceType(Button mic) {
        micBtn = mic;
        if (voice != null && voice.running()) {
            voice.stop();                          // tapped again: stop now
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
            return;
        }
        String before = researchBox == null ? "" : researchBox.getText().toString().trim();
        voice = new Voice(this, new Voice.Listener() {
            @Override
            public void partial(String text) {
                if (researchBox != null) researchBox.setText(before.isEmpty() ? text : before + " " + text);
            }

            @Override
            public void writing() {
                micState(2);
            }

            @Override
            public void done(String text) {
                micState(0);
                if (text == null || text.trim().isEmpty()) {
                    toast("I didn't hear anything. Tap \uD83C\uDFA4 and speak.");
                    if (researchBox != null) researchBox.setText(before);
                    return;
                }
                if (researchBox != null) {
                    researchBox.setText(before.isEmpty() ? text.trim() : before + " " + text.trim());
                    researchBox.setSelection(researchBox.getText().length());
                }
            }

            @Override
            public void failed(String why) {
                micState(0);
                toast(why);
            }

            @Override
            public void again(String why) {
                toast(why);
                micState(1);
            }
        });
        micState(1);
        voice.start();
    }

    /** 0 = ready, 1 = listening (red, pulsing), 2 = writing what you said. */
    private void micState(int s) {
        if (micBtn == null) return;
        if (micPulse != null) {
            micPulse.cancel();
            micPulse = null;
        }
        micBtn.setScaleX(1f);
        micBtn.setScaleY(1f);
        micBtn.setEnabled(s != 2);
        if (s == 1) {
            micBtn.setText("\uD83D\uDD34 Listening\u2026 tap to write");
            micBtn.setTextColor(0xFFFFFFFF);
            micBtn.setBackground(round(0xD9EF4444, 12, 0));
            micPulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(micBtn,
                    android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.05f),
                    android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.05f));
            micPulse.setDuration(Motion.ms(650));
            micPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            micPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            micPulse.start();
        } else if (s == 2) {
            micBtn.setText("\u23F3 Writing what you said\u2026");
        } else {
            micBtn.setText("\uD83C\uDFA4 Speak");
            micBtn.setTextColor(PRIMARY);
            micBtn.setBackground(ripple(round(CARD, 12, BTN_LINE)));
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 2) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                if (micBtn != null) voiceType(micBtn);
            } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                // "Don't allow" was chosen for good: open this app's settings so the microphone can be turned on
                toast("Turn on Microphone in Permissions, then come back and tap \uD83C\uDFA4");
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException ignored) {
                }
            } else {
                toast("Allow the microphone to use voice typing");
            }
        }
    }

    /** A ✕ inside the box clears everything typed or spoken (it shows only when there is text). */
    private View withClear(EditText e, Runnable afterClear) {
        FrameLayout f = new FrameLayout(this);
        if (e.getParent() instanceof ViewGroup) ((ViewGroup) e.getParent()).removeView(e);
        f.addView(e, new FrameLayout.LayoutParams(-1, -2));
        TextView x = text("\u2715", 15, SUB, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(ripple(round(CARD, 16, LINE)));
        x.setContentDescription("Clear");
        FrameLayout.LayoutParams xl = new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.END | (e.getMinLines() > 1 ? Gravity.TOP : Gravity.CENTER_VERTICAL));
        xl.setMargins(0, e.getMinLines() > 1 ? dp(8) : 0, dp(6), 0);
        x.setClickable(true);
        x.setElevation(dp(2));
        f.addView(x, xl);
        x.setVisibility(e.getText().length() > 0 ? View.VISIBLE : View.GONE);
        // clear the moment it is touched
        x.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                e.getText().clear();
                e.setText("");
                e.requestFocus();
                if (afterClear != null) afterClear.run();
                v.setVisibility(View.GONE);
            }
            return true;
        });
        x.setOnClickListener(v -> {
            e.getText().clear();
            e.setText("");
            e.requestFocus();
            if (afterClear != null) afterClear.run();
            v.animate().cancel();
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setVisibility(View.GONE);
        });
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                boolean show = s.length() > 0;
                if (show == (x.getVisibility() == View.VISIBLE)) return;
                x.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show) {
                    x.setScaleX(0.3f);
                    x.setScaleY(0.3f);
                    x.animate().scaleX(1f).scaleY(1f).setDuration(Motion.ms(180))
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
                }
            }
        });
        return f;
    }

    // ================================================================== ☰ menu (topics and filters)

    /** {label, selected, colour, action} for each filter; shown in the ☰ menu. */
    private final List<Object[]> filterItems = new ArrayList<>();
    private View chipsBox, wordsBtn, menuBtn;
    private FrameLayout drawer;

    private void addFilter(String label, boolean selected, int color, View.OnClickListener l) {
        filterItems.add(new Object[]{label, selected, color, l});
    }

    /** The ☰ menu: a glass panel that slides in from the left over a soft shade. */
    private boolean drawerSpinning;

    /** First the three lines turn a quarter, then the menu grows out of the ☰. */
    private void openDrawer() {
        if (drawer != null || drawerSpinning) return;
        if (menuBtn == null) {
            openDrawerNow();
            return;
        }
        drawerSpinning = true;
        menuBtn.animate().rotation(90f).setDuration(Motion.ms(260))
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
                .withEndAction(() -> {
                    drawerSpinning = false;
                    openDrawerNow();
                }).start();
    }

    private void openDrawerNow() {
        if (drawer != null) return;
        hideKeyboard();
        buildChips();
        // The menu is a full-screen page that grows out of the ☰ itself (like an iPhone app opening from its icon)
        // and shrinks back into it when it closes.
        drawer = new FrameLayout(this);
        View shade = new View(this);          // kept as child 0 (nothing to see: the page covers the screen)
        drawer.addView(shade, new FrameLayout.LayoutParams(0, 0));

        ScrollView panel = new ScrollView(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, GRAD);
        panel.setBackground(g);
        panel.setClipToOutline(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(10), dp(20), dp(28));
        panel.addView(col);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mt = text("Menu", 26, INK, true);
        mt.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        top.addView(mt, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = iconButton("\u2715", v -> closeDrawer());
        top.addView(x);
        col.addView(top);
        View gap = new View(this);
        col.addView(gap, new LinearLayout.LayoutParams(1, dp(10)));
        TextView rs = text("\uD83D\uDD0E  Research a topic", 16, 0xFFFFFFFF, true);
        rs.setPadding(dp(16), dp(14), dp(16), dp(14));
        rs.setBackground(ripple(round(BAR, 18, 0)));
        rs.setOnClickListener(v -> v.animate().scaleX(1.07f).scaleY(1.07f).setDuration(Motion.ms(170)).withEndAction(() -> {
            closeDrawer();
            showResearch();
        }).start());
        press(rs);
        LinearLayout.LayoutParams rsl = new LinearLayout.LayoutParams(-1, -2);
        rsl.setMargins(0, dp(4), 0, dp(14));
        col.addView(rs, rsl);
        TextView head = text("Show", 21, INK, true);
        head.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        head.setPadding(dp(6), 0, 0, dp(10));
        col.addView(head);
        for (Object[] f : filterItems) {
            boolean on = (Boolean) f[1];
            int color = (Integer) f[2];
            TextView row = text((String) f[0], 16, on ? 0xFFFFFFFF : INK, on);
            row.setPadding(dp(16), dp(12), dp(16), dp(12));
            row.setBackground(ripple(round(on ? ((color & 0x00FFFFFF) | 0xE6000000) : CARD, 16, on ? 0 : LINE)));
            View.OnClickListener l = (View.OnClickListener) f[3];
            row.setOnClickListener(v -> {
                // the chosen item blooms, the menu slides away, then the list springs to the front
                v.setOnClickListener(null);
                v.animate().scaleX(1.07f).scaleY(1.07f).setDuration(Motion.ms(170))
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .withEndAction(() -> {
                            closeDrawer();
                            l.onClick(v);
                            springIn(list);
                        }).start();
            });
            press(row);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, dp(4), 0, dp(4));
            col.addView(row, rlp);
        }
        // backup: PDF (by dates) and text file
        TextView bh = text("Backup", 21, INK, true);
        bh.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        bh.setPadding(dp(6), dp(18), 0, dp(10));
        col.addView(bh);
        Object[][] backup = {
                {"\uD83D\uDCC4  Export as PDF\u2026", (Runnable) this::askPdf},
                {"\uD83D\uDCDD  Export as a text file", (Runnable) this::exportTextFile}};
        for (Object[] b : backup) {
            TextView row = text((String) b[0], 16, INK, false);
            row.setPadding(dp(16), dp(12), dp(16), dp(12));
            row.setBackground(ripple(round(CARD, 16, LINE)));
            Runnable act = (Runnable) b[1];
            row.setOnClickListener(v -> {
                v.setOnClickListener(null);
                v.animate().scaleX(1.07f).scaleY(1.07f).setDuration(Motion.ms(170))
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .withEndAction(() -> {
                            closeDrawer();
                            act.run();
                        }).start();
            });
            press(row);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, dp(4), 0, dp(4));
            col.addView(row, rlp);
        }
        drawer.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        // pours out of the ☰ (the macOS Genie effect)
        float[] c = iconCentre();
        Genie.open(root, drawer, c[0], c[1], null);
    }

    /** Where the ☰ is, inside the screen area the menu covers. */
    private float[] iconCentre() {
        if (menuBtn == null || !menuBtn.isAttachedToWindow()) return new float[]{dp(30), dp(30)};
        int[] b = new int[2], r = new int[2];
        menuBtn.getLocationInWindow(b);
        root.getLocationInWindow(r);
        return new float[]{b[0] - r[0] + menuBtn.getWidth() / 2f, b[1] - r[1] + menuBtn.getHeight() / 2f};
    }

    private void closeDrawer() {
        if (drawer == null) return;
        FrameLayout d = drawer;
        drawer = null;
        float[] c = iconCentre();
        d.bringToFront();
        Genie.close(root, d, c[0], c[1], () -> {          // pours back into the ☰
            root.removeView(d);
            // then the three lines turn back
            if (menuBtn != null) menuBtn.animate().rotation(0f).setDuration(Motion.ms(240))
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        });
    }

    private void reload() {
        if (list == null) return;
        if (binBar != null) binBar.setVisibility(View.GONE);
        String page = binMode + "|" + topicFilter + "|" + starredOnly + "|" + wordsMode;
        if (!page.equals(selPage) || wordsMode) {         // another page: the selection is gone
            selPage = page;
            binSel.clear();
            binSelecting = false;
        }
        if (binMode) {
            rows.clear();
            java.util.Set<Long> there = new java.util.HashSet<>();
            for (Db.News n : db.deleted()) {
                rows.add(new Row(null, 0, n));
                there.add(n.id);
            }
            binSel.retainAll(there);
            if (binSel.isEmpty()) binSelecting = false;
            showBinBar();
            adapter.notifyDataSetChanged();
            empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
            empty.setText("Nothing deleted.\n\nNews you delete comes here, so you can restore it if you deleted it by mistake.");
            return;
        }
        String q = search == null ? "" : search.getText().toString();
        if (search != null) search.setHint(wordsMode ? "\uD83D\uDD0D  Search your words\u2026" : "\uD83D\uDD0D  Search saved news\u2026");
        rows.clear();
        if (wordsMode) {
            for (Db.Word w : db.allWords(q)) rows.add(new Row(w));
            adapter.notifyDataSetChanged();
            empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
            if (!q.trim().isEmpty()) empty.setText("No saved word matches \u201C" + q.trim() + "\u201D.");
            else empty.setText("No words saved yet.\n\nOpen a news story, long-press a word you don't know and tap "
                    + "\u201CSave word\u201D. Write its Bengali meaning and it is saved here, attached to that story.");
            return;
        }
        List<Db.News> all = db.list(topicFilter, q, starredOnly, 3000);
        // a topic switched off keeps its stories, hidden until it is switched on again (starred ones still show)
        if (!starredOnly) {
            List<String> collect = java.util.Arrays.asList(Topics.COLLECT);
            List<Db.News> shown = new ArrayList<>();
            for (Db.News n : all) if (!collect.contains(n.topic) || pr.topicOn(n.topic)) shown.add(n);
            all = shown;
        }
        String day = null;
        int headerAt = -1;
        int count = 0;
        for (Db.News n : all) {
            if (!n.day.equals(day)) {
                if (headerAt >= 0) rows.set(headerAt, new Row(day, count, null));
                day = n.day;
                count = 0;
                headerAt = rows.size();
                rows.add(new Row(day, 0, null));
            }
            rows.add(new Row(null, 0, n));
            count++;
        }
        if (headerAt >= 0) rows.set(headerAt, new Row(day, count, null));
        java.util.Set<Long> there = new java.util.HashSet<>();
        for (Db.News n : all) there.add(n.id);
        binSel.retainAll(there);
        if (binSel.isEmpty()) binSelecting = false;
        showBinBar();
        adapter.notifyDataSetChanged();
        if (rows.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            if (!q.trim().isEmpty()) empty.setText("Nothing found for “" + q.trim() + "”.");
            else if (starredOnly) empty.setText("No starred news yet.\nOpen a news item and tap ☆ Star to keep it here.");
            else if (topicFilter != null) empty.setText("No " + Topics.name(topicFilter) + " saved yet.\n\nSwitch it on in Settings, then tap \u21BB.");
            else empty.setText("No newspaper saved yet.\n\nTap ↻ at the top to collect today's newspapers.\nAfter that it happens by itself every day.");
        } else {
            empty.setVisibility(View.GONE);
        }
    }

    private final class RowAdapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int i) {
            Row r = rows.get(i);
            return r.word != null ? 2 : r.news == null ? 0 : 1;
        }
        @Override public boolean isEnabled(int i) { return rows.get(i).header == null; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Row r = rows.get(i);
            if (r.word != null) {
                WordCard wc;
                if (v != null && v.getTag() instanceof WordCard) wc = (WordCard) v.getTag();
                else {
                    wc = new WordCard();
                    v = wc.build();
                }
                wc.bind(r.word);
                return v;
            }
            if (r.news == null) {
                TextView tv = v instanceof TextView ? (TextView) v : text("", 14, INK, true);
                tv.setPadding(dp(16), dp(16), dp(16), dp(6));
                tv.setText(dayLabel(r.header) + "  •  " + r.count + (r.count == 1 ? " news" : " news"));
                return tv;
            }
            Card c;
            if (v != null && v.getTag() instanceof Card) c = (Card) v.getTag();
            else {
                c = new Card();
                v = c.build();
            }
            c.bind(r.news);
            return v;
        }
    }

    private final class Card {
        LinearLayout cardBox;
        TextView tag, meta, title, preview;

        View build() {
            FrameLayout outer = new FrameLayout(MainActivity.this);
            outer.setPadding(dp(12), dp(4), dp(12), dp(4));
            LinearLayout box = new LinearLayout(MainActivity.this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(14), dp(12), dp(14), dp(12));
            cardBox = box;
            box.setBackground(round(CARD, 14, LINE));
            LinearLayout top = new LinearLayout(MainActivity.this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            tag = text("", 11.5f, 0xFFFFFFFF, true);
            tag.setPadding(dp(8), dp(2), dp(8), dp(2));
            meta = text("", 12, SUB, false);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            meta.setPadding(dp(8), 0, 0, 0);
            top.addView(tag);
            top.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));
            title = text("", 16, INK, true);
            title.setPadding(0, dp(7), 0, 0);
            title.setLineSpacing(0, 1.1f);
            preview = text("", 13.5f, SUB2, false);
            preview.setMaxLines(2);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            preview.setPadding(0, dp(5), 0, 0);
            box.addView(top);
            box.addView(title);
            box.addView(preview);
            outer.addView(box);
            outer.setTag(this);
            return outer;
        }

        void bind(Db.News n) {
            // selected on the Deleted page: a red outline and a tick
            boolean sel = binSelecting && binSel.contains(n.id);
            cardBox.setBackground(sel ? round(0x33DC2626, 14, 0xFFDC2626) : round(CARD, 14, LINE));
            tag.setText((sel ? "\u2714 " : "") + Topics.emoji(n.topic) + " " + Topics.shortName(n.topic));
            tag.setBackground(round(Topics.color(n.topic), 10, 0));
            String where = Topics.isPaper(n.topic) && !n.checked.isEmpty() ? n.checked.split(" \u2022 ")[0] : n.source;
            meta.setText((n.star ? "★ " : "") + where + " • " + time(n.time));
            title.setText(n.title);
            List<String> ps = n.pointList();
            if (ps.isEmpty()) preview.setVisibility(View.GONE);
            else {
                preview.setVisibility(View.VISIBLE);
                preview.setText(ps.get(0));
            }
        }
    }

    private final class WordCard {
        TextView word, meaning, from;

        View build() {
            FrameLayout outer = new FrameLayout(MainActivity.this);
            outer.setPadding(dp(12), dp(4), dp(12), dp(4));
            LinearLayout box = new LinearLayout(MainActivity.this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(16), dp(12), dp(16), dp(12));
            box.setBackground(round(CARD, 14, LINE));
            word = text("", 18, TEAL, true);
            meaning = text("", 17, INK, false);
            meaning.setPadding(0, dp(3), 0, 0);
            from = text("", 12, SUB, false);
            from.setMaxLines(1);
            from.setEllipsize(TextUtils.TruncateAt.END);
            from.setPadding(0, dp(6), 0, 0);
            box.addView(word);
            box.addView(meaning);
            box.addView(from);
            outer.addView(box);
            outer.setTag(this);
            return outer;
        }

        void bind(Db.Word w) {
            float z = pr.wordZoom();
            word.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18 * z);
            meaning.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17 * z);
            word.setText(w.word);
            meaning.setText(w.meaning.isEmpty() ? (w.best == Meanings.PENDING ? "\u23F3 Finding the Bengali meaning\u2026"
                    : "(no meaning yet \u2014 tap to add)") : meaningText(w));
            meaning.setLineSpacing(0, 1.2f);
            from.setText(w.title.isEmpty() ? "" : "\uD83D\uDCF0 " + w.title);
        }
    }

    /** From the word notebook: open the story the word belongs to (or edit the word if that story is gone). */
    private void openWord(Db.Word w) {
        if (db.one(w.newsId) != null) {
            homeScrollPos = list.getFirstVisiblePosition();
            View top = list.getChildAt(0);
            homeScrollTop = top == null ? 0 : top.getTop();
            showArticle(w.newsId);
        } else {
            wordDialog(null, w, this::reload);
        }
    }

    // ================================================================== ⏰ glass time picker

    interface TimeChosen {
        void chosen(int hour24, int minute);
    }

    /** A glass clock: big serif time, a glass dial (hours, then minutes), AM / PM pills. Grows from where you tapped. */
    private void glassTime(int hour24, int minute, TimeChosen done) {
        int[] h12 = {hour24 % 12 == 0 ? 12 : hour24 % 12};
        int[] mm = {minute};
        boolean[] pm = {hour24 >= 12};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        // the big time on a glass strip
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER);
        head.setBackground(round(CARD, 20, LINE));
        head.setPadding(dp(12), dp(10), dp(12), dp(10));
        TextView hv = text("", 48, INK, true), colon = text(":", 48, SUB, true), mv = text("", 48, INK, true);
        for (TextView x : new TextView[]{hv, colon, mv}) x.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        LinearLayout ampm = new LinearLayout(this);
        ampm.setOrientation(LinearLayout.VERTICAL);
        ampm.setPadding(dp(14), 0, 0, 0);
        TextView am = text("AM", 15, INK, true), pmv = text("PM", 15, INK, true);
        for (TextView x : new TextView[]{am, pmv}) {
            x.setGravity(Gravity.CENTER);
            x.setPadding(dp(12), dp(5), dp(12), dp(5));
            press(x);
        }
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-2, -2);
        pl.setMargins(0, dp(3), 0, dp(3));
        ampm.addView(am, pl);
        ampm.addView(pmv, pl);
        head.addView(hv);
        head.addView(colon);
        head.addView(mv);
        head.addView(ampm);
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));

        DialView dial = new DialView(this);
        dial.accent = (PRIMARY & 0x00FFFFFF) | (dark ? 0xFF000000 : 0xF2000000);
        if (dark) dial.accent = 0xFF6E86E8;
        dial.ink = INK;
        dial.face = dark ? 0x1FFFFFFF : 0x8CFFFFFF;
        dial.faceEdge = dark ? 0x33FFFFFF : 0xE6FFFFFF;
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.setMargins(0, dp(14), 0, dp(4));
        box.addView(dial, dl);
        TextView tip = small("Tap or drag an hour, then the minutes.");
        tip.setGravity(Gravity.CENTER);
        box.addView(tip);

        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            hv.setText(String.valueOf(h12[0]));
            mv.setText(String.format(Locale.ROOT, "%02d", mm[0]));
            hv.setTextColor(dial.minutes ? SUB : PRIMARY);
            mv.setTextColor(dial.minutes ? PRIMARY : SUB);
            am.setTextColor(pm[0] ? INK : 0xFFFFFFFF);
            pmv.setTextColor(pm[0] ? 0xFFFFFFFF : INK);
            am.setBackground(round(pm[0] ? CARD : BAR, 14, pm[0] ? LINE : 0));
            pmv.setBackground(round(pm[0] ? BAR : CARD, 14, pm[0] ? 0 : LINE));
        };
        dial.set(false, h12[0]);
        dial.listener = (val, finished) -> {
            if (dial.minutes) {
                mm[0] = val;
            } else {
                h12[0] = val;
                if (finished) h.postDelayed(() -> {          // hour chosen: on to the minutes
                    dial.set(true, mm[0]);
                    draw[0].run();
                }, 260);
            }
            draw[0].run();
        };
        hv.setOnClickListener(v -> { dial.set(false, h12[0]); draw[0].run(); });
        mv.setOnClickListener(v -> { dial.set(true, mm[0]); draw[0].run(); });
        am.setOnClickListener(v -> { pm[0] = false; draw[0].run(); });
        pmv.setOnClickListener(v -> { pm[0] = true; draw[0].run(); });
        draw[0].run();

        new GlassBuilder().setTitle("Collect news at")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", (d, w) -> done.chosen((h12[0] % 12) + (pm[0] ? 12 : 0), mm[0]))
                .show();
    }

    // ================================================================== 📅 calendar

    private void pickDate() {
        showCalendar();
    }

    /** A real calendar: months with ‹ ›, tap the month to pick any year. Days with saved news have a coloured dot. */
    private void showCalendar() {
        java.util.Map<String, Integer> saved = new java.util.HashMap<>();
        for (String[] d : db.days()) saved.put(d[0], Integer.parseInt(d[1]));
        java.util.Calendar now = java.util.Calendar.getInstance();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.DAY_OF_MONTH, 1);
        boolean[] yearMode = {false};
        String today = Db.today();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(4));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView prev = text("\u2039", 28, PRIMARY, true);
        TextView next = text("\u203A", 28, PRIMARY, true);
        TextView title = text("", 18, INK, true);
        title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        for (TextView t : new TextView[]{prev, next}) {
            t.setGravity(Gravity.CENTER);
            t.setBackground(ripple(round(CARD, 20, LINE)));
            press(t);
        }
        head.addView(prev, new LinearLayout.LayoutParams(dp(44), dp(44)));
        head.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
        head.addView(next, new LinearLayout.LayoutParams(dp(44), dp(44)));
        box.addView(head);
        TextView hint = small("Tap the month to choose a year. \u25CF = news saved that day.");
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, dp(6));
        box.addView(hint);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        box.addView(grid);
        DialogInterface[] dlg = new DialogInterface[1];
        Runnable[] draw = new Runnable[1];

        draw[0] = () -> {
            grid.removeAllViews();
            if (yearMode[0]) {
                title.setText("Choose a year");
                int y0 = now.get(java.util.Calendar.YEAR);
                LinearLayout row = null;
                for (int k = 0; k < 24; k++) {
                    int y = y0 - k;
                    if (k % 4 == 0) {
                        row = new LinearLayout(this);
                        grid.addView(row);
                    }
                    boolean on = y == cal.get(java.util.Calendar.YEAR);
                    TextView c = text(String.valueOf(y), 15, on ? 0xFFFFFFFF : INK, on);
                    c.setGravity(Gravity.CENTER);
                    c.setBackground(ripple(round(on ? BAR : CARD, 14, on ? 0 : LINE)));
                    c.setOnClickListener(v -> {
                        cal.set(java.util.Calendar.YEAR, y);
                        if (cal.after(now)) cal.set(java.util.Calendar.MONTH, now.get(java.util.Calendar.MONTH));
                        yearMode[0] = false;
                        draw[0].run();
                    });
                    press(c);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1);
                    lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                    row.addView(c, lp);
                }
                return;
            }
            title.setText(new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(cal.getTime()) + "  \u25BE");
            LinearLayout wk = new LinearLayout(this);
            for (String d : new String[]{"S", "M", "T", "W", "T", "F", "S"}) {
                TextView t = text(d, 12.5f, SUB, true);
                t.setGravity(Gravity.CENTER);
                wk.addView(t, new LinearLayout.LayoutParams(0, dp(26), 1));
            }
            grid.addView(wk);
            java.util.Calendar c = (java.util.Calendar) cal.clone();
            int first = c.get(java.util.Calendar.DAY_OF_WEEK) - 1;          // Sunday first
            int days = c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            int cell = 0;
            for (int r = 0; r < 6; r++) {
                LinearLayout row = new LinearLayout(this);
                for (int k = 0; k < 7; k++, cell++) {
                    int dayNo = cell - first + 1;
                    TextView t;
                    if (dayNo < 1 || dayNo > days) {
                        t = text("", 15, INK, false);
                    } else {
                        c.set(java.util.Calendar.DAY_OF_MONTH, dayNo);
                        String day = f.format(c.getTime());
                        boolean has = saved.containsKey(day);
                        boolean future = day.compareTo(today) > 0;
                        t = text(String.valueOf(dayNo), 15, has ? 0xFFFFFFFF : INK, has || day.equals(today));
                        if (has) t.setBackground(round((TEAL & 0x00FFFFFF) | 0xD9000000, 20, 0));
                        else if (day.equals(today)) t.setBackground(round(0, 20, PRIMARY));
                        if (future) {
                            t.setAlpha(0.3f);
                        } else {
                            t.setOnClickListener(v -> {
                                if (dlg[0] != null) dlg[0].dismiss();
                                h.postDelayed(() -> openDay(day, has), 200);
                            });
                            press(t);
                        }
                    }
                    t.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
                    lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                    row.addView(t, lp);
                }
                grid.addView(row);
                if (cell - first + 1 > days) break;
            }
            java.util.Calendar nm = (java.util.Calendar) cal.clone();
            nm.add(java.util.Calendar.MONTH, 1);
            next.setAlpha(nm.after(now) ? 0.3f : 1f);
        };
        prev.setOnClickListener(v -> {
            if (yearMode[0]) return;
            cal.add(java.util.Calendar.MONTH, -1);
            draw[0].run();
        });
        next.setOnClickListener(v -> {
            if (yearMode[0]) return;
            java.util.Calendar nm = (java.util.Calendar) cal.clone();
            nm.add(java.util.Calendar.MONTH, 1);
            if (nm.after(now)) return;
            cal.add(java.util.Calendar.MONTH, 1);
            draw[0].run();
        });
        title.setOnClickListener(v -> {
            yearMode[0] = !yearMode[0];
            draw[0].run();
        });
        draw[0].run();
        dlg[0] = new GlassBuilder().setView(box).setNegativeButton("Close", null).show();
    }

    /** A day with saved news: show it. A day without: offer to find that day's news. */
    private void openDay(String day, boolean has) {
        if (has) {
            if (screen != 0) goingBack = true; else instant = true;
            showHome();
            topicFilter = null;
            starredOnly = false;
            wordsMode = false;
            binMode = false;
            search.setText("");
            buildChips();
            reload();
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).news == null && day.equals(rows.get(i).header)) {
                    list.setSelection(i);
                    return;
                }
            }
            return;
        }
        new GlassBuilder()
                .setTitle(Db.prettyDay(day))
                .setMessage("No newspaper is saved for this day.\n\nThe app brings in each day's newspapers on that day, "
                        + "so a day before the app was installed (or a day the phone was off the internet) stays empty.")
                .setPositiveButton("OK", null)
                .show();
    }

    private String finderDay = "";

    /** The news of a past date: headlines with tick boxes; only the ticked ones are read and saved. */
    private void showDayFinder(String day) {
        screen = 5;
        finderDay = day;
        beginScreen();
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(8), dp(16), dp(32));
        sv.addView(col);
        col.addView(backRow(this::leaveDayFinder));
        TextView h1 = text("\uD83D\uDCC5  " + Db.prettyDay(day), 24, INK, true);
        h1.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        col.addView(h1);
        TextView status = text("\u23F3 Starting\u2026", 14, PRIMARY, false);
        status.setPadding(dp(2), dp(8), 0, dp(8));
        col.addView(status);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        col.addView(box);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        enter(sv);

        new Thread(() -> {
            List<Fetcher.DayFound> found;
            String err = null;
            try {
                found = Fetcher.findDay(getApplicationContext(), day, m -> runOnUiThread(() -> {
                    if (screen == 5 && day.equals(finderDay)) status.setText("\u23F3 " + m);
                }));
            } catch (IOException | RuntimeException e) {
                found = new ArrayList<>();
                err = e.getMessage();
            }
            List<Fetcher.DayFound> f2 = found;
            String e2 = err;
            runOnUiThread(() -> {
                if (screen != 5 || !day.equals(finderDay)) return;
                if (e2 != null) {
                    status.setText("\u26A0\uFE0F " + e2);
                    return;
                }
                if (f2.isEmpty()) {
                    status.setText("No confirmed news was found for this date in your topics.");
                    return;
                }
                status.setText(f2.size() + " news found. Untick what you don't want, then save. Nothing is saved until you tap Save.");
                List<android.widget.CheckBox> boxes = new ArrayList<>();
                String topic = "";
                for (Fetcher.DayFound x : f2) {
                    if (!x.topic.equals(topic)) {
                        topic = x.topic;
                        TextView th = text(Topics.emoji(topic) + "  " + Topics.name(topic), 14, Topics.color(topic), true);
                        th.setPadding(dp(4), dp(14), 0, dp(4));
                        box.addView(th);
                    }
                    android.widget.CheckBox cb = new android.widget.CheckBox(this);
                    cb.setChecked(true);
                    cb.setText(x.title + "\n" + x.source);
                    cb.setTextColor(INK);
                    cb.setTextSize(14.5f);
                    cb.setButtonTintList(ColorStateList.valueOf(PRIMARY));
                    cb.setBackground(round(CARD, 16, LINE));
                    cb.setPadding(dp(6), dp(10), dp(12), dp(10));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.setMargins(0, dp(4), 0, dp(4));
                    box.addView(cb, lp);
                    boxes.add(cb);
                }
                LinearLayout row = new LinearLayout(this);
                Button no = button("Don't save", false);
                Button yes = button("\uD83D\uDCBE Save selected", true);
                row.addView(no, weighted(0));
                row.addView(yes, weighted(10));
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.setMargins(0, dp(16), 0, 0);
                box.addView(row, rl);
                no.setOnClickListener(v -> leaveDayFinder());
                yes.setOnClickListener(v -> {
                    List<Integer> picked = new ArrayList<>();
                    for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isChecked()) picked.add(i);
                    if (picked.isEmpty()) {
                        toast("Tick at least one news, or tap Don't save");
                        return;
                    }
                    yes.setEnabled(false);
                    no.setEnabled(false);
                    yes.setAlpha(0.6f);
                    status.setText("\u23F3 Saving\u2026");
                    sv.smoothScrollTo(0, 0);
                    new Thread(() -> {
                        int n = Fetcher.saveDay(getApplicationContext(), day, picked,
                                m -> runOnUiThread(() -> status.setText("\u23F3 " + m)));
                        runOnUiThread(() -> {
                            changed();
                            toast(n == 0 ? "Those articles could not be read, so nothing was saved"
                                    : "Saved " + n + " news for " + Db.prettyDay(day));
                            finderDay = "";
                            if (n > 0) openDay(day, true);
                            else showHome();
                        });
                    }, "saveday").start();
                });
            });
        }, "findday").start();
    }

    /** Leave without saving: the headlines found are simply forgotten. */
    private void leaveDayFinder() {
        goingBack = true;
        finderDay = "";
        showHome();
    }

    // ================================================================== one news item

    private void showArticle(long id) {
        Db.News n = db.anyOne(id);
        if (n == null || n.del == 2) {
            showHome();
            return;
        }
        screen = 1;
        currentArticle = id;
        beginScreen();
        // pinch with two fingers to zoom the story text in or out
        android.view.ScaleGestureDetector scaler = new android.view.ScaleGestureDetector(this,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(android.view.ScaleGestureDetector d) {
                        setZoom(zoom * d.getScaleFactor(), false);
                        return true;
                    }

                    @Override
                    public void onScaleEnd(android.view.ScaleGestureDetector d) {
                        pr.setStoryZoom(zoom);
                    }
                });
        ScrollView sv = new ScrollView(this) {
            private boolean pinching;

            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) photoPinch = false;
                // two fingers on a photo: open the photo and zoom it (not the story text)
                if (a == android.view.MotionEvent.ACTION_POINTER_DOWN && !pinching && pinchOnPicture(ev)) photoPinch = true;
                if (!photoPinch) scaler.onTouchEvent(ev);
                if (a == android.view.MotionEvent.ACTION_POINTER_DOWN && !pinching) {
                    // second finger: stop scrolling / selecting and zoom instead
                    pinching = true;
                    android.view.MotionEvent c = android.view.MotionEvent.obtain(ev);
                    c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c);
                    c.recycle();
                    return true;
                }
                if (pinching) {
                    if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) pinching = false;
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(8), dp(16), dp(32));
        sv.addView(col);

        col.addView(backRow(() -> showHome()));

        TextView tag = text(Topics.emoji(n.topic) + " " + Topics.name(n.topic), 12.5f, 0xFFFFFFFF, true);
        tag.setPadding(dp(10), dp(3), dp(10), dp(3));
        tag.setBackground(round(Topics.color(n.topic), 12, 0));
        LinearLayout tagRow = new LinearLayout(this);
        tagRow.addView(tag);
        tagRow.setPadding(0, dp(6), 0, 0);
        col.addView(tagRow);

        TextView title = text(n.title, 22, INK, true);
        title.setLineSpacing(0, 1.12f);
        title.setPadding(0, dp(10), 0, dp(6));
        makeWordPicker(title, n);
        col.addView(title);
        zTitle = title;
        zGk = null;

        String when = new SimpleDateFormat("EEE, d MMM yyyy • h:mm a", Locale.ENGLISH).format(new Date(n.time));
        // meta line + zoom buttons (A- 100% A+)
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.addView(text(n.source + " \u2022 " + when, 13, SUB, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView zOut = roundBtn("A\u2212");
        zOut.setTextSize(14);
        zOut.setOnClickListener(v -> setZoom(zoom - 0.1f, true));
        zLabel = text("", 12, SUB, true);
        zLabel.setGravity(Gravity.CENTER);
        zLabel.setOnClickListener(v -> setZoom(1f, true));      // tap the % to go back to normal size
        TextView zIn = roundBtn("A+");
        zIn.setTextSize(16);
        zIn.setOnClickListener(v -> setZoom(zoom + 0.1f, true));
        metaRow.addView(zOut, new LinearLayout.LayoutParams(dp(38), dp(38)));
        metaRow.addView(zLabel, new LinearLayout.LayoutParams(dp(50), -2));
        metaRow.addView(zIn, new LinearLayout.LayoutParams(dp(38), dp(38)));
        TextView full = roundBtn("\u26F6");
        full.setTextSize(17);
        full.setOnClickListener(v -> showReader(n.id));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(38), dp(38));
        flp.setMargins(dp(8), 0, 0, 0);
        metaRow.addView(full, flp);
        col.addView(metaRow);
        makeMediaHolders();
        col.addView(picTop);
        paperText = Topics.isPaper(n.topic);
        if (!n.checked.isEmpty()) {
            TextView ok = text((paperText ? "\uD83D\uDDDE\uFE0F Section: " : "\u2705 Checked: ") + n.checked, 12.5f, TEAL, true);
            ok.setPadding(0, dp(4), 0, 0);
            col.addView(ok);
        }

        // The story: only the important lines of the article, saved in the app.
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(CARD, 14, LINE));
        box.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(0, dp(16), 0, 0);
        boolean noLines = n.pointList().isEmpty() && n.del == 0;
        TextView story = text(noLines ? "\u23F3 Getting this article from the newspaper\u2026"
                : story(n.pointList()), 17, noLines ? SUB : INK, false);
        if (noLines) {
            // lost its lines (e.g. deleted with an older version, then restored): read the article again
            Filter f = pr.filter();
            if (n.topic.equals(Topics.SPORTS)) {
                f.blockSports = false;
                f.blockEntertainment = false;
            }
            Filter use = f;
            new Thread(() -> {
                List<String> lines = Topics.isPaper(n.topic) ? Fetcher.rereadFull(n.link, n.title, n.topic)
                        : Fetcher.reread(n.link, n.title, n.topic, use);
                runOnUiThread(() -> {
                    if (lines.size() >= (Topics.isPaper(n.topic) ? 1 : 2)) {
                        db.setStory(n.id, lines, "");
                        changed();
                        if (screen == 1 && currentArticle == n.id) showArticle(n.id);
                    } else if (screen == 1 && currentArticle == n.id) {
                        storyView.setText("Could not read this story again from the newspaper (it may be offline). "
                                + "Try again later, or delete it.");
                    }
                });
            }).start();
        }
        story.setLineSpacing(0, 1.35f);
        makeWordPicker(story, n);
        storyView = story;
        storyLines = n.pointList();
        zStory = story;
        box.addView(story);
        if (n.ai) {
            TextView ai = text("✨ Important lines picked with Gemini", 12, VIOLET, false);
            ai.setPadding(0, dp(10), 0, 0);
            box.addView(ai);
        }
        col.addView(box, blp);
        col.addView(mathHolder);
        col.addView(picHolder);

        // Grammar cross-check of the story
        LinearLayout gbox = new LinearLayout(this);
        gbox.setOrientation(LinearLayout.VERTICAL);
        gbox.setPadding(dp(4), dp(10), dp(4), 0);
        col.addView(gbox);
        fillGrammar(gbox, n);

        if (!n.gk.isEmpty()) {
            LinearLayout gk = new LinearLayout(this);
            gk.setOrientation(LinearLayout.VERTICAL);
            gk.setBackground(round(GK_BG, 14, 0xFFF59E0B));
            gk.setPadding(dp(16), dp(12), dp(16), dp(12));
            gk.addView(text("📝  Remember", 14, GK_HEAD, true));
            TextView g = text(n.gk, 15, GK_TEXT, false);
            zGk = g;
            g.setPadding(0, dp(6), 0, 0);
            g.setLineSpacing(0, 1.2f);
            makeWordPicker(g, n);
            gk.addView(g);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
            glp.setMargins(0, dp(12), 0, 0);
            col.addView(gk, glp);
        }

        // Words you saved from this story, with their Bengali meanings.
        LinearLayout wbox = new LinearLayout(this);
        wbox.setOrientation(LinearLayout.VERTICAL);
        wbox.setBackground(round(W_BG, 14, W_LINE));
        wbox.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
        wlp.setMargins(0, dp(12), 0, 0);
        col.addView(wbox, wlp);
        fillWords(wbox, n);

        if (n.del == 1) {
            // in the bin: restore it, or delete it for good
            TextView binNote = text("\uD83D\uDDD1\uFE0F You deleted this news. Restore it if it was a mistake.", 13.5f, SUB, true);
            binNote.setPadding(0, dp(16), 0, 0);
            col.addView(binNote);
            LinearLayout binRow = new LinearLayout(this);
            binRow.setPadding(0, dp(10), 0, 0);
            Button restore = button("\u267B\uFE0F Restore", true);
            restore.setOnClickListener(v -> {
                db.restore(n.id);
                changed();
                toast("Restored");
                showArticle(n.id);
            });
            Button forever = button("Delete forever", false);
            forever.setTextColor(RED);
            forever.setOnClickListener(v -> new GlassBuilder()
                    .setMessage("Delete this news for good? It cannot be restored after this.")
                    .setPositiveButton("Delete forever", (d, w) -> {
                        db.deleteForever(n.id);
                        changed();
                        showHome();
                    })
                    .setNegativeButton("Cancel", null)
                    .show());
            binRow.addView(restore, weighted(0));
            binRow.addView(forever, weighted(8));
            col.addView(binRow);
        } else {
            LinearLayout actions = new LinearLayout(this);
            actions.setPadding(0, dp(14), 0, 0);
            Button star = button(n.star ? "★ Starred" : "☆ Star", false);
            star.setOnClickListener(v -> {
                n.star = !n.star;
                db.setStar(n.id, n.star);
                changed();
                star.setText(n.star ? "★ Starred" : "☆ Star");
            });
            Button share = button("Share", false);
            share.setOnClickListener(v -> share(n));
            Button del = button("Delete", false);
            del.setTextColor(RED);
            del.setOnClickListener(v -> new GlassBuilder()
                    .setMessage("Delete this news from your diary? Words you saved from it stay in My words.")
                    .setPositiveButton("Delete", (d, w) -> {
                        db.delete(n.id);
                        changed();
                        showHome();
                        showUndo(n.id);
                    })
                    .setNegativeButton("Cancel", null)
                    .show());
            actions.addView(star, weighted(0));
            actions.addView(share, weighted(8));
            actions.addView(del, weighted(8));
            col.addView(actions);
            if (Topics.isPaper(n.topic)) {
                Button pagesBtn = button("\uD83D\uDCF0 See it on the newspaper page", true);
                pagesBtn.setOnClickListener(v -> openPaper(n.topic, n.day, n.id));
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
                plp.setMargins(0, dp(10), 0, 0);
                col.addView(pagesBtn, plp);
            }
        }

        TextView foot = text("Saved " + new SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH).format(new Date(n.saved))
                + " • from " + n.source, 12, SUB, false);
        foot.setPadding(0, dp(16), 0, 0);
        col.addView(foot);

        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        enter(sv);
        fillMedia(n);
        checkMedia(n);
        setZoom(pr.storyZoom(), false);
    }

    /**
     * Grammar is checked automatically and only a small sign is shown. A story saved before the grammar check
     * existed is checked by itself when it is opened (quietly; nothing is shown if the checker can't be reached).
     */
    private void fillGrammar(LinearLayout gbox, Db.News n) {
        gbox.removeAllViews();
        if (n.del != 0 || n.pointList().isEmpty()) return;      // in the bin, or lines still being fetched again
        if (Topics.isPaper(n.topic)) return;      // the newspaper's own words are shown exactly as printed
        if (!n.grammar.isEmpty()) {
            gbox.addView(text("\u270D\uFE0F Grammar checked", 12.5f, TEAL, true));
            return;
        }
        new Thread(() -> {
            Grammar.Result r;
            try {
                r = Grammar.check(n.pointList());
            } catch (IOException e) {
                return;
            }
            Grammar.Result g = r;
            runOnUiThread(() -> {
                db.setStory(n.id, g.lines, g.note());
                changed();
                n.points = String.join("\n", g.lines);
                n.grammar = g.note();
                if (screen == 1 && currentArticle == n.id) {
                    storyLines = n.pointList();
                    highlightStory(db.wordsFor(n.id));
                    fillGrammar(gbox, n);
                }
            });
        }).start();
    }

    /** The saved lines as a short story: a new paragraph every 2 or 3 sentences. */
    /** True while a newspaper article is shown (its paragraphs are kept as printed). */
    private static boolean paperText = true;

    private static String story(List<String> lines) {
        if (lines.isEmpty()) return "No lines were saved for this news.";
        if (paperText) {
            // a newspaper article: each paragraph as the paper printed it, with a gap between paragraphs
            StringBuilder pb = new StringBuilder();
            for (String raw : lines) {
                String l = Extract.repair(raw.trim());
                if (l.isEmpty()) continue;
                if (pb.length() > 0) pb.append("\n\n");
                pb.append(l);
            }
            return pb.toString();
        }
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String raw : lines) {
            String l = Extract.repair(raw.trim());      // also mends stories saved before the repair existed
            if (l.isEmpty()) continue;
            if (n > 0) sb.append(n % 3 == 0 ? "\n\n" : " ");
            sb.append(l);
            n++;
        }
        return sb.toString();
    }

    private void fillWords(LinearLayout wbox, Db.News n) {
        wbox.removeAllViews();
        List<Db.Word> ws = db.wordsFor(n.id);
        LinearLayout wh = new LinearLayout(this);
        wh.setGravity(Gravity.CENTER_VERTICAL);
        wh.addView(text("📖  Words from this news" + (ws.isEmpty() ? "" : " (" + ws.size() + ")"), 15, TEAL, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        if (!ws.isEmpty()) wh.addView(wordZoomBar(() -> fillWords(wbox, n)));
        wbox.addView(wh);
        float wzf = pr.wordZoom();
        if (ws.isEmpty()) {
            TextView hint = text("Don't know a word? Long-press it in the story above, then tap “Save word” "
                    + "and write its Bengali meaning.", 13.5f, SUB, false);
            hint.setLineSpacing(0, 1.15f);
            hint.setPadding(0, dp(6), 0, dp(2));
            wbox.addView(hint);
        }
        for (Db.Word w : ws) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(9), 0, dp(3));
            row.setBackground(ripple(new GradientDrawable()));
            TextView wt = text(w.word, 16 * wzf, INK, true);
            TextView mt = text("", 16 * wzf, MEANING, false);
            mt.setText(w.meaning.isEmpty() ? (w.best == Meanings.PENDING ? "\u23F3 Finding the Bengali meaning\u2026"
                    : "(tap to add the meaning)") : meaningText(w));
            mt.setLineSpacing(0, 1.2f);
            mt.setPadding(dp(8), dp(2), 0, 0);
            row.addView(wt);
            row.addView(mt);
            row.setOnClickListener(v -> wordDialog(n, w, () -> fillWords(wbox, n)));
            wbox.addView(row);
        }
        TextView add = text("+ Add a word", 15, TEAL, true);
        add.setPadding(0, dp(12), dp(12), dp(4));
        add.setBackground(ripple(new GradientDrawable()));
        add.setOnClickListener(v -> {
            Db.Word w = new Db.Word();
            wordDialog(n, w, () -> fillWords(wbox, n));
        });
        LinearLayout addRow = new LinearLayout(this);
        addRow.addView(add);
        wbox.addView(addRow);
        wordsBox = wbox;
        wordsNews = n;
        highlightStory(ws);
    }

    private LinearLayout wordsBox;
    private Db.News wordsNews;
    private TextView storyView;
    private List<String> storyLines;

    /** Numbered meanings, one per line; the one that fits the story has a yellow highlight. */
    private CharSequence meaningText(Db.Word w) {
        List<String> ls = Translate.lines(w.meaning);
        if (ls.size() <= 1) return ls.isEmpty() ? "" : ls.get(0);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (int i = 0; i < ls.size(); i++) {
            if (i > 0) sb.append("\n");
            int start = sb.length();
            sb.append(String.valueOf(i + 1)).append(". ").append(ls.get(i));
            if (i == w.best) {
                sb.append("  \u2714");
                sb.setSpan(new android.text.style.BackgroundColorSpan(0xFFFDE047), start, sb.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new android.text.style.ForegroundColorSpan(ON_YELLOW), start, sb.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, sb.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb;
    }

    /** The story with your saved words marked in light yellow. */
    private void highlightStory(List<Db.Word> ws) {
        if (storyView == null || storyLines == null || storyLines.isEmpty()) return;
        String plain = story(storyLines);
        android.text.SpannableString sp = new android.text.SpannableString(plain);
        String low = plain.toLowerCase(Locale.ROOT);
        for (Db.Word w : ws) {
            String k = w.word.toLowerCase(Locale.ROOT).trim();
            if (k.length() < 2) continue;
            int from = 0;
            while (true) {
                int i = low.indexOf(k, from);
                if (i < 0) break;
                int e = i + k.length();
                boolean startOk = i == 0 || !Character.isLetterOrDigit(low.charAt(i - 1));
                boolean endOk = e >= low.length() || !Character.isLetter(low.charAt(e)) || low.startsWith("s", e) || low.startsWith("ed", e) || low.startsWith("ing", e);
                if (startOk && endOk) {
                    sp.setSpan(new android.text.style.BackgroundColorSpan(0xFFFEF08A), i, e,
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sp.setSpan(new android.text.style.ForegroundColorSpan(ON_YELLOW), i, e,
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                from = e;
            }
        }
        storyView.setText(sp);
    }

    /** Long-press a word in the text: the menu gets "Save word". */
    private void makeWordPicker(TextView tv, Db.News n) {
        tv.setTextIsSelectable(true);
        tv.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback() {
            @Override
            public boolean onCreateActionMode(android.view.ActionMode mode, android.view.Menu menu) {
                menu.add(0, 4201, 0, "Save word").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
                return true;
            }

            @Override
            public boolean onPrepareActionMode(android.view.ActionMode mode, android.view.Menu menu) {
                return false;
            }

            @Override
            public boolean onActionItemClicked(android.view.ActionMode mode, android.view.MenuItem item) {
                if (item.getItemId() != 4201) return false;
                int a = Math.max(0, Math.min(tv.getSelectionStart(), tv.getSelectionEnd()));
                int b = Math.max(tv.getSelectionStart(), tv.getSelectionEnd());
                CharSequence all = tv.getText();
                String picked = b > a && b <= all.length() ? all.subSequence(a, b).toString() : "";
                mode.finish();
                Db.Word w = new Db.Word();
                w.word = cleanWord(picked);
                w.sentence = sentenceAround(all.toString(), a);
                wordDialog(n, w, () -> {
                    if (wordsBox != null && wordsNews != null) fillWords(wordsBox, wordsNews);
                });
                return true;
            }

            @Override
            public void onDestroyActionMode(android.view.ActionMode mode) { }
        });
    }

    private static String cleanWord(String s) {
        String t = s.trim().replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
        return t.length() > 60 ? t.substring(0, 60) : t;
    }

    private static String sentenceAround(String text, int at) {
        String flat = text.replace("\n\n", "  ");     // same length, so positions still match
        for (String s : Extract.sentences(flat)) {
            int i = flat.indexOf(s);
            if (i <= at && at <= i + s.length()) return s;
        }
        return "";
    }

    /**
     * Add or change a word. You write the Bengali meaning (Bengali keyboard works).
     * With a Gemini key there is also a button that suggests the meaning.
     */
    private void wordDialog(Db.News n, Db.Word w, Runnable after) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        LinearLayout wtop = new LinearLayout(this);
        wtop.setGravity(Gravity.CENTER_VERTICAL);
        wtop.addView(text("Word", 13, SUB, true), new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(wtop);
        EditText word = edit(w.word, "English word", false);
        word.setSingleLine(true);
        box.addView(word);
        TextView ml = text("Bengali meaning (\u09AC\u09BE\u0982\u09B2\u09BE \u0985\u09B0\u09CD\u09A5) \u2014 one meaning per line", 13, SUB, true);
        ml.setPadding(0, dp(10), 0, 0);
        box.addView(ml);
        EditText meaning = edit(w.meaning, "বাংলা অর্থ লিখুন", false);
        meaning.setMinLines(3);
        meaning.setGravity(Gravity.TOP | Gravity.START);
        meaning.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.addView(meaning);

        // The meaning that fits this story is highlighted yellow; tap another line to choose it yourself.
        final int[] best = {w.best};
        TextView pickHint = text("Meaning that fits this story (tap to change):", 12.5f, SUB, true);
        pickHint.setPadding(0, dp(8), 0, dp(2));
        LinearLayout pick = new LinearLayout(this);
        pick.setOrientation(LinearLayout.VERTICAL);
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            pick.removeAllViews();
            List<String> ls = Translate.lines(meaning.getText().toString());
            pickHint.setVisibility(ls.size() >= 2 ? View.VISIBLE : View.GONE);
            if (ls.size() < 2) return;
            if (best[0] >= ls.size()) best[0] = 0;
            for (int i = 0; i < ls.size(); i++) {
                final int idx = i;
                boolean on = i == best[0];
                TextView t = text((i + 1) + ". " + ls.get(i) + (on ? "   \u2714 fits this story" : ""), 15 * pr.wordZoom(), on ? ON_YELLOW : INK, on);
                t.setPadding(dp(10), dp(6), dp(10), dp(6));
                t.setBackground(ripple(round(on ? 0xFFFDE047 : FIELD, 8, on ? 0xFFEAB308 : LINE)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.setMargins(0, dp(3), 0, 0);
                t.setOnClickListener(v -> {
                    best[0] = idx;
                    rebuild[0].run();
                });
                pick.addView(t, lp);
            }
        };
        meaning.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { rebuild[0].run(); }
        });
        box.addView(pickHint);
        box.addView(pick);
        Runnable sizeUp = () -> {
            float z = pr.wordZoom();
            meaning.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * z);
            word.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * z);
            rebuild[0].run();
        };
        wtop.addView(wordZoomBar(sizeUp));   // "meaning size" A- 100% A+ at the top of the box
        sizeUp.run();

        if (!w.sentence.isEmpty()) {
            TextView ctx = text("“" + w.sentence + "”", 13, SUB, false);
            ctx.setPadding(0, dp(6), 0, 0);
            box.addView(ctx);
        }
        // Google meaning: filled in by itself when the dialog opens with a word; the button gets it again
        TextView google = text("\uD83C\uDF10 Get meanings again", 14, TEAL, true);
        google.setPadding(0, dp(12), 0, dp(2));
        // saved before the meanings came: the box's own answer goes straight into the saved word (no second request)
        long[] savedId = {0};
        boolean[] fetching = {false};
        Runnable fetchGoogle = () -> {
            String ww = cleanWord(word.getText().toString());
            if (ww.isEmpty()) {
                toast("Write the word first");
                return;
            }
            google.setText("\uD83C\uDF10 Getting meanings\u2026");
            fetching[0] = true;
            new Thread(() -> {
                Object[] r = Meanings.find(pr, ww, w.sentence);
                String got = (String) r[0];
                int chosen = (Integer) r[1];
                runOnUiThread(() -> {
                    fetching[0] = false;
                    if (savedId[0] != 0) {
                        if (got.isEmpty()) fillPendingWords();          // try again in the background
                        else if (db.fillPendingWord(savedId[0], got, chosen)) {
                            changed();
                            toast("Meaning found for \u201C" + ww + "\u201D");
                        }
                        return;
                    }
                    google.setText("\uD83C\uDF10 Get meanings again");
                    if (got.isEmpty()) {
                        toast("No Bengali meaning found. Type it yourself, or add a Gemini key in Settings.");
                        return;
                    }
                    meaning.setText(got);
                    best[0] = chosen;
                    rebuild[0].run();
                });
            }).start();
        };
        google.setOnClickListener(v -> fetchGoogle.run());
        box.addView(google);
        // a new word, or one still waiting for its meaning: get the meanings now
        if ((w.id == 0 || w.best == Meanings.PENDING) && !w.word.isEmpty() && w.meaning.isEmpty()) fetchGoogle.run();

        GlassBuilder b = new GlassBuilder()
                .setTitle(w.id == 0 ? "📖 Save word" : "📖 Edit word")
                .setView(box)
                .setPositiveButton("Save", (d, x) -> {
                    String ww = cleanWord(word.getText().toString());
                    String mm = meaning.getText().toString().trim().replaceAll("\\n\\s*\\n+", "\n");
                    if (ww.isEmpty()) {
                        toast("No word to save");
                        return;
                    }
                    int lines = Translate.lines(mm).size();
                    // saved before the meaning came: it is found in the background and saved with the word
                    int bestLine = lines >= 2 ? Math.max(0, Math.min(best[0], lines - 1)) : lines == 1 ? 0 : Meanings.PENDING;
                    if (w.id == 0) {
                        w.word = ww;
                        w.meaning = mm;
                        w.best = bestLine;
                        if (n != null) {
                            w.newsId = n.id;
                            w.title = n.title;
                        }
                        long nid = db.addWord(w);
                        changed();
                        toast(mm.isEmpty() ? "Saved “" + ww + "” \u2014 its meaning is being found" : "Saved “" + ww + "”");
                        if (mm.isEmpty()) savedId[0] = nid;
                    } else {
                        db.updateWord(w.id, ww, mm, bestLine);
                        changed();
                        if (mm.isEmpty()) savedId[0] = w.id;
                    }
                    if (mm.isEmpty()) {
                        // the meanings are already on their way in this box: use them; the background job is only a
                        // safety net (no internet, or the box's request failed)
                        if (fetching[0]) h.postDelayed(this::fillPendingWords, 45000);
                        else fillPendingWords();
                    }
                    if (after != null) after.run();
                })
                .setNegativeButton("Cancel", null);
        if (w.id != 0) {
            b.setNeutralButton("Delete", (d, x) -> {
                db.deleteWord(w.id);
                changed();
                if (after != null) after.run();
            });
        }
        b.show();
    }

    // ================================================================== full-screen reading

    /** Only the headline and the story, on the whole screen; zoom (pinch, A-/A+) and saving words still work. */
    private void showReader(long id) {
        Db.News n = db.anyOne(id);
        if (n == null) {
            showHome();
            return;
        }
        screen = 3;
        currentArticle = id;
        beginScreen();
        setReadingMode(true);

        android.view.ScaleGestureDetector scaler = new android.view.ScaleGestureDetector(this,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(android.view.ScaleGestureDetector d) {
                        setZoom(zoom * d.getScaleFactor(), false);
                        return true;
                    }

                    @Override
                    public void onScaleEnd(android.view.ScaleGestureDetector d) {
                        pr.setStoryZoom(zoom);
                    }
                });
        ScrollView sv = new ScrollView(this) {
            private boolean pinching;

            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) photoPinch = false;
                // two fingers on a photo: open the photo and zoom it (not the story text)
                if (a == android.view.MotionEvent.ACTION_POINTER_DOWN && !pinching && pinchOnPicture(ev)) photoPinch = true;
                if (!photoPinch) scaler.onTouchEvent(ev);
                if (a == android.view.MotionEvent.ACTION_POINTER_DOWN && !pinching) {
                    pinching = true;
                    android.view.MotionEvent c = android.view.MotionEvent.obtain(ev);
                    c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c);
                    c.recycle();
                    return true;
                }
                if (pinching) {
                    if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) pinching = false;
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        sv.setBackgroundColor(0);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(22), dp(20), dp(22), dp(48));
        sv.addView(col);

        // small bar: A-  100%  A+   ✕
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        TextView zOut = roundBtn("A\u2212");
        zOut.setTextSize(14);
        zOut.setOnClickListener(v -> setZoom(zoom - 0.1f, true));
        zLabel = text("", 12, SUB, true);
        zLabel.setGravity(Gravity.CENTER);
        zLabel.setOnClickListener(v -> setZoom(1f, true));
        TextView zIn = roundBtn("A+");
        zIn.setTextSize(16);
        zIn.setOnClickListener(v -> setZoom(zoom + 0.1f, true));
        TextView close = roundBtn("\u2715");
        close.setTextSize(15);
        close.setOnClickListener(v -> exitReader());
        bar.addView(zOut, new LinearLayout.LayoutParams(dp(38), dp(38)));
        bar.addView(zLabel, new LinearLayout.LayoutParams(dp(50), -2));
        bar.addView(zIn, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(38), dp(38));
        clp.setMargins(dp(12), 0, 0, 0);
        bar.addView(close, clp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView title = text(n.title, 22, INK, true);
        title.setLineSpacing(0, 1.12f);
        title.setPadding(0, dp(14), 0, dp(14));
        makeWordPicker(title, n);
        col.addView(title);
        zTitle = title;
        makeMediaHolders();
        col.addView(picTop);

        TextView story = text(story(n.pointList()), 17, INK, false);
        story.setLineSpacing(0, 1.45f);
        makeWordPicker(story, n);
        col.addView(story);
        storyView = story;
        storyLines = n.pointList();
        zStory = story;
        zGk = null;
        if (!n.gk.isEmpty()) {
            TextView g = text("\uD83D\uDCDD  " + n.gk, 15, GK_TEXT, false);
            g.setBackground(round(GK_BG, 12, 0));
            g.setPadding(dp(14), dp(12), dp(14), dp(12));
            g.setLineSpacing(0, 1.25f);
            makeWordPicker(g, n);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
            glp.setMargins(0, dp(18), 0, 0);
            col.addView(g, glp);
            zGk = g;
        }
        col.addView(mathHolder);
        col.addView(picHolder);
        highlightStory(db.wordsFor(n.id));
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        enter(sv);
        fillMedia(n);
        checkMedia(n);
        setZoom(pr.storyZoom(), false);
    }

    private void exitReader() {
        goingBack = true;
        setReadingMode(false);
        showArticle(currentArticle);
    }

    /** Hides the phone's status and navigation bars (swipe from the edge to see them for a moment). */
    private void setReadingMode(boolean on) {
        if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                if (on) {
                    c.hide(android.view.WindowInsets.Type.systemBars());
                    c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                } else {
                    c.show(android.view.WindowInsets.Type.systemBars());
                }
            }
        } else {
            View d = getWindow().getDecorView();
            d.setSystemUiVisibility(on ? (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) : 0);
        }
        if (!on) applyTheme();
    }

    // ================================================================== formulas and pictures from the article

    private LinearLayout picTop, mathHolder, picHolder;
    private final List<TextView> zFormulas = new ArrayList<>();
    private final List<TextView> zFormulaCtx = new ArrayList<>();
    private final List<TextView> zCaptions = new ArrayList<>();
    private final java.util.Set<Long> mediaAsked = new java.util.HashSet<>();

    private void makeMediaHolders() {
        picTop = new LinearLayout(this);
        picTop.setOrientation(LinearLayout.VERTICAL);
        mathHolder = new LinearLayout(this);
        mathHolder.setOrientation(LinearLayout.VERTICAL);
        picHolder = new LinearLayout(this);
        picHolder.setOrientation(LinearLayout.VERTICAL);
    }

    /** The main picture above the story; the formulas and the other pictures under it. */
    private void fillMedia(Db.News n) {
        if (n == null || picTop == null) return;
        zFormulas.clear();
        zFormulaCtx.clear();
        zCaptions.clear();
        zPics.clear();
        picTop.removeAllViews();
        mathHolder.removeAllViews();
        picHolder.removeAllViews();

        List<String[]> math = Media.split(n.math);
        if (!math.isEmpty()) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(round(CARD, 14, VIOLET));
            box.setPadding(dp(16), dp(12), dp(16), dp(14));
            box.addView(text("\uD83E\uDDEE  Mathematical form", 15, VIOLET, true));
            TextView sub = text("As printed in the article", 12, SUB, false);
            sub.setPadding(0, dp(2), 0, 0);
            box.addView(sub);
            for (String[] m : math) {
                TextView f = text(m[0], 21 * zoom, INK, false);
                f.setTypeface(Typeface.SERIF, Typeface.BOLD);
                f.setGravity(Gravity.CENTER);
                f.setPadding(dp(10), dp(12), dp(10), dp(12));
                f.setBackground(round(FIELD, 10, LINE));
                f.setTextIsSelectable(true);
                LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
                flp.setMargins(0, dp(10), 0, 0);
                box.addView(f, flp);
                zFormulas.add(f);
                if (!m[1].isEmpty()) {
                    TextView c = text(m[1], 13 * zoom, SUB, false);
                    c.setTypeface(Typeface.DEFAULT, Typeface.ITALIC);
                    c.setLineSpacing(0, 1.2f);
                    c.setPadding(dp(4), dp(5), dp(4), 0);
                    box.addView(c);
                    zFormulaCtx.add(c);
                }
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(14), 0, 0);
            mathHolder.addView(box, lp);
        }

        // only real photos of this story (also cleans pictures saved before this check)
        List<String[]> pics = Media.keepPics(Media.split(n.pics), n.title, n.points + " " + n.gk);
        picGen++;
        picViews.clear();
        picSeq = 0;
        picHeading = null;
        if (!pics.isEmpty()) picTop.addView(picture(pics.get(0)));
        if (pics.size() > 1) {
            TextView h = text("\uD83D\uDDBC\uFE0F  Pictures from the article", 15, TEAL, true);
            h.setPadding(dp(4), dp(18), 0, 0);
            picHolder.addView(h);
            picHeading = h;
            for (int i = 1; i < pics.size(); i++) picHolder.addView(picture(pics.get(i)));
        }
        root.post(this::sizePics);
    }

    /** The story's photos (they follow the story zoom; a pinch on one opens it full screen). */
    private final List<android.widget.ImageView> zPics = new ArrayList<>();
    private boolean photoPinch;

    private boolean pinchOnPicture(android.view.MotionEvent ev) {
        android.graphics.Rect r = new android.graphics.Rect();
        for (android.widget.ImageView iv : zPics) {
            if (!iv.isShown() || !iv.getGlobalVisibleRect(r)) continue;
            for (int i = 0; i < ev.getPointerCount(); i++) {
                if (r.contains((int) ev.getRawX(i), (int) ev.getRawY(i))) {
                    String[] uc = (String[]) iv.getTag(R.id.pic_info);
                    if (uc == null) return false;
                    Pics.fromX = ev.getRawX(i);
                    Pics.fromY = ev.getRawY(i);
                    Pics.view(this, uc[0], uc[1]);
                    return true;
                }
            }
        }
        return false;
    }

    /** Photos grow and shrink with the story's A− / A+ (smaller than the page when zoomed out). */
    private void sizePics() {
        int full = root.getWidth() - dp(40);
        for (android.widget.ImageView iv : zPics) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) iv.getLayoutParams();
            lp.width = zoom < 1f && full > 0 ? (int) (full * zoom) : -1;
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            iv.setLayoutParams(lp);
            iv.setMaxHeight((int) (dp(460) * Math.max(0.6f, zoom)));
        }
    }

    // the same photo from two newspapers (other address, other size) is shown once: the first one stays
    private final java.util.Map<Integer, Pics.Thumb> picPrints = new java.util.HashMap<>();
    private final java.util.Map<Integer, View> picViews = new java.util.HashMap<>();
    private int picSeq;
    private TextView picHeading;

    // the comparing runs on its own thread (it can take a moment with many photos); pictures left over from an
    // earlier build of the picture section are ignored
    private final java.util.concurrent.ExecutorService picCheck = java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile int picGen;
    private int checkGen = -1;

    private void pictureShown(int idx, View w, android.graphics.Bitmap b) {
        final int gen = picGen;
        if (picViews.get(idx) != w) return;
        Pics.Thumb h;
        try {
            h = Pics.thumb(b);
        } catch (RuntimeException e) {
            return;
        }
        picCheck.execute(() -> {
            if (gen != picGen) return;
            if (gen != checkGen) {
                picPrints.clear();
                checkGen = gen;
            }
            List<Integer> hide = new ArrayList<>();
            boolean self = false;
            for (java.util.Map.Entry<Integer, Pics.Thumb> e : new ArrayList<>(picPrints.entrySet())) {
                if (!Pics.samePicture(h, e.getValue())) continue;
                if (e.getKey() < idx) {
                    self = true;
                    break;
                }
                hide.add(e.getKey());
                picPrints.remove(e.getKey());
            }
            if (self) hide.add(idx);
            else picPrints.put(idx, h);
            if (!hide.isEmpty()) runOnUiThread(() -> {
                if (gen != picGen) return;
                for (int i : hide) hidePicture(i);
            });
        });
    }

    private void hidePicture(int idx) {
        View w = picViews.get(idx);
        if (w == null) return;
        w.setVisibility(View.GONE);
        zPics.removeIf(iv -> iv.getParent() == w);
        if (picHeading != null) {
            boolean any = false;
            for (View v : picViews.values()) if (v != null && v.getParent() == picHolder && v.getVisibility() == View.VISIBLE) any = true;
            picHeading.setVisibility(any ? View.VISIBLE : View.GONE);
        }
    }

    private View picture(String[] p) {
        String url = p[0], cap = p[1];
        int idx = picSeq++;
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iv.setMaxHeight(dp(460));
        iv.setMinimumHeight(dp(170));
        iv.setBackground(round(FIELD, 14, 0));
        iv.setClipToOutline(true);
        iv.setContentDescription(cap.isEmpty() ? "Picture from the article" : cap);
        w.addView(iv, new LinearLayout.LayoutParams(-1, -2));
        iv.setTag(R.id.pic_info, new String[]{url, cap});
        zPics.add(iv);
        if (!cap.isEmpty()) {
            TextView c = text(cap, 13 * zoom, SUB, false);
            c.setLineSpacing(0, 1.2f);
            c.setPadding(dp(4), dp(6), dp(4), 0);
            w.addView(c);
            zCaptions.add(c);
        }
        picViews.put(idx, w);
        Pics.load(this, iv, url, () -> { if (picViews.get(idx) == w) hidePicture(idx); }, b -> pictureShown(idx, w, b));     // a picture that won't load is left out
        iv.setOnClickListener(v -> Pics.view(this, url, cap));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(12), 0, 0);
        w.setLayoutParams(lp);
        return w;
    }

    /** A story saved before formulas and pictures were looked for: read its page once, in the background. */
    private void checkMedia(Db.News n) {
        if (n == null || n.del != 0 || n.link.isEmpty()) return;
        if (!n.math.isEmpty() && !n.pics.isEmpty()) return;
        if (!mediaAsked.add(n.id)) return;
        long id = n.id;
        String link = n.link, topic = n.topic;
        new Thread(() -> {
            String[] r = Fetcher.media(link, topic);
            runOnUiThread(() -> {
                if (r == null) {
                    mediaAsked.remove(id);       // offline: try again next time
                    return;
                }
                Db.News cur = db.anyOne(id);
                if (cur == null) return;
                String clean = Media.join(Media.keepPics(Media.split(r[1]), cur.title, cur.points + " " + cur.gk));
                db.setMedia(id, cur.math.isEmpty() ? r[0] : cur.math, cur.pics.isEmpty() ? clean : cur.pics);
                changed();
                if ((screen == 1 || screen == 3) && currentArticle == id) fillMedia(db.anyOne(id));
            });
        }).start();
    }

    // ================================================================== size of the word meanings

    /** A− 100% A+ for the meanings; saves the size and runs {@code after} to redraw. */
    private View wordZoomBar(Runnable after) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView lab = text(Math.round(pr.wordZoom() * 100) + "%", 11.5f, SUB, true);
        lab.setGravity(Gravity.CENTER);
        java.util.function.Consumer<Float> apply = z -> {
            float v = Math.max(0.8f, Math.min(2.5f, Math.round(z * 10) / 10f));
            pr.setWordZoom(v);
            lab.setText(Math.round(v * 100) + "%");
            if (after != null) after.run();
        };
        TextView out = roundBtn("A\u2212");
        out.setTextSize(13);
        out.setOnClickListener(v -> apply.accept(pr.wordZoom() - 0.1f));
        lab.setOnClickListener(v -> apply.accept(1f));
        TextView in = roundBtn("A+");
        in.setTextSize(15);
        in.setOnClickListener(v -> apply.accept(pr.wordZoom() + 0.1f));
        bar.addView(out, new LinearLayout.LayoutParams(dp(34), dp(34)));
        bar.addView(lab, new LinearLayout.LayoutParams(dp(44), -2));
        bar.addView(in, new LinearLayout.LayoutParams(dp(34), dp(34)));
        return bar;
    }

    // ================================================================== zoom of the story text

    private float zoom = 1f;
    private TextView zTitle, zStory, zGk, zLabel;

    /** Sizes the headline, story and "Remember" line: 70% to 250% of normal. Saved when asked. */
    private void setZoom(float z, boolean save) {
        zoom = Math.max(0.7f, Math.min(2.5f, z));
        if (zTitle != null) zTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22 * zoom);
        if (zStory != null) zStory.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17 * zoom);
        if (zGk != null) zGk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * zoom);
        if (zLabel != null) zLabel.setText(Math.round(zoom * 100) + "%");
        for (TextView t : zFormulas) t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21 * zoom);
        for (TextView t : zFormulaCtx) t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13 * zoom);
        for (TextView t : zCaptions) t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13 * zoom);
        sizePics();
        if (save) pr.setStoryZoom(zoom);
    }

    /** "News deleted — UNDO" bar at the bottom of the list for a few seconds. */
    private void showUndo(long id) {
        TextView bar = text("\uD83D\uDDD1\uFE0F  News deleted          UNDO", 15, 0xFFFFFFFF, true);
        bar.setPadding(dp(18), dp(14), dp(18), dp(14));
        bar.setBackground(round(0xFF1E293B, 12, 0));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(dp(12), 0, dp(12), dp(16));
        Runnable hide = () -> bar.animate().alpha(0).translationY(dp(20)).setDuration(Motion.ms(200)).withEndAction(() -> root.removeView(bar)).start();
        bar.setOnClickListener(v -> {
            db.restore(id);
            changed();
            root.removeView(bar);
            reload();
            toast("Restored");
        });
        root.addView(bar, lp);
        bar.setAlpha(0);
        bar.setTranslationY(dp(24));
        bar.animate().alpha(1).translationY(0).setDuration(Motion.ms(240)).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        h.postDelayed(hide, 7000);
    }

    private LinearLayout.LayoutParams weighted(int leftMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
        lp.setMargins(dp(leftMarginDp), 0, 0, 0);
        return lp;
    }

    private void share(Db.News n) {
        StringBuilder sb = new StringBuilder(n.title).append("\n\n").append(story(n.pointList()));
        if (!n.gk.isEmpty()) sb.append("\n\nRemember: ").append(n.gk);
        List<Db.Word> ws = db.wordsFor(n.id);
        if (!ws.isEmpty()) {
            sb.append("\n\nWords:");
            for (Db.Word w : ws) sb.append("\n").append(w.word).append("\n").append(Db.numbered(w.meaning));
        }
        sb.append("\n\n(").append(n.source).append(")");
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sb.toString());
        startActivity(Intent.createChooser(i, "Share news"));
    }


    // ================================================================== settings

    private EditText myWordsEdit, blockedEdit, keyEdit, meaningKeyEdit;

    private void showSettings() {
        screen = 2;
        beginScreen();
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(8), dp(16), dp(40));
        sv.addView(col);
        col.addView(backRow(() -> {
            saveSettingsText();
            showHome();
        }));
        TextView head = text("Settings", 24, INK, true);
        head.setPadding(0, dp(4), 0, dp(4));
        col.addView(head);

        // look
        LinearLayout cst = section(col, "Collection");
        setStatusView = text(summary(), 14, PRIMARY, false);
        setStatusView.setLineSpacing(0, 1.3f);
        cst.addView(setStatusView);

        LinearLayout c0 = section(col, "Appearance");
        TextView lookRow = clickRow("\uD83C\uDF17  Look: " + themeLabel(pr.theme()), null);
        lookRow.setOnClickListener(v -> {
            String[] ids = {"system", "light", "dark"};
            String[] names = {themeLabel("system"), themeLabel("light"), themeLabel("dark")};
            int sel = java.util.Arrays.asList(ids).indexOf(pr.theme());
            new GlassBuilder().setTitle("Look")
                    .setSingleChoiceItems(names, Math.max(0, sel), (d, w) -> {
                        pr.setTheme(ids[w]);
                        d.dismiss();
                        saveSettingsText();
                        redraw();
                    }).show();
        });
        c0.addView(lookRow);

        // the newspapers: one switch each, grouped by country — on: that paper is brought in every day
        LinearLayout c1 = section(col, "Newspapers");
        c1.addView(small("Switch on the newspapers you want. Each day the app brings in every section of each one "
                + "(front page, national, world, business, sport, science, opinion\u2026) with the pictures, all inside the app. "
                + "English newspapers only."));
        String lastCountry = "";
        for (Papers.Paper p : Papers.ALL) {
            if (!p.country.equals(lastCountry)) {
                lastCountry = p.country;
                TextView ch = text(Papers.flag(p.country) + "  " + Papers.countryName(p.country), 13.5f, SUB, true);
                ch.setPadding(0, dp(12), 0, dp(2));
                c1.addView(ch);
            }
            c1.addView(switchRow(p.name, pr.topicOn(p.id), true, on -> pr.setTopicOn(p.id, on)));
        }
        myWordsEdit = edit(pr.myWords(), "", false);
        blockedEdit = edit(pr.blockedWords(), "", false);

        // timing
        LinearLayout c3 = section(col, "Every day");
        TextView timeRow = clickRow("⏰  Collect news at " + clock(pr.hour(), pr.minute()), null);
        timeRow.setOnClickListener(v -> glassTime(pr.hour(), pr.minute(), (hh, mm) -> {
            pr.setTime(hh, mm);
            Schedule.alarm(this);
            timeRow.setText("⏰  Collect news at " + clock(hh, mm));
        }));
        c3.addView(timeRow);

        LinearLayout perRow = new LinearLayout(this);
        perRow.setGravity(Gravity.CENTER_VERTICAL);
        perRow.setPadding(0, dp(8), 0, dp(8));
        TextView perLabel = text("📰  Articles per newspaper each day", 15, INK, false);
        TextView perNum = text(String.valueOf(pr.maxPerTopic()), 17, PRIMARY, true);
        perNum.setGravity(Gravity.CENTER);
        TextView minus = roundBtn("−");
        TextView plus = roundBtn("+");
        minus.setOnClickListener(v -> {
            int n = Math.max(5, pr.maxPerTopic() - 5);
            pr.setMaxPerTopic(n);
            perNum.setText(String.valueOf(n));
        });
        plus.setOnClickListener(v -> {
            int n = Math.min(200, pr.maxPerTopic() + 5);
            pr.setMaxPerTopic(n);
            perNum.setText(String.valueOf(n));
        });
        perRow.addView(perLabel, new LinearLayout.LayoutParams(0, -2, 1));
        perRow.addView(minus, new LinearLayout.LayoutParams(dp(38), dp(38)));
        perRow.addView(perNum, new LinearLayout.LayoutParams(dp(40), -2));
        perRow.addView(plus, new LinearLayout.LayoutParams(dp(38), dp(38)));
        c3.addView(perRow);

        TextView keepRow = clickRow("🗂️  Keep saved news: " + keepLabel(pr.keepDays()), null);
        keepRow.setOnClickListener(v -> {
            int[] vals = {0, 30, 90, 180, 365};
            String[] names = new String[vals.length];
            int sel = 0;
            for (int i = 0; i < vals.length; i++) {
                names[i] = keepLabel(vals[i]);
                if (vals[i] == pr.keepDays()) sel = i;
            }
            new GlassBuilder().setTitle("Keep saved news")
                    .setSingleChoiceItems(names, sel, (d, w) -> {
                        pr.setKeepDays(vals[w]);
                        keepRow.setText("🗂️  Keep saved news: " + keepLabel(vals[w]));
                        d.dismiss();
                    }).show();
        });
        c3.addView(keepRow);
        c3.addView(small("Starred news is always kept."));
        c3.addView(switchRow("🔔  Notify me when news is saved", pr.notifyOn(), true, pr::setNotify));

        // Gemini
        LinearLayout c4 = section(col, "Better summaries (optional)");
        c4.addView(small("Without a key, the phone picks the important sentences itself. With a free Gemini key "
                + "(aistudio.google.com) Gemini also double-checks for politics, writes short clear points plus "
                + "one line to remember, and joins reports of the same news into one story."));
        keyEdit = edit(pr.geminiKey(), "Paste Gemini API key", true);
        c4.addView(keyEdit);
        Button test = button("Test key", false);
        test.setOnClickListener(v -> {
            String k = keyEdit.getText().toString().trim();
            pr.setGeminiKey(k);
            if (k.isEmpty()) {
                toast("No key: the phone's own summary will be used");
                return;
            }
            test.setText("Testing…");
            new Thread(() -> {
                String msg;
                try {
                    String model = Gemini.test(k);
                    pr.setModel(model);
                    msg = "Key works (" + model + ")";
                } catch (IOException e) {
                    msg = "Key problem: " + e.getMessage();
                }
                String m = msg;
                runOnUiThread(() -> {
                    test.setText("Test key");
                    toast(m);
                });
            }).start();
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, dp(46));
        tlp.setMargins(0, dp(8), 0, 0);
        c4.addView(test, tlp);

        // a second key only for word meanings, so looking up words never uses up the summary key's free limit
        TextView mh = small("\uD83D\uDCD6 Word meanings key (optional): a second free Gemini key used only to find "
                + "the Bengali meanings of words you save. Leave it empty to use the key above.");
        mh.setPadding(0, dp(16), 0, dp(4));
        c4.addView(mh);
        meaningKeyEdit = edit(pr.meaningKeyOwn(), "Paste Gemini key for word meanings", true);
        c4.addView(meaningKeyEdit);
        Button mtest = button("Test meanings key", false);
        mtest.setOnClickListener(v -> {
            String k = meaningKeyEdit.getText().toString().trim();
            pr.setMeaningKey(k);
            if (k.isEmpty()) {
                toast(pr.geminiKey().isEmpty() ? "No key: Google's meanings will be used" : "Empty: the key above is used for meanings");
                return;
            }
            mtest.setText("Testing\u2026");
            new Thread(() -> {
                String msg;
                try {
                    msg = "Meanings key works (" + Gemini.test(k) + ")";
                } catch (IOException e) {
                    msg = "Key problem: " + e.getMessage();
                }
                String m = msg;
                runOnUiThread(() -> {
                    mtest.setText("Test meanings key");
                    toast(m);
                });
            }).start();
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, dp(46));
        mlp.setMargins(0, dp(8), 0, 0);
        c4.addView(mtest, mlp);

        // 🎤 voice typing: fast phone engine (default) or Gemini for Bengali speech
        LinearLayout cv = section(col, "\uD83C\uDFA4 Voice typing");
        cv.addView(small("Tap \uD83C\uDFA4 once: it listens (pauses don't stop it). Tap again: it writes everything you said. "
                + "Off (fastest): the phone's own Google voice typing, no key needed, and on most phones it works even "
                + "without internet. Speak in English."));
        cv.addView(switchRow("Bengali speech \u2192 English (slower, uses Gemini)", pr.voiceBengali(), true, on -> {
            pr.setVoiceBengali(on);
            if (on && pr.geminiKey().isEmpty()) toast("Add your Gemini key above for this. Until then the fast voice typing is used.");
        }));

        // background
        LinearLayout c5 = section(col, "Run every day (Oppo, Samsung)");
        c5.addView(small("Oppo and Samsung phones stop apps in the background. So that the news is collected every day "
                + "even when you don't open the app: tap the first button and choose Allow. Then open App info \u2192 "
                + "Battery: on Oppo turn on Auto launch and \u201CAllow background activity\u201D, on Samsung choose "
                + "\u201CUnrestricted\u201D."));
        Button bat = button("Allow background running", true);
        bat.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                toast("Open App info → Battery usage instead");
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(-1, dp(46));
        b1.setMargins(0, dp(8), 0, 0);
        c5.addView(bat, b1);
        Button info = button("Open App info", false);
        info.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(-1, dp(46));
        b2.setMargins(0, dp(8), 0, 0);
        c5.addView(info, b2);

        // sync
        LinearLayout cs = section(col, "Sync phone \u2194 PC");
        cs.addView(small("Keeps the phone and the PC on ONE diary: stories, words, meanings, stars and deletes. Uses a "
                + "private GitHub repository that only you can see. Put the same repository and token in the PC app."));
        cs.addView(small("Repository (owner/name):"));
        syncRepoEdit = edit(pr.syncRepo(), "shivarghyadas-code/World-Newspaper-Data", false);
        syncRepoEdit.setSingleLine(true);
        cs.addView(syncRepoEdit);
        cs.addView(small("GitHub token:"));
        syncTokenEdit = edit(pr.syncToken(), "Paste the token (github_pat_\u2026)", true);
        cs.addView(syncTokenEdit);
        syncStatus = small(syncText());
        cs.addView(syncStatus);
        // background sync while the app is closed
        cs.addView(small("Sync automatically, even when the app is closed:"));
        android.widget.HorizontalScrollView zs = new android.widget.HorizontalScrollView(this);
        zs.setHorizontalScrollBarEnabled(false);
        LinearLayout times = new LinearLayout(this);
        zs.addView(times);
        TextView timesNote = small("");
        Runnable[] drawTimes = new Runnable[1];
        drawTimes[0] = () -> {
            times.removeAllViews();
            int cur = pr.syncTimes();
            int[] opts = {4, 7, 12, 0};
            for (int o : opts) {
                String label = o == 0 ? "Off" : o + " times a day";
                TextView ch = chip(label, cur == o, PRIMARY, v -> {
                    pr.setSyncTimes(o);
                    Schedule.sync(this);
                    drawTimes[0].run();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
                clp.setMargins(0, dp(6), dp(8), dp(2));
                times.addView(ch, clp);
            }
            timesNote.setText(cur == 0 ? "Only syncs while the app is open (every 2 minutes) and after the daily collection."
                    : "Every " + Schedule.gap(cur) + ", whenever there is internet and the battery is above 15%. While the app is open it also checks every 2 minutes.");
        };
        drawTimes[0].run();
        cs.addView(zs);
        cs.addView(timesNote);
        Button syncBtn = button("\uD83D\uDD04 Sync now", true);
        syncBtn.setOnClickListener(v -> {
            saveSettingsText();
            Schedule.sync(this);       // the token may be new: start the background syncs too
            syncStatus.setText("Syncing\u2026");
            syncNow(true);
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(46));
        sl.setMargins(0, dp(8), 0, 0);
        cs.addView(syncBtn, sl);

        // backup (PDF and text file) is in the ☰ menu

        TextView about = small("Private app: no account, no ads, no tracking. News comes from Google News, NASA, "
                + "Space.com, ScienceDaily, Phys.org, TechXplore and The Hindu, and is saved only on this phone. "
                + "Version " + versionName());
        about.setPadding(dp(4), dp(20), dp(4), 0);
        col.addView(about);

        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        enter(sv);
    }

    /** "What should the PDF have?" — everything, only the news (both by dates), or only my words. */
    private void askPdf() {
        String[] choices = {"\uD83D\uDCDA  Everything \u2014 news and words",
                "\uD83D\uDCF0  Only the news",
                "\uD83D\uDCD6  Only my words and meanings"};
        new GlassBuilder()
                .setTitle("What should the PDF have?")
                .setItems(choices, (d, which) -> {
                    pdfMode = which;
                    if (which == PdfExport.WORDS_ONLY) {
                        pdfFrom = pdfTo = null;
                        choosePdfFile();
                    } else {
                        pdfDays();       // which days, and with or without the pictures
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** All the news and words as a plain text file. */
    private void exportTextFile() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "World-Newspaper-" + Db.today() + ".txt");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (ActivityNotFoundException e) {
            toast("No file app found");
        }
    }

    /** The save-file screen for the PDF. */
    private void choosePdfFile() {
        String name = pdfMode == PdfExport.WORDS_ONLY ? "My-Words-" : pdfMode == PdfExport.NEWS_ONLY
                ? "World-Newspaper-only-news-" : "World-Newspaper-";
        String when = pdfFrom == null ? Db.today() : pdfFrom.equals(pdfTo) ? pdfFrom : pdfFrom + "-to-" + pdfTo;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf")
                .putExtra(Intent.EXTRA_TITLE, name + when + ".pdf");
        try {
            startActivityForResult(i, REQ_EXPORT_PDF);
        } catch (ActivityNotFoundException e) {
            toast("No file app found");
        }
    }

    /** "Which days?": From and To (glass calendars) and "Include the pictures", then the PDF is made. */
    private void pdfDays() {
        List<String[]> days = db.days();
        String today = Db.today();
        String[] from = {days.isEmpty() ? today : days.get(days.size() - 1)[0]};
        String[] to = {today};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(small("The news saved on these days goes into the PDF."));
        Button fb = button("", false), tb = button("", false);
        Runnable show = () -> {
            fb.setText("From:  " + Db.prettyDay(from[0]));
            tb.setText("To:  " + Db.prettyDay(to[0]));
        };
        show.run();
        fb.setOnClickListener(v -> pickDate("From which day?", from[0], d -> { from[0] = d; show.run(); }));
        tb.setOnClickListener(v -> pickDate("To which day?", to[0], d -> { to[0] = d; show.run(); }));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.setMargins(0, dp(8), 0, 0);
        box.addView(fb, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, dp(46));
        lp2.setMargins(0, dp(8), 0, dp(6));
        box.addView(tb, lp2);
        box.addView(switchRow("\uD83D\uDDBC\uFE0F  Include the pictures", pdfPics, true, on -> pdfPics = on));
        new GlassBuilder()
                .setTitle("\uD83D\uDCC5 Which days?")
                .setView(box)
                .setPositiveButton("Make the PDF", (d, x) -> {
                    String a = from[0], b = to[0];
                    if (a.compareTo(b) > 0) {
                        String t = a;
                        a = b;
                        b = t;
                    }
                    pdfFrom = a;
                    pdfTo = b;
                    if (PdfExport.storiesFor(db, pdfMode, a, b).isEmpty()) {
                        toast("No news saved between these days");
                        return;
                    }
                    choosePdfFile();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private interface OnDay {
        void picked(String day);
    }

    /** A small glass month calendar: ‹ month › and the days; days with saved news are bold. */
    private void pickDate(String title, String current, OnDay done) {
        java.util.Set<String> withNews = new java.util.HashSet<>();
        for (String[] d : db.days()) withNews.add(d[0]);
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).parse(current));
        } catch (java.text.ParseException | RuntimeException ignored) {
            // today
        }
        cal.set(Calendar.DAY_OF_MONTH, 1);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        Object[] sheet = new Object[1];
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            box.removeAllViews();
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView prev = text("\u2039", 26, PRIMARY, true), next = text("\u203A", 26, PRIMARY, true);
            prev.setPadding(dp(14), 0, dp(14), dp(4));
            next.setPadding(dp(14), 0, dp(14), dp(4));
            TextView month = text(new java.text.SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(cal.getTime()), 17, INK, true);
            month.setGravity(Gravity.CENTER);
            head.addView(prev);
            head.addView(month, new LinearLayout.LayoutParams(0, -2, 1));
            head.addView(next);
            prev.setOnClickListener(v -> { cal.add(Calendar.MONTH, -1); draw[0].run(); });
            next.setOnClickListener(v -> { cal.add(Calendar.MONTH, 1); draw[0].run(); });
            box.addView(head);
            LinearLayout wk = new LinearLayout(this);
            for (String d : new String[]{"S", "M", "T", "W", "T", "F", "S"}) {
                TextView t = text(d, 12, SUB, true);
                t.setGravity(Gravity.CENTER);
                wk.addView(t, new LinearLayout.LayoutParams(0, dp(26), 1));
            }
            box.addView(wk);
            Calendar c = (Calendar) cal.clone();
            int lead = c.get(Calendar.DAY_OF_WEEK) - 1, max = c.getActualMaximum(Calendar.DAY_OF_MONTH);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            String today = Db.today();
            LinearLayout row = null;
            for (int cell = 0; cell < lead + max; cell++) {
                if (cell % 7 == 0) {
                    row = new LinearLayout(this);
                    box.addView(row);
                }
                if (cell < lead) {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(40), 1));
                    continue;
                }
                c.set(Calendar.DAY_OF_MONTH, cell - lead + 1);
                String day = f.format(c.getTime());
                boolean sel = day.equals(current), has = withNews.contains(day), future = day.compareTo(today) > 0;
                TextView t = text(String.valueOf(cell - lead + 1), 15, future ? SUB : sel ? 0xFFFFFFFF : INK, has || sel);
                t.setGravity(Gravity.CENTER);
                if (sel) t.setBackground(round(PRIMARY, 20, PRIMARY));
                else if (has) t.setBackground(round(SOFT, 20, LINE));
                if (!future) t.setOnClickListener(v -> {
                    if (sheet[0] instanceof DialogInterface) ((DialogInterface) sheet[0]).dismiss();
                    done.picked(day);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(t, lp);
            }
            for (int cell = lead + max; cell % 7 != 0; cell++) row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(40), 1));
        };
        draw[0].run();
        sheet[0] = new GlassBuilder().setTitle(title).setView(box).setNegativeButton("Cancel", null).show();
    }

    private EditText syncRepoEdit, syncTokenEdit;
    private TextView syncStatus;

    private void saveSettingsText() {
        if (syncRepoEdit != null) pr.setSyncRepo(syncRepoEdit.getText().toString());
        if (syncTokenEdit != null && !syncTokenEdit.getText().toString().trim().equals(pr.syncToken())) {
            pr.setSyncToken(syncTokenEdit.getText().toString());
        }
        if (myWordsEdit != null) pr.setMyWords(myWordsEdit.getText().toString().trim());
        if (blockedEdit != null) pr.setBlockedWords(blockedEdit.getText().toString().trim());
        if (keyEdit != null) pr.setGeminiKey(keyEdit.getText().toString().trim());
        if (meaningKeyEdit != null) pr.setMeaningKey(meaningKeyEdit.getText().toString().trim());
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (screen == 2) saveSettingsText();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE) {
            if (res == RESULT_OK && data != null && researchBox != null) {
                ArrayList<String> said = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (said != null && !said.isEmpty()) {
                    String old = researchBox.getText().toString().trim();
                    researchBox.setText(old.isEmpty() ? said.get(0) : old + " " + said.get(0));
                    researchBox.setSelection(researchBox.getText().length());
                }
            }
            return;
        }
        if ((req != REQ_EXPORT && req != REQ_EXPORT_PDF) || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_EXPORT_PDF) {
            toast("Making the PDF\u2026");
            List<Long> ids = new ArrayList<>();
            new Thread(() -> {
                String msg;
                boolean ok = false;
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) throw new IOException("cannot open file");
                    int mode = pdfMode;
                    int n = PdfExport.write(getApplicationContext(), db, os, mode, pdfFrom, pdfTo, pdfPics, ids);
                    msg = mode == PdfExport.WORDS_ONLY ? "PDF saved with " + n + (n == 1 ? " word" : " words")
                            : "PDF saved with " + n + (n == 1 ? " story" : " stories");
                    ok = true;
                } catch (IOException | RuntimeException e) {
                    msg = "PDF failed: " + e.getMessage();
                }
                String m = msg;
                boolean saved = ok;
                runOnUiThread(() -> {
                    toast(m);
                    if (saved && !ids.isEmpty() && !isFinishing()) askRemoveExported(ids);
                });
            }).start();
            return;
        }
        new Thread(() -> {
            String msg;
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) throw new IOException("cannot open file");
                os.write(db.exportText().getBytes(StandardCharsets.UTF_8));
                msg = "Exported " + db.countAll() + " news";
            } catch (IOException | RuntimeException e) {
                msg = "Export failed: " + e.getMessage();
            }
            String m = msg;
            runOnUiThread(() -> toast(m));
        }).start();
    }

    /** The Deleted page's bar: "N deleted stories · Delete all forever", or while selecting "N selected · ✕ · Delete forever". */
    private void showBinBar() {
        if (binBar == null) return;
        int total = 0;
        for (Row r : rows) if (r.news != null) total++;
        if (total == 0 || (!binMode && !binSelecting)) {   // other pages show the bar only while selecting
            binBar.setVisibility(View.GONE);
            return;
        }
        if (binSelecting) {
            binCount.setText(binSel.size() + " selected");
            binAll.setText(binMode ? "\uD83D\uDDD1\uFE0F  Delete forever" : "\uD83D\uDDD1\uFE0F  Delete");
            binCancel.setVisibility(View.VISIBLE);
        } else {
            binCount.setText(total + (total == 1 ? " deleted story \u2014 hold one to select" : " deleted stories \u2014 hold one to select"));
            binAll.setText("\uD83D\uDDD1\uFE0F  Delete all forever");
            binCancel.setVisibility(View.GONE);
        }
        binBar.setVisibility(View.VISIBLE);
    }

    private void endBinSelect() {
        binSel.clear();
        binSelecting = false;
        showBinBar();
        adapter.notifyDataSetChanged();
    }

    /** Deletes the selected stories for good (on the PC too). Asked first. */
    private void askDeleteSelected() {
        List<Long> ids = new ArrayList<>(binSel);
        int n = ids.size();
        if (n == 0) return;
        if (!binMode) {                 // a news page: the selected stories go to 🗑️ Deleted, where they can be restored
            new GlassBuilder()
                    .setTitle("\uD83D\uDDD1\uFE0F Delete " + n + (n == 1 ? " story?" : " stories?"))
                    .setMessage("They move to \uD83D\uDDD1\uFE0F Deleted (in the \u2630 menu), where you can restore them or delete them forever. "
                            + "Your saved words and their meanings stay.")
                    .setPositiveButton("Delete", (d, x) -> {
                        for (long id : ids) db.delete(id);
                        binSel.clear();
                        binSelecting = false;
                        changed();
                        reload();
                        syncNow(false);
                        toast("Moved " + n + (n == 1 ? " story" : " stories") + " to Deleted");
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        new GlassBuilder()
                .setTitle("\uD83D\uDDD1\uFE0F Delete forever?")
                .setMessage(n + (n == 1 ? " selected story" : " selected stories") + " will be removed for good, here and on your PC. "
                        + "They can't be restored after this. Your saved words and their meanings stay.")
                .setPositiveButton("Delete", (d, x) -> {
                    for (long id : ids) db.deleteForever(id);
                    binSel.clear();
                    binSelecting = false;
                    changed();
                    reload();
                    syncNow(false);
                    toast("Deleted " + n + (n == 1 ? " story" : " stories") + " forever");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** 🗑️ Deleted page: removes every deleted story for good (on the PC too). Asked first. */
    private void askEmptyBin() {
        List<Db.News> bin = db.deleted();
        int n = bin.size();
        if (n == 0) return;
        new GlassBuilder()
                .setTitle("\uD83D\uDDD1\uFE0F Delete all forever?")
                .setMessage("All " + n + (n == 1 ? " deleted story" : " deleted stories") + " will be removed for good, here and "
                        + "on your PC. They can't be restored after this. Your saved words and their meanings stay.")
                .setPositiveButton("Delete all", (d, x) -> {
                    for (Db.News s : bin) db.deleteForever(s.id);
                    changed();
                    reload();
                    syncNow(false);
                    toast("Deleted " + n + (n == 1 ? " story" : " stories") + " forever");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The news is in the PDF now: remove it from the app to free the space? (asked every time; also on the PC) */
    private void askRemoveExported(List<Long> ids) {
        int n = ids.size();
        new GlassBuilder()
                .setTitle("\uD83D\uDDD1\uFE0F Remove the exported news?")
                .setMessage(n + (n == 1 ? " story" : " stories") + " from " + Db.prettyDay(pdfFrom) + " to " + Db.prettyDay(pdfTo)
                        + " are in the PDF now. Remove them from the app to free space? They will be removed from your PC too. "
                        + "Your saved words and their meanings stay.")
                .setPositiveButton("Remove", (d, x) -> {
                    for (long id : ids) db.deleteForever(id);
                    changed();
                    if (screen == 0) reload();
                    syncNow(false);
                    toast("Removed " + n + (n == 1 ? " story" : " stories") + " \u2014 they are in your PDF");
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static String themeLabel(String t) {
        if (t.equals("light")) return "\u2600\uFE0F Light";
        if (t.equals("dark")) return "\uD83C\uDF19 Dark";
        return "Same as phone";
    }

    private static String keepLabel(int days) {
        if (days <= 0) return "Forever";
        if (days == 365) return "1 year";
        return days + " days";
    }

    // ================================================================== small view helpers

    private interface OnSwitch {
        void changed(boolean on);
    }

    private LinearLayout section(LinearLayout parent, String title) {
        TextView t = text(title.toUpperCase(Locale.ENGLISH), 12.5f, PRIMARY, true);
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(4), dp(22), 0, dp(8));
        parent.addView(t);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(CARD, 14, LINE));
        box.setPadding(dp(14), dp(6), dp(14), dp(12));
        parent.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private View switchRow(String label, boolean on, boolean enabled, OnSwitch cb) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(15);
        s.setTextColor(INK);
        s.setChecked(on);
        s.setEnabled(enabled);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((b, v) -> cb.changed(v));
        return s;
    }

    private TextView clickRow(String label, View.OnClickListener l) {
        TextView t = text(label, 15, INK, false);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setBackground(ripple(new GradientDrawable()));
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    private TextView small(String s) {
        TextView t = text(s, 13, SUB, false);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(8), 0, dp(4));
        return t;
    }

    private EditText edit(String value, String hint, boolean secret) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(INK);
        e.setHintTextColor(0xFF94A3B8);
        e.setBackground(round(FIELD, 10, LINE));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (secret) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            e.setSingleLine(true);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(4));
        e.setLayoutParams(lp);
        return e;
    }

    private View backRow(Runnable r) {
        TextView t = text("←  Back", 16, PRIMARY, true);
        t.setPadding(dp(4), dp(12), dp(16), dp(12));
        t.setBackground(ripple(new GradientDrawable()));
        t.setOnClickListener(v -> {
            goingBack = true;
            r.run();
        });
        LinearLayout row = new LinearLayout(this);
        row.addView(t);
        return row;
    }

    /** A top-bar button showing one of the app's own icons (Settings, Calendar, Bengali meaning). */
    private View imgButton(int res, String what, View.OnClickListener l) {
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageResource(res);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(5), dp(5), dp(5), dp(5));
        iv.setContentDescription(what);
        iv.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), null, null));
        iv.setOnClickListener(l);
        press(iv);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(44)));
        return iv;
    }

    private TextView iconButton(String glyph, View.OnClickListener l) {
        TextView t = text(glyph, 19, BAR_INK, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), null, null));
        t.setOnClickListener(l);
        press(t);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        return t;
    }

    private TextView roundBtn(String glyph) {
        TextView t = text(glyph, 20, PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ripple(round(SOFT, 19, 0)));
        return t;
    }

    private TextView chip(String label, boolean selected, int color, View.OnClickListener l) {
        TextView t = text(label, 13.5f, selected ? 0xFFFFFFFF : INK, selected);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setBackground(ripple(round(selected ? ((color & 0x00FFFFFF) | 0xE0000000) : CARD, 18, selected ? 0x55FFFFFF : LINE)));   // glass pills
        t.setOnClickListener(l);
        press(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(4), 0, dp(4), 0);
        t.setLayoutParams(lp);
        return t;
    }

    private Button button(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setTextColor(filled ? 0xFFFFFFFF : PRIMARY);
        b.setBackground(ripple(round(filled ? BAR : CARD, 12, filled ? 0 : BTN_LINE)));
        press(b);
        return b;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Drawable round(int color, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        if ((color >>> 24) < 0xFF && (color >>> 24) > 0) {
            g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);       // glass: brighter at the top
            g.setColors(new int[]{lighter(color), color});
            radiusDp = Math.max(radiusDp, 14);
        } else {
            g.setColor(color);
        }
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x22000000), content, null);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ================================================================== dates and times

    private static String clock(int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, m);
        return new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(c.getTime());
    }

    private static String time(long t) {
        return new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date(t));
    }

    private static String dayLabel(String day) {
        String pretty;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day);
            pretty = new SimpleDateFormat("EEE, d MMM yyyy", Locale.ENGLISH).format(d);
        } catch (Exception e) {
            pretty = day;
        }
        if (day.equals(Db.today())) return "Today • " + pretty;
        if (day.equals(Db.daysAgo(1))) return "Yesterday • " + pretty;
        return pretty;
    }

    private static String when(long t) {
        String day = Db.dayOf(t);
        String clock = new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date(t));
        if (day.equals(Db.today())) return "today " + clock;
        if (day.equals(Db.daysAgo(1))) return "yesterday " + clock;
        return new SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(new Date(t));
    }

    private static String host(String link) {
        try {
            String h = Uri.parse(link).getHost();
            return h == null ? link : h.replaceFirst("^www\\.", "");
        } catch (RuntimeException e) {
            return link;
        }
    }
}

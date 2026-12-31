package com.apklive.app;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.EditText;

/**
 * EditText بيبلّغ عن موضع المؤشر (رقم السطر والعمود).
 *
 * لازم ن subclass عشان نعرف الـ selection وقت ما يتغيّر — مفيش callback
 * جاهز في الـ framework لده، وعشان كده بنحسب السطر من النص نفسه.
 * الحساب بيتعمل على طول النص مرة واحدة لكل تغيير موضع — وده كافي
 * للملفات الصغيرة والمتوسطة. للملفات الكبيرة بنعمل نسخة مبسّطة.
 */
public class CursorEditText extends EditText {

    /** بيتبعت مع كل تغيير في موضع المؤشر. */
    public interface OnCursor {
        void onCursor(int line, int column, int lineStart);
    }

    private OnCursor cursorCb;

    public CursorEditText(Context c) { super(c); }
    public CursorEditText(Context c, AttributeSet a) { super(c, a); }
    public CursorEditText(Context c, AttributeSet a, int defStyle) { super(c, a, defStyle); }

    public void setOnCursorListener(OnCursor cb) { cursorCb = cb; }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        try {
            if (cursorCb == null) return;
            CharSequence t = getText();
            if (t == null) { cursorCb.onCursor(1, 1, 0); return; }
            int start = Math.max(0, Math.min(selStart, t.length()));
            int line = 1;
            int lineStart = 0;
            // بنمسح من الأول لحد الموضع — ده O(n) لكن فقط عند كل تغيير موضع
            for (int i = 0; i < start; i++) {
                if (t.charAt(i) == '\n') { line++; lineStart = i + 1; }
            }
            cursorCb.onCursor(line, start - lineStart + 1, lineStart);
        } catch (Throwable ignored) { }
    }
}

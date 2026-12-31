package android.widget;

import android.content.Context;
import android.graphics.*;
import android.text.InputType;
import android.view.*;

/** One line to type in, always at its end. The window gives it the letters. */
public class EditText extends TextView {
    private CharSequence hint = "";
    private int hintColor = 0x88FFFFFF;
    private boolean secret;
    public EditText(Context c) { super(c); setFocusable(true); setFocusableInTouchMode(true); setClickable(true); setGravity(Gravity.CENTER_VERTICAL); setMaxLines(1); }
    public void setHint(CharSequence s) { hint = s; invalidate(); }
    public CharSequence getHint() { return hint; }
    public void setHintTextColor(int c) { hintColor = c; invalidate(); }
    public void setInputType(int t) { secret = (t & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0; invalidate(); }
    public int getInputType() { return InputType.TYPE_CLASS_TEXT; }
    public void type(int letter) { if (letter >= 32 && letter != 127 && length() < 200) setText(getText() + Character.toString(letter)); }
    public void rubOut() { String s = getText().toString(); if (!s.isEmpty()) setText(s.substring(0, s.offsetByCodePoints(s.length(), -1))); }
    public void paste(String s) { if (s != null) for (int c : s.strip().codePoints().toArray()) type(c); }
    @Override protected void onDraw(Canvas c) {
        String s = getText().toString();
        if (secret) s = "\u2022".repeat(s.length());
        Paint p = getPaint();
        Paint.FontMetricsInt m = p.getFontMetricsInt();
        float room = getWidth() - mPaddingLeft - mPaddingRight, wide = p.measureText(s), y = (getHeight() - m.ascent - m.descent) / 2f, x = mPaddingLeft + Math.min(0, room - wide - 4);
        c.save();
        c.clipRect((float) mPaddingLeft, 0, getWidth() - mPaddingRight, getHeight());
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(s.isEmpty() ? hintColor : getCurrentTextColor());
        c.drawText(s.isEmpty() ? hint.toString() : s, x, y, p);
        if (isFocused()) { p.setColor(getCurrentTextColor()); c.drawRect(x + wide + 1, y + m.ascent, x + wide + 3, y + m.descent, p); }
        c.restore();
    }
}

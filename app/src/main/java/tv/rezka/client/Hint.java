package tv.rezka.client;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.text.style.ReplacementSpan;
import java.util.regex.*;

/** Draws the remote buttons named in a hint as keys. The text itself stays readable to TalkBack. */
final class Hint {
    private static final Pattern KEY = Pattern.compile("(OK|← →|↑ ↓|Назад)( — )?");

    private Hint() {}

    static CharSequence of(Context context, String text) {
        SpannableString hint = new SpannableString(text);
        Matcher match = KEY.matcher(text);
        while (match.find()) {
            String name = match.group(1);
            int icon = name.equals("← →") ? R.drawable.key_horizontal
                    : name.equals("↑ ↓") ? R.drawable.key_vertical
                    : name.equals("Назад") ? R.drawable.key_back : 0;
            hint.setSpan(new Key(context, icon == 0 ? name : null, icon, match.group(2) != null),
                    match.start(), match.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return hint;
    }

    private static class Key extends ReplacementSpan {
        private final float dp;
        private final String name;
        private final Drawable icon;
        private final boolean labeled;

        Key(Context context, String name, int icon, boolean labeled) {
            dp = context.getResources().getDisplayMetrics().density;
            this.name = name;
            this.icon = icon == 0 ? null : context.getDrawable(icon).mutate();
            this.labeled = labeled;
        }

        private Paint lettering(Paint text) {
            Paint paint = new Paint(text);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(12 * dp);
            paint.setLetterSpacing(0);
            return paint;
        }

        private float width(Paint text) {
            return name == null ? 28 * dp : Math.max(28 * dp, lettering(text).measureText(name) + 12 * dp);
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) {
                // Make room for a key that is taller than the text around it.
                paint.getFontMetricsInt(fm);
                int middle = (fm.ascent + fm.descent) / 2;
                int half = (int) Math.ceil(11 * dp);
                fm.ascent = Math.min(fm.ascent, middle - half);
                fm.descent = Math.max(fm.descent, middle + half);
                fm.top = Math.min(fm.top, fm.ascent);
                fm.bottom = Math.max(fm.bottom, fm.descent);
            }
            return Math.round(width(paint) + (labeled ? 7 * dp : 0));
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                int top, int baseline, int bottom, Paint paint) {
            Paint.FontMetrics metrics = paint.getFontMetrics();
            float middle = baseline + (metrics.ascent + metrics.descent) / 2;
            float width = width(paint);
            Paint key = new Paint(Paint.ANTI_ALIAS_FLAG);
            key.setColor(paint.getColor() & 0xffffff | 0x38000000);
            canvas.drawRoundRect(x, middle - 11 * dp, x + width, middle + 11 * dp, 6 * dp, 6 * dp, key);
            if (icon == null) {
                Paint letters = lettering(paint);
                Paint.FontMetrics size = letters.getFontMetrics();
                canvas.drawText(name, x + (width - letters.measureText(name)) / 2,
                        middle - (size.ascent + size.descent) / 2, letters);
                return;
            }
            icon.setTint(paint.getColor());
            int left = Math.round(x + width / 2 - 7 * dp), above = Math.round(middle - 7 * dp);
            int size = Math.round(14 * dp);
            icon.setBounds(left, above, left + size, above + size);
            icon.draw(canvas);
        }
    }
}

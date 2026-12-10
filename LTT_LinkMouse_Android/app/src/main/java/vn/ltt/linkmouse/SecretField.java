package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

/** Ô nhập mã bảo mật có biểu tượng con mắt để hiện hoặc ẩn mã. */
final class SecretField extends FrameLayout {
    private final EditText edit;
    private final Eye eye;
    private boolean shown;

    SecretField(Context c, String value) {
        super(c);
        edit = Ui.field(c, value, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        edit.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 52), Ui.dp(c, 12));
        addView(edit, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        eye = new Eye(c);
        LayoutParams lp = new LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48), Gravity.END | Gravity.CENTER_VERTICAL);
        addView(eye, lp);
        eye.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { setShown(!shown); }
        });
    }

    void setShown(boolean s) {
        shown = s;
        int sel = edit.getSelectionEnd();
        edit.setInputType(InputType.TYPE_CLASS_TEXT | (s ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
        if (sel >= 0) edit.setSelection(Math.min(sel, edit.getText().length()));
        eye.invalidate();
    }

    String getText() { return edit.getText().toString(); }
    void setText(String s) { edit.setText(s); }
    EditText edit() { return edit; }

    private final class Eye extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Eye(Context c) { super(c); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, r = Ui.dp(getContext(), 11);
            p.setColor(shown ? Ui.CYAN : Ui.MUTED);
            p.setStrokeWidth(Ui.dp(getContext(), 2));
            p.setStyle(Paint.Style.STROKE);
            Path eyePath = new Path();
            eyePath.moveTo(cx - r, cy);
            eyePath.quadTo(cx, cy - r * 1.15f, cx + r, cy);
            eyePath.quadTo(cx, cy + r * 1.15f, cx - r, cy);
            canvas.drawPath(eyePath, p);
            p.setStyle(shown ? Paint.Style.FILL : Paint.Style.STROKE);
            canvas.drawCircle(cx, cy, r * 0.38f, p);
            if (!shown) {
                p.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - r * 0.8f, cy + r * 0.85f, cx + r * 0.8f, cy - r * 0.85f, p);
            }
        }
    }
}

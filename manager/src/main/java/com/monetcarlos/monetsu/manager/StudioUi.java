package com.monetcarlos.monetsu.manager;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

final class StudioUi {

    private StudioUi() {}

    static final class Glyph extends View {
        void tint(int color) { paint.setColor(color); }
        private final String name;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outline = new Path();

        Glyph(Context context) { this(context, "info", context.getColor(R.color.link)); }

        Glyph(Context context, String name, int color) {
            super(context);
            this.name = name;
            paint.setColor(color);
            paint.setStrokeWidth(1.75f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            drawAt(canvas, getWidth(), getHeight(), getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
        }

        void drawAt(Canvas canvas, float width, float height, boolean rtl) {
            float size = Math.min(Math.min(width, height), 23 * getResources().getDisplayMetrics().density);
            canvas.save();
            canvas.translate((width - size) / 2, (height - size) / 2);
            canvas.scale(size / 24f, size / 24f);
            if (rtl && ("back".equals(name) || "chevron".equals(name))) {
                canvas.scale(-1f, 1f, 12f, 12f);
            }
            switch (name) {
                case "home" -> {
                    path(canvas, 3, 11, 12, 3.5f, 21, 11);
                    path(canvas, 5.5f, 10, 5.5f, 20.5f, 10, 20.5f, 10, 15, 14, 15, 14, 20.5f, 18.5f, 20.5f, 18.5f, 10);
                }
                case "heart" -> {
                    outline.rewind();
                    outline.moveTo(12, 20);
                    outline.cubicTo(9, 17.5f, 3.5f, 13.5f, 3.5f, 9.2f);
                    outline.cubicTo(3.5f, 4.8f, 9.3f, 3.6f, 12, 7.5f);
                    outline.cubicTo(14.7f, 3.6f, 20.5f, 4.8f, 20.5f, 9.2f);
                    outline.cubicTo(20.5f, 13.5f, 15, 17.5f, 12, 20);
                    canvas.drawPath(outline, paint);
                }
                case "works" -> {
                    SmoothCorners.draw(canvas, 4, 5, 20, 19, 2, paint);
                    canvas.drawCircle(15, 9, 1.5f, paint);
                    path(canvas, 4, 16, 9, 11, 13, 15, 16, 12, 20, 16);
                }
                case "lock" -> {
                    SmoothCorners.draw(canvas, 6.5f, 10.3f, 17.5f, 20, 2, paint);
                    canvas.drawArc(8.5f, 4, 15.5f, 12, 180, 180, false, paint);
                    canvas.drawLine(12, 14.4f, 12, 16.4f, paint);
                }
                case "unlock" -> {
                    SmoothCorners.draw(canvas, 6.5f, 10.3f, 17.5f, 20, 2, paint);
                    canvas.drawArc(8.5f, 3.5f, 15.5f, 11.5f, 180, 170, false, paint);
                    canvas.drawLine(8.5f, 7.5f, 8.5f, 10.3f, paint);
                    canvas.drawLine(12, 14.4f, 12, 16.4f, paint);
                }
                case "search" -> {
                    canvas.drawCircle(10.5f, 10.5f, 5.75f, paint);
                    canvas.drawLine(14.6f, 14.6f, 20f, 20f, paint);
                }
                case "filter" -> {
                    canvas.drawLine(4, 6, 20, 6, paint);
                    canvas.drawLine(7, 12, 17, 12, paint);
                    canvas.drawLine(10, 18, 14, 18, paint);
                }
                case "scan" -> {
                    path(canvas, 4, 8, 4, 4, 8, 4);
                    path(canvas, 16, 4, 20, 4, 20, 8);
                    path(canvas, 20, 16, 20, 20, 16, 20);
                    path(canvas, 8, 20, 4, 20, 4, 16);
                    canvas.drawLine(7, 12, 17, 12, paint);
                }
                case "camera" -> {
                    path(canvas, 3.5f, 7.5f, 7.5f, 7.5f, 9, 5, 15, 5, 16.5f, 7.5f, 20.5f, 7.5f,
                        20.5f, 19, 3.5f, 19, 3.5f, 7.5f);
                    canvas.drawCircle(12, 13, 3.1f, paint);
                }
                case "wall" -> {
                    SmoothCorners.draw(canvas, 7, 2.8f, 17, 21.2f, 2.1f, paint);
                    path(canvas, 7, 15, 11, 11, 14, 14, 17, 11);
                }
                case "tools" -> {
                    SmoothCorners.draw(canvas, 4, 4, 10, 10, 1, paint);
                    SmoothCorners.draw(canvas, 14, 4, 20, 10, 1, paint);
                    SmoothCorners.draw(canvas, 4, 14, 10, 20, 1, paint);
                    canvas.drawCircle(17, 17, 3, paint);
                }
                case "import" -> {
                    path(canvas, 12, 3, 12, 15);
                    path(canvas, 8, 11, 12, 15, 16, 11);
                    path(canvas, 4, 16, 4, 20, 20, 20, 20, 16);
                }
                case "play" -> {
                    canvas.drawCircle(12, 12, 8.5f, paint);
                    path(canvas, 10, 8, 16, 12, 10, 16, 10, 8);
                }
                case "theme" -> {
                    path(canvas, 3.5f, 8, 9, 8, 11, 5, 20.5f, 5, 20.5f, 19, 3.5f, 19, 3.5f, 8);
                    path(canvas, 8, 14, 16, 14);
                }
                case "icons" -> {
                    SmoothCorners.draw(canvas, 4, 4, 20, 20, 4, paint);
                    path(canvas, 7.5f, 15.5f, 14.5f, 8.5f, 16.5f, 10.5f, 9.5f, 17.5f, 7, 18, 7.5f, 15.5f);
                }
                case "pencil" -> {
                    path(canvas, 6, 15.5f, 14.9f, 6.6f, 17.4f, 9.1f, 8.5f, 18, 5.4f, 18.6f, 6, 15.5f);
                    path(canvas, 13.2f, 8.3f, 15.7f, 10.8f);
                }
                case "history" -> {
                    canvas.drawCircle(12, 12, 8.5f, paint);
                    path(canvas, 12, 7, 12, 12, 15.5f, 14);
                }
                case "person" -> {
                    canvas.drawCircle(12, 7.5f, 3.6f, paint);
                    canvas.drawArc(4.5f, 13.5f, 19.5f, 26, 185, 170, false, paint);
                }
                case "people" -> {
                    canvas.drawCircle(8, 8, 2.9f, paint);
                    canvas.drawCircle(17, 8.5f, 2.5f, paint);
                    outline.rewind();
                    outline.moveTo(2.8f, 19.2f);
                    outline.cubicTo(2.8f, 12.6f, 13.2f, 12.6f, 13.2f, 19.2f);
                    outline.moveTo(14.1f, 14.9f);
                    outline.cubicTo(16.9f, 13.2f, 21.2f, 14.5f, 21.2f, 19.2f);
                    canvas.drawPath(outline, paint);
                }
                case "chat" -> {
                    SmoothCorners.draw(canvas, 3, 4.5f, 21, 16.5f, 5, paint);
                    path(canvas, 8, 16.5f, 7, 20, 13, 16.5f);
                }
                case "code" -> {
                    path(canvas, 8, 7, 3, 12, 8, 17);
                    path(canvas, 16, 7, 21, 12, 16, 17);
                    canvas.drawLine(14, 5, 10, 19, paint);
                }
                case "plug" -> {
                    path(canvas, 8.7f, 3.5f, 8.7f, 8.5f);
                    path(canvas, 15.3f, 3.5f, 15.3f, 8.5f);
                    outline.rewind();
                    outline.moveTo(5, 8.5f);
                    outline.lineTo(19, 8.5f);
                    outline.moveTo(6.4f, 8.5f);
                    outline.lineTo(6.4f, 12.3f);
                    outline.cubicTo(6.4f, 15.9f, 8.7f, 17.6f, 12, 17.6f);
                    outline.cubicTo(15.3f, 17.6f, 17.6f, 15.9f, 17.6f, 12.3f);
                    outline.lineTo(17.6f, 8.5f);
                    outline.moveTo(12, 17.6f);
                    outline.lineTo(12, 21);
                    canvas.drawPath(outline, paint);
                }
                case "help" -> {
                    canvas.drawCircle(12, 12, 8.5f, paint);
                    outline.rewind();
                    outline.moveTo(9.5f, 9);
                    outline.cubicTo(10, 6.5f, 14.5f, 6.5f, 14.5f, 9.5f);
                    outline.cubicTo(14.5f, 11.5f, 12, 11.6f, 12, 13.4f);
                    canvas.drawPath(outline, paint);
                    canvas.drawPoint(12, 16.5f, paint);
                }
                case "license" -> {
                    path(canvas, 6, 3, 14, 3, 18.5f, 7.5f, 18.5f, 21, 6, 21, 6, 3);
                    path(canvas, 14, 3, 14, 7.5f, 18.5f, 7.5f);
                    canvas.drawLine(9, 12, 15.5f, 12, paint);
                    canvas.drawLine(9, 16, 15.5f, 16, paint);
                }
                case "update" -> {
                    path(canvas, 8, 8.1f, 12, 4.1f, 16, 8.1f);
                    canvas.drawLine(12, 4.1f, 12, 14.8f, paint);
                    outline.rewind();
                    outline.moveTo(4.5f, 12.8f);
                    outline.lineTo(4.5f, 16.8f);
                    outline.cubicTo(4.5f, 19.5f, 5.3f, 20.1f, 7.8f, 20.1f);
                    outline.lineTo(16.2f, 20.1f);
                    outline.cubicTo(18.7f, 20.1f, 19.5f, 19.5f, 19.5f, 16.8f);
                    outline.lineTo(19.5f, 12.8f);
                    canvas.drawPath(outline, paint);
                }
                case "language" -> {
                    canvas.drawCircle(12, 12, 8.5f, paint);
                    canvas.drawOval(8.3f, 3.5f, 15.7f, 20.5f, paint);
                    canvas.drawLine(3.5f, 12, 20.5f, 12, paint);
                }
                case "gear" -> {
                    canvas.drawCircle(12, 12, 6.5f, paint);
                    canvas.drawCircle(12, 12, 2.4f, paint);
                    for (int index = 0; index < 8; index++) {
                        canvas.save();
                        canvas.rotate(index * 45f, 12, 12);
                        canvas.drawLine(12, 3.5f, 12, 5.2f, paint);
                        canvas.restore();
                    }
                }
                case "discover" -> {
                    canvas.drawCircle(12, 12, 9.1f, paint);
                    path(canvas, 15.9f, 8.1f, 13.7f, 13.7f, 8.1f, 15.9f, 10.3f, 10.3f, 15.9f, 8.1f);
                }
                case "file" -> {
                    path(canvas, 6, 3.5f, 14, 3.5f, 19, 8.5f, 19, 20.5f, 5, 20.5f, 5, 3.5f, 6, 3.5f);
                    path(canvas, 14, 3.5f, 14, 8.5f, 19, 8.5f);
                    path(canvas, 8.5f, 13, 15.5f, 13);
                    path(canvas, 8.5f, 16.6f, 14.2f, 16.6f);
                }
                case "folder" -> path(canvas, 3.5f, 19, 3.5f, 5, 10, 5, 12, 7.5f, 20.5f, 7.5f,
                    20.5f, 19, 3.5f, 19);
                case "sort" -> {
                    path(canvas, 5, 6.5f, 19, 6.5f);
                    path(canvas, 8, 12, 16, 12);
                    path(canvas, 10.5f, 17.5f, 13.5f, 17.5f);
                }
                case "fullscreen" -> {
                    path(canvas, 4.5f, 9, 4.5f, 4.5f, 9, 4.5f);
                    path(canvas, 15, 4.5f, 19.5f, 4.5f, 19.5f, 9);
                    path(canvas, 19.5f, 15, 19.5f, 19.5f, 15, 19.5f);
                    path(canvas, 9, 19.5f, 4.5f, 19.5f, 4.5f, 15);
                }
                case "exit-fullscreen" -> {
                    path(canvas, 4.5f, 9, 9, 9, 9, 4.5f);
                    path(canvas, 15, 4.5f, 15, 9, 19.5f, 9);
                    path(canvas, 19.5f, 15, 15, 15, 15, 19.5f);
                    path(canvas, 9, 19.5f, 9, 15, 4.5f, 15);
                }
                case "check" -> path(canvas, 5.8f, 12.2f, 10.1f, 16.3f, 18.4f, 7.9f);
                case "chevron" -> path(canvas, 9, 6, 15, 12, 9, 18);
                case "chevron_down" -> path(canvas, 6, 9, 12, 15, 18, 9);
                case "drag_handle" -> {
                    path(canvas, 6, 8, 18, 8);
                    path(canvas, 6, 12, 18, 12);
                    path(canvas, 6, 16, 18, 16);
                }
                case "back" -> path(canvas, 15, 6, 9, 12, 15, 18);
                case "arrow" -> {
                    path(canvas, 5, 12, 18, 12);
                    path(canvas, 13, 7, 18, 12, 13, 17);
                }
                case "close" -> {
                    path(canvas, 7.5f, 7.5f, 16.5f, 16.5f);
                    path(canvas, 16.5f, 7.5f, 7.5f, 16.5f);
                }
                case "trash" -> {
                    path(canvas, 5, 7, 19, 7);
                    path(canvas, 7, 7, 8, 20, 16, 20, 17, 7);
                    path(canvas, 10, 7, 10, 4, 14, 4, 14, 7);
                    path(canvas, 12, 11, 12, 16);
                }
                case "copy" -> {
                    SmoothCorners.draw(canvas, 9, 8.5f, 20, 20.5f, 2.5f, paint);
                    path(canvas, 5.5f, 15, 4, 15, 4, 4, 15, 4, 15, 5.5f);
                }
                case "archive-choice" -> {
                    paint.setColor(getContext().getColor(isSelected() ? R.color.link : R.color.chevron));
                    canvas.drawCircle(12, 12, 8.5f, paint);
                    if (isSelected()) path(canvas, 8.3f, 12.2f, 10.8f, 14.7f, 15.7f, 9.6f);
                }
                case "more" -> {
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(5.5f, 12, 1.65f, paint);
                    canvas.drawCircle(12, 12, 1.65f, paint);
                    canvas.drawCircle(18.5f, 12, 1.65f, paint);
                    paint.setStyle(Paint.Style.STROKE);
                }
                case "sound" -> {
                    path(canvas, 4, 9, 8, 9, 12, 5, 12, 19, 8, 15, 4, 15, 4, 9);
                    canvas.drawArc(9, 8, 18, 16, -52, 104, false, paint);
                    canvas.drawArc(7, 4.5f, 22, 19.5f, -52, 104, false, paint);
                }
                case "notification_banner" -> {
                    SmoothCorners.draw(canvas, 3.5f, 6, 20.5f, 14.5f, 3.3f, paint);
                    path(canvas, 7, 10.25f, 9, 10.25f);
                    path(canvas, 12, 10.25f, 17, 10.25f);
                    path(canvas, 8, 18, 16, 18);
                }
                case "notification_stack" -> {
                    SmoothCorners.draw(canvas, 4, 4.5f, 20, 14, 2.6f, paint);
                    path(canvas, 7.5f, 9.25f, 16.5f, 9.25f);
                    path(canvas, 6.5f, 17.5f, 17.5f, 17.5f);
                    path(canvas, 8.5f, 21, 15.5f, 21);
                }
                case "app_grid" -> {
                    SmoothCorners.draw(canvas, 4.5f, 4.5f, 10.5f, 10.5f, 1.6f, paint);
                    SmoothCorners.draw(canvas, 13.5f, 4.5f, 19.5f, 10.5f, 1.6f, paint);
                    SmoothCorners.draw(canvas, 4.5f, 13.5f, 10.5f, 19.5f, 1.6f, paint);
                    SmoothCorners.draw(canvas, 13.5f, 13.5f, 19.5f, 19.5f, 1.6f, paint);
                }
                case "vibration" -> {
                    SmoothCorners.draw(canvas, 8, 4, 16, 20, 2.3f, paint);
                    path(canvas, 5, 8.5f, 5, 15.5f);
                    path(canvas, 2.5f, 10.5f, 2.5f, 13.5f);
                    path(canvas, 19, 8.5f, 19, 15.5f);
                    path(canvas, 21.5f, 10.5f, 21.5f, 13.5f);
                }
                case "flash" -> {
                    path(canvas, 13.3f, 3.5f, 6.5f, 13, 11.2f, 13, 10.7f, 20.5f,
                        17.5f, 11, 12.8f, 11, 13.3f, 3.5f);
                }
                case "add" -> {
                    path(canvas, 12, 5, 12, 19);
                    path(canvas, 5, 12, 19, 12);
                }
                case "refresh" -> {
                    canvas.drawArc(4.8f, 4.8f, 19.2f, 19.2f, 35, 279, false, paint);
                    path(canvas, 18.5f, 4.5f, 18.5f, 9.4f, 13.6f, 9.4f);
                }
                case "compress" -> {
                    path(canvas, 4, 10, 10, 10, 10, 4);
                    path(canvas, 20, 14, 14, 14, 14, 20);
                    path(canvas, 5, 5, 10, 10);
                    path(canvas, 19, 19, 14, 14);
                }
                case "color" -> {
                    path(canvas, 9, 9, 15, 15);
                    path(canvas, 10, 10, 15.5f, 4.5f, 19.5f, 8.5f, 14, 14, 8, 20, 4, 20, 4, 16, 10, 10);
                }
                case "subject" -> {
                    path(canvas, 4.5f, 8, 4.5f, 5, 8, 5);
                    path(canvas, 19.5f, 8, 19.5f, 5, 16, 5);
                    path(canvas, 4.5f, 16, 4.5f, 19, 8, 19);
                    path(canvas, 19.5f, 16, 19.5f, 19, 16, 19);
                    canvas.drawCircle(12, 10, 2.3f, paint);
                    canvas.drawArc(8, 13, 16, 19, 185, 170, false, paint);
                }
                case "cut" -> {
                    canvas.drawCircle(6.5f, 7, 3, paint);
                    canvas.drawCircle(6.5f, 17, 3, paint);
                    path(canvas, 9, 8.5f, 20, 17);
                    path(canvas, 9, 15.5f, 20, 7);
                }
                default -> {
                    canvas.drawCircle(12, 12, 8.5f, paint);
                    path(canvas, 12, 11, 12, 16);
                    canvas.drawPoint(12, 7.5f, paint);
                }
            }
            canvas.restore();
        }

        private void path(Canvas canvas, float... coordinates) {
            outline.rewind();
            outline.moveTo(coordinates[0], coordinates[1]);
            for (int index = 2; index < coordinates.length; index += 2) outline.lineTo(coordinates[index], coordinates[index + 1]);
            canvas.drawPath(outline, paint);
        }
    }
}

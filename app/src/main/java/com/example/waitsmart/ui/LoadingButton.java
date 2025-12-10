package com.example.waitsmart.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.graphics.Canvas;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.CircularProgressDrawable;

import com.example.waitsmart.R;

/**
 * A button that can show an inline loading indicator while disabling further clicks.
 */
public class LoadingButton extends AppCompatButton {

    private boolean isLoading = false;
    private CharSequence originalText = "";
    private CircularProgressDrawable progressDrawable;

    public LoadingButton(Context context) {
        super(context);
        init();
    }

    public LoadingButton(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public LoadingButton(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        progressDrawable = new CircularProgressDrawable(getContext());
        progressDrawable.setStyle(CircularProgressDrawable.LARGE);
        progressDrawable.setStrokeWidth(6f);
        progressDrawable.setCenterRadius(30f);
        // Use current text color for best contrast on any background
        progressDrawable.setColorSchemeColors(getCurrentTextColor());
    }

    public void showLoading(boolean loading) {
        if (loading == isLoading) {
            return;
        }

        isLoading = loading;

        if (loading) {
            originalText = getText();
            setEnabled(false);
            // Hide text so spinner can be centered
            setText("");
            progressDrawable.start();
            invalidate();
        } else {
            setEnabled(true);
            progressDrawable.stop();
            setText(originalText);
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (isLoading) {
            // Draw centered spinner
            int width = getWidth();
            int height = getHeight();
            int size = (int) (Math.min(width, height) * 0.5f);
            int left = (width - size) / 2;
            int top = (height - size) / 2;
            int right = left + size;
            int bottom = top + size;
            progressDrawable.setColorSchemeColors(getCurrentTextColor());
            progressDrawable.setBounds(left, top, right, bottom);
            progressDrawable.draw(canvas);
        } else {
            super.onDraw(canvas);
        }
    }

    public boolean isLoading() {
        return isLoading;
    }
}


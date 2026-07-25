package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.R;

/**
 * A {@link RecyclerView} that stops growing past a fraction of the screen and scrolls instead.
 *
 * <p>The choice panel sits below the journal and is sized to its content, which is fine at two
 * options and ruinous at eight: a {@code wrap_content} panel would push the journal down to a
 * couple of visible lines, and the journal is the game. {@code RecyclerView} has no
 * {@code maxHeight}, and neither does the {@code LinearLayout} it lives in, so the cap has to be
 * applied in {@code onMeasure}.</p>
 *
 * <p>The fraction is of the window height rather than a fixed dp, because the panel's job is to
 * leave the journal a usable share of whatever screen it is on.</p>
 */
public class MaxHeightRecyclerView extends RecyclerView {

    private static final float DEFAULT_FRACTION = 0.45f;

    private float maxHeightFraction = DEFAULT_FRACTION;

    public MaxHeightRecyclerView(@NonNull Context context) {
        super(context);
    }

    public MaxHeightRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MaxHeightRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs,
                                 int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        if (attrs == null) {
            return;
        }
        TypedArray values =
                context.obtainStyledAttributes(attrs, R.styleable.MaxHeightRecyclerView);
        try {
            maxHeightFraction = values.getFloat(
                    R.styleable.MaxHeightRecyclerView_maxHeightFraction, DEFAULT_FRACTION);
        } finally {
            values.recycle();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int windowHeight = getResources().getDisplayMetrics().heightPixels;
        int cap = (int) (windowHeight * maxHeightFraction);
        // AT_MOST rather than EXACTLY: a short panel still wraps its content, and only a panel
        // that would exceed the cap gets clipped to it and becomes scrollable.
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
    }
}

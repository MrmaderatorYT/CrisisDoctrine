package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.R;

/**
 * A list that is exactly {@code visibleItems} rows tall and scrolls the rest.
 *
 * <p>The choice panel was capped at a fraction of the window instead, which is the wrong unit for
 * the job. A fraction gives a different number of visible options on every device — four on a tall
 * phone, two and a half on a short one — and it can cut a row in half, which reads as a rendering
 * bug rather than as "there is more below". Sizing by row count means the panel is the same shape
 * everywhere and always ends on a boundary.</p>
 *
 * <p>Below the threshold the list still wraps its content, so a two-option panel is two options
 * tall rather than padded out to three.</p>
 */
public class PeekRecyclerView extends RecyclerView {

    private static final int DEFAULT_VISIBLE_ITEMS = 3;

    private int visibleItems = DEFAULT_VISIBLE_ITEMS;

    public PeekRecyclerView(@NonNull Context context) {
        super(context);
    }

    public PeekRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PeekRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs,
                            int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        if (attrs == null) {
            return;
        }
        TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.PeekRecyclerView);
        try {
            visibleItems = values.getInt(
                    R.styleable.PeekRecyclerView_visibleItems, DEFAULT_VISIBLE_ITEMS);
        } finally {
            values.recycle();
        }
    }

    public void setVisibleItems(int visibleItems) {
        if (this.visibleItems != visibleItems) {
            this.visibleItems = visibleItems;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // Measured normally first, so children are laid out and their real heights are known. Rows
        // are not a fixed height here — an option may carry a subtitle, a cost and a refusal
        // reason, or none of them — so a row count multiplied by one assumed height would be wrong
        // for most panels.
        super.onMeasure(widthSpec, heightSpec);

        Adapter<?> adapter = getAdapter();
        if (adapter == null || visibleItems <= 0
                || adapter.getItemCount() <= visibleItems
                || getChildCount() == 0) {
            return; // Everything fits: keep the wrapped height.
        }

        int measured = 0;
        int counted = 0;
        for (int i = 0; i < getChildCount() && counted < visibleItems; i++) {
            View child = getChildAt(i);
            LayoutParams params = (LayoutParams) child.getLayoutParams();
            measured += child.getMeasuredHeight() + params.topMargin + params.bottomMargin;
            counted++;
        }
        if (counted == 0) {
            return;
        }
        if (counted < visibleItems) {
            // Fewer rows were laid out than we want to show — the parent gave a tight bound. Scale
            // the average up rather than reporting a height that would hide a row we intend to see.
            measured = Math.round(measured / (float) counted * visibleItems);
        }
        int cap = measured + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(getMeasuredWidth(), Math.min(getMeasuredHeight(), cap));
    }
}

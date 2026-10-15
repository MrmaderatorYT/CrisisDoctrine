package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/** Keeps related icon/value groups together and wraps them instead of clipping long figures. */
public final class WrappingRow extends ViewGroup {
    public WrappingRow(Context context, AttributeSet attrs) { super(context, attrs); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int rowWidth = 0, rowHeight = 0, width = 0, height = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            measureChildWithMargins(child, widthSpec, 0,
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0);
            MarginLayoutParams p = (MarginLayoutParams) child.getLayoutParams();
            int w = child.getMeasuredWidth() + p.leftMargin + p.rightMargin;
            int h = child.getMeasuredHeight() + p.topMargin + p.bottomMargin;
            if (rowWidth > 0 && rowWidth + w > available) {
                width = Math.max(width, rowWidth);
                height += rowHeight;
                rowWidth = rowHeight = 0;
            }
            rowWidth += w;
            rowHeight = Math.max(rowHeight, h);
        }
        width = Math.max(width, rowWidth) + getPaddingLeft() + getPaddingRight();
        height += rowHeight + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int available = right - left - getPaddingLeft() - getPaddingRight();
        int x = 0, y = getPaddingTop(), rowHeight = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            MarginLayoutParams p = (MarginLayoutParams) child.getLayoutParams();
            int w = child.getMeasuredWidth() + p.leftMargin + p.rightMargin;
            if (x > 0 && x + w > available) { x = 0; y += rowHeight; rowHeight = 0; }
            int childLeft = getPaddingLeft() + x + p.leftMargin;
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL)
                childLeft = right - left - getPaddingRight() - x - p.rightMargin - child.getMeasuredWidth();
            child.layout(childLeft, y + p.topMargin,
                    childLeft + child.getMeasuredWidth(), y + p.topMargin + child.getMeasuredHeight());
            x += w;
            rowHeight = Math.max(rowHeight, child.getMeasuredHeight() + p.topMargin + p.bottomMargin);
        }
    }

    @Override public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }
    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
    @Override protected LayoutParams generateLayoutParams(LayoutParams p) { return new MarginLayoutParams(p); }
    @Override protected boolean checkLayoutParams(LayoutParams p) { return p instanceof MarginLayoutParams; }
}

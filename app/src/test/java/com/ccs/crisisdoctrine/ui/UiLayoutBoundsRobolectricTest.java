package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.recyclerview.widget.RecyclerView;
import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.ccs.crisisdoctrine.ui.model.TextRef;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.util.Arrays;
import java.util.Locale;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiLayoutBoundsRobolectricTest {
    private Context context(float font) {
        Configuration config = new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
        config.fontScale = font;
        config.setLocale(Locale.forLanguageTag("uk"));
        return new ContextThemeWrapper(RuntimeEnvironment.getApplication().createConfigurationContext(config),
                R.style.Theme_CrisisDoctrine);
    }

    private void layout(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    @Test public void largeFinancialFiguresLeaveDayAndOrdersReadable() {
        Context context = context(1.3f);
        ViewGroup hud = (ViewGroup) LayoutInflater.from(context).inflate(R.layout.view_hud, null);
        int[] ids = {R.id.txt_day, R.id.txt_level, R.id.txt_treasury, R.id.txt_capital, R.id.txt_debt, R.id.txt_orders};
        String[] text = {"День 1234", "РІВ. 12", "1000000000", "1000000000", "−1000000000", "12"};
        for (int i = 0; i < ids.length; i++) {
            TextView label = hud.findViewById(ids[i]);
            label.setVisibility(View.VISIBLE);
            label.setText(text[i]);
        }
        layout(hud, 320, 600);
        for (int id : ids) {
            TextView label = hud.findViewById(id);
            Rect rect = new Rect(0, 0, label.getWidth(), label.getHeight());
            hud.offsetDescendantRectToMyCoords(label, rect);
            assertTrue("HUD field has no width: " + label.getText() + " " + rect, rect.width() > 10);
            assertTrue("HUD field clipped horizontally: " + id, rect.left >= 0 && rect.right <= hud.getWidth());
        }
    }

    @Test public void mapDragKeepsGestureUntilReleaseInsideScrollableCampaign() {
        Context context = context(1.3f);
        class Parent extends android.widget.FrameLayout {
            boolean reserved;
            Parent() { super(context); }
            @Override public void requestDisallowInterceptTouchEvent(boolean value) { reserved = value; }
        }
        Parent parent = new Parent();
        RegionMapView map = new RegionMapView(context);
        parent.addView(map);
        android.view.MotionEvent down = android.view.MotionEvent.obtain(1, 1,
                android.view.MotionEvent.ACTION_DOWN, 50, 50, 0);
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(1, 2,
                android.view.MotionEvent.ACTION_CANCEL, 50, 50, 0);
        try {
            map.onTouchEvent(down);
            assertTrue(parent.reserved);
            map.onTouchEvent(cancel);
            assertFalse(parent.reserved);
        } finally { down.recycle(); cancel.recycle(); }
    }

    @Test public void longDilemmaKeepsConfirmationReachableByScrolling() {
        Context context = context(1.5f);
        ViewGroup overlay = (ViewGroup) LayoutInflater.from(context).inflate(R.layout.view_takeover, null);
        overlay.setVisibility(View.VISIBLE);
        StringBuilder prose = new StringBuilder();
        for (int i = 0; i < 40; i++) prose.append("Наслідки цього рішення змінять життя регіону. ");
        ((TextView) overlay.findViewById(R.id.txt_takeover_body)).setText(prose);
        overlay.findViewById(R.id.btn_takeover_confirm).setVisibility(View.VISIBLE);
        layout(overlay, 320, 600);
        androidx.core.widget.NestedScrollView scroll = overlay.findViewById(R.id.takeover_content);
        assertTrue("Long modal must scroll to its confirmation", scroll.canScrollVertically(1));
        View button = overlay.findViewById(R.id.btn_takeover_confirm);
        Rect rect = new Rect(0, 0, button.getWidth(), button.getHeight());
        ((ViewGroup) scroll.getChildAt(0)).offsetDescendantRectToMyCoords(button, rect);
        assertTrue(rect.bottom <= scroll.getChildAt(0).getHeight());
    }

    @Test public void largeTitleTextFitsInsideHero() {
        ViewGroup title = (ViewGroup) LayoutInflater.from(context(1.5f)).inflate(R.layout.view_title, null);
        layout(title, 320, 600);
        ViewGroup hero = (ViewGroup) title.getChildAt(0);
        View text = hero.getChildAt(hero.getChildCount() - 1);
        assertTrue("Hero prose clipped above its banner", text.getTop() >= 0);
        assertTrue("Hero prose clipped below its banner", text.getBottom() <= hero.getHeight());
    }

    @Test public void tallCampaignPanelsRemainReachableOnShortScreen() {
        Context context = context(1.3f);
        ViewGroup root = (ViewGroup) LayoutInflater.from(context).inflate(R.layout.activity_main, null);
        root.findViewById(R.id.title_surface).setVisibility(View.GONE);
        root.findViewById(R.id.campaign_surface).setVisibility(View.VISIBLE);
        View scroll = root.findViewById(R.id.campaign_scroll);
        if (scroll != null) scroll.setVisibility(View.VISIBLE);
        root.findViewById(R.id.view_region_map).setVisibility(View.VISIBLE);
        root.findViewById(R.id.recycler_region_cards).setVisibility(View.GONE);
        ((TextView) root.findViewById(R.id.txt_day)).setText("День 100");
        TextView pressure = root.findViewById(R.id.txt_pressure);
        pressure.setVisibility(View.VISIBLE);
        pressure.setText("Авторитет падає, державі загрожує тривала політична криза та втрата підтримки.");
        TextView heading = root.findViewById(R.id.txt_choices_title);
        heading.setVisibility(View.VISIBLE);
        heading.setText("Наказ для: Столичний округ Вергава");
        RecyclerView choices = root.findViewById(R.id.recycler_choices);
        ChoiceAdapter adapter = new ChoiceAdapter(option -> {});
        choices.setAdapter(adapter);
        ChoiceOption option = ChoiceOption.of(ChoiceOption.Action.NEXT_DAY, TextRef.literal("Відновити цивільні інституції"))
                .subtitle(TextRef.literal("Відновлення адміністрації зменшує корупцію, підвищує стабільність і підтримку населення."))
                .disabled(TextRef.literal("Недостатньо коштів для виконання рішення в цьому регіоні.")).cost(250).build();
        adapter.submitList(Arrays.asList(option, option, option, option));
        layout(root, 320, 600);
        Rect rect = new Rect(0, 0, choices.getWidth(), choices.getHeight());
        root.offsetDescendantRectToMyCoords(choices, rect);
        boolean scrollable = false;
        android.view.ViewParent parent = choices.getParent();
        while (parent instanceof View && parent != root) {
            if (parent instanceof androidx.core.widget.NestedScrollView || parent instanceof android.widget.ScrollView)
                scrollable = true;
            parent = parent.getParent();
        }
        assertTrue("Campaign choices extend beyond screen with no way to scroll to them: " + rect,
                rect.bottom <= root.getHeight() || scrollable);
    }
}

package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.Army;
import com.ccs.crisisdoctrine.model.Region;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.util.Collections;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RegionCardLayoutRobolectricTest {
    @Test public void everyRegionKeepsBarsWhenSupplyWarningAppears() {
        for (String language : new String[]{"en", "uk"}) {
            android.content.res.Configuration config = new android.content.res.Configuration(
                    RuntimeEnvironment.getApplication().getResources().getConfiguration());
            config.setLocale(java.util.Locale.forLanguageTag(language));
            config.fontScale = 1.3f;
            Context context = new androidx.appcompat.view.ContextThemeWrapper(
                    RuntimeEnvironment.getApplication().createConfigurationContext(config), R.style.Theme_CrisisDoctrine);
            java.util.List<Region> regions = new java.util.ArrayList<>(
                    com.ccs.crisisdoctrine.engine.WorldFactory.createInitialWorld());
            regions.addAll(com.ccs.crisisdoctrine.engine.WorldGenerator.generate(42L, 9));
            regions.addAll(com.ccs.crisisdoctrine.engine.WorldGenerator.generate(42L, 12));
            RegionCardAdapter adapter = new RegionCardAdapter(id -> {});
            RecyclerView strip = new RecyclerView(context);
            strip.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(context, RecyclerView.HORIZONTAL, false));
            for (Region region : regions) {
                RegionCardAdapter.CardViewHolder holder = adapter.onCreateViewHolder(strip, 0);
                region.setGarrison(new Army("test", 10, 0));
                region.setSupplyRatio(1);
                holder.bind(region);
                int height = measure(holder.itemView);
                region.setSupplyRatio(0.39);
                holder.bind(region);
                assertEquals(language + ": " + region.getNameKey(), height, measure(holder.itemView));
                View bar = holder.itemView.findViewById(R.id.progress_card_insurgency);
                Rect bounds = new Rect(0, 0, bar.getWidth(), bar.getHeight());
                ((android.view.ViewGroup) holder.itemView).offsetDescendantRectToMyCoords(bar, bounds);
                assertTrue(bounds.height() > 0 && bounds.bottom <= height);
            }
        }
    }

    @Test public void lowSupplyWarningFitsAboveBothBarsWithoutChangingCardHeight() {
        Context context = RuntimeEnvironment.getApplication();
        context.setTheme(R.style.Theme_CrisisDoctrine);
        RegionCardAdapter adapter = new RegionCardAdapter(id -> {});
        RecyclerView strip = new RecyclerView(context);
        strip.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(
                context, RecyclerView.HORIZONTAL, false));
        RegionCardAdapter.CardViewHolder holder = adapter.onCreateViewHolder(strip, 0);
        Region region = new Region("azar", "region_azar_highlands", Collections.emptyList());
        region.setGarrison(new Army("army", 10, 0));
        holder.bind(region);
        int healthyHeight = measure(holder.itemView);
        region.setSupplyRatio(0.39);
        holder.bind(region);
        assertEquals("Supply warning must not grow beyond the strip's measured card height",
                healthyHeight, measure(holder.itemView));
        TextView warning = holder.itemView.findViewById(R.id.txt_card_supply);
        assertEquals(View.VISIBLE, warning.getVisibility());
        assertTrue(warning.getText().toString().contains("39"));
        for (int id : new int[]{R.id.progress_card_stability, R.id.progress_card_insurgency}) {
            View bar = holder.itemView.findViewById(id);
            Rect bounds = new Rect(0, 0, bar.getWidth(), bar.getHeight());
            ((android.view.ViewGroup) holder.itemView).offsetDescendantRectToMyCoords(bar, bounds);
            assertTrue("Metric bar must have visible height", bounds.height() > 0);
            assertTrue("Metric bar must fit inside card", bounds.bottom <= healthyHeight);
        }
        region.setSupplyRatio(1);
        holder.bind(region);
        assertEquals(healthyHeight, measure(holder.itemView));
    }

    private int measure(View card) {
        card.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        card.layout(0, 0, card.getMeasuredWidth(), card.getMeasuredHeight());
        return card.getMeasuredHeight();
    }
}

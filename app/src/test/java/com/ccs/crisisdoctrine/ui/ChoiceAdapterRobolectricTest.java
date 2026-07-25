package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.robolectric.RuntimeEnvironment;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.ccs.crisisdoctrine.ui.model.TextRef;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34) // Explicitly set SDK to avoid potential issues with newer untried SDKs
public class ChoiceAdapterRobolectricTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.setTheme(R.style.Theme_CrisisDoctrine);
        // Clear caches to ensure clean state
        RegionNames.clearCaches();
    }

    @Test
    public void testChoiceAdapterRenderingWithHeadings() {
        RecyclerView recyclerView = new RecyclerView(context);
        recyclerView.setLayoutManager(new LinearLayoutManager(context));
        
        ChoiceAdapter adapter = new ChoiceAdapter(option -> {});
        recyclerView.setAdapter(adapter);

        List<ChoiceOption> options = Arrays.asList(
            ChoiceOption.of(ChoiceOption.Action.NONE, TextRef.literal("Security"))
                .build(),
            ChoiceOption.of(ChoiceOption.Action.ADOPT_DOCTRINE, TextRef.literal("Counter-insurgency sweep"))
                .cost(200)
                .subtitle(TextRef.literal("Cuts insurgent presence sharply; costs support and trust."))
                .build(),
            ChoiceOption.of(ChoiceOption.Action.ADOPT_DOCTRINE, TextRef.literal("Hearts and Minds"))
                .cost(150, ChoiceOption.CostKind.POLITICAL_CAPITAL)
                .subtitle(TextRef.literal("Increases local support over time."))
                .disabled(TextRef.literal("Requires authority 45"))
                .build()
        );
        
        adapter.submitList(options);
        
        // Force layout
        recyclerView.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        recyclerView.layout(0, 0, 1080, 1920);

        // Verify correct view types were assigned
        assertEquals("First item should be a heading view type", 1, adapter.getItemViewType(0));
        assertEquals("Second item should be an item view type", 0, adapter.getItemViewType(1));
        
        // Let RecyclerView inflate and bind views
        RecyclerView.ViewHolder headingHolder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0));
        adapter.onBindViewHolder(headingHolder, 0);
        
        assertTrue("Heading holder should be a HeadingViewHolder instance", headingHolder instanceof ChoiceAdapter.HeadingViewHolder);
        
        RecyclerView.ViewHolder itemHolder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(1));
        adapter.onBindViewHolder(itemHolder, 1);
        
        assertTrue("Item holder should not be a heading view holder", !(itemHolder instanceof ChoiceAdapter.HeadingViewHolder));
    }
}

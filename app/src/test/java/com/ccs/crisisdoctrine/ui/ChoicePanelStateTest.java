package com.ccs.crisisdoctrine.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.ccs.crisisdoctrine.ui.model.ChoicePanelState;
import com.ccs.crisisdoctrine.ui.model.TextRef;

import java.util.Collections;

import org.junit.Test;

public class ChoicePanelStateTest {

    @Test
    public void rebuiltEquivalentPanel_comparesEqual() {
        assertEquals(panelWithCost(100), panelWithCost(100));
        assertEquals(panelWithCost(100).hashCode(), panelWithCost(100).hashCode());
    }

    @Test
    public void changedVisibleOption_comparesDifferent() {
        assertNotEquals(panelWithCost(100), panelWithCost(80));
    }

    private static ChoicePanelState panelWithCost(int cost) {
        ChoiceOption option = ChoiceOption.of(ChoiceOption.Action.ISSUE_ORDER,
                        TextRef.res(R.string.choice_next_day))
                .operand("region")
                .cost(cost)
                .build();
        return new ChoicePanelState(TextRef.res(R.string.app_name),
                Collections.singletonList(option));
    }
}

package com.example.aftersales;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConversationPlannerValidationTests {

    @Test
    void requiresOneClearFollowUpWhenInformationIsMissing() {
        ConversationPlanner.Plan plan = ConversationPlanner.validate(
                new ConversationPlanner.ModelPlan(true, "是哪件商品出现了质量问题？",
                        null, List.of("售后与退款"), "缺少商品信息", null, false));
        assertEquals("需澄清", plan.classification().status());
        assertEquals("是哪件商品出现了质量问题？", plan.followUp());
    }

    @Test
    void rejectsUnsupportedCategoryAndEmptyFollowUp() {
        assertThrows(IllegalStateException.class, () -> ConversationPlanner.validate(
                new ConversationPlanner.ModelPlan(false, "", "计费", List.of(),
                        "", null, false)));
        assertThrows(IllegalStateException.class, () -> ConversationPlanner.validate(
                new ConversationPlanner.ModelPlan(true, " ", null, List.of(),
                        "", null, true)));
    }

    @Test
    void weatherQuestionIsOutsideTheFiveSupportCategories() {
        ConversationPlanner.Plan plan = ConversationPlanner.validate(
                new ConversationPlanner.ModelPlan(false, "", null, List.of(),
                        "用户在问天气", null, false, true));

        assertEquals("范围外", plan.classification().status());
        assertEquals(null, plan.classification().category());
    }
}
